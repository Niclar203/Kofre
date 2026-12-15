package io.github.niclar203.kofre.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Where each video was left, how long it is and when it was last watched. */
data class Progress(val positionMs: Long, val durationMs: Long, val watchedAt: Long) {
    val fraction: Float get() = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/** [keep] decides whether a point is worth remembering, by position and duration. */
class WatchHistory private constructor(context: Context, name: String, private val keep: (Long, Long) -> Boolean) {
    private val store = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(store.all.mapNotNull { (path, raw) -> parse(raw)?.let { path to it } }.toMap())
    val state: StateFlow<Map<String, Progress>> = _state

    fun position(path: String): Long = _state.value[path]?.positionMs ?: 0

    @Synchronized
    fun save(path: String, positionMs: Long, durationMs: Long, now: Long = System.currentTimeMillis()) {
        if (!keep(positionMs, durationMs)) return remove(path)
        val next = _state.value + (path to Progress(positionMs, durationMs, now))
        val extra = if (next.size > MAX) next.entries.sortedBy { it.value.watchedAt }.take(next.size - MAX).map { it.key } else emptyList()
        _state.value = next - extra.toSet()
        store.edit().apply {
            putString(path, format(Progress(positionMs, durationMs, now)))
            extra.forEach(::remove)
        }.apply()
    }

    @Synchronized
    fun remove(path: String) {
        if (path !in _state.value) return
        _state.value = _state.value - path
        store.edit().remove(path).apply()
    }

    @Synchronized
    fun clear() {
        _state.value = emptyMap()
        store.edit().clear().apply()
    }

    @Synchronized
    fun onMoved(old: String, new: String) {
        val moved = _state.value.filterKeys { Collections.rebase(it, old, new) != it }
        if (moved.isEmpty()) return
        val edit = store.edit()
        var next = _state.value - moved.keys
        moved.forEach { (path, p) ->
            val target = Collections.rebase(path, old, new)
            next = next + (target to p)
            edit.remove(path).putString(target, format(p))
        }
        _state.value = next
        edit.apply()
    }

    /** Adds what a backup holds. If a video is in both places, the most recently watched wins. */
    @Synchronized
    fun merge(other: Map<String, Progress>) {
        val newer = other.filter { (path, p) -> p.watchedAt > (_state.value[path]?.watchedAt ?: -1) }
        val next = (_state.value + newer).entries.sortedByDescending { it.value.watchedAt }.take(MAX).associate { it.key to it.value }
        _state.value = next
        store.edit().clear().apply { next.forEach { (path, p) -> putString(path, format(p)) } }.apply()
    }

    companion object {
        private const val MAX = 500

        @Volatile
        private var instance: WatchHistory? = null

        fun get(context: Context): WatchHistory = instance ?: synchronized(this) {
            instance ?: WatchHistory(context.applicationContext ?: context, "posiciones", ::shouldResume).also { instance = it }
        }

        @Volatile
        private var audioInstance: WatchHistory? = null

        /** The same for audiobooks, shows and long recordings. */
        fun audio(context: Context): WatchHistory = audioInstance ?: synchronized(this) {
            audioInstance ?: WatchHistory(context.applicationContext ?: context, "posiciones_audio", ::shouldResumeAudio).also { audioInstance = it }
        }

        /** A song always starts from the beginning. In a ten-hour audiobook, the end is the last few seconds, not a percentage. */
        fun shouldResumeAudio(positionMs: Long, durationMs: Long): Boolean =
            durationMs >= 10 * 60_000 && positionMs > 15_000 && positionMs < durationMs - 30_000

        internal fun format(p: Progress) = "${p.positionMs};${p.durationMs};${p.watchedAt}"

        /** Saved as "position;duration;date". */
        internal fun parse(raw: Any?): Progress? =
            (raw as? String)?.split(';')?.mapNotNull { it.toLongOrNull() }?.takeIf { it.size == 3 }?.let { Progress(it[0], it[1], it[2]) }

        /** The first few seconds and the end credits are not worth remembering. */
        fun shouldResume(positionMs: Long, durationMs: Long): Boolean =
            durationMs > 60_000 && positionMs > 10_000 && positionMs < durationMs * 95 / 100
    }
}
