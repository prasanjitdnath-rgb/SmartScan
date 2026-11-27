@file:OptIn(ExperimentalMaterial3Api::class)

package com.smartscan.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

@Composable
fun MergeScreen(
    scans: List<ScanItem>,
    onBack: () -> Unit,
    onAddPdfs: () -> Unit,
    onMerge: (List<ScanItem>) -> Unit
) {
    val order = remember { mutableStateListOf<String>() }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text("Merge PDFs") },
            navigationIcon = { IconButton(onBack) { Icon(Icons.Default.ArrowBack, "Back") } },
            actions = { TextButton({ order.clear() }, enabled = order.isNotEmpty()) { Text("Clear") } }
        )
        Text(
            "Tap two or more documents. They are merged in the order you tap them (1, 2, 3...).",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        OutlinedButton(onAddPdfs, Modifier.padding(horizontal = 16.dp)) {
            Icon(Icons.Default.PictureAsPdf, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Add PDF files from device")
        }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(scans, key = { it.name }) { s ->
                val pos = order.indexOf(s.name)
                val on = pos >= 0
                Card(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable {
                        if (on) order.remove(s.name) else order.add(s.name)
                    },
                    colors = CardDefaults.cardColors(
                        containerColor = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                    )
                ) {
                    Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(32.dp).background(
                                if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant, CircleShape
                            ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                if (on) "${pos + 1}" else "",
                                color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        AsyncImage(
                            model = fileModel(s.pages.firstOrNull()), contentDescription = null,
                            modifier = Modifier.size(48.dp, 64.dp).clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${s.pages.size} page(s)  \u2022  ${formatSize(s.pdf.length())}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
        Button(
            onClick = { onMerge(order.mapNotNull { n -> scans.firstOrNull { it.name == n } }) },
            enabled = order.size >= 2,
            modifier = Modifier.fillMaxWidth().padding(16.dp)
        ) {
            Icon(Icons.Default.MergeType, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (order.size >= 2) "Merge ${order.size} PDFs" else "Select at least 2 PDFs")
        }
    }
}
