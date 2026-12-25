package io.github.niclar203.kofre

import io.github.niclar203.kofre.core.tree
import io.github.niclar203.kofre.core.children
import io.github.niclar203.kofre.core.Cleaner
import io.github.niclar203.kofre.core.Numbering
import io.github.niclar203.kofre.core.FilePattern
import io.github.niclar203.kofre.core.BulkRename
import kotlinx.coroutines.CompletableDeferred
import io.github.niclar203.kofre.core.VaultBackup
import io.github.niclar203.kofre.core.UserError
import io.github.niclar203.kofre.core.OnConflict
import android.provider.DocumentsContract
import android.net.Uri
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.niclar203.kofre.core.Archives
import io.github.niclar203.kofre.core.CancelledError
import io.github.niclar203.kofre.core.FileEntry
import io.github.niclar203.kofre.core.FileOps
import io.github.niclar203.kofre.core.MediaLibrary
import io.github.niclar203.kofre.core.PathRefs
import io.github.niclar203.kofre.core.Settings
import io.github.niclar203.kofre.core.SortBy
import io.github.niclar203.kofre.core.TextSearch
import io.github.niclar203.kofre.core.Trash
import io.github.niclar203.kofre.core.UiText
import io.github.niclar203.kofre.core.Vault
import io.github.niclar203.kofre.core.WatchHistory
import io.github.niclar203.kofre.core.Zip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class Clipboard(val files: List<File>, val move: Boolean)
data class Operation(val label: Int, val progress: Float)
data class Storage(val root: File, val internal: Boolean, val total: Long, val free: Long)

/** Pending question: the destination already has something with the same name. [others]: how many more clashes are already known. */
data class Conflict(val incoming: FileEntry, val existing: FileEntry, val others: Int, val move: Boolean) {
    val folders: Boolean get() = incoming.isDirectory && existing.isDirectory
}

/** Message at the bottom of the screen. A non-empty [undo] adds "Undo" to take it back out of the trash. */
data class Notice(
    val text: UiText, val undo: List<Trash.Entry> = emptyList(),
    /** (current name, previous name) after renaming several: "Undo" puts them back. */
    val renamed: List<Pair<File, File>> = emptyList(),
) {
    val canUndo: Boolean get() = undo.isNotEmpty() || renamed.isNotEmpty()
}

/** Archive being looked into. [items] is null while it is being read. */
data class ArchiveState(val file: File, val password: String? = null, val items: List<Archives.Item>? = null, val problem: UiText? = null)

data class FilesState(
    val storages: List<Storage> = emptyList(),
    /** null: start screen with the available storages. */
    val dir: File? = null,
    val entries: List<FileEntry> = emptyList(),
    val loading: Boolean = false,
    val denied: Boolean = false,
    val query: String = "",
    val searching: Boolean = false,
    val selection: Set<String> = emptySet(),
    val clipboard: Clipboard? = null,
    val operation: Operation? = null,
    val notice: Notice? = null,
    val conflict: Conflict? = null,
    val archive: ArchiveState? = null,
    val sort: SortBy = SortBy.NAME,
    val descending: Boolean = false,
    val showHidden: Boolean = false,
    val grid: Boolean = false,
) {
    val selected: List<FileEntry> get() = entries.filter { it.path in selection }
    val rootOfDir: Storage? get() = dir?.let { d -> storages.firstOrNull { d.startsWith(it.root) } }
}

/** The file manager and every file operation, whichever screen they come from. */
class FilesViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = Settings.get(app)
    private val _state = MutableStateFlow(
        settings.value.let { FilesState(sort = it.fileSort, descending = it.fileDescending, showHidden = it.showHidden, grid = it.gridFiles) }
    )
    val state: StateFlow<FilesState> = _state

    private var loadJob: Job? = null

    /** The operation in progress was started by this screen, which will report its result itself. */
    private var mine = false
    private val cancelRequested get() = FileTasks.cancelRequested
    private var answer: CompletableDeferred<Pair<OnConflict, Boolean>?>? = null

    init {
        // An operation may have started before this screen was opened, if the app was closed and reopened.
        viewModelScope.launch {
            FileTasks.current.collect { op ->
                val ended = op == null && _state.value.operation != null && !mine
                _state.update { it.copy(operation = op) }
                if (ended) refresh()
            }
        }
    }

    private val roots: List<File> get() = MediaLibrary.storageRoots(getApplication())

    fun loadStorages() {
        viewModelScope.launch {
            val storages = withContext(Dispatchers.IO) { roots.mapIndexed { i, root -> Storage(root, i == 0, root.totalSpace, root.usableSpace) } }
            _state.update { it.copy(storages = storages) }
        }
    }

    fun open(dir: File?) {
        _state.update { it.copy(dir = dir, entries = emptyList(), query = "", searching = false, selection = emptySet(), denied = false) }
        if (dir == null) loadStorages() else reload()
    }

    /** Returns false if there is nowhere left to go back to inside the file manager. */
    fun goUp(): Boolean {
        val s = _state.value
        when {
            s.selection.isNotEmpty() -> clearSelection()
            s.searching -> setSearching(false)
            s.dir == null -> return false
            s.rootOfDir?.root == s.dir || s.dir.parentFile == null -> open(null)
            else -> open(s.dir.parentFile)
        }
        return true
    }

    fun reload() {
        loadJob?.cancel()
        val s = _state.value
        val dir = s.dir ?: return
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            if (s.query.isNotBlank()) delay(250)
            // If the SD card was removed or the folder deleted, go up to the first one that exists.
            val alive = withContext(Dispatchers.IO) { generateSequence(dir) { it.parentFile }.firstOrNull { it.isDirectory } }
            if (alive != dir) {
                open(alive?.takeIf { a -> s.storages.any { a.startsWith(it.root) } })
                return@launch
            }
            val entries = withContext(Dispatchers.IO) {
                if (s.query.isBlank()) FileOps.list(dir, s.showHidden, s.sort, s.descending)
                else FileOps.sort(search(dir, s.query, s.showHidden) { isActive }, s.sort, s.descending)
            }
            _state.update { now ->
                now.copy(
                    entries = entries.orEmpty(), denied = entries == null, loading = false,
                    selection = now.selection intersect entries.orEmpty().map { it.path }.toSet(),
                )
            }
        }
    }

    private fun search(dir: File, query: String, hidden: Boolean, active: () -> Boolean): List<FileEntry> {
        val words = TextSearch.words(query)
        return dir.tree { active() && it.name != Trash.DIR && (hidden || it == dir || !it.name.startsWith(".")) }
            .filter { it != dir && (hidden || !it.name.startsWith(".")) && TextSearch.matches(words, it.name) }
            .take(MAX_RESULTS).map(FileOps::entryOf).toList()
    }

    fun setSearching(on: Boolean) {
        _state.update { it.copy(searching = on, query = "") }
        reload()
    }

    fun setQuery(query: String) {
        _state.update { it.copy(query = query) }
        reload()
    }

    fun setSort(sort: SortBy) {
        // Tapping the same criterion again reverses the order.
        val descending = if (_state.value.sort == sort) !_state.value.descending else sort == SortBy.DATE || sort == SortBy.SIZE
        settings.update { it.copy(fileSort = sort, fileDescending = descending) }
        _state.update { it.copy(sort = sort, descending = descending) }
        reload()
    }

    fun toggleHidden() {
        settings.update { it.copy(showHidden = !it.showHidden) }
        _state.update { it.copy(showHidden = settings.value.showHidden) }
        reload()
    }

    fun toggleGrid() {
        settings.update { it.copy(gridFiles = !it.gridFiles) }
        _state.update { it.copy(grid = settings.value.gridFiles) }
    }

    fun toggleSelected(path: String) = _state.update {
        it.copy(selection = if (path in it.selection) it.selection - path else it.selection + path)
    }

    fun setSelection(paths: Set<String>) = _state.update { it.copy(selection = paths) }

    fun selectAll() = _state.update { s -> s.copy(selection = s.entries.map { it.path }.toSet()) }
    fun clearSelection() = _state.update { it.copy(selection = emptySet()) }
    fun consumeNotice() = _state.update { it.copy(notice = null) }
    fun notify(text: UiText) = _state.update { it.copy(notice = Notice(text)) }

    fun toClipboard(move: Boolean) = _state.update { s ->
        s.copy(clipboard = Clipboard(s.selected.map { it.file }, move), selection = emptySet())
    }

    fun clearClipboard() = _state.update { it.copy(clipboard = null) }

    fun createFolder(name: String) = simple { dir -> FileOps.createFolder(dir, name.trim()); emptyList() }

    fun rename(file: File, name: String) {
        clearSelection()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { FileOps.rename(file, name.trim()).also { PathRefs.moved(getApplication(), file, it) } }
            }
            result.onSuccess { rescan(listOf(file, it)) }.onFailure { e -> notify(UiText.Problem(e)) }
            reload()
        }
    }

    /** [forever] skips the trash; the screen has already asked for confirmation. */
    fun delete(files: List<File>, forever: Boolean = false) {
        clearSelection()
        val trashed = ArrayList<Trash.Entry>()
        runOperation(if (forever) R.string.op_deleting else R.string.op_trashing, notice = {
            if (forever) Notice(UiText.Plural(R.plurals.deleted_forever, files.size))
            else Notice(UiText.Plural(R.plurals.moved_to_trash, trashed.size), trashed.toList())
        }) { report ->
            val storage = roots
            files.forEachIndexed { i, f ->
                if (cancelRequested) throw CancelledError()
                // If a folder and something inside it were both chosen, the inner part already went with the folder.
                if (f.exists()) if (forever) FileOps.delete(f) else trashed += Trash.put(f, storage)
                report((i + 1f) / files.size)
            }
            files
        }
    }

    /** Folders with nothing inside. They skip the trash: there is nothing to recover. */
    fun removeEmpty(folders: List<File>) {
        var count = 0
        runOperation(R.string.op_deleting, { Notice(UiText.Plural(R.plurals.empty_removed, count)) }) { _ ->
            count = folders.count(Cleaner::removeEmpty)
            folders
        }
    }

    fun restore(entries: List<Trash.Entry>, onDone: () -> Unit = {}) = runOperation(
        R.string.op_restoring, { Notice(UiText.Plural(R.plurals.restored, entries.size)) }, onDone,
    ) { report ->
        entries.mapIndexed { i, e -> Trash.restore(e).also { report((i + 1f) / entries.size) } }
    }

    fun purge(entries: List<Trash.Entry>, onDone: () -> Unit = {}) = runOperation(
        R.string.op_deleting, { Notice(UiText.Plural(R.plurals.deleted_forever, entries.size)) }, onDone,
    ) { report ->
        entries.forEachIndexed { i, e ->
            if (cancelRequested) throw CancelledError()
            Trash.purge(e)
            report((i + 1f) / entries.size)
        }
        emptyList()
    }

    fun paste() {
        val s = _state.value
        val clip = s.clipboard ?: return
        val dest = s.dir ?: return
        if (answer != null) return
        if (s.operation != null) return notify(UiText.Res(R.string.err_busy))
        viewModelScope.launch {
            // Everything is asked before starting: a long copy must not sit waiting for an answer.
            val choices = askConflicts(clip, dest) ?: return@launch
            clearClipboard()
            runOperation(if (clip.move) R.string.op_moving else R.string.op_copying, long = true) { report ->
                val onBytes = bytes(FileOps.totalSize(clip.files), report)
                clip.files.flatMap { source ->
                    FileOps.place(
                        source, dest, clip.move, roots, { choices[it.path] ?: OnConflict.KEEP_BOTH }, { cancelRequested }, onBytes,
                        onMoved = { old, new -> PathRefs.moved(getApplication(), old, new) },
                    )
                }
            }
        }
    }

    /** What to do with each file that already exists at the destination. Returns null if cancelled. */
    private suspend fun askConflicts(clip: Clipboard, dest: File): Map<String, OnConflict>? {
        val choices = HashMap<String, OnConflict>()
        var pending = withContext(Dispatchers.IO) { clip.files.filter { it.exists() && FileOps.isConflict(it, dest) }.map { it to dest } }
        var forAll: OnConflict? = null
        while (pending.isNotEmpty()) {
            val (source, folder) = pending.first()
            val question = withContext(Dispatchers.IO) { Conflict(FileOps.entryOf(source), FileOps.entryOf(File(folder, source.name)), pending.size - 1, clip.move) }
            val choice = forAll ?: run {
                val reply = CompletableDeferred<Pair<OnConflict, Boolean>?>()
                answer = reply
                _state.update { it.copy(conflict = question) }
                val result = try { reply.await() } finally {
                    answer = null
                    _state.update { it.copy(conflict = null) }
                }
                val (picked, all) = result ?: return null
                if (all) forAll = picked
                picked
            }
            choices[source.path] = choice
            // Merging two folders may bring more clashes inside.
            val inside = if (choice == OnConflict.REPLACE && question.folders) withContext(Dispatchers.IO) {
                val target = File(folder, source.name)
                source.children().orEmpty().filter { FileOps.isConflict(it, target) }.map { it to target }
            } else emptyList()
            pending = inside + pending.drop(1)
        }
        return choices
    }

    /** Answer to [FilesState.conflict]; null cancels everything and nothing is copied. */
    fun answerConflict(choice: OnConflict?, forAll: Boolean = false) {
        answer?.complete(choice?.let { it to forAll })
    }

    fun zip(files: List<File>, name: String) {
        val dir = _state.value.dir ?: files.first().parentFile ?: return
        clearSelection()
        runOperation(R.string.op_zipping, { Notice(UiText.Res(R.string.zip_done)) }, long = true) { report ->
            listOf(Zip.create(files, dir, name.trim(), { cancelRequested }, bytes(FileOps.totalSize(files), report)))
        }
    }

    private var archiveJob: Job? = null

    fun openArchive(file: File, password: String?) {
        archiveJob?.cancel()
        _state.update { it.copy(archive = ArchiveState(file, password)) }
        archiveJob = viewModelScope.launch {
            val job = coroutineContext[Job]
            val result = withContext(Dispatchers.IO) { runCatching { Archives.list(file, password) { job?.isActive == false } } }
            _state.update { s ->
                if (s.archive?.file != file) s
                else s.copy(archive = s.archive.copy(items = result.getOrNull(), problem = result.exceptionOrNull()?.let(UiText::Problem)))
            }
        }
    }

    fun closeArchive() {
        archiveJob?.cancel()
        _state.update { it.copy(archive = null) }
    }

    fun testArchive(file: File, password: String?) {
        var count = 0
        runOperation(R.string.op_testing, { Notice(UiText.Plural(R.plurals.archive_ok, count)) }, long = true) { report ->
            count = Archives.test(file, password, { cancelRequested }, bytes(Archives.totalSize(file), report))
            emptyList()
        }
    }

    /** [add] keeps whatever was already selected. */
    fun select(pattern: FilePattern, add: Boolean) = _state.update { s ->
        val found = s.entries.filter(pattern::matches).map { it.path }.toSet()
        s.copy(selection = if (add) s.selection + found else found)
    }

    fun renameNumbered(entries: List<FileEntry>, numbering: Numbering) {
        clearSelection()
        var changed = emptyList<Pair<File, File>>()
        runOperation(R.string.op_renaming, { Notice(UiText.Plural(R.plurals.renamed, changed.size), renamed = changed) }) { _ ->
            val plan = BulkRename.plan(entries, numbering) { dir -> dir.list().orEmpty().toList() }
            changed = BulkRename.apply(plan) { old, new -> PathRefs.moved(getApplication(), old, new) }
            changed.flatMap { listOf(it.first, it.second) }
        }
    }

    fun undoRename(pairs: List<Pair<File, File>>) = runOperation(R.string.op_renaming) { _ ->
        BulkRename.apply(pairs.map { (now, before) -> now to before.name }) { old, new -> PathRefs.moved(getApplication(), old, new) }
        pairs.flatMap { listOf(it.first, it.second) }
    }

    /** [only]: what was chosen while looking inside; null extracts everything. */
    fun unzip(file: File, password: String? = null, only: Set<String>? = null) {
        val dir = file.parentFile ?: return
        clearSelection()
        runOperation(R.string.op_unzipping, { Notice(UiText.Res(R.string.unzip_done)) }, long = true) { report ->
            listOf(Archives.extract(file, dir, password, only, { cancelRequested }, bytes(Archives.totalSize(file), report)))
        }
    }

    fun hideInVault(files: List<File>) {
        clearSelection()
        runOperation(R.string.op_hiding, { Notice(UiText.Plural(R.plurals.hidden_in_vault, files.size)) }, long = true) { report ->
            val vault = Vault.get(getApplication())
            val onBytes = bytes(FileOps.totalSize(files), report)
            files.onEach { f ->
                vault.add(f, { cancelRequested }, onBytes)
                WatchHistory.get(getApplication()).remove(f.path)
                WatchHistory.audio(getApplication()).remove(f.path)
            }
        }
    }

    fun unhide(items: List<Vault.Item>, onDone: () -> Unit) = runOperation(
        R.string.op_restoring, { Notice(UiText.Plural(R.plurals.restored, items.size)) }, onDone, long = true,
    ) { report ->
        val vault = Vault.get(getApplication())
        val onBytes = bytes(items.sumOf { it.file.length() }, report)
        val fallback = File(roots.first(), "Download")
        items.map { vault.restore(it, fallback, { cancelRequested }, onBytes) }
    }

    /** Saves the whole private folder, encrypted, to the file the user chose. */
    fun exportVault(uri: Uri, password: String) {
        var count = 0
        runOperation(R.string.op_vault_saving, { Notice(UiText.Plural(R.plurals.vault_backup_saved, count)) }, long = true) { report ->
            val resolver = getApplication<Application>().contentResolver
            try {
                val items = Vault.get(getApplication()).list()
                val out = resolver.openOutputStream(uri, "wt") ?: throw UserError(R.string.err_backup_write)
                out.use { VaultBackup.write(items, it, password, { cancelRequested }, bytes(items.sumOf { i -> i.file.length() }, report)) }
                count = items.size
            } catch (e: Exception) {
                // A half-written backup is useless and could pass for a good one.
                runCatching { DocumentsContract.deleteDocument(resolver, uri) }
                throw e
            }
            emptyList()
        }
    }

    fun importVault(uri: Uri, password: String, onDone: () -> Unit) {
        var count = 0
        runOperation(R.string.op_vault_reading, { Notice(UiText.Plural(R.plurals.vault_backup_restored, count)) }, onDone, long = true) { report ->
            val resolver = getApplication<Application>().contentResolver
            val size = runCatching { resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } }.getOrNull() ?: 0
            val input = resolver.openInputStream(uri) ?: throw UserError(R.string.err_vault_backup_invalid)
            count = input.use { VaultBackup.read(it.buffered(256 * 1024), password, Vault.get(getApplication()), { cancelRequested }, bytes(size, report)) }
            emptyList()
        }
    }

    private fun bytes(total: Long, report: (Float) -> Unit): (Long) -> Unit {
        var done = 0L
        return { done += it; report((done.toFloat() / total.coerceAtLeast(1)).coerceAtMost(1f)) }
    }

    fun cancelOperation() = FileTasks.cancel()

    /** Short action on the current folder; returns the affected files. */
    private fun simple(action: (File) -> List<File>) {
        val dir = _state.value.dir ?: return
        clearSelection()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { action(dir) } }
            result.onSuccess { rescan(it) }.onFailure { e -> notify(UiText.Problem(e)) }
            reload()
        }
    }

    /** [long]: it may take a while, so it keeps going even if the app is closed, with its notification. */
    private fun runOperation(
        label: Int, notice: () -> Notice? = { null }, onDone: () -> Unit = {}, long: Boolean = false, action: suspend (report: (Float) -> Unit) -> List<File>,
    ) {
        val task = FileTasks.start(getApplication(), label, long, { notice()?.text }, action) ?: return notify(UiText.Res(R.string.err_busy))
        mine = true
        viewModelScope.launch {
            val problem = task.await().exceptionOrNull()
            mine = false
            _state.update { it.copy(operation = null, notice = if (problem == null) notice() else Notice(UiText.Problem(problem))) }
            onDone()
            refresh()
        }
    }

    private fun refresh() = if (_state.value.dir == null) loadStorages() else reload()

    private suspend fun rescan(files: List<File>) = withContext(Dispatchers.IO) { PathRefs.rescan(getApplication(), files) }

    companion object {
        private const val MAX_RESULTS = 500
    }
}
