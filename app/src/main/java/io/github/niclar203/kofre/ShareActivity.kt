package io.github.niclar203.kofre

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import io.github.niclar203.kofre.core.Incoming
import io.github.niclar203.kofre.core.Lang
import io.github.niclar203.kofre.core.MediaLibrary
import io.github.niclar203.kofre.core.Settings
import io.github.niclar203.kofre.core.UiText
import io.github.niclar203.kofre.core.Vault
import io.github.niclar203.kofre.core.userText
import io.github.niclar203.kofre.ui.AppTheme
import io.github.niclar203.kofre.ui.ShareAction
import io.github.niclar203.kofre.ui.ShareForm
import io.github.niclar203.kofre.ui.Sharing
import io.github.niclar203.kofre.ui.treePath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Shown when this app is chosen in "Share" from another one: what to do with what arrives. */
@OptIn(ExperimentalMaterial3Api::class)
class ShareActivity : ComponentActivity() {
    /** The operation in progress belongs to this screen, not to a copy the app was already doing. */
    private var running by mutableStateOf(false)
    private var items by mutableStateOf<List<Incoming.Item>?>(null)
    private val pickFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val path = uri?.let(::treePath)
        if (path != null) save(File(path)) { done(it) } else if (uri != null) Sharing.toast(this, getString(R.string.err_output_dir))
    }

    override fun attachBaseContext(base: Context) = super.attachBaseContext(Lang.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val uris = uris(intent)
        lifecycleScope.launch {
            val found = withContext(Dispatchers.IO) { Incoming.read(contentResolver, uris, getString(R.string.share_unnamed)) }
            if (found.isEmpty()) {
                Sharing.toast(this@ShareActivity, getString(R.string.share_nothing))
                finish()
            } else items = found
        }
        val settings = Settings.get(this)
        setContent {
            val s by settings.state.collectAsState()
            val operation by FileTasks.current.collectAsState()
            AppTheme(s.theme, s.palette) {
                items?.let { list ->
                    ModalBottomSheet(::close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
                        ShareForm(list, operation.takeIf { running }, MediaLibrary.hasAllFilesAccess(this@ShareActivity), FileTasks::cancel, ::act)
                    }
                }
            }
        }
    }

    private fun uris(intent: Intent): List<Uri> = when (intent.action) {
        Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
        Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty().filterNotNull()
        else -> emptyList()
    }

    private fun close() {
        // When this screen closes, Android revokes the permission to read what was shared: the copy could not go on.
        if (running) FileTasks.cancel()
        finish()
    }

    private fun act(action: ShareAction) {
        when (action) {
            ShareAction.OPEN_APP -> { startActivity(Intent(this, HomeActivity::class.java)); finish() }
            ShareAction.SAVE -> save(received()) { done(it) }
            ShareAction.CHOOSE -> runCatching { pickFolder.launch(null) }
            ShareAction.AUDIO -> save(received()) { tool(it, HomeActivity.ACTION_TO_AUDIO) }
            ShareAction.COMPRESS -> save(received()) { tool(it, HomeActivity.ACTION_COMPRESS) }
            ShareAction.VAULT -> hide()
        }
    }

    private fun received() = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), getString(R.string.dir_received))

    private fun done(files: List<File>) {
        Sharing.toast(this, getString(R.string.share_saved, files.first().parentFile?.path?.substringAfter("/emulated/0/").orEmpty()))
        finish()
    }

    private fun tool(files: List<File>, action: String) {
        startActivity(Intent(this, HomeActivity::class.java).setAction(action).putExtra(HomeActivity.EXTRA_PATHS, files.map { it.path }.toTypedArray()))
        finish()
    }

    private fun save(dir: File, then: (List<File>) -> Unit) = run(R.string.op_copying, then) { report ->
        items.orEmpty().map { Incoming.save(contentResolver, it, dir, { FileTasks.cancelRequested }, report) }
    }

    private fun hide() {
        val vault = Vault.get(this)
        if (!vault.hasPin) {
            Sharing.toast(this, getString(R.string.vault_first))
            startActivity(Intent(this, VaultActivity::class.java))
            return
        }
        // First into the app's internal storage, which nobody else sees, and from there to the folder: its size must be known.
        val temp = File(cacheDir, "recibido")
        run(R.string.op_hiding, { Sharing.toast(this, getString(R.string.share_hidden)); finish() }) { report ->
            try {
                items.orEmpty().forEach { item ->
                    val file = Incoming.save(contentResolver, item, temp, { FileTasks.cancelRequested }, report)
                    file.inputStream().use { vault.receive(item.name, File(received(), item.name).path, System.currentTimeMillis(), System.currentTimeMillis(), file.length(), it) }
                    file.delete()
                }
            } finally {
                temp.deleteRecursively()
            }
            emptyList()
        }
    }

    private fun run(label: Int, then: (List<File>) -> Unit, action: (onBytes: (Long) -> Unit) -> List<File>) {
        val total = items.orEmpty().sumOf { it.size.coerceAtLeast(0) }
        var copied = 0L
        val task = FileTasks.start(this, label, long = true, { UiText.Res(R.string.task_done) }) { report ->
            action { n -> copied += n; if (total > 0) report((copied.toFloat() / total).coerceAtMost(1f)) }
        } ?: return Sharing.toast(this, getString(R.string.err_busy))
        running = true
        lifecycleScope.launch { task.await().also { running = false }.onSuccess(then).onFailure { Sharing.toast(this@ShareActivity, it.userText(this@ShareActivity)) } }
    }
}
