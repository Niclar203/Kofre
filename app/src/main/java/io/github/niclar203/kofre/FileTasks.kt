package io.github.niclar203.kofre

import android.content.Context
import android.os.PowerManager
import io.github.niclar203.kofre.core.PathRefs
import io.github.niclar203.kofre.core.UiText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * The file operation in progress; there is at most one in the whole app. It does not depend on any screen: if the app is
 * closed halfway through a copy, it carries on here, and [FileTaskService] keeps Android from killing it.
 */
object FileTasks {
    class Outcome(val problem: Throwable?, val notice: UiText?)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _current = MutableStateFlow<Operation?>(null)
    val current: StateFlow<Operation?> = _current

    @Volatile
    var cancelRequested = false
        private set

    /** How the last one ended, to report it in a notification if the app is not visible. */
    @Volatile
    var last: Outcome? = null
        private set

    fun cancel() {
        cancelRequested = true
    }

    /**
     * Returns null if another one is already running. [long]: those that may take a while; they get a notification and keep
     * going with the app closed. [action] returns the affected files, so Android's index can be told.
     */
    fun start(
        context: Context, label: Int, long: Boolean, notice: () -> UiText? = { null }, action: suspend (report: (Float) -> Unit) -> List<File>,
    ): Deferred<Result<List<File>>>? {
        if (!_current.compareAndSet(null, Operation(label, 0f))) return null
        cancelRequested = false
        last = null
        val app = context.applicationContext
        if (long) FileTaskService.start(app)
        return scope.async {
            var shown = 0f
            val result = runCatching {
                action { p ->
                    if (p - shown >= 0.01f || p >= 1f) {
                        shown = p
                        _current.value = Operation(label, p)
                    }
                }
            }
            result.onSuccess { files -> runCatching { PathRefs.rescan(app, files) } }
            last = Outcome(result.exceptionOrNull(), runCatching(notice).getOrNull())
            _current.value = null
            result
        }
    }
}

/** Whether any screen of the app is visible. Kept up to date by [App]. */
object AppVisibility {
    @Volatile
    var visible = false
}

/** With the screen off the processor sleeps, and a long copy would stall until the screen came back on. */
internal fun Context.keepAwake(): PowerManager.WakeLock =
    getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Kofre:trabajo").apply {
        setReferenceCounted(false)
        acquire(6 * 60 * 60_000L)
    }
