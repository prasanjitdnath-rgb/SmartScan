package com.smartscan.app

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    private val vm: ScanViewModel by viewModels()
    private lateinit var tts: SpeechHelper

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AdManager.init(this)
        AdManager.showOnLaunch(this)
        tts = SpeechHelper(this)
        setContent {
            val dark = when (vm.settings.theme) { 1 -> false; 2 -> true; else -> null }
            SmartScanTheme(darkOverride = dark) { Root() }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        tts.shutdown()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    fun Root() {
        val ctx = LocalContext.current
        val scope = rememberCoroutineScope()
        val settings = vm.settings
        val scans by vm.items.collectAsState()
        val busy by vm.busy.collectAsState()
        val msg by vm.message.collectAsState()
        val store = remember { FieldStore(ctx) }
        var screen by remember { mutableStateOf<Screen>(Screen.Home) }
        var scanTarget by remember { mutableStateOf<String?>(null) }
        var exportFor by remember { mutableStateOf<List<ScanItem>?>(null) }
        var pendingDrive by remember { mutableStateOf<((String) -> Unit)?>(null) }
        var driveHelp by remember { mutableStateOf<String?>(null) }

        SideEffect { tts.rate = settings.speechRate }
        LaunchedEffect(msg) {
            msg?.let { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show(); vm.message.value = null }
        }

        // ----- Google Drive authorization (optional) -----
        val authLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
            val data = r.data
            try {
                if (r.resultCode == Activity.RESULT_OK && data != null) {
                    val token = Identity.getAuthorizationClient(this@MainActivity).getAuthorizationResultFromIntent(data).accessToken
                    if (token != null) pendingDrive?.invoke(token)
                    else driveHelp = "Google did not return access to Drive."
                } else {
                    driveHelp = "Google closed the sign-in window without finishing. This usually means the Google Cloud setup is incomplete or your account is not a test user."
                }
            } catch (e: Exception) {
                driveHelp = "Sign-in failed: ${e.message}"
            }
            pendingDrive = null
        }
        val requestDrive: ((String) -> Unit) -> Unit = { action ->
            val req = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.file")))
                .build()
            Identity.getAuthorizationClient(this@MainActivity).authorize(req)
                .addOnSuccessListener { res ->
                    val pi = res.pendingIntent
                    if (res.hasResolution() && pi != null) {
                        pendingDrive = action
                        authLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                    } else {
                        val token = res.accessToken
                        if (token != null) action(token)
                        else driveHelp = "Google did not return access to Drive."
                    }
                }
                .addOnFailureListener { e ->
                    driveHelp = "Google reported an error: ${e.message}"
                }
        }
        LaunchedEffect(Unit) {
            if (settings.driveConnected && settings.driveAuto) requestDrive { t -> vm.driveSync(t) }
        }

        // ----- scanner -----
        val scanner = remember {
            GmsDocumentScanning.getClient(
                GmsDocumentScannerOptions.Builder()
                    .setGalleryImportAllowed(true)
                    .setPageLimit(30)
                    .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                    .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                    .build()
            )
        }
        val scanLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
            if (r.resultCode == Activity.RESULT_OK) {
                val res = GmsDocumentScanningResult.fromActivityResultIntent(r.data)
                if (res != null) {
                    vm.saveScan(res, scanTarget) {
                        AdManager.afterAction(this@MainActivity)
                        if (settings.driveConnected && settings.driveAuto) requestDrive { t -> vm.driveSync(t) }
                    }
                }
            }
        }
        val startScan: (String?) -> Unit = { target ->
            scanTarget = target
            scanner.getStartScanIntent(this@MainActivity)
                .addOnSuccessListener { sender -> scanLauncher.launch(IntentSenderRequest.Builder(sender).build()) }
                .addOnFailureListener { e ->
                    Toast.makeText(ctx, "Scanner unavailable: ${e.message}", Toast.LENGTH_LONG).show()
                }
        }
        val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) vm.importPdfs(uris) { }
        }

        // ----- export -----
        fun deliver(file: File, mime: String) {
            if (settings.saveDownloads && Deliver.saveToDownloads(ctx, file, mime)) {
                Toast.makeText(ctx, "Saved to Downloads/SmartScan", Toast.LENGTH_SHORT).show()
            }
            Deliver.share(ctx, listOf(file), mime)
            AdManager.afterAction(this@MainActivity)
        }

        fun runExport(kind: ExportKind, list: List<ScanItem>) {
            exportFor = null
            when (kind) {
                ExportKind.EXCEL_FIELDS -> screen = Screen.Extract(list.map { it.name })
                ExportKind.PDF -> {
                    if (settings.saveDownloads) {
                        list.forEach { Deliver.saveToDownloads(ctx, it.pdf, Deliver.PDF) }
                        Toast.makeText(ctx, "Saved to Downloads/SmartScan", Toast.LENGTH_SHORT).show()
                    }
                    Deliver.share(ctx, list.map { it.pdf }, Deliver.PDF)
                    AdManager.afterAction(this@MainActivity)
                }
                ExportKind.JPEG -> scope.launch {
                    val files = withContext(Dispatchers.IO) {
                        if (settings.saveDownloads) list.forEach { vm.saveToGallery(it) }
                        list.flatMap { vm.repo.exportImages(it) }
                    }
                    if (settings.saveDownloads) Toast.makeText(ctx, "Saved to Pictures/SmartScan", Toast.LENGTH_SHORT).show()
                    Deliver.share(ctx, files, Deliver.JPG)
                    AdManager.afterAction(this@MainActivity)
                }
                else -> scope.launch {
                    val base = if (list.size == 1) list[0].name else "SmartScan_${stamp()}"
                    val (file, mime) = withContext(Dispatchers.IO) {
                        val docs = list.map { it.name to vm.repo.readOcr(it.name) }
                        val dir = Deliver.exportsDir(ctx)
                        when (kind) {
                            ExportKind.WORD -> File(dir, "$base.docx").also { Exporter.docx(docs, it) } to Deliver.DOCX
                            ExportKind.EXCEL_TEXT -> File(dir, "$base.xlsx").also { Exporter.xlsxAllText(docs, it) } to Deliver.XLSX
                            else -> File(dir, "$base.txt").also { Exporter.txt(docs, it) } to Deliver.TXT
                        }
                    }
                    deliver(file, mime)
                }
            }
        }

        // ----- navigation -----
        BackHandler(screen !is Screen.Home) {
            when (val s = screen) {
                is Screen.Editor -> vm.finishEdit(s.name) { screen = Screen.Home }
                is Screen.PageEdit -> screen = Screen.Editor(s.name)
                else -> screen = Screen.Home
            }
        }

        Scaffold(
            bottomBar = { Banner() },
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                when (val s = screen) {
                    is Screen.Home -> HomeScreen(
                        scans = scans, tts = tts,
                        onScan = { startScan(null) },
                        onImport = { pdfPicker.launch(arrayOf("application/pdf")) },
                        onOpen = { screen = Screen.Viewer(it.name) },
                        onEdit = { screen = Screen.Editor(it.name) },
                        onShare = { Deliver.share(ctx, listOf(it.pdf), Deliver.PDF) },
                        onExport = { exportFor = it },
                        onMerge = { list -> vm.merge(list) { AdManager.afterAction(this@MainActivity) } },
                        onMergeScreen = { screen = Screen.Merge },
                        onSettings = { screen = Screen.Settings },
                        onRename = { item, n -> vm.rename(item, n) },
                        onDelete = { vm.delete(it) },
                        onPrint = { printPdf(ctx, it) },
                        onSaveJpeg = { item ->
                            scope.launch {
                                val n = withContext(Dispatchers.IO) { vm.saveToGallery(item) }
                                Toast.makeText(ctx, "Saved $n image(s) to Pictures/SmartScan", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onCompress = { item, q -> vm.compress(item, q) }
                    )
                    is Screen.Merge -> MergeScreen(
                        scans = scans,
                        onBack = { screen = Screen.Home },
                        onAddPdfs = { pdfPicker.launch(arrayOf("application/pdf")) },
                        onMerge = { list ->
                            vm.merge(list) {
                                screen = Screen.Home
                                AdManager.afterAction(this@MainActivity)
                            }
                        }
                    )
                    is Screen.Settings -> SettingsScreen(
                        settings = settings,
                        onBack = { screen = Screen.Home },
                        onConnect = { requestDrive { t -> vm.driveConnect(t) } },
                        onSync = { requestDrive { t -> vm.driveSync(t) } },
                        sha1 = remember { appSha1(ctx) },
                        onHelp = { driveHelp = "If sign-in does not work, compare this app's SHA-1 with the one in your Google Cloud OAuth client." },
                        onDisconnect = { settings.setDrive(false, "") },
                        onClearCache = {
                            Deliver.exportsDir(ctx).listFiles()?.forEach { it.delete() }
                            Toast.makeText(ctx, "Temporary files cleared", Toast.LENGTH_SHORT).show()
                        }
                    )
                    is Screen.Viewer -> {
                        val scan = scans.firstOrNull { it.name == s.name }
                        if (scan == null) LaunchedEffect(Unit) { screen = Screen.Home }
                        else ViewerScreen(
                            scan = scan, loadOcr = { vm.repo.readOcr(it) }, tts = tts,
                            onBack = { screen = Screen.Home },
                            onEdit = { screen = Screen.Editor(scan.name) },
                            onShare = { Deliver.share(ctx, listOf(scan.pdf), Deliver.PDF) },
                            onExport = { exportFor = listOf(scan) }
                        )
                    }
                    is Screen.Editor -> EditorScreen(
                        name = s.name, vm = vm,
                        onAddPages = { startScan(s.name) },
                        onEditPage = { idx -> screen = Screen.PageEdit(s.name, idx) },
                        onDone = { vm.finishEdit(s.name) { screen = Screen.Home } }
                    )
                    is Screen.PageEdit -> PageEditScreen(
                        name = s.name, idx = s.idx, vm = vm,
                        onBack = { screen = Screen.Editor(s.name) }
                    )
                    is Screen.Extract -> {
                        val list = scans.filter { it.name in s.names }
                        ExtractScreen(
                            scans = list, store = store,
                            onBack = { screen = Screen.Home },
                            onExport = { headers, rows, numeric ->
                                scope.launch {
                                    val file = withContext(Dispatchers.IO) {
                                        File(Deliver.exportsDir(ctx), "SmartScan_Fields_${stamp()}.xlsx")
                                            .also { Exporter.xlsx(headers, rows, numeric, it) }
                                    }
                                    deliver(file, Deliver.XLSX)
                                }
                            }
                        )
                    }
                }
                busy?.let { BusyOverlay(it) }
            }
        }

        val help = driveHelp
        if (help != null) DriveHelpDialog(help, remember { appSha1(ctx) }) { driveHelp = null }

        val ex = exportFor
        if (ex != null) {
            ExportSheet(count = ex.size, onPick = { runExport(it, ex) }, onDismiss = { exportFor = null })
        }
    }
}
