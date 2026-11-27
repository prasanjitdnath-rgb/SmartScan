package com.smartscan.app

import java.io.File
import java.util.Locale

data class OcrLine(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int)
data class OcrPage(val width: Int, val height: Int, val lines: List<OcrLine>)

data class ScanItem(
    val name: String,
    val pdf: File,
    val pages: List<File>,
    val ocrFile: File,
    val txtFile: File,
    val stamp: Long
) {
    val date: Long get() = stamp
    val text: String get() = if (txtFile.exists()) txtFile.readText() else ""
}

enum class ExportKind { PDF, WORD, EXCEL_TEXT, EXCEL_FIELDS, JPEG, TEXT }

sealed class Screen {
    object Home : Screen()
    object Merge : Screen()
    object Settings : Screen()
    data class Viewer(val name: String) : Screen()
    data class Editor(val name: String) : Screen()
    data class PageEdit(val name: String, val idx: Int) : Screen()
    data class Extract(val names: List<String>) : Screen()
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / 1048576.0)
    bytes >= 1024 -> String.format(Locale.US, "%d KB", bytes / 1024)
    else -> "$bytes B"
}

data class StylePreset(val name: String, val brightness: Float, val contrast: Float, val saturation: Float)

object ImageOps {
    val presets = listOf(
        StylePreset("Original", 0f, 1f, 1f),
        StylePreset("Enhance", -8f, 1.25f, 1f),
        StylePreset("Colour enhance", 6f, 1.18f, 1.45f),
        StylePreset("Magic colour", 14f, 1.4f, 1.25f),
        StylePreset("Grayscale", 0f, 1f, 0f),
        StylePreset("Black & white", -12f, 2.3f, 0f)
    )

    fun isIdentity(b: Float, c: Float, s: Float) = b == 0f && c == 1f && s == 1f

    /** 4x5 colour matrix (saturation, then contrast and brightness). Works for android.graphics and Compose. */
    fun matrix(b: Float, c: Float, s: Float): FloatArray {
        val r = 0.213f
        val g = 0.715f
        val bl = 0.072f
        val t = 128f * (1f - c) + b
        return floatArrayOf(
            c * (r + (1 - r) * s), c * (g - g * s), c * (bl - bl * s), 0f, t,
            c * (r - r * s), c * (g + (1 - g) * s), c * (bl - bl * s), 0f, t,
            c * (r - r * s), c * (g - g * s), c * (bl + (1 - bl) * s), 0f, t,
            0f, 0f, 0f, 1f, 0f
        )
    }
}
