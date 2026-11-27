package com.smartscan.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class AppSettings(ctx: Context) {
    private val sp = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var theme by mutableIntStateOf(sp.getInt("theme", 0)); private set          // 0 system, 1 light, 2 dark
    var pdfQuality by mutableIntStateOf(sp.getInt("pdfQuality", 1)); private set // 0 high, 1 balanced, 2 smallest
    var imageSize by mutableIntStateOf(sp.getInt("imageSize", 0)); private set   // 0 original, 1 large, 2 medium, 3 small
    var speechRate by mutableFloatStateOf(sp.getFloat("speechRate", 1f)); private set
    var saveDownloads by mutableStateOf(sp.getBoolean("saveDownloads", true)); private set
    var driveConnected by mutableStateOf(sp.getBoolean("driveConnected", false)); private set
    var driveEmail by mutableStateOf(sp.getString("driveEmail", "") ?: ""); private set
    var driveAuto by mutableStateOf(sp.getBoolean("driveAuto", false)); private set

    fun updateTheme(v: Int) { theme = v; sp.edit().putInt("theme", v).apply() }
    fun updatePdfQuality(v: Int) { pdfQuality = v; sp.edit().putInt("pdfQuality", v).apply() }
    fun updateImageSize(v: Int) { imageSize = v; sp.edit().putInt("imageSize", v).apply() }
    fun updateSpeechRate(v: Float) { speechRate = v; sp.edit().putFloat("speechRate", v).apply() }
    fun updateSaveDownloads(v: Boolean) { saveDownloads = v; sp.edit().putBoolean("saveDownloads", v).apply() }
    fun updateDriveAuto(v: Boolean) { driveAuto = v; sp.edit().putBoolean("driveAuto", v).apply() }
    fun setDrive(connected: Boolean, email: String) {
        driveConnected = connected
        driveEmail = email
        sp.edit().putBoolean("driveConnected", connected).putString("driveEmail", email).apply()
    }

    companion object {
        val PDF_WIDTH = intArrayOf(1700, 1240, 900)
        val PDF_JPEG = intArrayOf(88, 72, 55)
        val IMAGE_DIM = intArrayOf(0, 2000, 1280, 800)
    }
}
