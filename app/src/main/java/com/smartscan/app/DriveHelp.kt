package com.smartscan.app

import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.security.MessageDigest

/** SHA-1 of the certificate this APK is signed with (needed for the Google Cloud OAuth client). */
fun appSha1(ctx: Context): String {
    return try {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val sig = pi.signingInfo?.apkContentsSigners?.firstOrNull()
        if (sig == null) "unknown"
        else MessageDigest.getInstance("SHA-1").digest(sig.toByteArray()).joinToString(":") { String.format("%02X", it) }
    } catch (e: Exception) {
        "unknown"
    }
}

@Composable
fun DriveHelpDialog(reason: String, sha1: String, onDismiss: () -> Unit) {
    val clip = LocalClipboardManager.current
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Google sign-in problem") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(reason, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                Text("Check these in Google Cloud Console:", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("1. APIs and Services > Library: Google Drive API is Enabled.")
                Text("2. OAuth consent screen > Audience: your Google account is listed under Test users (required while the app is in Testing).")
                Text("3. Credentials: an OAuth client of type Android with package name com.smartscan.app and the SHA-1 below.")
                Text("4. Wait a few minutes after saving, then try again.")
                Spacer(Modifier.height(12.dp))
                Text("This app's SHA-1:", fontWeight = FontWeight.Bold)
                Text(sha1, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.primary)
            }
        },
        confirmButton = {
            TextButton({
                clip.setText(AnnotatedString(sha1))
                Toast.makeText(ctx, "SHA-1 copied", Toast.LENGTH_SHORT).show()
            }) { Text("Copy SHA-1") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Close") } }
    )
}
