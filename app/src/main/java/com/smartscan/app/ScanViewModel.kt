package com.smartscan.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class ScanViewModel(app: Application) : AndroidViewModel(app) {
    val settings = AppSettings(app)
    val repo = ScanRepository(app, settings)
    val items = MutableStateFlow(repo.list())
    val busy = MutableStateFlow<String?>(null)
    val message = MutableStateFlow<String?>(null)
    val editTick = MutableStateFlow(0)
    private var dirty = false

    private fun refresh() { items.value = repo.list() }

    private fun run(msg: String, work: suspend () -> Unit, done: () -> Unit = {}) {
        viewModelScope.launch {
            busy.value = msg
            try {
                withContext(Dispatchers.IO) { work() }
            } catch (e: Exception) {
                message.value = "Error: ${e.message}"
            }
            refresh()
            busy.value = null
            done()
        }
    }

    fun saveScan(r: GmsDocumentScanningResult, target: String?, done: () -> Unit) {
        run("Processing and reading text...", { repo.saveScan(r, target); dirty = false }, done)
    }

    fun importPdfs(uris: List<Uri>, done: () -> Unit) {
        run("Importing PDF...", { uris.forEach { repo.importPdf(it) } }, done)
    }

    fun merge(list: List<ScanItem>, done: () -> Unit) {
        run("Merging PDFs...", { repo.merge(list) }, {
            message.value = "Merged ${list.size} PDFs"
            done()
        })
    }

    fun compress(item: ScanItem, quality: Int) {
        var result = ""
        run("Compressing PDF...", {
            val r = repo.compress(item, quality)
            result = "Size: ${formatSize(r.first)} -> ${formatSize(r.second)}"
        }, { message.value = result })
    }

    fun finishEdit(name: String, done: () -> Unit) {
        if (dirty) {
            dirty = false
            run("Saving changes...", { repo.finalize(name) }, done)
        } else done()
    }

    fun quickEdit(name: String, idx: Int, rotation: Int, matrix: FloatArray?) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.editPage(name, idx, rotation, null, matrix, 100)
            dirty = true
            editTick.value++
        }
    }

    fun applyEdit(name: String, idx: Int, rotation: Int, crop: FloatArray?, matrix: FloatArray?, scalePct: Int, done: () -> Unit) {
        run("Applying edits...", { repo.editPage(name, idx, rotation, crop, matrix, scalePct); dirty = true; editTick.value++ }, done)
    }

    fun undo(name: String, idx: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            if (repo.undo(name, idx)) { dirty = true; editTick.value++ }
        }
    }

    fun deletePage(name: String, idx: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            if (repo.deletePage(name, idx)) { dirty = true; editTick.value++ }
        }
    }

    fun pageFiles(name: String): List<File> = repo.pages(name)

    fun rename(i: ScanItem, n: String): Boolean {
        val ok = repo.rename(i, n)
        refresh()
        return ok
    }

    fun delete(list: List<ScanItem>) {
        list.forEach { repo.delete(it) }
        refresh()
    }

    fun saveToGallery(i: ScanItem): Int = repo.saveToGallery(i)

    // ---------- Google Drive ----------
    fun driveConnect(token: String) {
        var email = ""
        run("Connecting to Google...", { email = DriveSync.email(token) }, {
            if (email.isNotEmpty()) {
                settings.setDrive(true, email)
                message.value = "Connected as $email"
            }
        })
    }

    fun driveSync(token: String, force: Boolean) {
        var n = 0
        run("Uploading to Google Drive...", {
            n = DriveSync.syncAll(getApplication(), token, repo.list(), force)
        }, { message.value = "Uploaded $n file(s) to Drive > Smart Scan" })
    }

    fun driveRestore(token: String) {
        var n = 0
        run("Restoring from Google Drive...", {
            val local = repo.list().map { it.name }.toSet()
            val cache = getApplication<Application>().cacheDir
            DriveSync.listPdfs(token).forEach { f ->
                val base = f.second.removeSuffix(".pdf")
                if (base !in local) {
                    val tmp = File(cache, "restore_${f.first}.pdf")
                    DriveSync.download(token, f.first, tmp)
                    repo.importPdf(Uri.fromFile(tmp), base)
                    tmp.delete()
                    n++
                }
            }
        }, { message.value = "Restored $n file(s) from Drive" })
    }
}
