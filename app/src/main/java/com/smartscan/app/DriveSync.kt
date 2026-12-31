package com.smartscan.app

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class RemoteFile(val id: String, val name: String, val modified: String)

/** Talks to the Google Drive REST API directly; only needs an OAuth access token. */
object DriveSync {
    private const val API = "https://www.googleapis.com/drive/v3"
    private const val UPLOAD = "https://www.googleapis.com/upload/drive/v3"
    private const val FOLDER = "Smart Scan"

    private fun conn(url: String, token: String, method: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method
        c.setRequestProperty("Authorization", "Bearer $token")
        c.connectTimeout = 20000
        c.readTimeout = 60000
        return c
    }

    private fun readText(c: HttpURLConnection): String {
        val code = c.responseCode
        val stream = if (code in 200..299) c.inputStream else c.errorStream
        val text = stream?.bufferedReader()?.readText() ?: ""
        if (code !in 200..299) throw IOException("Drive error $code: ${text.take(160)}")
        return text
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    fun email(token: String): String {
        val c = conn("$API/about?fields=user", token, "GET")
        return JSONObject(readText(c)).getJSONObject("user").optString("emailAddress", "")
    }

    private fun folderId(token: String): String {
        val q = "name='$FOLDER' and mimeType='application/vnd.google-apps.folder' and trashed=false"
        val c = conn("$API/files?q=${enc(q)}&fields=files(id)&spaces=drive", token, "GET")
        val files = JSONObject(readText(c)).getJSONArray("files")
        if (files.length() > 0) return files.getJSONObject(0).getString("id")
        val create = conn("$API/files?fields=id", token, "POST")
        create.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        create.doOutput = true
        val body = JSONObject().put("name", FOLDER).put("mimeType", "application/vnd.google-apps.folder").toString()
        create.outputStream.use { it.write(body.toByteArray()) }
        return JSONObject(readText(create)).getString("id")
    }

    private fun listPdfs(token: String, folder: String): List<RemoteFile> {
        val q = "'$folder' in parents and trashed=false and mimeType='application/pdf'"
        val c = conn("$API/files?q=${enc(q)}&fields=files(id,name,modifiedTime)&pageSize=200", token, "GET")
        val arr = JSONObject(readText(c)).getJSONArray("files")
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            RemoteFile(o.getString("id"), o.getString("name"), o.optString("modifiedTime", ""))
        }
    }

    private fun upload(token: String, folder: String, file: File, existingId: String?): RemoteFile {
        val bytes = file.readBytes()
        if (existingId != null) {
            val c = conn("$UPLOAD/files/$existingId?uploadType=media&fields=id,modifiedTime", token, "POST")
            c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            c.setRequestProperty("Content-Type", "application/pdf")
            c.doOutput = true
            c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use { it.write(bytes) }
            val o = JSONObject(readText(c))
            return RemoteFile(o.getString("id"), file.name, o.optString("modifiedTime", ""))
        }
        val boundary = "smartscan_boundary_7f3a"
        val meta = JSONObject().put("name", file.name).put("parents", JSONArray().put(folder)).toString()
        val body = ByteArrayOutputStream()
        body.write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n".toByteArray())
        body.write("--$boundary\r\nContent-Type: application/pdf\r\n\r\n".toByteArray())
        body.write(bytes)
        body.write("\r\n--$boundary--".toByteArray())
        val data = body.toByteArray()
        val c = conn("$UPLOAD/files?uploadType=multipart&fields=id,modifiedTime", token, "POST")
        c.setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
        c.doOutput = true
        c.setFixedLengthStreamingMode(data.size)
        c.outputStream.use { it.write(data) }
        val o = JSONObject(readText(c))
        return RemoteFile(o.getString("id"), file.name, o.optString("modifiedTime", ""))
    }

    private fun trash(token: String, id: String) {
        val c = conn("$API/files/$id", token, "POST")
        c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
        c.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        c.doOutput = true
        c.outputStream.use { it.write("{\"trashed\":true}".toByteArray()) }
        readText(c)
    }

    private fun download(token: String, id: String, out: File) {
        val c = conn("$API/files/$id?alt=media", token, "GET")
        if (c.responseCode !in 200..299) throw IOException("Drive download error ${c.responseCode}")
        c.inputStream.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
    }

    private fun millis(s: String): Long = try { java.time.Instant.parse(s).toEpochMilli() } catch (e: Exception) { 0L }

    /**
     * Two-way sync between the phone and Drive > "Smart Scan".
     * - new on phone -> uploaded; new on Drive -> downloaded
     * - changed on one side -> copied to the other (if both changed, the newer one wins)
     * - deleted on the phone after a sync -> moved to the Drive trash
     * Returns (uploaded, downloaded).
     */
    suspend fun syncTwoWay(ctx: Context, token: String, repo: ScanRepository): Pair<Int, Int> {
        val sp = ctx.getSharedPreferences("drive", Context.MODE_PRIVATE)
        val folder = folderId(token)
        val okName = Regex("[A-Za-z0-9 _.-]+")
        val remote = listPdfs(token, folder)
            .filter { okName.matches(it.name.removeSuffix(".pdf")) }
            .associateBy { it.name.removeSuffix(".pdf") }
        val local = repo.list().associateBy { it.name }
        var up = 0
        var down = 0
        for (name in (local.keys + remote.keys)) {
            val l = local[name]
            val r = remote[name]
            val lastL = sp.getLong("l_$name", 0L)
            val lastR = sp.getString("r_$name", "") ?: ""
            var doUp = false
            var doDown = false
            if (l != null && r == null) {
                doUp = true
            } else if (l == null && r != null) {
                if (lastL != 0L) {
                    trash(token, r.id)
                    sp.edit().remove("l_$name").remove("r_$name").apply()
                } else {
                    doDown = true
                }
            } else if (l != null && r != null) {
                val lc = l.stamp != lastL
                val rc = r.modified != lastR
                if (lc && rc) {
                    if (l.stamp > millis(r.modified)) doUp = true else doDown = true
                } else if (lc) doUp = true
                else if (rc) doDown = true
            }
            if (doUp && l != null) {
                val res = upload(token, folder, l.pdf, r?.id)
                sp.edit().putLong("l_$name", l.stamp).putString("r_$name", res.modified).apply()
                up++
            } else if (doDown && r != null) {
                val tmp = File(ctx.cacheDir, "sync_${r.id}.pdf")
                download(token, r.id, tmp)
                if (l != null) repo.delete(l)
                repo.importPdf(Uri.fromFile(tmp), name)
                tmp.delete()
                sp.edit().putLong("l_$name", repo.get(name).stamp).putString("r_$name", r.modified).apply()
                down++
            }
        }
        return up to down
    }
}
