package io.github.niclar203.kofre.core

import android.content.Context
import android.media.MediaScannerConnection
import java.io.File

/** Everything that remembers paths finds out here when a file moves. */
object PathRefs {
    fun moved(context: Context, old: File, new: File) {
        Collections.get(context).onMoved(old.path, new.path)
        WatchHistory.get(context).onMoved(old.path, new.path)
        WatchHistory.audio(context).onMoved(old.path, new.path)
        val settings = Settings.get(context)
        if (settings.value.hiddenFolders.isNotEmpty()) {
            settings.update { s -> s.copy(hiddenFolders = s.hiddenFolders.map { Collections.rebase(it, old.path, new.path) }.toSet()) }
        }
    }

    /** Tells Android's index. A folder is scanned with everything it contains. */
    fun rescan(context: Context, files: List<File>) {
        val all = files.flatMap { f -> if (f.isDirectory) f.tree().filter { it.isFile }.take(5_000).toList() + f else listOf(f) }
            .filter { !Trash.contains(it) }.map { it.path }.distinct()
        if (all.isNotEmpty()) MediaScannerConnection.scanFile(context.applicationContext, all.toTypedArray(), null, null)
    }
}
