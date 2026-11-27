package com.smartscan.app

import java.io.BufferedOutputStream
import java.io.File

class PdfPage(val jpeg: ByteArray, val w: Int, val h: Int)

/** Minimal PDF writer that embeds JPEG data directly, which keeps files small. */
object PdfWriter {
    fun write(out: File, pages: List<PdfPage>) {
        BufferedOutputStream(out.outputStream()).use { os ->
            var pos = 0L
            val offs = ArrayList<Long>()
            fun w(s: String) {
                val b = s.toByteArray(Charsets.ISO_8859_1)
                os.write(b)
                pos += b.size
            }
            fun wb(b: ByteArray) {
                os.write(b)
                pos += b.size
            }
            val n = pages.size
            w("%PDF-1.4\n")
            offs.add(pos); w("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
            val kids = (0 until n).joinToString(" ") { "${3 + 3 * it} 0 R" }
            offs.add(pos); w("2 0 obj\n<< /Type /Pages /Kids [$kids] /Count $n >>\nendobj\n")
            pages.forEachIndexed { i, p ->
                val pw = 595
                val ph = (595L * p.h / p.w).toInt().coerceAtLeast(50)
                val id = 3 + 3 * i
                offs.add(pos)
                w("$id 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $pw $ph] /Resources << /XObject << /Im0 ${id + 2} 0 R >> >> /Contents ${id + 1} 0 R >>\nendobj\n")
                val cs = "q $pw 0 0 $ph 0 0 cm /Im0 Do Q"
                offs.add(pos)
                w("${id + 1} 0 obj\n<< /Length ${cs.length} >>\nstream\n$cs\nendstream\nendobj\n")
                offs.add(pos)
                w("${id + 2} 0 obj\n<< /Type /XObject /Subtype /Image /Width ${p.w} /Height ${p.h} /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${p.jpeg.size} >>\nstream\n")
                wb(p.jpeg)
                w("\nendstream\nendobj\n")
            }
            val xref = pos
            w("xref\n0 ${offs.size + 1}\n0000000000 65535 f \n")
            offs.forEach { w(String.format("%010d 00000 n \n", it)) }
            w("trailer\n<< /Size ${offs.size + 1} /Root 1 0 R >>\nstartxref\n$xref\n%%EOF\n")
        }
    }
}
