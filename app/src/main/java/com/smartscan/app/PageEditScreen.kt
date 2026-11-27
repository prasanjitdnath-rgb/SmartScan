@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.smartscan.app

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

data class CropRect(val l: Float, val t: Float, val r: Float, val b: Float) {
    val isFull get() = l <= 0.001f && t <= 0.001f && r >= 0.999f && b >= 0.999f
}

private fun rotateBitmap(src: Bitmap, deg: Int): Bitmap {
    val d = ((deg % 360) + 360) % 360
    if (d == 0) return src
    return Bitmap.createBitmap(src, 0, 0, src.width, src.height, Matrix().apply { postRotate(d.toFloat()) }, true)
}

@Composable
fun PageEditScreen(name: String, idx: Int, vm: ScanViewModel, onBack: () -> Unit) {
    val tick by vm.editTick.collectAsState()
    val file = remember(name, idx) { vm.repo.pageFile(name, idx) }
    var base by remember { mutableStateOf<Bitmap?>(null) }
    var origSize by remember { mutableStateOf(0 to 0) }
    var hasBackup by remember { mutableStateOf(false) }

    var rotation by remember { mutableIntStateOf(0) }
    var tool by remember { mutableIntStateOf(0) }            // 0 crop, 1 style, 2 size
    var crop by remember { mutableStateOf(CropRect(0f, 0f, 1f, 1f)) }
    var bright by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(1f) }
    var sat by remember { mutableFloatStateOf(1f) }
    var preset by remember { mutableIntStateOf(0) }
    var scale by remember { mutableIntStateOf(100) }

    LaunchedEffect(file, tick) {
        withContext(Dispatchers.IO) {
            base = vm.repo.previewBitmap(file, 1600)
            origSize = vm.repo.imageSize(file)
            hasBackup = vm.repo.hasBackup(name, idx)
        }
        rotation = 0; crop = CropRect(0f, 0f, 1f, 1f)
        bright = 0f; contrast = 1f; sat = 1f; preset = 0; scale = 100
    }
    val rotated = remember(base, rotation) { base?.let { rotateBitmap(it, rotation) } }
    val quarter = ((rotation % 360) + 360) % 360 % 180 != 0
    val ow = if (quarter) origSize.second else origSize.first
    val oh = if (quarter) origSize.first else origSize.second
    val outW = (ow * (crop.r - crop.l) * scale / 100f).toInt()
    val outH = (oh * (crop.b - crop.t) * scale / 100f).toInt()

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Edit page $idx") },
            navigationIcon = { IconButton(onBack) { Icon(Icons.Default.ArrowBack, "Back") } },
            actions = {
                if (hasBackup) IconButton({ vm.undo(name, idx) }) { Icon(Icons.Default.Undo, "Undo last edit") }
                IconButton({
                    val cropArr = if (crop.isFull) null else floatArrayOf(crop.l, crop.t, crop.r, crop.b)
                    val mat = if (ImageOps.isIdentity(bright, contrast, sat)) null else ImageOps.matrix(bright, contrast, sat)
                    vm.applyEdit(name, idx, rotation, cropArr, mat, scale) { onBack() }
                }) { Icon(Icons.Default.Check, "Apply") }
            }
        )

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
            val bmp = rotated
            if (bmp != null) {
                val sc = minOf(maxWidth.value / bmp.width, maxHeight.value / bmp.height)
                Box(Modifier.size((bmp.width * sc).dp, (bmp.height * sc).dp)) {
                    Image(
                        bitmap = bmp.asImageBitmap(), contentDescription = null,
                        modifier = Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds,
                        colorFilter = ColorFilter.colorMatrix(ColorMatrix(ImageOps.matrix(bright, contrast, sat)))
                    )
                    if (tool == 0) CropOverlay(crop) { crop = it }
                }
            }
        }

        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilterChip(tool == 0, { tool = 0 }, label = { Text("Crop") })
                Box(Modifier.size(6.dp))
                FilterChip(tool == 1, { tool = 1 }, label = { Text("Style") })
                Box(Modifier.size(6.dp))
                FilterChip(tool == 2, { tool = 2 }, label = { Text("Size") })
                Box(Modifier.weight(1f))
                IconButton({ rotation -= 90; crop = CropRect(0f, 0f, 1f, 1f) }) {
                    Icon(Icons.Default.RotateLeft, "Rotate left", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton({ rotation += 90; crop = CropRect(0f, 0f, 1f, 1f) }) {
                    Icon(Icons.Default.RotateRight, "Rotate right", tint = MaterialTheme.colorScheme.primary)
                }
            }
            when (tool) {
                0 -> {
                    val bw = (rotated?.width ?: 1).toFloat()
                    val bh = (rotated?.height ?: 1).toFloat()
                    fun aspect(target: Float) {
                        var nw = 1f
                        var nh = bw / (target * bh)
                        if (nh > 1f) { nh = 1f; nw = target * bh / bw }
                        crop = CropRect((1f - nw) / 2f, (1f - nh) / 2f, (1f + nw) / 2f, (1f + nh) / 2f)
                    }
                    Text("Drag the corners to crop. Drag inside to move.", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(false, { crop = CropRect(0f, 0f, 1f, 1f) }, label = { Text("Reset") })
                        FilterChip(false, { aspect(0.707f) }, label = { Text("A4") })
                        FilterChip(false, { aspect(1f) }, label = { Text("1:1") })
                        FilterChip(false, { aspect(4f / 3f) }, label = { Text("4:3") })
                        FilterChip(false, { aspect(3f / 4f) }, label = { Text("3:4") })
                    }
                }
                1 -> {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ImageOps.presets.forEachIndexed { i, p ->
                            FilterChip(preset == i, {
                                preset = i; bright = p.brightness; contrast = p.contrast; sat = p.saturation
                            }, label = { Text(p.name) })
                        }
                    }
                    Text("Brightness", style = MaterialTheme.typography.labelMedium)
                    Slider(bright, { bright = it; preset = -1 }, valueRange = -60f..60f)
                    Text("Contrast", style = MaterialTheme.typography.labelMedium)
                    Slider(contrast, { contrast = it; preset = -1 }, valueRange = 0.6f..2.4f)
                    Text("Colour (saturation)", style = MaterialTheme.typography.labelMedium)
                    Slider(sat, { sat = it; preset = -1 }, valueRange = 0f..2f)
                }
                else -> {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(100, 75, 50, 25).forEach { s ->
                            FilterChip(scale == s, { scale = s }, label = { Text("$s%") })
                        }
                    }
                    Text(
                        "Output size: $outW x $outH px (smaller images make smaller PDFs)",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun CropOverlay(rect: CropRect, onChange: (CropRect) -> Unit) {
    val current by rememberUpdatedState(rect)
    val change by rememberUpdatedState(onChange)
    var active by remember { mutableIntStateOf(-1) }   // 0 TL, 1 TR, 2 BL, 3 BR, 4 move

    Canvas(
        Modifier.fillMaxSize().pointerInput(Unit) {
            detectDragGestures(
                onDragStart = { o ->
                    val r = current
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    val hp = 40.dp.toPx()
                    val pts = listOf(Offset(r.l * w, r.t * h), Offset(r.r * w, r.t * h), Offset(r.l * w, r.b * h), Offset(r.r * w, r.b * h))
                    val near = pts.indexOfFirst { (it - o).getDistance() < hp }
                    active = if (near >= 0) near
                    else if (o.x >= r.l * w && o.x <= r.r * w && o.y >= r.t * h && o.y <= r.b * h) 4
                    else -1
                },
                onDrag = { ch, drag ->
                    ch.consume()
                    val r = current
                    val dx = drag.x / size.width
                    val dy = drag.y / size.height
                    val min = 0.08f
                    var l = r.l
                    var t = r.t
                    var rr = r.r
                    var b = r.b
                    when (active) {
                        0 -> { l += dx; t += dy }
                        1 -> { rr += dx; t += dy }
                        2 -> { l += dx; b += dy }
                        3 -> { rr += dx; b += dy }
                        4 -> {
                            val w = rr - l
                            val h = b - t
                            l = (l + dx).coerceIn(0f, 1f - w)
                            t = (t + dy).coerceIn(0f, 1f - h)
                            rr = l + w
                            b = t + h
                        }
                        else -> { }
                    }
                    if (active in 0..3) {
                        l = l.coerceIn(0f, rr - min)
                        t = t.coerceIn(0f, b - min)
                        rr = rr.coerceIn(l + min, 1f)
                        b = b.coerceIn(t + min, 1f)
                    }
                    if (active >= 0) change(CropRect(l, t, rr, b))
                },
                onDragEnd = { active = -1 },
                onDragCancel = { active = -1 }
            )
        }
    ) {
        val w = size.width
        val h = size.height
        val l = rect.l * w
        val t = rect.t * h
        val r = rect.r * w
        val b = rect.b * h
        val dim = Color(0x99000000)
        drawRect(dim, Offset(0f, 0f), Size(w, t))
        drawRect(dim, Offset(0f, b), Size(w, h - b))
        drawRect(dim, Offset(0f, t), Size(l, b - t))
        drawRect(dim, Offset(r, t), Size(w - r, b - t))
        drawRect(Color.White, Offset(l, t), Size(r - l, b - t), style = Stroke(width = 2.dp.toPx()))
        for (i in 1..2) {
            val gx = l + (r - l) * i / 3f
            val gy = t + (b - t) * i / 3f
            drawLine(Color(0x88FFFFFF), Offset(gx, t), Offset(gx, b), strokeWidth = 1.dp.toPx())
            drawLine(Color(0x88FFFFFF), Offset(l, gy), Offset(r, gy), strokeWidth = 1.dp.toPx())
        }
        listOf(Offset(l, t), Offset(r, t), Offset(l, b), Offset(r, b)).forEach {
            drawCircle(Brand, 10.dp.toPx(), it)
            drawCircle(Color.White, 6.dp.toPx(), it)
        }
    }
}
