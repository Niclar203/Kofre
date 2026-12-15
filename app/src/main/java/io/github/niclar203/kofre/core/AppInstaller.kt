package io.github.niclar203.kofre.core

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import io.github.niclar203.kofre.R
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipFile

/**
 * Installs apps from an .apk or from multi-part bundles (.apks, .xapk, .apkm) with Android's installer.
 * The app only prepares the installation: the user confirms each one in the system dialog.
 */
object AppInstaller {
    val extensions = setOf("apk", "apks", "xapk", "apkm")

    /** Broadcast Android sends when it finishes or needs the user to confirm. */
    const val ACTION_RESULT = "io.github.niclar203.kofre.INSTALACION"

    private val processors = setOf("arm64_v8a", "armeabi_v7a", "armeabi", "x86", "x86_64", "mips", "mips64")

    fun isInstallable(name: String): Boolean = MediaTypes.extension(name) in extensions

    /** Android asks once to allow this app to install others ("Install unknown apps"). */
    fun allowed(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun permissionIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

    /** [parts]: the parts of the bundle that get installed. [hasObb]: it includes game data (.obb), which Android does not let it copy. */
    data class Contents(val parts: List<String>, val hasObb: Boolean)

    /**
     * Of what is inside a bundle, the parts that work on this phone: all of them, except those made for processors it does not
     * have ("split_config.x86.apk" on an ARM phone, for example). [abis]: the phone's processors.
     */
    fun choose(entries: List<String>, abis: List<String>): Contents {
        val mine = abis.map { it.replace('-', '_').lowercase(Locale.ROOT) }.toSet()
        val parts = entries.filter { it.lowercase(Locale.ROOT).endsWith(".apk") && !it.endsWith("/") }.filter { entry ->
            // "split_config.arm64_v8a.apk" and "config.arm64_v8a.apk" are a processor's part; "base.apk" is not.
            val config = entry.substringAfterLast('/').dropLast(".apk".length).substringAfterLast("config.").lowercase(Locale.ROOT)
            config !in processors || config in mine
        }
        return Contents(parts, entries.any { it.lowercase(Locale.ROOT).endsWith(".obb") })
    }

    /**
     * Prepares the installation of [file] and hands it to Android, which will answer with [ACTION_RESULT]. Reads and copies the
     * file: off the main thread.
     */
    fun install(context: Context, file: File): Contents {
        val installer = context.packageManager.packageInstaller
        val id = installer.createSession(PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL))
        val session = installer.openSession(id)
        try {
            val contents = if (MediaTypes.extension(file.name) == "apk") {
                write(session, "base.apk", file.length()) { file.inputStream() }
                Contents(listOf(file.name), hasObb = false)
            } else ZipFile(file).use { zip ->
                val found = choose(zip.entries().toList().map { it.name }, Build.SUPPORTED_ABIS.toList())
                if (found.parts.isEmpty()) throw UserError(R.string.install_empty)
                found.parts.forEachIndexed { i, name ->
                    val entry = zip.getEntry(name)
                    write(session, "$i-${name.substringAfterLast('/')}", entry.size) { zip.getInputStream(entry) }
                }
                found
            }
            val answer = Intent(ACTION_RESULT).setPackage(context.packageName)
            // Mutable: Android adds the result to it.
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            session.commit(PendingIntent.getBroadcast(context, id, answer, flags).intentSender)
            session.close()
            return contents
        } catch (e: Exception) {
            runCatching { session.abandon() }
            throw e as? UserError ?: UserError(R.string.install_bad, cause = e)
        }
    }

    private fun write(session: PackageInstaller.Session, name: String, size: Long, open: () -> InputStream) {
        open().use { input ->
            session.openWrite(name, 0, size).use { output ->
                input.copyTo(output, 1 shl 16)
                session.fsync(output)
            }
        }
    }

    sealed interface Result {
        /** The system dialog where the user accepts must be shown. */
        class Confirm(val intent: Intent) : Result
        object Done : Result
        class Failed(val text: UiText) : Result
    }

    fun result(intent: Intent): Result {
        @Suppress("DEPRECATION")
        val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        return when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                if (confirm != null) Result.Confirm(confirm) else Result.Failed(UiText.Res(R.string.install_failed))
            PackageInstaller.STATUS_SUCCESS -> Result.Done
            PackageInstaller.STATUS_FAILURE_ABORTED -> Result.Failed(UiText.Res(R.string.install_cancelled))
            PackageInstaller.STATUS_FAILURE_CONFLICT -> Result.Failed(UiText.Res(R.string.install_conflict))
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> Result.Failed(UiText.Res(R.string.install_incompatible))
            PackageInstaller.STATUS_FAILURE_STORAGE -> Result.Failed(UiText.Res(R.string.install_storage))
            PackageInstaller.STATUS_FAILURE_BLOCKED -> Result.Failed(UiText.Res(R.string.install_blocked))
            else -> Result.Failed(UiText.Res(R.string.install_failed))
        }
    }
}
