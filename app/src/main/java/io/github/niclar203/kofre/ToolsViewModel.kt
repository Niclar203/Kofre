package io.github.niclar203.kofre

import io.github.niclar203.kofre.core.MediaFile
import io.github.niclar203.kofre.core.Cleaner
import io.github.niclar203.kofre.core.CleanReport
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.niclar203.kofre.core.CancelledError
import io.github.niclar203.kofre.core.DuplicateGroup
import io.github.niclar203.kofre.core.MediaLibrary
import io.github.niclar203.kofre.core.StorageReport
import io.github.niclar203.kofre.core.StorageScan
import io.github.niclar203.kofre.core.Trash
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ToolsState(
    val trash: List<Trash.Entry>? = null,
    val report: StorageReport? = null,
    val analyzing: Boolean = false,
    val duplicates: List<DuplicateGroup>? = null,
    /** null when not searching. */
    val duplicatesProgress: Float? = null,
    val clean: CleanReport? = null,
    val trashBytes: Long = 0,
    val freeBytes: Long = 0,
)

/** Trash, storage analysis and duplicates. */
class ToolsViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow(ToolsState())
    val state: StateFlow<ToolsState> = _state
    private var scan: Job? = null
    private val roots get() = MediaLibrary.storageRoots(getApplication())

    fun loadTrash() {
        viewModelScope.launch {
            val entries = withContext(Dispatchers.IO) { runCatching { Trash.list(roots) }.getOrDefault(emptyList()) }
            _state.update { it.copy(trash = entries) }
        }
    }

    fun analyze() {
        scan?.cancel()
        _state.update { it.copy(analyzing = true, duplicatesProgress = null) }
        scan = viewModelScope.launch {
            val report = withContext(Dispatchers.IO) { runCatching { StorageScan.analyze(roots, { !isActive }) }.getOrNull() }
            _state.update { it.copy(report = report ?: it.report, analyzing = false) }
        }
    }

    fun findDuplicates() {
        scan?.cancel()
        _state.update { it.copy(duplicates = null, duplicatesProgress = 0f, analyzing = false) }
        scan = viewModelScope.launch { searchDuplicates() }
    }

    private suspend fun searchDuplicates() {
        val groups = withContext(Dispatchers.IO) {
            try {
                StorageScan.duplicates(roots, { !isActive }) { p -> _state.update { it.copy(duplicatesProgress = p) } }
            } catch (_: CancelledError) {
                null
            }
        }
        _state.update { it.copy(duplicates = groups, duplicatesProgress = null) }
    }

    /** Everything for the guided cleanup. Quick results show as soon as they are ready; duplicates arrive later. */
    fun clean(videos: List<MediaFile>) {
        scan?.cancel()
        _state.update { it.copy(clean = null, analyzing = false, duplicates = null, duplicatesProgress = null) }
        scan = viewModelScope.launch {
            measure()
            val report = withContext(Dispatchers.IO) { runCatching { Cleaner.scan(roots, videos) { !isActive } }.getOrNull() } ?: return@launch
            _state.update { it.copy(clean = report, duplicatesProgress = 0f) }
            searchDuplicates()
        }
    }

    /** Trash and free space, which change after each cleanup. */
    suspend fun measure() {
        val (trash, free) = withContext(Dispatchers.IO) {
            runCatching { Trash.list(roots).sumOf { it.size } }.getOrDefault(0L) to runCatching { roots.first().usableSpace }.getOrDefault(0L)
        }
        _state.update { it.copy(trashBytes = trash, freeBytes = free) }
    }

    fun stop() {
        scan?.cancel()
        _state.update { it.copy(analyzing = false, duplicatesProgress = null) }
    }

    /** After deleting, the results are updated without scanning the whole disk again. */
    fun forget(paths: Set<String>) = _state.update { s ->
        s.copy(
            duplicates = s.duplicates?.map { g -> g.copy(files = g.files.filter { it.path !in paths }) }?.filter { it.files.size > 1 },
            report = s.report?.let { r -> r.copy(largest = r.largest.filter { it.path !in paths }) },
            clean = s.clean?.without(paths),
        )
    }
}
