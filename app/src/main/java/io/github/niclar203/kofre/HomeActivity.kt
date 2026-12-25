package io.github.niclar203.kofre

import io.github.niclar203.kofre.core.AppIcon
import io.github.niclar203.kofre.ui.LowSpaceDialog
import io.github.niclar203.kofre.ui.CleanScreen
import io.github.niclar203.kofre.core.SpaceCheck
import io.github.niclar203.kofre.convert.SourceInfo
import io.github.niclar203.kofre.convert.AudioTrackInfo
import io.github.niclar203.kofre.ui.JoinSheet
import io.github.niclar203.kofre.ui.CutSheet
import io.github.niclar203.kofre.ui.VideoTool
import io.github.niclar203.kofre.ui.RepairSheet
import io.github.niclar203.kofre.ui.ArchiveScreen
import io.github.niclar203.kofre.ui.AddToPlaylistDialog
import java.util.Locale
import java.util.Date
import java.text.SimpleDateFormat
import io.github.niclar203.kofre.ui.ConflictDialog
import io.github.niclar203.kofre.core.UserError
import io.github.niclar203.kofre.core.Format
import io.github.niclar203.kofre.core.Backup
import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings as SystemSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.core.content.ContextCompat
import io.github.niclar203.kofre.convert.ConvertManager
import io.github.niclar203.kofre.convert.ConvertTask
import io.github.niclar203.kofre.core.Collections
import io.github.niclar203.kofre.core.CrashLog
import io.github.niclar203.kofre.core.FileEntry
import io.github.niclar203.kofre.core.Lang
import io.github.niclar203.kofre.core.MediaFile
import io.github.niclar203.kofre.core.MediaKind
import io.github.niclar203.kofre.core.MediaLibrary
import io.github.niclar203.kofre.core.Settings
import io.github.niclar203.kofre.core.SettingsData
import io.github.niclar203.kofre.core.UiText
import io.github.niclar203.kofre.core.Vault
import io.github.niclar203.kofre.core.WatchHistory
import io.github.niclar203.kofre.core.AppInstaller
import io.github.niclar203.kofre.core.Archives
import io.github.niclar203.kofre.player.AudioController
import io.github.niclar203.kofre.player.AudioState
import io.github.niclar203.kofre.player.SleepTimer
import io.github.niclar203.kofre.player.VlcAudioPlayer
import io.github.niclar203.kofre.ui.AboutScreen
import io.github.niclar203.kofre.ui.AppTheme
import io.github.niclar203.kofre.ui.LocalPoster
import io.github.niclar203.kofre.ui.OnBlack
import io.github.niclar203.kofre.ui.AudioActions
import io.github.niclar203.kofre.ui.BackBar
import io.github.niclar203.kofre.ui.CompressSheet
import io.github.niclar203.kofre.ui.ConfirmDelete
import io.github.niclar203.kofre.ui.ConfirmDialog
import io.github.niclar203.kofre.ui.ConvertActions
import io.github.niclar203.kofre.ui.ExtractDialog
import io.github.niclar203.kofre.ui.ConvertOptionsSheet
import io.github.niclar203.kofre.ui.ConvertScreen
import io.github.niclar203.kofre.ui.DuplicatesScreen
import io.github.niclar203.kofre.ui.EmptyState
import io.github.niclar203.kofre.ui.EqualizerControls
import io.github.niclar203.kofre.ui.FilesActions
import io.github.niclar203.kofre.ui.FilesScreen
import io.github.niclar203.kofre.ui.GalleryActions
import io.github.niclar203.kofre.ui.GalleryScreen
import io.github.niclar203.kofre.ui.MiniPlayer
import io.github.niclar203.kofre.ui.MusicActions
import io.github.niclar203.kofre.ui.MusicScreen
import io.github.niclar203.kofre.ui.NowPlayingScreen
import io.github.niclar203.kofre.ui.OperationBar
import io.github.niclar203.kofre.ui.ReportsScreen
import io.github.niclar203.kofre.ui.SearchScreen
import io.github.niclar203.kofre.ui.SettingsScreen
import io.github.niclar203.kofre.ui.Sharing
import io.github.niclar203.kofre.ui.StorageScreen
import io.github.niclar203.kofre.ui.TrashScreen
import io.github.niclar203.kofre.ui.VideoPickerSheet
import kotlinx.coroutines.launch
import java.io.File

enum class Tab(@param:StringRes val label: Int, val icon: ImageVector) {
    GALLERY(R.string.tab_gallery, Icons.Rounded.PhotoLibrary),
    FILES(R.string.tab_files, Icons.Rounded.Folder),
    MUSIC(R.string.tab_music, Icons.Rounded.LibraryMusic),
    CONVERT(R.string.tab_convert, Icons.Rounded.Audiotrack),
}

/** Screens that open on top of the tabs. */
enum class Page { NONE, SEARCH, TRASH, STORAGE, DUPLICATES, SETTINGS, EQUALIZER, REPORTS, ABOUT, ARCHIVE, CLEAN }

class HomeActivity : ComponentActivity() {

    private val library: LibraryViewModel by viewModels()
    private val files: FilesViewModel by viewModels()
    private val tools: ToolsViewModel by viewModels()
    private val settings by lazy { Settings.get(this) }
    private val collections by lazy { Collections.get(this) }
    private lateinit var audio: AudioController

    private var hasAccess by mutableStateOf(false)
    private var tab by mutableStateOf(Tab.GALLERY)
    private var nowPlaying by mutableStateOf(false)
    private var pages by mutableStateOf(emptyList<Page>())
    /** null when closed; true if chosen to reduce the size. */
    private var picking by mutableStateOf<VideoTool?>(null)
    private var repairing by mutableStateOf<List<String>?>(null)
    private var cutting by mutableStateOf<String?>(null)
    private var joining by mutableStateOf<List<String>?>(null)
    private var addingToList by mutableStateOf<List<String>?>(null)
    private var converting by mutableStateOf<List<String>?>(null)
    private var compressing by mutableStateOf<List<String>?>(null)
    private var hiding by mutableStateOf<List<File>?>(null)
    private var unzipping by mutableStateOf<File?>(null)
    private var crashes by mutableIntStateOf(0)

    private val askStorage = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { checkAccess() }
    private var restoring by mutableStateOf<Backup.Content?>(null)
    private val saveBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let(::writeBackup) }
    private val openBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(::readBackup) }
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    /** The app that was going to be installed while the user grants the permission: it carries on when they come back. */
    private var pendingInstall: File? = null
    private val askInstall = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val file = pendingInstall ?: return@registerForActivityResult
        pendingInstall = null
        if (AppInstaller.allowed(this)) install(file) else files.notify(UiText.Res(R.string.install_need_permission))
    }
    private val installAnswer = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (val result = AppInstaller.result(intent)) {
                is AppInstaller.Result.Confirm -> runCatching { startActivity(result.intent) }.onFailure { files.notify(UiText.Res(R.string.install_failed)) }
                AppInstaller.Result.Done -> files.notify(UiText.Res(R.string.install_done))
                is AppInstaller.Result.Failed -> files.notify(result.text)
            }
        }
    }

    override fun attachBaseContext(base: Context) = super.attachBaseContext(Lang.wrap(base))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        audio = AudioController(applicationContext)
        ContextCompat.registerReceiver(this, installAnswer, IntentFilter(AppInstaller.ACTION_RESULT), ContextCompat.RECEIVER_NOT_EXPORTED)
        if (savedInstanceState == null) {
            tab = Tab.entries[settings.value.startTab]
            crashes = CrashLog.unseen(this)
            handleIntent(intent)
        } else {
            savedInstanceState.getString("pestaña")?.let { name -> Tab.entries.firstOrNull { it.name == name }?.let { tab = it } }
            pages = savedInstanceState.getStringArrayList("paginas").orEmpty().mapNotNull { name -> Page.entries.firstOrNull { it.name == name } }
        }
        setContent {
            val s by settings.state.collectAsState()
            AppTheme(s.theme, s.palette, darkFoot = true) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    if (hasAccess) Home(s) else AccessRequest(::requestAccess)
                }
            }
        }
    }

    override fun onDestroy() {
        unregisterReceiver(installAnswer)
        super.onDestroy()
    }

    /** Installs an .apk or a multi-part bundle. The first time, Android asks to allow this app to install others. */
    private fun install(file: File) {
        if (!AppInstaller.allowed(this)) {
            pendingInstall = file
            files.notify(UiText.Res(R.string.install_need_permission))
            runCatching { askInstall.launch(AppInstaller.permissionIntent(this)) }.onFailure { files.notify(UiText.Res(R.string.err_no_app)) }
            return
        }
        files.notify(UiText.Res(R.string.installing))
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { runCatching { AppInstaller.install(applicationContext, file) } }
                .onSuccess { if (it.hasObb) files.notify(UiText.Res(R.string.install_obb)) }
                .onFailure { files.notify(UiText.Problem(it)) }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("pestaña", tab.name)
        outState.putStringArrayList("paginas", ArrayList(pages.map { it.name }))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        audio.connect()
        // On Android 13+ the language can also be changed from the phone's settings.
        settings.update { it.copy(language = Lang.current(this, it.language)) }
        checkAccess()
    }

    override fun onStop() {
        super.onStop()
        library.stop()
        audio.disconnect()
    }

    private fun handleIntent(intent: Intent) {
        when (intent.action) {
            ACTION_NOW_PLAYING -> nowPlaying = true
            ACTION_CONVERSIONS -> {
                pages = emptyList()
                tab = Tab.CONVERT
            }
            // From [ShareActivity]. Another app could send the same thing: nothing from the private folder is ever opened.
            ACTION_TO_AUDIO, ACTION_COMPRESS -> {
                val videos = intent.getStringArrayExtra(EXTRA_PATHS).orEmpty().filter { !Vault.owns(this, File(it).canonicalPath) && File(it).isFile }
                if (videos.isNotEmpty()) use(if (intent.action == ACTION_COMPRESS) VideoTool.COMPRESS else VideoTool.AUDIO, videos)
            }
            Intent.ACTION_VIEW -> intent.data?.let { uri ->
                // Audio opened from another app, for example a voice note.
                audio.playItems(listOf(VlcAudioPlayer.mediaItem(uri.toString(), displayName(uri))), 0, 0)
                pages = emptyList()
                tab = Tab.MUSIC
                nowPlaying = true
            }
        }
    }

    private fun displayName(uri: Uri): String {
        val name = runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
        return name?.substringBeforeLast('.') ?: getString(R.string.audio)
    }

    private fun checkAccess() {
        val before = hasAccess
        hasAccess = MediaLibrary.hasAllFilesAccess(this)
        if (hasAccess) {
            library.start()
            if (before) files.reload()
            files.loadStorages()
            if (Page.TRASH in pages) tools.loadTrash()
            // Android may have closed the app with this screen open: without this it would wait forever.
            if (Page.CLEAN in pages && tools.state.value.clean == null) tools.clean(library.state.value.videos)
            if (Page.STORAGE in pages && tools.state.value.report == null && !tools.state.value.analyzing) tools.analyze()
        }
    }

    private fun requestAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            val own = Intent(SystemSettings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))
            runCatching { startActivity(own) }
                .recoverCatching { startActivity(Intent(SystemSettings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
                .onFailure { Sharing.toast(this, getString(R.string.access_manual)) }
        } else {
            askStorage.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
        }
    }

    /** The notification permission is asked for when it is needed, not when the app opens. */
    private fun ensureNotifications() {
        if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun openMedia(item: MediaFile, siblings: List<MediaFile>) = when (item.kind) {
        MediaKind.VIDEO -> VideoActivity.open(this, item.path, siblings.filter { it.kind == MediaKind.VIDEO }.map { it.path })
        else -> PhotoActivity.open(this, item.path, siblings.filter { it.kind == MediaKind.IMAGE }.map { it.path })
    }

    private fun openEntry(entry: FileEntry, siblings: List<FileEntry>) {
        val same = siblings.filter { !it.isDirectory && it.kind == entry.kind }
        when (entry.kind) {
            MediaKind.VIDEO -> VideoActivity.open(this, entry.path, same.map { it.path })
            MediaKind.IMAGE -> PhotoActivity.open(this, entry.path, same.map { it.path })
            MediaKind.AUDIO -> {
                // Title and artist are reused if the library already knows them.
                val known = library.state.value.audio.associateBy { it.path }
                val songs = same.map { known[it.path] ?: MediaFile(it.path, MediaKind.AUDIO, it.size, it.modified) }
                ensureNotifications()
                audio.play(songs, same.indexOf(entry))
            }
            MediaKind.OTHER -> when {
                AppInstaller.isInstallable(entry.name) -> install(entry.file)
                Archives.isArchive(entry.name) -> unzipping = entry.file
                else -> Sharing.openWithOtherApp(this, entry.file)
            }
        }
    }

    private fun show(page: Page) {
        if (page == Page.TRASH) tools.loadTrash()
        if (page == Page.STORAGE) tools.analyze()
        if (page == Page.CLEAN) tools.clean(library.state.value.videos)
        pages = pages + page
    }

    private fun back() {
        when (pages.lastOrNull()) {
            // The duplicate search keeps going if the user only goes back to the cleanup.
            Page.DUPLICATES -> if (Page.CLEAN !in pages) tools.stop()
            Page.STORAGE, Page.CLEAN -> tools.stop()
            Page.SEARCH -> library.clearSearch()
            Page.ARCHIVE -> files.closeArchive()
            else -> Unit
        }
        pages = pages.dropLast(1)
    }

    private fun menu(key: String) = when (key) {
        "papelera" -> show(Page.TRASH)
        "espacio" -> show(Page.STORAGE)
        "limpieza" -> show(Page.CLEAN)
        "duplicados" -> show(Page.DUPLICATES)
        "ajustes" -> show(Page.SETTINGS)
        "buscar" -> show(Page.SEARCH)
        "privada" -> startActivity(Intent(this, VaultActivity::class.java))
        else -> Unit
    }

    private fun share(list: List<File>) {
        lifecycleScope.launch { Sharing.share(this@HomeActivity, list) }
    }

    private fun delete(list: List<File>, forever: Boolean) {
        library.forget(list)
        tools.forget(list.map { it.path }.toSet())
        files.delete(list, forever)
    }

    private fun hide(list: List<File>) {
        if (!Vault.get(this).hasPin) {
            // Without a PIN there is nowhere to keep them yet: the folder is set up first.
            Sharing.toast(this, getString(R.string.vault_first))
            startActivity(Intent(this, VaultActivity::class.java))
        } else hiding = list
    }

    private fun chooseBackupFile() {
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
        runCatching { saveBackup.launch(getString(R.string.backup_file, day) + ".json") }.onFailure { files.notify(UiText.Res(R.string.err_no_app)) }
    }

    private fun chooseBackup() {
        // Many file managers do not recognise the JSON type: any file can be picked, and it is checked when opened.
        runCatching { openBackup.launch(arrayOf("*/*")) }.onFailure { files.notify(UiText.Res(R.string.err_no_app)) }
    }

    private fun writeBackup(uri: Uri) {
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val text = Backup.write(applicationContext, MediaLibrary.storageRoots(applicationContext))
                    (contentResolver.openOutputStream(uri, "wt") ?: throw UserError(R.string.err_backup_write)).use { it.write(text.toByteArray()) }
                }
            }
            files.notify(result.fold({ UiText.Res(R.string.backup_saved) }, { UiText.Problem(it) }))
        }
    }

    private fun readBackup(uri: Uri) {
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = (contentResolver.openInputStream(uri) ?: throw UserError(R.string.err_backup_invalid)).use { Backup.load(it) }
                    Backup.read(bytes, MediaLibrary.storageRoots(applicationContext))
                }
            }
            result.onSuccess { restoring = it }.onFailure { files.notify(UiText.Problem(it)) }
        }
    }

    /** Android removes the task opened with the old icon: the app closes cleanly and is entered again with the new one. */
    private fun changeIcon(icon: AppIcon, theme: Boolean) {
        if (theme) settings.update { it.copy(palette = icon.palette) }
        runCatching { AppIcon.use(applicationContext, icon) }
            .onSuccess { Sharing.toast(applicationContext, getString(R.string.icon_changed)); finishAndRemoveTask() }
            .onFailure { files.notify(UiText.Problem(it)) }
    }

    private fun applyBackup(content: Backup.Content) {
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { runCatching { Backup.apply(applicationContext, content) } }
                .onSuccess { files.notify(UiText.Res(R.string.backup_restored)) }.onFailure { files.notify(UiText.Problem(it)) }
            if (Lang.apply(this@HomeActivity, settings.value.language)) recreate()
        }
    }

    /** Opens a folder in the file manager, wherever the request comes from. */
    private fun goTo(folder: File) {
        pages = emptyList()
        tab = Tab.FILES
        files.open(folder)
    }

    private val audioActions by lazy {
        AudioActions(
            play = { list, i -> ensureNotifications(); audio.play(list, i) },
            shuffleAll = { list -> ensureNotifications(); if (list.isNotEmpty()) audio.playShuffled(list) },
            enqueue = { audio.enqueue(listOf(it)); files.notify(UiText.Res(R.string.enqueued)) },
            enqueueAll = { list -> audio.enqueue(list); files.notify(UiText.Plural(R.plurals.enqueued_many, list.size)) },
            toggle = audio::togglePlay, next = audio::next, previous = audio::previous, seekTo = audio::seekTo,
            jumpTo = audio::jumpTo, removeAt = audio::removeAt, toggleShuffle = audio::toggleShuffle,
            cycleRepeat = audio::cycleRepeat, setSpeed = audio::setSpeed, close = { SleepTimer.cancel(); audio.close() }, position = audio::position,
            watchVideo = { path ->
                // The position before stopping: the video carries on right where the audio was.
                val at = audio.position()
                if (audio.leaveForVideo()) SleepTimer.cancel()
                nowPlaying = false
                VideoActivity.open(this, path, listOf(path), at)
            },
        )
    }
    private val musicActions by lazy {
        MusicActions(
            share = { share(listOf(File(it.path))) }, delete = { song, forever -> delete(listOf(File(song.path)), forever) },
            shareMany = { list -> share(list.map { File(it.path) }) }, setFavorites = collections::setFavorite,
            favorite = collections::toggleFavorite, setSort = { m -> settings.update { it.copy(musicSort = m) } },
            createPlaylist = { name, paths -> collections.createPlaylist(name, paths) }, renamePlaylist = collections::renamePlaylist,
            deletePlaylist = collections::deletePlaylist, addToPlaylist = collections::addTo, removeFromPlaylist = collections::removeFrom,
            moveInPlaylist = collections::move, setEqualizer = { eq -> settings.update { it.copy(equalizer = eq) } }, menu = ::menu,
            setFolders = { on -> settings.update { it.copy(musicFolders = on) } }, setFolderSort = { o -> settings.update { it.copy(musicFolderSort = o) } },
            deleteMany = { list, forever -> delete(list.map { File(it.path) }, forever) }, showInFiles = { goTo(File(it)) }, refresh = library::refreshNow,
            addBookmark = collections::addBookmark, removeBookmark = collections::removeBookmark, noteBookmark = collections::noteBookmark,
        )
    }
    private val filesActions by lazy {
        FilesActions(
            open = files::open, goUp = { files.goUp() }, openFile = ::openEntry,
            toggleSelected = files::toggleSelected, setSelection = files::setSelection, selectAll = files::selectAll, clearSelection = files::clearSelection,
            toClipboard = files::toClipboard, clearClipboard = files::clearClipboard, paste = { ensureNotifications(); files.paste() },
            createFolder = files::createFolder, rename = files::rename, delete = ::delete,
            share = ::share, openWith = { Sharing.openWithOtherApp(this, it) },
            convert = { list -> files.clearSelection(); converting = list.map { it.path } },
            compress = { list -> files.clearSelection(); compressing = list.map { it.path } },
            zip = { list, name -> ensureNotifications(); files.zip(list, name) }, unzip = { unzipping = it }, vault = ::hide,
            select = files::select, renameMany = files::renameNumbered, video = { tool, list -> files.clearSelection(); use(tool, list.map { it.path }) },
            play = { list -> files.clearSelection(); openEntry(list.first(), list) }, addToList = { list -> files.clearSelection(); addingToList = list.map { it.path } }, menu = ::menu,
            setSearching = files::setSearching, setQuery = files::setQuery, setSort = files::setSort,
            toggleHidden = files::toggleHidden, toggleGrid = files::toggleGrid, cancelOperation = files::cancelOperation,
        )
    }
    private val galleryActions by lazy {
        GalleryActions(
            setFilter = { library.filter.value = it }, openAlbum = { library.openAlbum.value = it }, open = ::openMedia, changeView = settings::updateGallery,
            share = { list -> share(list.map { File(it.path) }) }, delete = { list, forever -> delete(list.map { File(it.path) }, forever) },
            convert = { list -> converting = list.map { it.path } }, compress = { list -> compressing = list.map { it.path } },
            video = { tool, list -> use(tool, list.map { it.path }) },
            favorite = { list, on -> collections.setFavorite(list.map { it.path }, on) }, vault = { list -> hide(list.map { File(it.path) }) },
            hideAlbum = { folder -> settings.update { it.copy(hiddenFolders = it.hiddenFolders + folder) }; files.notify(UiText.Res(R.string.album_hidden)) },
            forgetWatching = { WatchHistory.get(this).remove(it) }, showInFiles = { goTo(File(it)) }, search = { show(Page.SEARCH) }, menu = ::menu, refresh = library::refreshNow,
        )
    }
    private val convertActions by lazy {
        ConvertActions(
            pick = { picking = it }, menu = ::menu, cancel = ConvertManager::cancel, retry = { ConvertManager.retry(this, it) }, clear = ConvertManager::clearFinished,
            play = { job ->
                val output = job.output ?: return@ConvertActions
                if (job.task !is ConvertTask.Audio) VideoActivity.open(this, output)
                else audio.play(listOf(MediaFile(output, MediaKind.AUDIO, job.outputSize, System.currentTimeMillis())), 0)
            },
            share = { job -> job.output?.let { share(listOf(File(it))) } },
        )
    }

    @Composable
    private fun Home(s: SettingsData) {
        val filesState by files.state.collectAsState()
        val audioState by audio.state.collectAsState()
        val snackbar = remember { SnackbarHostState() }
        val undo = stringResource(R.string.undo)

        LaunchedEffect(filesState.notice) {
            val notice = filesState.notice ?: return@LaunchedEffect
            val result = snackbar.showSnackbar(notice.text.text(this@HomeActivity), if (notice.canUndo) undo else null, duration = if (notice.renamed.isEmpty()) SnackbarDuration.Short else SnackbarDuration.Long)
            files.consumeNotice()
            if (result == SnackbarResult.ActionPerformed) { if (notice.renamed.isNotEmpty()) files.undoRename(notice.renamed) else files.restore(notice.undo) }
        }
        // If a deletion failed halfway, the gallery shows again whatever still exists.
        // Only then: when opening, the library is already loading, and this would make it start over.
        var working by remember { mutableStateOf(false) }
        LaunchedEffect(filesState.operation != null) {
            if (filesState.operation != null) working = true
            else if (working) {
                working = false
                library.refresh(800)
            }
        }
        BackHandler(tab != Tab.GALLERY && pages.isEmpty() && !(tab == Tab.FILES && filesState.dir != null)) { tab = Tab.GALLERY }

        // On tablets and phones in landscape the bar goes on the side: at the bottom it would take scarce space.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 600.dp
            Scaffold(
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                snackbarHost = { SnackbarHost(snackbar) },
                bottomBar = {
                    Column {
                        // Long operations are visible from any section, not only in Files.
                        if (tab != Tab.FILES || pages.isNotEmpty()) filesState.operation?.let { OperationBar(it, files::cancelOperation) }
                        MiniPlayer(audioState, audioActions) { nowPlaying = true }
                        if (!wide) OnBlack { NavigationBar {
                            Tab.entries.forEach { t ->
                                NavigationBarItem(tab == t && pages.isEmpty(), { select(t) }, { Icon(t.icon, null) }, label = { Text(stringResource(t.label), maxLines = 1, overflow = TextOverflow.Ellipsis) })
                            }
                        } } else Spacer(Modifier.navigationBarsPadding())
                    }
                },
            ) { padding ->
                Row(Modifier.padding(padding).consumeWindowInsets(padding)) {
                    if (wide) OnBlack { NavigationRail(containerColor = MaterialTheme.colorScheme.run { if (LocalPoster.current == null) surface else surfaceContainer }) {
                        Column(Modifier.verticalScroll(rememberScrollState())) {
                            Tab.entries.forEach { t ->
                                NavigationRailItem(tab == t && pages.isEmpty(), { select(t) }, { Icon(t.icon, null) }, label = { Text(stringResource(t.label)) })
                            }
                        }
                    } }
                    Box(Modifier.weight(1f)) { if (pages.isEmpty()) TabContent(s, filesState, audioState) else PageContent(pages.last(), s) }
                }
            }
            AnimatedVisibility(nowPlaying && audioState.source != null, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                BackHandler { nowPlaying = false }
                val data by collections.state.collectAsState()
                NowPlayingScreen(audioState, data, s.equalizer, audioActions, musicActions) { nowPlaying = false }
            }
        }
        Dialogs(s)
    }

    private fun select(t: Tab) {
        // Tapping the open tab again goes back to its start.
        if (pages.isEmpty() && tab == t) {
            if (t == Tab.FILES) files.open(null)
            if (t == Tab.GALLERY) library.openAlbum.value = null
        }
        while (pages.isNotEmpty()) back()
        tab = t
    }

    @Composable
    private fun TabContent(s: SettingsData, filesState: FilesState, audioState: AudioState) {
        val data by collections.state.collectAsState()
        val libraryState by library.state.collectAsState()
        val refreshing by library.refreshing.collectAsState()
        when (tab) {
            Tab.GALLERY -> {
                val gallery by library.gallery.collectAsState()
                val filter by library.filter.collectAsState()
                val album by library.openAlbum.collectAsState()
                val watching by library.watching.collectAsState()
                GalleryScreen(gallery, libraryState.loading, filter, album, s.gallery, data.favorites, watching, s.trashDays, galleryActions, refreshing)
            }
            Tab.FILES -> FilesScreen(filesState, filesActions, s.trashDays)
            Tab.MUSIC -> {
                val resume by WatchHistory.audio(this).state.collectAsState()
                MusicScreen(libraryState, data, audioState.source, s.trashDays, s.musicSort, audioActions, musicActions, s.musicFolders, s.musicFolderSort, if (s.resumeAudio) resume else emptyMap(), refreshing)
            }
            Tab.CONVERT -> {
                val jobs by ConvertManager.jobs.collectAsState()
                ConvertScreen(jobs, convertActions)
            }
        }
    }

    @Composable
    private fun PageContent(page: Page, s: SettingsData) {
        BackHandler { back() }
        val state by tools.state.collectAsState()
        var confirm by remember { mutableStateOf<List<FileEntry>?>(null) }
        val openSingle: (FileEntry) -> Unit = { e -> if (e.isDirectory) goTo(e.file) else openEntry(e, listOf(e)) }
        when (page) {
            Page.SEARCH -> {
                val search by library.search.collectAsState()
                SearchScreen(search, library::setQuery, ::back, ::openMedia, { list, i -> audioActions.play(list, i) }, openSingle, library::setSearchFilter)
            }
            Page.TRASH -> TrashScreen(state.trash, s.trashDays, ::back, { files.restore(it, tools::loadTrash) }, { files.purge(it, tools::loadTrash) })
            Page.STORAGE -> StorageScreen(state, ::back, openSingle, ::goTo, { confirm = it }, { show(Page.CLEAN) }) { show(Page.DUPLICATES) }
            Page.CLEAN -> {
                val filesState by files.state.collectAsState()
                LaunchedEffect(filesState.operation == null) { if (filesState.operation == null) tools.measure() }
                CleanScreen(
                    state, ::back, openSingle, onTrash = { show(Page.TRASH) }, onDuplicates = { show(Page.DUPLICATES) }, onDelete = { confirm = it },
                    onEmpty = { list -> tools.forget(list.map { it.path }.toSet()); files.removeEmpty(list.map { it.file }) }, onCompress = { list -> compressing = list.map { it.path } },
                )
            }
            Page.DUPLICATES -> DuplicatesScreen(state, ::back, tools::findDuplicates, openSingle) { confirm = it }
            Page.SETTINGS -> SettingsScreen(
                s, ::back, settings::update,
                onLanguage = { tag -> settings.update { it.copy(language = tag) }; if (Lang.apply(this, tag)) recreate() },
                onEqualizer = { show(Page.EQUALIZER) }, onReports = { show(Page.REPORTS) }, onAbout = { show(Page.ABOUT) },
                onClearHistory = { WatchHistory.get(this).clear(); WatchHistory.audio(this).clear() }, onBackup = ::chooseBackupFile, onRestoreBackup = ::chooseBackup,
                icon = remember { AppIcon.current(this) }, onIcon = ::changeIcon,
            )
            Page.EQUALIZER -> Column {
                BackBar(stringResource(R.string.equalizer), ::back)
                EqualizerControls(s.equalizer) { eq -> settings.update { it.copy(equalizer = eq) } }
            }
            Page.REPORTS -> ReportsScreen(::back) { share(listOf(it)) }
            Page.ABOUT -> AboutScreen(::back)
            Page.ARCHIVE -> {
                val filesState by files.state.collectAsState()
                // If Android closed the app with this screen open, there is nothing left to show.
                filesState.archive?.let { a ->
                    ArchiveScreen(a, ::back, { only -> ensureNotifications(); files.unzip(a.file, a.password, only) }) { ensureNotifications(); files.testArchive(a.file, a.password) }
                } ?: LaunchedEffect(Unit) { back() }
            }
            Page.NONE -> Unit
        }
        confirm?.let { list ->
            ConfirmDelete(list.size, list.first().name, s.trashDays, { confirm = null }) { forever -> confirm = null; delete(list.map { it.file }, forever) }
        }
    }

    @Composable
    private fun Dialogs(s: SettingsData) {
        val libraryState by library.state.collectAsState()
        picking?.let { tool ->
            VideoPickerSheet(libraryState.videos, tool, { picking = null }) { picked -> picking = null; use(tool, picked) }
        }
        converting?.let { inputs ->
            ConvertOptionsSheet(inputs, s.convertFormat, s.convertBitrate, ConvertManager::probe, { converting = null }) { options ->
                converting = null
                enqueue(inputs, ConvertTask.Audio(options))
            }
        }
        compressing?.let { inputs ->
            CompressSheet(inputs, ConvertManager::probe, { compressing = null }) { preset ->
                compressing = null
                enqueue(inputs, ConvertTask.Compress(preset))
            }
        }
        cutting?.let { input ->
            CutSheet(input, ConvertManager::probe, { cutting = null }) { from, to, exact -> cutting = null; enqueue(listOf(input), ConvertTask.Cut(from, to, exact)) }
        }
        joining?.let { inputs ->
            JoinSheet(inputs, { joining = null }) { order -> joining = null; enqueue(order.take(1), ConvertTask.Join(order)) }
        }
        tight?.let { t ->
            LowSpaceDialog(t.space, { tight = null }, { tight = null; show(Page.CLEAN) }) { tight = null; startConversion(t.inputs, t.task) }
        }
        repairing?.let { inputs ->
            RepairSheet(inputs, { repairing = null }) { mode -> repairing = null; enqueue(inputs, ConvertTask.Repair(mode)) }
        }
        addingToList?.let { paths ->
            val data by collections.state.collectAsState()
            AddToPlaylistDialog(data.playlists, paths, musicActions) { addingToList = null }
        }
        unzipping?.let { zip ->
            val locked by produceState(false, zip) { value = withContext(Dispatchers.IO) { Archives.needsPassword(zip) } }
            ExtractDialog(
                zip.name, locked, { unzipping = null },
                onView = { password -> unzipping = null; files.openArchive(zip, password); show(Page.ARCHIVE) },
                onTest = { password -> unzipping = null; ensureNotifications(); files.testArchive(zip, password) },
            ) { password ->
                unzipping = null
                ensureNotifications()
                files.unzip(zip, password)
            }
        }
        val filesState by files.state.collectAsState()
        filesState.conflict?.let { ConflictDialog(it, { files.answerConflict(null) }, files::answerConflict) }
        restoring?.let { backup ->
            val lists = backup.collections.playlists.size
            ConfirmDialog(
                stringResource(R.string.backup_restore),
                stringResource(
                    R.string.backup_restore_confirm, Format.date(backup.createdAt), pluralStringResource(R.plurals.playlists_count, lists, lists),
                    backup.collections.favorites.size, backup.positions.size,
                ),
                stringResource(R.string.restore), onDismiss = { restoring = null },
            ) { restoring = null; applyBackup(backup) }
        }
        hiding?.let { list ->
            ConfirmDialog(
                pluralStringResource(R.plurals.vault_hide_title, list.size, list.size), stringResource(R.string.vault_hide_text), stringResource(R.string.to_vault_action), onDismiss = { hiding = null },
            ) {
                hiding = null
                files.hideInVault(list)
            }
        }
        if (crashes > 0) ConfirmDialog(
            stringResource(R.string.crash_title), stringResource(R.string.crash_text), stringResource(R.string.crash_see),
            onDismiss = { crashes = 0; CrashLog.markSeen(this) },
        ) { crashes = 0; show(Page.REPORTS) }
    }

    /** Opens each tool's options for the chosen videos. */
    private fun use(tool: VideoTool, videos: List<String>) = when (tool) {
        VideoTool.AUDIO -> converting = videos
        VideoTool.COMPRESS -> compressing = videos
        VideoTool.REPAIR -> repairing = videos
        VideoTool.CUT -> cutting = videos.first()
        VideoTool.JOIN -> joining = videos
    }

    /** Before starting, check that it fits: running out of space halfway through an hour of conversion wastes the hour. */
    private fun enqueue(inputs: List<String>, task: ConvertTask) {
        val media = library.state.value.videos.associateBy { it.path }
        lifecycleScope.launch {
            val shortage = ConvertManager.shortage(applicationContext, inputs, task) { path ->
                media[path]?.takeIf { it.durationMs > 0 }?.let { SourceInfo(it.durationMs, listOf(AudioTrackInfo(0, "", 2, 0)), it.width, it.height, it.size) }
            }
            if (shortage == null) startConversion(inputs, task) else tight = Tight(shortage, inputs, task)
        }
    }

    private class Tight(val space: SpaceCheck.Shortage, val inputs: List<String>, val task: ConvertTask)

    private var tight by mutableStateOf<Tight?>(null)

    private fun startConversion(inputs: List<String>, task: ConvertTask) {
        ensureNotifications()
        ConvertManager.enqueue(this, inputs, task)
        pages = emptyList()
        tab = Tab.CONVERT
    }

    companion object {
        const val ACTION_NOW_PLAYING = "io.github.niclar203.kofre.REPRODUCIENDO"
        const val ACTION_TO_AUDIO = "io.github.niclar203.kofre.A_AUDIO"
        const val ACTION_COMPRESS = "io.github.niclar203.kofre.REDUCIR"
        const val EXTRA_PATHS = "rutas"
        const val ACTION_CONVERSIONS = "io.github.niclar203.kofre.CONVERSIONES"
    }
}

@Composable
fun AccessRequest(onRequest: () -> Unit) {
    EmptyState(
        Icons.Rounded.FolderOpen, stringResource(R.string.access_title), stringResource(R.string.access_text),
    ) {
        Button(onRequest, Modifier.padding(top = 8.dp)) { Text(stringResource(R.string.access_allow)) }
    }
}
