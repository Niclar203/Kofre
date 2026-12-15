package io.github.niclar203.kofre

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import io.github.niclar203.kofre.core.Collections
import io.github.niclar203.kofre.core.FileOps
import io.github.niclar203.kofre.core.Lang
import io.github.niclar203.kofre.core.MediaLibrary
import io.github.niclar203.kofre.core.PathRefs
import io.github.niclar203.kofre.core.PhotoEdit
import io.github.niclar203.kofre.core.PhotoEditor
import io.github.niclar203.kofre.core.Settings
import io.github.niclar203.kofre.core.ThemeMode
import io.github.niclar203.kofre.core.Trash
import io.github.niclar203.kofre.core.Vault
import io.github.niclar203.kofre.core.VaultSession
import io.github.niclar203.kofre.core.userText
import io.github.niclar203.kofre.player.Playlist
import io.github.niclar203.kofre.ui.AppTheme
import io.github.niclar203.kofre.ui.EditScreen
import io.github.niclar203.kofre.ui.PhotoActions
import io.github.niclar203.kofre.ui.PhotoScreen
import io.github.niclar203.kofre.ui.Sharing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class PhotoActivity : ComponentActivity() {

    private var photos by mutableStateOf(emptyList<String>())
    private var private = false

    /** Changes when saving over a photo, so it is loaded again. */
    private var versions by mutableStateOf(emptyMap<String, Long>())
    private var editing by mutableStateOf<String?>(null)
    private var preview by mutableStateOf<Bitmap?>(null)
    private var previewFailed by mutableStateOf(false)
    private var saving by mutableStateOf(false)

    override fun attachBaseContext(base: Context) = super.attachBaseContext(Lang.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val internal = intent.getStringExtra(EXTRA_PATH)
        val source = internal ?: intent.data?.toString()
        if (source == null) return finish()
        private = internal != null && Vault.owns(this, internal)
        if (private) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            if (!VaultSession.unlocked) return finish()
        }
        photos = Playlist.photos.takeIf { internal != null && internal in it } ?: listOf(source)
        val settings = Settings.get(this)
        val collections = Collections.get(this)
        val actions = PhotoActions(
            back = ::finish,
            share = { path -> lifecycleScope.launch { Sharing.share(this@PhotoActivity, listOf(File(path))) } },
            delete = ::delete, edit = ::edit, saveRotation = { path, turns -> save(path, PhotoEdit(quarterTurns = turns.mod(4)), replace = true) },
            useAs = { Sharing.useAs(this, File(it)) }, openWith = { Sharing.openWithOtherApp(this, File(it)) },
            favorite = collections::toggleFavorite, systemBars = ::showSystemBars,
        )
        setContent {
            val s by settings.state.collectAsState()
            val c by collections.state.collectAsState()
            AppTheme(if (s.theme == ThemeMode.OLED) ThemeMode.OLED else ThemeMode.BLACK, s.palette) {
                if (editing != null) EditScreen(preview, previewFailed, saving, { editing = null }) { edit, replace -> editing?.let { save(it, edit, replace) } }
                else PhotoScreen(
                    photos, photos.indexOf(current ?: source).coerceAtLeast(0), actions, c.favorites, private, s.trashDays, s.slideSeconds, s.slideShuffle, versions,
                )
            }
        }
    }

    /** Photo to go back to when leaving the editor. */
    private var current: String? = null

    override fun onStart() {
        super.onStart()
        if (private && !VaultSession.unlocked) finish()
    }

    private fun edit(path: String) {
        editing = path
        current = path
        preview = null
        previewFailed = false
        lifecycleScope.launch {
            // A reduced version is enough for the screen; saving uses the full photo.
            val loaded = withContext(Dispatchers.IO) { runCatching { PhotoEditor.load(File(path), 4_000_000).first } }
            if (editing == path) {
                preview = loaded.getOrNull()
                previewFailed = loaded.isFailure
            }
        }
    }

    private fun save(path: String, edit: PhotoEdit, replace: Boolean) {
        if (saving) return
        saving = true
        current = path
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    Result.success(PhotoEditor.save(applicationContext, File(path), edit, replace))
                } catch (e: Throwable) {
                    Result.failure(e)
                }
            }
            saving = false
            result.onSuccess { saved ->
                val new = saved.file.path
                PathRefs.rescan(applicationContext, listOf(File(path), saved.file))
                if (replace && new != path) PathRefs.moved(applicationContext, File(path), saved.file)
                versions = versions + (new to System.nanoTime())
                // The copy appears right after the original.
                photos = if (replace) photos.map { if (it == path) new else it } else photos.flatMap { if (it == path) listOf(it, new) else listOf(it) }
                current = new
                editing = null
                Sharing.toast(this@PhotoActivity, getString(if (saved.reduced) R.string.edit_saved_reduced else R.string.edit_saved))
            }.onFailure { Sharing.toast(this@PhotoActivity, it.userText(this@PhotoActivity)) }
        }
    }

    private fun delete(path: String, forever: Boolean) {
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { if (forever) FileOps.delete(File(path)) else { Trash.put(File(path), MediaLibrary.storageRoots(applicationContext)); Unit } }
            }
            result.onFailure {
                Sharing.toast(this@PhotoActivity, it.userText(this@PhotoActivity))
                return@launch
            }
            PathRefs.rescan(applicationContext, listOf(File(path)))
            if (!forever) Sharing.toast(this@PhotoActivity, resources.getQuantityString(R.plurals.moved_to_trash, 1, 1))
            val left = photos - path
            if (left.isEmpty()) finish() else photos = left
        }
    }

    private fun showSystemBars(show: Boolean) {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (show) show(WindowInsetsCompat.Type.systemBars()) else hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    companion object {
        private const val EXTRA_PATH = "ruta"

        fun open(context: Context, path: String, playlist: List<String> = listOf(path)) {
            Playlist.photos = playlist
            context.startActivity(Intent(context, PhotoActivity::class.java).putExtra(EXTRA_PATH, path))
        }
    }
}
