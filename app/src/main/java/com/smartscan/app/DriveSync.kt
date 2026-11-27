package com.smartscan.app

import android.content.Context
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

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

    private fun findFile(token: String, folder: String, name: String): String? {
        val q = "name='${name.replace("\\", "\\\\").replace("'", "\\'")}' and '$folder' in parents and trashed=false"
        val c = conn("$API/files?q=${enc(q)}&fields=files(id)", token, "GET")
        val files = JSONObject(readText(c)).getJSONArray("files")
        return if (files.length() > 0) files.getJSONObject(0).getString("id") else null
    }

    private fun upload(token: String, folder: String, file: File, existingId: String?) {
        val bytes = file.readBytes()
        if (existingId != null) {
            val c = conn("$UPLOAD/files/$existingId?uploadType=media", token, "POST")
            c.setRequestProperty("X-HTTP-Method-Override", "PATCH")
            c.setRequestProperty("Content-Type", "application/pdf")
            c.doOutput = true
            c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use { it.write(bytes) }
            readText(c)
            return
        }
        val boundary = "smartscan_boundary_7f3a"
        val meta = JSONObject().put("name", file.name).put("parents", org.json.JSONArray().put(folder)).toString()
        val body = ByteArrayOutputStream()
        body.write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n".toByteArray())
        body.write("--$boundary\r\nContent-Type: application/pdf\r\n\r\n".toByteArray())
        body.write(bytes)
        body.write("\r\n--$boundary--".toByteArray())
        val data = body.toByteArray()
        val c = conn("$UPLOAD/files?uploadType=multipart&fields=id", token, "POST")
        c.setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
        c.doOutput = true
        c.setFixedLengthStreamingMode(data.size)
        c.outputStream.use { it.write(data) }
        readText(c)
    }

    /** Uploads new or changed PDFs. Returns how many files were uploaded. */
    fun syncAll(ctx: Context, token: String, items: List<ScanItem>, force: Boolean): Int {
        val sp = ctx.getSharedPreferences("drive", Context.MODE_PRIVATE)
        val folder = folderId(token)
        var n = 0
        for (item in items) {
            val key = "s_${item.name}"
            if (!force && sp.getLong(key, 0L) == item.stamp) continue
            val id = findFile(token, folder, "${item.name}.pdf")
            upload(token, folder, item.pdf, id)
            sp.edit().putLong(key, item.stamp).apply()
            n++
        }
        return n
    }

    fun listPdfs(token: String): List<Pair<String, String>> {
        val folder = folderId(token)
        val q = "'$folder' in parents and trashed=false and mimeType='application/pdf'"
        val c = conn("$API/files?q=${enc(q)}&fields=files(id,name)&pageSize=200", token, "GET")
        val arr = JSONObject(readText(c)).getJSONArray("files")
        return (0 until arr.length()).map { arr.getJSONObject(it).let { o -> o.getString("id") to o.getString("name") } }
    }

    fun download(token: String, id: String, out: File) {
        val c = conn("$API/files/$id?alt=media", token, "GET")
        if (c.responseCode !in 200..299) throw IOException("Drive download error ${c.responseCode}")
        c.inputStream.use { i -> out.outputStream().use { o -> i.copyTo(o) } }
    }
}
