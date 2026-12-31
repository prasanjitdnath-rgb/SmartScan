@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.smartscan.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun Chips(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEachIndexed { i, o -> FilterChip(selected = selected == i, onClick = { onSelect(i) }, label = { Text(o) }) }
    }
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onBack: () -> Unit,
    onConnect: () -> Unit,
    onSync: () -> Unit,
    sha1: String,
    onHelp: () -> Unit,
    onDisconnect: () -> Unit,
    onClearCache: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Settings") },
            navigationIcon = { IconButton(onBack) { Icon(Icons.Default.ArrowBack, "Back") } }
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Section("Appearance") {
                Chips(listOf("System", "Light", "Dark"), settings.theme) { settings.updateTheme(it) }
            }
            Section("PDF size and quality") {
                Chips(listOf("High", "Balanced", "Smallest"), settings.pdfQuality) { settings.updatePdfQuality(it) }
                Text(
                    "Applies to new scans, merges and edits. Use Compress PDF on any scan to shrink an existing file.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Section("Image export size") {
                Chips(listOf("Original", "Large 2000 px", "Medium 1280 px", "Small 800 px"), settings.imageSize) {
                    settings.updateImageSize(it)
                }
                Text(
                    "Used when saving or sharing pages as JPEG.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Section("Read aloud") {
                Text("Speed: ${String.format(Locale.US, "%.1f", settings.speechRate)}x")
                Slider(
                    value = settings.speechRate, onValueChange = { settings.updateSpeechRate(Math.round(it * 10) / 10f) },
                    valueRange = 0.5f..2f
                )
            }
            Section("Exports") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Save exports to Downloads")
                        Text("Keeps a copy in Downloads/SmartScan", style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = settings.saveDownloads, onCheckedChange = { settings.updateSaveDownloads(it) })
                }
            }
            Section("Google Drive sync (optional)") {
                if (!settings.driveConnected) {
                    Text(
                        "Sign in with Google to keep your PDFs in sync with a \"Smart Scan\" folder in your Drive, in both directions. The app works fully without this.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onConnect) { Text("Connect Google account") }
                    OutlinedButton(onHelp) { Text("Sign-in help") }
                    Text("App SHA-1: $sha1", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text("Connected: ${settings.driveEmail}")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Sync automatically (app start and after each scan)", Modifier.weight(1f))
                        Switch(checked = settings.driveAuto, onCheckedChange = { settings.updateDriveAuto(it) })
                    }
                    Text(
                        "Two-way sync: new or changed files on this phone go to Drive, and new or changed files on Drive come to this phone. Deleting a scan here also moves it to the Drive trash.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onSync, Modifier.fillMaxWidth()) { Text("Sync now") }
                    OutlinedButton(onHelp, Modifier.fillMaxWidth()) { Text("Sign-in help") }
                    OutlinedButton(onDisconnect, Modifier.fillMaxWidth()) { Text("Disconnect") }
                    Text(
                        "To fully remove access, visit myaccount.google.com/permissions.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Section("Storage") {
                OutlinedButton(onClearCache, Modifier.fillMaxWidth()) { Text("Clear temporary export files") }
            }
            Section("About") {
                Text("Smart Scan 1.0")
                Text("Scanning and text recognition run on your device.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.size(16.dp))
        }
    }
}
