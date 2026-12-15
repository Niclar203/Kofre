package io.github.niclar203.kofre.core

import android.content.Context
import android.os.SystemClock
import android.util.Base64
import io.github.niclar203.kofre.R
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Private folder. Files are kept in the app's internal storage, which no other app nor the gallery
 * can enter, and they are only shown after the PIN or the fingerprint.
 *
 * When the app is uninstalled Android deletes that storage: the interface warns about it before it is used.
 */
class Vault private constructor(private val context: Context) {
    data class Item(val id: String, val file: File, val original: File, val addedAt: Long) {
        val name: String get() = file.name
        val kind: MediaKind get() = MediaTypes.kindOf(file)
    }

    private val dir = File(context.filesDir, "privado")
    private val prefs = context.getSharedPreferences("privado", Context.MODE_PRIVATE)

    // region PIN

    val hasPin: Boolean get() = prefs.contains("huella_pin")
    var biometrics: Boolean
        get() = prefs.getBoolean("biometria", false)
        set(v) = prefs.edit().putBoolean("biometria", v).apply()

    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit().putString("sal", encode(salt)).putString("huella_pin", encode(hash(pin, salt)))
            .remove("fallos").remove("bloqueo").commit()
    }

    /** Milliseconds left before another attempt is allowed. */
    fun lockedFor(now: Long = System.currentTimeMillis()): Long {
        val until = prefs.getLong("bloqueo", 0)
        // If someone moves the clock forward and back, the wait never goes over the maximum.
        return (until - now).coerceIn(0, MAX_WAIT)
    }

    fun check(pin: String, now: Long = System.currentTimeMillis()): Boolean {
        if (lockedFor(now) > 0) return false
        val salt = decode(prefs.getString("sal", null) ?: return false)
        val saved = decode(prefs.getString("huella_pin", null) ?: return false)
        if (MessageDigest.isEqual(saved, hash(pin, salt))) {
            prefs.edit().remove("fallos").remove("bloqueo").apply()
            return true
        }
        val failures = prefs.getInt("fallos", 0) + 1
        val edit = prefs.edit().putInt("fallos", failures)
        if (failures >= FREE_TRIES) edit.putLong("bloqueo", now + minOf(MAX_WAIT, 30_000L shl (failures - FREE_TRIES).coerceAtMost(6)))
        edit.commit()
        return false
    }

    private fun hash(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(PBEKeySpec(pin.toCharArray(), salt, 60_000, 256)).encoded

    private fun encode(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun decode(s: String) = Base64.decode(s, Base64.NO_WRAP)

    // endregion
    // region Content (blocking)

    fun list(): List<Item> = dir.listFiles().orEmpty().filter { it.isDirectory }.mapNotNull { holder ->
        val file = holder.listFiles()?.firstOrNull { it.name != INFO && !it.name.endsWith(PARTIAL) } ?: return@mapNotNull null
        val json = runCatching { JSONObject(File(holder, INFO).readText()) }.getOrNull()
        Item(
            holder.name, file, File(json?.optString("original")?.takeIf { it.isNotEmpty() } ?: "/storage/emulated/0/Download/${file.name}"),
            json?.optLong("fecha") ?: holder.lastModified(),
        )
    }.sortedByDescending { it.addedAt }

    /** Copies, checks, and only then removes the original (not to the trash: it would be in plain view there). */
    fun add(source: File, isCancelled: () -> Boolean = { false }, onBytes: (Long) -> Unit = {}): Item {
        if (!source.isFile) throw UserError(R.string.err_vault_files_only)
        if (context.filesDir.usableSpace < source.length() + MIN_FREE) throw UserError(R.string.err_no_space)
        val id = UUID.randomUUID().toString()
        val holder = File(dir, id)
        if (!holder.mkdirs()) throw UserError(R.string.err_vault_add, source.name)
        val target = File(holder, source.name)
        try {
            File(holder, INFO).writeText(JSONObject().put("original", source.path).put("fecha", System.currentTimeMillis()).toString())
            val partial = File(holder, source.name + PARTIAL)
            transfer(source, partial, isCancelled, onBytes)
            if (!partial.renameTo(target)) throw UserError(R.string.err_vault_add, source.name)
            target.setLastModified(source.lastModified())
        } catch (e: Exception) {
            holder.deleteRecursively()
            throw e
        }
        if (!source.delete()) {
            // Never leave two copies: if the original cannot be removed, it is not private.
            holder.deleteRecursively()
            throw UserError(R.string.err_vault_add, source.name)
        }
        return Item(id, target, source, System.currentTimeMillis())
    }

    /** Receives [size] bytes from an encrypted backup. It does not appear in the folder until all of them arrive. */
    internal fun receive(name: String, original: String, addedAt: Long, modified: Long, size: Long, input: java.io.InputStream) {
        val clean = name.substringAfterLast('/')
        if (clean.isBlank() || clean == ".." || clean == INFO || clean.endsWith(PARTIAL) || size < 0) throw UserError(R.string.err_vault_backup_damaged)
        if (context.filesDir.usableSpace < size + MIN_FREE) throw UserError(R.string.err_no_space)
        val holder = File(dir, UUID.randomUUID().toString())
        if (!holder.mkdirs()) throw UserError(R.string.err_vault_add, clean)
        try {
            File(holder, INFO).writeText(JSONObject().put("original", original).put("fecha", addedAt).toString())
            val partial = File(holder, clean + PARTIAL)
            java.io.FileOutputStream(partial).use { output ->
                val buffer = ByteArray(256 * 1024)
                var left = size
                while (left > 0) {
                    val n = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                    if (n < 0) throw java.io.EOFException()
                    output.write(buffer, 0, n)
                    left -= n
                }
                output.fd.sync()
            }
            val target = File(holder, clean)
            if (!partial.renameTo(target)) throw UserError(R.string.err_vault_add, clean)
            target.setLastModified(modified)
        } catch (e: Exception) {
            holder.deleteRecursively()
            throw e
        }
    }

    /** Puts it back in its original folder, or in Downloads if it can no longer be written there. */
    fun restore(item: Item, fallback: File, isCancelled: () -> Boolean = { false }, onBytes: (Long) -> Unit = {}): File {
        val wanted = item.original.parentFile
        val folder = if (wanted != null && (wanted.isDirectory || wanted.mkdirs()) && wanted.canWrite()) wanted else fallback.apply { mkdirs() }
        if (folder.usableSpace in 1 until item.file.length() + MIN_FREE) throw UserError(R.string.err_no_space)
        val target = FileOps.uniqueTarget(folder, item.name)
        try {
            transfer(item.file, target, isCancelled, onBytes)
        } catch (e: Exception) {
            target.delete()
            throw if (e is UserError) e else UserError(R.string.err_restore, item.name, cause = e)
        }
        target.setLastModified(item.file.lastModified())
        item.file.parentFile?.deleteRecursively()
        return target
    }

    fun delete(item: Item) {
        if (item.file.parentFile?.deleteRecursively() != true) throw UserError(R.string.err_delete, item.name)
    }

    private fun transfer(from: File, to: File, isCancelled: () -> Boolean, onBytes: (Long) -> Unit) {
        from.inputStream().use { input ->
            java.io.FileOutputStream(to).use { output ->
                val buffer = ByteArray(256 * 1024)
                while (true) {
                    if (isCancelled()) throw CancelledError()
                    val n = input.read(buffer)
                    if (n < 0) break
                    output.write(buffer, 0, n)
                    onBytes(n.toLong())
                }
                // Makes sure it is on disk before deleting the original, in case the phone turns off.
                output.fd.sync()
            }
        }
        if (to.length() != from.length()) throw UserError(R.string.err_vault_add, from.name)
    }

    // endregion

    companion object {
        private const val INFO = ".datos.json"
        private const val PARTIAL = ".parcial"
        private const val FREE_TRIES = 5
        private const val MAX_WAIT = 30 * 60_000L
        private const val MIN_FREE = 20L * 1024 * 1024
        const val MIN_PIN = 4

        @Volatile
        private var instance: Vault? = null

        fun get(context: Context): Vault = instance ?: synchronized(this) { instance ?: Vault(context.applicationContext ?: context).also { instance = it } }

        fun owns(context: Context, path: String) = path.startsWith(File(context.filesDir, "privado").path + "/")
    }
}

/** The folder locks itself as soon as the app is no longer visible. */
object VaultSession {
    @Volatile
    var unlocked = false
        private set

    /** Asking for the fingerprint or picking a file takes the app off screen for a moment: it must not lock the folder. */
    private var graceUntil = 0L

    fun unlock() { unlocked = true }
    fun lock() { unlocked = false }
    fun allowBriefExit() { graceUntil = SystemClock.elapsedRealtime() + 60_000 }
    fun onAppHidden() {
        if (SystemClock.elapsedRealtime() > graceUntil) lock()
        graceUntil = 0
    }
}
