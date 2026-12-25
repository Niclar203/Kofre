package io.github.niclar203.kofre.core

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Saves on the phone why the app closed. Nothing is sent: the user decides whether to share the report. It includes no
 * user file names beyond whatever the error itself carries.
 */
object CrashLog {
    private const val MAX = 15

    private fun dir(context: Context) = File(context.filesDir, "errores").apply { mkdirs() }

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                write(app, "cierre", "Hilo: ${thread.name}\n\n$trace")
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** Crashes in VLC or FFmpeg and freezes do not go through Java: Android 11+ reports them afterwards. */
    fun collectSystemReports(context: Context) {
        if (Build.VERSION.SDK_INT < 30) return
        val prefs = context.getSharedPreferences("informes", Context.MODE_PRIVATE)
        val last = prefs.getLong("ultimo", 0)
        val exits = runCatching {
            context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 10)
        }.getOrDefault(emptyList()).filter { it.timestamp > last }
        exits.forEach { exit ->
            val kind = when (exit.reason) {
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "nativo"
                ApplicationExitInfo.REASON_ANR -> "bloqueo"
                ApplicationExitInfo.REASON_LOW_MEMORY -> if (exit.importance <= 125) "memoria" else return@forEach
                else -> return@forEach
            }
            val trace = if (exit.reason == ApplicationExitInfo.REASON_ANR) {
                runCatching { exit.traceInputStream?.bufferedReader()?.use { it.readText().take(40_000) } }.getOrNull().orEmpty()
            } else ""
            write(context, kind, "${exit.description}\n\n$trace", exit.timestamp)
        }
        exits.maxOfOrNull { it.timestamp }?.let { prefs.edit().putLong("ultimo", it).apply() }
    }

    private fun write(context: Context, kind: String, detail: String, at: Long = System.currentTimeMillis()) {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date(at))
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
        File(dir(context), "$stamp-$kind.txt").writeText(
            "Kofre $version\nFecha: $stamp\nTipo: $kind\nTeléfono: ${Build.MANUFACTURER} ${Build.MODEL}\n" +
                "Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\nProcesador: ${Build.SUPPORTED_ABIS.joinToString()}\n\n$detail\n"
        )
        list(context).drop(MAX).forEach { it.delete() }
    }

    fun list(context: Context): List<File> = dir(context).listFiles().orEmpty().sortedByDescending { it.name }

    /** Reports the user has not seen yet. */
    fun unseen(context: Context): Int {
        val seen = context.getSharedPreferences("informes", Context.MODE_PRIVATE).getString("visto", "").orEmpty()
        return list(context).count { it.name > seen }
    }

    fun markSeen(context: Context) {
        val newest = list(context).firstOrNull()?.name ?: return
        context.getSharedPreferences("informes", Context.MODE_PRIVATE).edit().putString("visto", newest).apply()
    }

    fun clear(context: Context) = list(context).forEach { it.delete() }
}
