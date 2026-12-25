package io.github.niclar203.kofre

import android.util.AtomicFile
import io.github.niclar203.kofre.core.Collections
import io.github.niclar203.kofre.core.Settings
import io.github.niclar203.kofre.core.Vault
import io.github.niclar203.kofre.core.WatchHistory
import java.io.File

/*
 * The app keeps a single live copy of the settings, playlists, history and private folder. Each test needs to start from
 * scratch, so those copies are forgotten here from the inside. It lives in the tests so the app carries nothing that is only
 * for them.
 */

private fun forget(type: Class<*>, vararg fields: String) = fields.forEach { field ->
    type.getDeclaredField(field).apply { isAccessible = true }.set(null, null)
}

internal fun Settings.Companion.reset() = forget(Settings::class.java, "instance")
internal fun Collections.Companion.reset() = forget(Collections::class.java, "instance")
internal fun Vault.Companion.reset() = forget(Vault::class.java, "instance")
internal fun WatchHistory.Companion.reset() = forget(WatchHistory::class.java, "instance", "audioInstance")

/** Playlists saved in [file], separate from the app's own. */
internal fun Collections.Companion.forTest(file: File): Collections =
    Collections::class.java.getDeclaredConstructor(AtomicFile::class.java).apply { isAccessible = true }.newInstance(AtomicFile(file))
