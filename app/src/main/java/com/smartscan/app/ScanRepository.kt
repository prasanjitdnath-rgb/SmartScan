package com.smartscan.app

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.MediaStore
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ScanRepository(private val ctx: Context, private val settings: AppSettings) {
    val dir = File(ctx.filesDir, "scans").apply { mkdirs() }
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    // ---------- listing ----------
    fun list(): List<ScanItem> = dir.listFiles { f -> f.extension == "pdf" }.orEmpty()
        .sortedByDescending { it.lastModified() }.map { get(it.nameWithoutExtension) }

    fun get(base: String): ScanItem {
        val pdf = File(dir, "$base.pdf")
        return ScanItem(base, pdf, pages(base), File(dir, "$base.json"), File(dir, "$base.txt"), pdf.lastModified())
    }

    fun pages(base: String): List<File> {
        val rx = Regex("${Regex.escape(base)}_p(\\d+)\\.jpg")
        return dir.listFiles().orEmpty().filter { rx.matches(it.name) }
            .sortedBy { it.name.substringAfterLast("_p").removeSuffix(".jpg").toInt() }
    }

    fun pageFile(base: String, i: Int) = File(dir, "${base}_p$i.jpg")
    private fun bakFile(base: String, i: Int) = File(dir, "${base}_p$i.bak")
    private fun bakFiles(base: String): List<File> =
        dir.listFiles { f -> f.name.startsWith("${base}_p") && f.name.endsWith(".bak") }.orEmpty().toList()

    fun hasBackup(base: String, i: Int) = bakFile(base, i).exists()

    private fun cleanName(s: String) = s.trim().replace(Regex("[^A-Za-z0-9 _.-]"), "_")

    private fun uniqueName(prefix: String): String {
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        var n = "${prefix}_$ts"
        var k = 1
        while (File(dir, "$n.pdf").exists() || pageFile(n, 1).exists()) { n = "${prefix}_${ts}_$k"; k++ }
        return n
    }

    // ---------- create ----------
    suspend fun saveScan(result: GmsDocumentScanningResult, target: String?): String {
        val base = target ?: uniqueName("Scan")
        var n = if (target == null) 0 else pages(base).size
        result.pages.orEmpty().forEach { p -> n++; copy(p.imageUri, pageFile(base, n)) }
        finalize(base)
        return base
    }

    suspend fun importPdf(uri: Uri, name: String? = null): String {
        val wanted = name?.let { cleanName(it) }
        val base = if (!wanted.isNullOrEmpty() && !File(dir, "$wanted.pdf").exists() && !pageFile(wanted, 1).exists()) wanted
        else uniqueName("Import")
        val pfd = ctx.contentResolver.openFileDescriptor(uri, "r") ?: throw IllegalStateException("Cannot open file")
        val renderer = PdfRenderer(pfd)
        try {
            val count = minOf(renderer.pageCount, 60)
            for (i in 0 until count) {
                val page = renderer.openPage(i)
                try {
                    val bmp = Bitmap.createBitmap(page.width * 3, page.height * 3, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    saveJpeg(bmp, pageFile(base, i + 1))
                    bmp.recycle()
                } finally { page.close() }
            }
        } finally { renderer.close(); pfd.close() }
        finalize(base)
        return base
    }

    fun merge(list: List<ScanItem>): String {
        val base = uniqueName("Merged")
        var n = 0
        val allPages = ArrayList<OcrPage>()
        val sb = StringBuilder()
        list.forEach { s ->
            s.pages.forEach { f -> n++; f.copyTo(pageFile(base, n), overwrite = true) }
            allPages.addAll(readOcr(s.name))
            sb.append(s.text).append("\n\n")
        }
        writeOcr(base, allPages, sb.toString().trim())
        buildPdf(base)
        return base
    }

    suspend fun finalize(base: String) {
        buildPdf(base)
        runOcr(base)
    }

    private fun copy(uri: Uri, to: File) {
        ctx.contentResolver.openInputStream(uri)?.use { i -> to.outputStream().use { o -> i.copyTo(o) } }
    }

    private fun saveJpeg(b: Bitmap, f: File, quality: Int = 92) {
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, quality, it) }
    }

    // ---------- bitmaps ----------
    private fun decode(f: File, maxSide: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= maxSide) s *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
    }

    private fun fitTo(b: Bitmap, maxSide: Int): Bitmap {
        val m = maxOf(b.width, b.height)
        if (maxSide <= 0 || m <= maxSide) return b
        val k = maxSide.toFloat() / m
        val r = Bitmap.createScaledBitmap(b, (b.width * k).toInt().coerceAtLeast(1), (b.height * k).toInt().coerceAtLeast(1), true)
        if (r !== b) b.recycle()
        return r
    }

    fun previewBitmap(f: File, maxSide: Int): Bitmap? = decode(f, maxSide)?.let { fitTo(it, maxSide) }

    fun imageSize(f: File): Pair<Int, Int> {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        return o.outWidth to o.outHeight
    }

    // ---------- PDF ----------
    /** quality: 0 = high, 1 = balanced, 2 = smallest */
    fun buildPdf(base: String, quality: Int = settings.pdfQuality) {
        val maxW = AppSettings.PDF_WIDTH[quality]
        val jq = AppSettings.PDF_JPEG[quality]
        val out = ArrayList<PdfPage>()
        pages(base).forEach { f ->
            val raw = decode(f, maxW) ?: return@forEach
            val b = fitTo(raw, maxW)
            val bos = ByteArrayOutputStream()
            b.compress(Bitmap.CompressFormat.JPEG, jq, bos)
            out.add(PdfPage(bos.toByteArray(), b.width, b.height))
            b.recycle()
        }
        PdfWriter.write(File(dir, "$base.pdf"), out)
    }

    /** Re-creates the PDF from the original page images at the chosen quality. Returns (before, after) sizes. */
    fun compress(item: ScanItem, quality: Int): Pair<Long, Long> {
        val before = item.pdf.length()
        buildPdf(item.name, quality)
        return before to File(dir, "${item.name}.pdf").length()
    }

    // ---------- OCR ----------
    suspend fun runOcr(base: String) {
        val result = ArrayList<OcrPage>()
        val sb = StringBuilder()
        pages(base).forEach { f ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, bounds)
            val lines = ArrayList<OcrLine>()
            try {
                val r = recognizer.process(InputImage.fromFilePath(ctx, Uri.fromFile(f))).await()
                for (blk in r.textBlocks) {
                    for (ln in blk.lines) {
                        val bb = ln.boundingBox ?: continue
                        lines.add(OcrLine(ln.text, bb.left, bb.top, bb.right, bb.bottom))
                        sb.append(ln.text).append('\n')
                    }
                    sb.append('\n')
                }
            } catch (_: Exception) { }
            result.add(OcrPage(bounds.outWidth, bounds.outHeight, lines))
            sb.append('\n')
        }
        writeOcr(base, result, sb.toString().trim())
    }

    private fun writeOcr(base: String, pages: List<OcrPage>, text: String) {
        val arr = JSONArray()
        pages.forEach { p ->
            val la = JSONArray()
            p.lines.forEach { l ->
                la.put(JSONObject().put("t", l.text).put("l", l.left).put("tp", l.top).put("r", l.right).put("b", l.bottom))
            }
            arr.put(JSONObject().put("w", p.width).put("h", p.height).put("lines", la))
        }
        File(dir, "$base.json").writeText(JSONObject().put("pages", arr).toString())
        File(dir, "$base.txt").writeText(text)
    }

    fun readOcr(base: String): List<OcrPage> {
        val f = File(dir, "$base.json")
        if (!f.exists()) return emptyList()
        return try {
            val arr = JSONObject(f.readText()).getJSONArray("pages")
            (0 until arr.length()).map { i ->
                val p = arr.getJSONObject(i)
                val la = p.getJSONArray("lines")
                OcrPage(p.getInt("w"), p.getInt("h"), (0 until la.length()).map { j ->
                    val l = la.getJSONObject(j)
                    OcrLine(l.getString("t"), l.getInt("l"), l.getInt("tp"), l.getInt("r"), l.getInt("b"))
                })
            }
        } catch (_: Exception) { emptyList() }
    }

    // ---------- page editing ----------
    /**
     * rotation: degrees clockwise. crop: normalised [left, top, right, bottom] of the rotated image, or null.
     * matrix: colour matrix or null. scalePct: 100 = unchanged.
     */
    fun editPage(base: String, idx: Int, rotation: Int, crop: FloatArray?, matrix: FloatArray?, scalePct: Int) {
        val f = pageFile(base, idx)
        val src = BitmapFactory.decodeFile(f.path) ?: return
        f.copyTo(bakFile(base, idx), overwrite = true)
        var b: Bitmap = src
        val rot = ((rotation % 360) + 360) % 360
        if (rot != 0) {
            b = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(rot.toFloat()) }, true)
        }
        if (crop != null) {
            val x = (crop[0] * b.width).toInt().coerceIn(0, b.width - 1)
            val y = (crop[1] * b.height).toInt().coerceIn(0, b.height - 1)
            val w = ((crop[2] - crop[0]) * b.width).toInt().coerceIn(1, b.width - x)
            val h = ((crop[3] - crop[1]) * b.height).toInt().coerceIn(1, b.height - y)
            b = Bitmap.createBitmap(b, x, y, w, h)
        }
        if (scalePct in 10..99) {
            b = Bitmap.createScaledBitmap(b, (b.width * scalePct / 100).coerceAtLeast(1), (b.height * scalePct / 100).coerceAtLeast(1), true)
        }
        if (matrix != null) {
            val out = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
            val paint = Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix(matrix)) }
            Canvas(out).drawBitmap(b, 0f, 0f, paint)
            b = out
        }
        saveJpeg(b, f)
    }

    fun undo(base: String, idx: Int): Boolean {
        val bak = bakFile(base, idx)
        if (!bak.exists()) return false
        bak.copyTo(pageFile(base, idx), overwrite = true)
        bak.delete()
        return true
    }

    fun deletePage(base: String, idx: Int): Boolean {
        val n = pages(base).size
        if (n <= 1) return false
        pageFile(base, idx).delete()
        bakFile(base, idx).delete()
        for (i in idx + 1..n) {
            pageFile(base, i).renameTo(pageFile(base, i - 1))
            bakFile(base, i).renameTo(bakFile(base, i - 1))
        }
        return true
    }

    // ---------- file ops ----------
    fun rename(item: ScanItem, newName: String): Boolean {
        val n = cleanName(newName)
        if (n.isEmpty() || n == item.name || File(dir, "$n.pdf").exists()) return false
        item.pdf.renameTo(File(dir, "$n.pdf"))
        item.txtFile.renameTo(File(dir, "$n.txt"))
        item.ocrFile.renameTo(File(dir, "$n.json"))
        (item.pages + bakFiles(item.name)).forEach { it.renameTo(File(dir, it.name.replaceFirst(item.name, n))) }
        return true
    }

    fun delete(item: ScanItem) {
        item.pdf.delete(); item.txtFile.delete(); item.ocrFile.delete()
        item.pages.forEach { it.delete() }
        bakFiles(item.name).forEach { it.delete() }
    }

    /** Page images resized according to the "Image export size" setting. */
    fun exportImages(item: ScanItem): List<File> {
        val maxDim = AppSettings.IMAGE_DIM[settings.imageSize]
        if (maxDim == 0) return item.pages
        val out = File(ctx.cacheDir, "exports").apply { mkdirs() }
        return item.pages.mapIndexed { i, f ->
            val o = File(out, "${item.name}_p${i + 1}.jpg")
            val b = decode(f, maxDim)
            if (b != null) {
                val r = fitTo(b, maxDim)
                saveJpeg(r, o, 88)
                r.recycle()
                o
            } else f
        }
    }

    fun saveToGallery(item: ScanItem): Int {
        var n = 0
        exportImages(item).forEach { f ->
            val v = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, f.name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/SmartScan")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)
            if (uri != null) {
                ctx.contentResolver.openOutputStream(uri)?.use { o -> f.inputStream().use { it.copyTo(o) } }
                n++
            }
        }
        return n
    }
}
