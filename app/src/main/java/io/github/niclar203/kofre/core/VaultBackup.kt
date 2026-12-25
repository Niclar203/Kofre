package io.github.niclar203.kofre.core

import io.github.niclar203.kofre.R
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypted backup of the private folder in a single file. Without the password not even the names inside can be known.
 *
 * Inside: a header with the salt, then 1 MB blocks encrypted separately with AES-256-GCM. That way a video of several
 * gigabytes never passes through memory whole, and each block is checked before it is used. The block number and the "last"
 * flag are part of the encryption: blocks cannot be reordered nor the end cut off without it being noticed.
 */
object VaultBackup {
    private val MAGIC = "KOFREPRIV01".toByteArray()
    private const val CHUNK = 1024 * 1024
    private const val TAG = 16
    private const val ITERATIONS = 300_000
    private const val HEADER = 11 + 16 + 4 + 7
    const val MIN_PASSWORD = 8

    fun write(items: List<Vault.Item>, out: OutputStream, password: String, isCancelled: () -> Boolean = { false }, onBytes: (Long) -> Unit = {}) {
        val sealed = SealedOutput(out, password)
        val data = DataOutputStream(sealed)
        val buffer = ByteArray(256 * 1024)
        items.forEach { item ->
            val size = item.file.length()
            data.writeBoolean(true)
            data.writeUTF(
                JSONObject().put("nombre", item.name).put("original", item.original.path).put("fecha", item.addedAt)
                    .put("modificado", item.file.lastModified()).put("bytes", size).toString()
            )
            var left = size
            item.file.inputStream().use { input ->
                while (left > 0) {
                    if (isCancelled()) throw CancelledError()
                    val n = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                    if (n < 0) throw UserError(R.string.err_read, item.name)
                    data.write(buffer, 0, n)
                    left -= n
                    onBytes(n.toLong())
                }
            }
        }
        data.writeBoolean(false)
        data.flush()
        sealed.finish()
    }

    /** Returns how many files were recovered. Those already in the folder are skipped, so it can be repeated. */
    fun read(input: InputStream, password: String, vault: Vault, isCancelled: () -> Boolean = { false }, onBytes: (Long) -> Unit = {}): Int {
        try {
            val data = DataInputStream(SealedInput(CountingInput(input, isCancelled, onBytes), password))
            val present = vault.list().map { Triple(it.name, it.file.length(), it.original.path) }.toHashSet()
            var restored = 0
            while (data.readBoolean()) {
                val info = JSONObject(data.readUTF())
                val name = info.getString("nombre")
                val size = info.getLong("bytes")
                if (present.add(Triple(name, size, info.getString("original")))) {
                    vault.receive(name, info.getString("original"), info.getLong("fecha"), info.getLong("modificado"), size, data)
                    restored++
                } else skip(data, size)
            }
            return restored
        } catch (e: EOFException) {
            throw UserError(R.string.err_vault_backup_damaged, cause = e)
        } catch (e: GeneralSecurityException) {
            throw UserError(R.string.err_vault_backup_damaged, cause = e)
        } catch (e: org.json.JSONException) {
            throw UserError(R.string.err_vault_backup_damaged, cause = e)
        }
    }

    private fun skip(input: InputStream, size: Long) {
        val buffer = ByteArray(64 * 1024)
        var left = size
        while (left > 0) {
            val n = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
            if (n < 0) throw EOFException()
            left -= n
        }
    }

    private fun keyOf(password: String, salt: ByteArray, iterations: Int): SecretKey = SecretKeySpec(
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password.toCharArray(), salt, iterations, 256)).encoded, "AES",
    )

    private fun cipher(mode: Int, key: SecretKey, prefix: ByteArray, index: Int, last: Boolean, header: ByteArray): Cipher {
        val nonce = ByteBuffer.allocate(12).put(prefix).putInt(index).put(if (last) 1 else 0).array()
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, key, GCMParameterSpec(TAG * 8, nonce)); updateAAD(header) }
    }

    private class SealedOutput(private val out: OutputStream, password: String) : OutputStream() {
        private val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        private val prefix = ByteArray(7).also { SecureRandom().nextBytes(it) }
        private val header = ByteBuffer.allocate(HEADER).put(MAGIC).put(salt).putInt(ITERATIONS).put(prefix).array()
        private val key = keyOf(password, salt, ITERATIONS)
        private val buffer = ByteArray(CHUNK)
        private var used = 0
        private var index = 0

        init { out.write(header) }

        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

        override fun write(b: ByteArray, off: Int, len: Int) {
            var at = off
            while (at < off + len) {
                // A full block waits: until something more arrives, it is not known whether it was the last.
                if (used == CHUNK) seal(last = false)
                val n = minOf(CHUNK - used, off + len - at)
                b.copyInto(buffer, used, at, at + n)
                used += n
                at += n
            }
        }

        private fun seal(last: Boolean) {
            out.write(cipher(Cipher.ENCRYPT_MODE, key, prefix, index++, last, header).doFinal(buffer, 0, used))
            used = 0
        }

        /** Without this the backup lacks its final block and cannot be opened: it is only called if everything went well. */
        fun finish() {
            seal(last = true)
            out.flush()
        }
    }

    private class SealedInput(private val input: InputStream, password: String) : InputStream() {
        private val header = ByteArray(HEADER)
        private val prefix: ByteArray
        private val key: SecretKey
        private var next: ByteArray
        private var plain = ByteArray(0)
        private var at = 0
        private var index = 0

        init {
            if (fill(header) < HEADER || !header.copyOf(MAGIC.size).contentEquals(MAGIC)) throw UserError(R.string.err_vault_backup_invalid)
            val fields = ByteBuffer.wrap(header, MAGIC.size, HEADER - MAGIC.size)
            val salt = ByteArray(16).also { fields.get(it) }
            val iterations = fields.getInt()
            prefix = ByteArray(7).also { fields.get(it) }
            if (iterations !in 1..5_000_000) throw UserError(R.string.err_vault_backup_invalid)
            key = keyOf(password, salt, iterations)
            next = block()
            try {
                open()
            } catch (e: GeneralSecurityException) {
                // If not even the first block opens, the password is most likely not that one.
                throw UserError(R.string.err_vault_backup_password, cause = e)
            }
        }

        private fun fill(target: ByteArray): Int {
            var n = 0
            while (n < target.size) {
                val read = input.read(target, n, target.size - n)
                if (read < 0) break
                n += read
            }
            return n
        }

        private fun block(): ByteArray = ByteArray(CHUNK + TAG).let { it.copyOf(fill(it)) }

        /** One block is read ahead to know whether the current one is the last. */
        private fun open() {
            val current = next
            next = if (current.size == CHUNK + TAG) block() else ByteArray(0)
            plain = cipher(Cipher.DECRYPT_MODE, key, prefix, index++, next.isEmpty(), header).doFinal(current)
            at = 0
        }

        override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 0xFF }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            while (at == plain.size) {
                if (next.isEmpty()) return -1
                open()
            }
            val n = minOf(len, plain.size - at)
            plain.copyInto(b, off, at, at + n)
            at += n
            return n
        }
    }

    private class CountingInput(private val input: InputStream, private val isCancelled: () -> Boolean, private val onBytes: (Long) -> Unit) : InputStream() {
        override fun read(): Int = input.read().also { if (it >= 0) onBytes(1) }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (isCancelled()) throw CancelledError()
            return input.read(b, off, len).also { if (it > 0) onBytes(it.toLong()) }
        }
    }
}
