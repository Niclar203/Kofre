package io.github.niclar203.kofre.core

import io.github.niclar203.kofre.R
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.zip.CRC32
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-protected RAR. libarchive can decompress them but not decrypt them: here they are decrypted on the fly and libarchive
 * is handed the same RAR without a password and in a single part, writing nothing to the phone. It works for modern RAR (RAR5,
 * AES-256) and for WinRAR 2.9 onwards (RAR4, AES-128); earlier ones used a custom cipher nobody uses any more.
 */
internal object RarCrypt {
    private val RAR5 = byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00)
    private val RAR4 = RAR5.copyOf(6) + 0

    /** 5, 4, or 0 if it is not a RAR. It looks inside: the extension may be something else, like ".cbr". */
    fun version(file: File): Int = runCatching {
        val start = ByteArray(8)
        val read = file.inputStream().use { it.read(start) }
        when {
            read == 8 && start.contentEquals(RAR5) -> 5
            read >= 7 && start.copyOf(7).contentEquals(RAR4) -> 4
            else -> 0
        }
    }.getOrDefault(0)

    /** Whether a password is needed. Only reads the file list of the first part, until it finds an encrypted one. */
    fun isLocked(parts: List<File>): Boolean = when (version(parts.first())) {
        5 -> Volumes(parts.take(1)).use { Rar5(it, null).scan(onlyFirstLocked = true) }
        4 -> Volumes(parts.take(1)).use { Rar4(it, null).scan(onlyFirstLocked = true) }
        else -> false
    }

    /** Null if it is not a RAR or has nothing encrypted. Fails if the password is wrong and that can already be told. */
    fun open(parts: List<File>, password: String, listing: Boolean = false): PlainRar? {
        val version = version(parts.first())
        if (version == 0) return null
        val volumes = Volumes(parts)
        try {
            val reader = if (version == 5) Rar5(volumes, password) else Rar4(volumes, password)
            if (reader.scan(onlyFirstLocked = false)) return PlainRar(volumes, reader, listing)
        } catch (e: Throwable) {
            volumes.close()
            throw e
        }
        volumes.close()
        return null
    }

    fun damaged(): Nothing = throw UserError(R.string.err_archive_damaged)
    fun wrongPassword(): Nothing = throw UserError(R.string.err_archive_wrong_password)

    fun crc(data: ByteArray, from: Int = 0, to: Int = data.size): Long = CRC32().apply { update(data, from, to - from) }.value

    fun cipher(key: ByteArray, iv: ByteArray): Cipher =
        Cipher.getInstance("AES/CBC/NoPadding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv)) }

    /** The parts of a RAR, opened as they are needed. */
    class Volumes(val parts: List<File>) : Closeable {
        private var open: RandomAccessFile? = null
        private var index = -1

        private fun at(part: Int): RandomAccessFile {
            open?.takeIf { index == part }?.let { return it }
            close()
            return RandomAccessFile(parts[part], "r").also { open = it; index = part }
        }

        fun length(part: Int) = at(part).length()

        /** Null if the file ends sooner. */
        fun read(part: Int, offset: Long, size: Int): ByteArray? {
            val file = at(part)
            if (size < 0 || offset < 0 || offset + size > file.length()) return null
            return ByteArray(size).also { file.seek(offset); file.readFully(it) }
        }

        fun readInto(part: Int, offset: Long, target: ByteArray, at: Int, size: Int) {
            val file = at(part)
            if (offset + size > file.length()) damaged()
            file.seek(offset)
            file.readFully(target, at, size)
        }

        override fun close() {
            open?.close()
            open = null
            index = -1
        }
    }

    class Range(val part: Int, val offset: Long, val size: Long)

    class Keys(val key: ByteArray, val iv: ByteArray)

    /** A file in the RAR. If it was split across several parts, [ranges] holds all the pieces in order. */
    abstract class Packed {
        val ranges = ArrayList<Range>()
        var keys: Keys? = null
        val total: Long get() = ranges.sumOf { it.size }

        /** Header with no trace of encryption, for [size] bytes of content. */
        abstract fun header(size: Long): ByteArray

        /** Real size of the content: encryption pads it to a multiple of 16 and that padding must not reach libarchive. */
        abstract fun exactSize(peek: (Long, Int) -> ByteArray): Long

        /** Whether what was extracted is what was stored. Only when libarchive cannot check it by itself. */
        open fun matches(crc: Long): Boolean = true
    }

    abstract class Reader(protected val volumes: Volumes) {
        val files = ArrayList<Packed>()
        abstract fun start(): ByteArray
        abstract fun end(): ByteArray
        /** Fills [files]. Returns whether anything is encrypted; with [onlyFirstLocked], stops as soon as it knows. */
        abstract fun scan(onlyFirstLocked: Boolean): Boolean
    }

    private fun Int.roundUp() = (this + 15) and 15.inv()

    // ── RAR5 ─────────────────────────────────────────────────────────────────────────────────────────────────────────────

    /** Variable-length numbers: 7 bits per byte, and the eighth says whether more follow. */
    private class Cursor(val data: ByteArray, var at: Int = 0, val end: Int = data.size) {
        fun vint(): Long {
            var value = 0L
            for (shift in 0..63 step 7) {
                if (at >= end) damaged()
                val b = data[at++].toInt()
                value = value or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return value
            }
            damaged()
        }
        fun bytes(n: Int): ByteArray {
            if (n < 0 || n > end - at) damaged()
            return data.copyOfRange(at, at + n).also { at += n }
        }
        fun size(): Int = vint().let { if (it !in 0..(end - at).toLong()) damaged() else it.toInt() }
    }

    private fun ByteArrayOutputStream.vint(value: Long) = apply {
        var rest = value
        while (rest ushr 7 != 0L) { write((rest and 0x7F or 0x80).toInt()); rest = rest ushr 7 }
        write(rest.toInt())
    }

    private fun le32(value: Long) = ByteArray(4) { (value ushr (8 * it)).toByte() }

    /** What comes out of the password: the key, another one to check what is extracted, and 8 bytes to tell whether it is right. */
    private class Derived(val key: ByteArray, val hashKey: ByteArray, val check: ByteArray)

    private class Rar5(volumes: Volumes, private val password: String?) : Reader(volumes) {
        private var mainFlags = 0L
        private val derived = HashMap<String, Derived>()

        private fun derive(salt: ByteArray, log2: Int): Derived {
            if (log2 > 24) throw UserError(R.string.err_archive_unsupported)
            return derived.getOrPut(salt.joinToString(",") + "/$log2") {
                // PBKDF2 with HMAC-SHA256; the other two keys are 16 and 32 more rounds of the same.
                val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(password!!.take(127).toByteArray(), "HmacSHA256")) }
                var u = mac.doFinal(salt + byteArrayOf(0, 0, 0, 1))
                val sum = u.copyOf()
                fun rounds(n: Int) = repeat(n) { u = mac.doFinal(u); for (i in sum.indices) sum[i] = (sum[i].toInt() xor u[i].toInt()).toByte() }
                rounds((1 shl log2) - 1)
                val key = sum.copyOf()
                rounds(16)
                val hashKey = sum.copyOf()
                rounds(16)
                val check = ByteArray(8)
                for (i in sum.indices) check[i % 8] = (check[i % 8].toInt() xor sum[i].toInt()).toByte()
                Derived(key, hashKey, check)
            }
        }

        private inner class Block(val type: Long, val flags: Long, val data: Long, val body: ByteArray, val extra: ByteArray, val next: Long)

        /** Null on reaching the end of the file. */
        private fun block(part: Int, offset: Long, key: ByteArray?): Block? {
            var at = offset
            val raw: ByteArray
            if (key == null) {
                val room = volumes.length(part) - at
                if (room < 7) return null
                val head = volumes.read(part, at, 7)!!
                val c = Cursor(head, 4)
                val size = c.vint()
                if (size > 2 * 1024 * 1024) damaged()
                raw = volumes.read(part, at, c.at + size.toInt()) ?: damaged()
                at += raw.size
            } else {
                if (volumes.length(part) - at < 32) return null
                val cipher = cipher(key, volumes.read(part, at, 16)!!)
                at += 16
                val first = cipher.update(volumes.read(part, at, 16)!!)
                // With a wrong key the bytes come out random: the size could be anything.
                val c = Cursor(first, 4)
                val size = runCatching { c.vint() }.getOrDefault(Long.MAX_VALUE)
                if (size > 2 * 1024 * 1024) wrongPassword()
                val full = c.at + size.toInt()
                val rest = full.roundUp() - 16
                val more = if (rest > 0) cipher.update(volumes.read(part, at + 16, rest) ?: wrongPassword()) else ByteArray(0)
                raw = (first + more).copyOf(full)
                at += full.roundUp()
            }
            if (crc(raw, 4) != Cursor4.u32(raw, 0)) if (key == null) damaged() else wrongPassword()
            val c = Cursor(raw, 4)
            c.vint()
            val type = c.vint()
            val flags = c.vint()
            val extraSize = if (flags and 1 != 0L) c.size() else 0
            val data = if (flags and 2 != 0L) c.vint() else 0
            if (data < 0 || extraSize > raw.size - c.at) damaged()
            return Block(type, flags, data, raw.copyOfRange(c.at, raw.size - extraSize), raw.copyOfRange(raw.size - extraSize, raw.size), at)
        }

        override fun scan(onlyFirstLocked: Boolean): Boolean {
            var locked = false
            var open: File5? = null
            for (part in volumes.parts.indices) {
                var at = RAR5.size.toLong()
                if (volumes.read(part, 0, RAR5.size)?.contentEquals(RAR5) != true) damaged()
                var headerKey: ByteArray? = null
                while (true) {
                    val b = block(part, at, headerKey) ?: break
                    val dataAt = b.next
                    at = b.next + b.data
                    when (b.type) {
                        1L -> if (part == 0) mainFlags = Cursor(b.body).vint()
                        4L -> {
                            if (onlyFirstLocked) return true
                            locked = true
                            val c = Cursor(b.body)
                            if (c.vint() != 0L) throw UserError(R.string.err_archive_unsupported)
                            val hasCheck = c.vint() and 1 != 0L
                            val log2 = c.bytes(1)[0].toInt() and 0xFF
                            val keys = derive(c.bytes(16), log2)
                            if (hasCheck && !c.bytes(8).contentEquals(keys.check)) wrongPassword()
                            headerKey = keys.key
                        }
                        2L -> {
                            val record = encryption(b.extra)
                            if (record != null) { locked = true; if (onlyFirstLocked) return true }
                            if (at > volumes.length(part)) damaged()
                            val before = b.flags and 0x08 != 0L
                            val file = if (before) open ?: damaged() else File5(b.flags, b.body, b.data > 0 || b.flags and 2 != 0L).also { f ->
                                files += f
                                if (record != null) f.keys = Keys(checked(record).key, record.iv)
                            }
                            file.ranges += Range(part, dataAt, b.data)
                            file.last(b.body, b.extra, record)
                            open = file.takeIf { b.flags and 0x10 != 0L }
                        }
                        5L -> break
                    }
                }
            }
            if (open != null && !onlyFirstLocked) damaged()
            return locked
        }

        private inner class Encryption(val tweaked: Boolean, val log2: Int, val salt: ByteArray, val iv: ByteArray, val check: ByteArray?)

        private fun records(extra: ByteArray): List<Pair<Long, ByteArray>> {
            val c = Cursor(extra)
            val found = ArrayList<Pair<Long, ByteArray>>()
            while (c.at < extra.size) {
                val whole = c.bytes(c.size())
                found += Cursor(whole).vint() to whole
            }
            return found
        }

        private fun encryption(extra: ByteArray): Encryption? = records(extra).firstOrNull { it.first == 1L }?.let { (_, data) ->
            val c = Cursor(data)
            c.vint()
            if (c.vint() != 0L) throw UserError(R.string.err_archive_unsupported)
            val flags = c.vint()
            val log2 = c.bytes(1)[0].toInt() and 0xFF
            Encryption(flags and 2 != 0L, log2, c.bytes(16), c.bytes(16), if (flags and 1 != 0L) c.bytes(8) else null)
        }

        private fun checked(e: Encryption): Derived = derive(e.salt, e.log2).also { if (e.check != null && !e.check.contentEquals(it.check)) wrongPassword() }

        private inner class File5(val flags: Long, body: ByteArray, val hasData: Boolean) : Packed() {
            private val fields = Fields(body)
            private var crc: Long? = null
            private var extra = ByteArray(0)
            private var hashKey: ByteArray? = null

            /** The valid checksum is the one in the last part. */
            fun last(body: ByteArray, extraArea: ByteArray, record: Encryption?) {
                crc = Fields(body).crc
                hashKey = if (record?.tweaked == true) derive(record.salt, record.log2).hashKey else null
                // Drop the encryption record. Checksums mixed with the key would not make sense to libarchive either.
                val kept = records(extraArea).filter { (type, _) -> type != 1L && !(type == 2L && hashKey != null) }
                extra = ByteArrayOutputStream().apply { kept.forEach { (_, data) -> vint(data.size.toLong()); write(data) } }.toByteArray()
            }

            override fun header(size: Long): ByteArray {
                val keep = (flags and 0x64) or (if (extra.isEmpty()) 0 else 1) or (if (hasData) 2 else 0)
                return build(2, keep, if (hasData) size else null, fields.write(crc.takeIf { hashKey == null }), extra)
            }

            override fun exactSize(peek: (Long, Int) -> ByteArray): Long {
                val whole = total / 16 * 16
                if (fields.method == 0L) return minOf(fields.unpacked, whole)
                // The content comes in blocks that state their size: jump from one to the next until the last.
                var at = 0L
                while (at + 3 <= whole) {
                    val head = peek(at, minOf(5L, whole - at).toInt())
                    val count = (head[0].toInt() shr 3 and 3) + 1
                    if (count == 4 || head.size < 2 + count) break
                    var size = 0L
                    var sum = 0x5A xor head[0].toInt()
                    for (i in 0 until count) { size = size or ((head[2 + i].toLong() and 0xFF) shl (8 * i)); sum = sum xor head[2 + i].toInt() }
                    if (sum and 0xFF != head[1].toInt() and 0xFF) break
                    at += 2 + count + size
                    if (head[0].toInt() and 0x40 != 0) return if (at in whole - 15..whole) at else wrongPassword()
                }
                if (fields.unpacked == 0L) return whole
                wrongPassword()
            }

            override fun matches(crc: Long): Boolean {
                val key = hashKey ?: return true
                val expected = this.crc ?: return true
                val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(le32(crc))
                var mixed = 0L
                for (i in mac.indices) mixed = mixed xor ((mac[i].toLong() and 0xFF) shl (8 * (i and 3)))
                return mixed == expected
            }
        }

        /** What belongs to one file: split out only so the checksum can be removed or changed. */
        private class Fields(body: ByteArray) {
            val flags: Long
            val unpacked: Long
            private val attributes: Long
            private val modified: ByteArray
            val crc: Long?
            private val rest: ByteArray
            val method: Long

            init {
                val c = Cursor(body)
                flags = c.vint()
                unpacked = c.vint()
                attributes = c.vint()
                modified = if (flags and 2 != 0L) c.bytes(4) else ByteArray(0)
                crc = if (flags and 4 != 0L) Cursor4.u32(c.bytes(4), 0) else null
                rest = c.bytes(body.size - c.at)
                method = Cursor(rest).vint() shr 7 and 7
            }

            fun write(crc: Long?): ByteArray = ByteArrayOutputStream().apply {
                vint(if (crc == null) flags and 4L.inv() else flags or 4)
                vint(unpacked)
                vint(attributes)
                write(modified)
                if (crc != null) write(le32(crc))
                write(rest)
            }.toByteArray()
        }

        private fun build(type: Long, flags: Long, data: Long?, body: ByteArray, extra: ByteArray): ByteArray {
            val inside = ByteArrayOutputStream().apply {
                vint(type)
                vint(flags)
                if (extra.isNotEmpty()) vint(extra.size.toLong())
                if (data != null) vint(data)
                write(body)
                write(extra)
            }.toByteArray()
            val sized = ByteArrayOutputStream().apply { vint(inside.size.toLong()); write(inside) }.toByteArray()
            return le32(crc(sized)) + sized
        }

        // From the main header, only whether it is "solid" matters: there are no more parts or recovery data.
        override fun start() = RAR5 + build(1, 0, null, ByteArrayOutputStream().vint(mainFlags and 4).toByteArray(), ByteArray(0))
        override fun end() = build(5, 0, null, byteArrayOf(0), ByteArray(0))
    }

    // ── RAR4 ─────────────────────────────────────────────────────────────────────────────────────────────────────────────

    private object Cursor4 {
        fun u16(data: ByteArray, at: Int) = (data[at].toInt() and 0xFF) or ((data[at + 1].toInt() and 0xFF) shl 8)
        fun u32(data: ByteArray, at: Int) = u16(data, at).toLong() or (u16(data, at + 2).toLong() shl 16)
        fun put16(data: ByteArray, at: Int, value: Int) { data[at] = value.toByte(); data[at + 1] = (value shr 8).toByte() }
        fun put32(data: ByteArray, at: Int, value: Long) = le32(value).copyInto(data, at).let { }
    }

    /** RAR4 key and IV: 262,144 rounds of SHA-1 over the password, the salt and a counter. */
    internal fun rar4Keys(password: String, salt: ByteArray): Keys {
        val seed = password.take(127).toByteArray(Charsets.UTF_16LE) + salt
        val sha = MessageDigest.getInstance("SHA-1")
        val iv = ByteArray(16)
        val step = seed.size + 3
        // With passwords of 28 characters or more, WinRAR corrupts its own copy on every round. It has to be gotten wrong the same way.
        val long = seed.size > 64
        val batch = if (long) 1 else 1024
        val buffer = ByteArray(step * batch)
        var count = 0L
        for (i in 0 until 16) {
            var j = 0
            while (j < 0x4000) {
                // The first round of each batch goes alone: one byte of the IV comes from it.
                val n = if (j == 0) 1 else minOf(batch, 0x4000 - j)
                for (k in 0 until n) {
                    val number = i * 0x4000 + j + k
                    seed.copyInto(buffer, k * step)
                    for (b in 0..2) buffer[k * step + seed.size + b] = (number shr (8 * b)).toByte()
                }
                sha.update(buffer, 0, n * step)
                if (long) spoil(seed, (count and 63).toInt())
                count += n * step
                if (j == 0) iv[i] = (sha.clone() as MessageDigest).digest()[19]
                j += n
            }
        }
        val digest = sha.digest()
        return Keys(ByteArray(16) { digest[it / 4 * 4 + 3 - it % 4] }, iv)
    }

    private fun spoil(data: ByteArray, filled: Int) {
        var at = 64 - filled
        while (at + 64 <= data.size) {
            val w = IntArray(16) { ByteBuffer.wrap(data).getInt(at + it * 4) }
            for (t in 16 until 80) w[t and 15] = (w[(t - 3) and 15] xor w[(t - 8) and 15] xor w[(t - 14) and 15] xor w[(t - 16) and 15]).rotateLeft(1)
            for (i in 0 until 16) Cursor4.put32(data, at + i * 4, w[i].toLong() and 0xFFFFFFFFL)
            at += 64
        }
    }

    private class Rar4(volumes: Volumes, private val password: String?) : Reader(volumes) {
        private var solid = false
        private val cache = HashMap<String, Keys>()

        private fun keys(salt: ByteArray) = cache.getOrPut(salt.joinToString(",")) { rar4Keys(password!!, salt) }

        private inner class Block(val raw: ByteArray, val next: Long) {
            val type get() = raw[2].toInt() and 0xFF
            val flags get() = Cursor4.u16(raw, 3)
        }

        private fun block(part: Int, offset: Long, encrypted: Boolean): Block? {
            val room = volumes.length(part) - offset
            val raw: ByteArray
            val next: Long
            if (!encrypted) {
                if (room < 7) return null
                val size = Cursor4.u16(volumes.read(part, offset, 7)!!, 5)
                if (size < 7) damaged()
                raw = volumes.read(part, offset, size) ?: damaged()
                next = offset + size
            } else {
                if (room < 24) return null
                val k = keys(volumes.read(part, offset, 8)!!)
                val cipher = cipher(k.key, k.iv)
                val first = cipher.update(volumes.read(part, offset + 8, 16)!!)
                val size = Cursor4.u16(first, 5)
                if (size < 7) wrongPassword()
                val rest = size.roundUp() - 16
                val more = if (rest > 0) cipher.update(volumes.read(part, offset + 24, rest) ?: wrongPassword()) else ByteArray(0)
                raw = (first + more).copyOf(size)
                next = offset + 8 + size.roundUp()
            }
            // Old comments lived inside the header, without counting in the checksum.
            val oldComment = raw[2].toInt() == 0x73 && Cursor4.u16(raw, 3) and 2 != 0 || raw[2].toInt() == 0x74 && Cursor4.u16(raw, 3) and 8 != 0
            if ((crc(raw, 2) and 0xFFFF).toInt() != Cursor4.u16(raw, 0) && !oldComment) if (encrypted) wrongPassword() else damaged()
            return Block(raw, next)
        }

        override fun scan(onlyFirstLocked: Boolean): Boolean {
            var locked = false
            var open: File4? = null
            for (part in volumes.parts.indices) {
                var at = RAR4.size.toLong()
                if (volumes.read(part, 0, RAR4.size)?.contentEquals(RAR4) != true) damaged()
                var headers = false
                while (true) {
                    val b = block(part, at, headers) ?: break
                    at = b.next
                    when (b.type) {
                        0x73 -> {
                            if (part == 0) solid = b.flags and 8 != 0
                            headers = b.flags and 0x80 != 0
                            if (headers) { locked = true; if (onlyFirstLocked) return true }
                        }
                        0x74 -> {
                            val file = File4(b.raw)
                            if (file.locked) { locked = true; if (onlyFirstLocked) return true }
                            if (at + file.packed > volumes.length(part)) damaged()
                            val target = if (b.flags and 1 != 0) open ?: damaged() else file.also { f ->
                                files += f
                                if (f.locked) f.keys = f.salt?.let(::keys) ?: throw UserError(R.string.err_archive_unsupported)
                            }
                            target.ranges += Range(part, at, file.packed)
                            target.crc = file.crc
                            open = target.takeIf { b.flags and 2 != 0 }
                            at += file.packed
                        }
                        0x7B -> break
                        // Comments, recovery and the rest: skipped.
                        else -> if (b.flags and 0x8000 != 0 && b.raw.size >= 11) at += Cursor4.u32(b.raw, 7) + if (b.type == 0x7A && b.flags and 0x100 != 0 && b.raw.size >= 36) Cursor4.u32(b.raw, 32) shl 32 else 0L
                    }
                }
            }
            if (open != null && !onlyFirstLocked) damaged()
            return locked
        }

        private inner class File4(private val raw: ByteArray) : Packed() {
            init { if (raw.size < 32) damaged() }
            private val flags = Cursor4.u16(raw, 3)
            private val large = flags and 0x100 != 0
            private val fixed = if (large) 40 else 32
            private val nameEnd = fixed + Cursor4.u16(raw, 26)
            val packed = Cursor4.u32(raw, 7) or if (large && raw.size >= 40) Cursor4.u32(raw, 32) shl 32 else 0
            private val unpacked = Cursor4.u32(raw, 11) or if (large && raw.size >= 40) Cursor4.u32(raw, 36) shl 32 else 0
            var crc = Cursor4.u32(raw, 16)
            val locked = flags and 4 != 0
            /** Null: encryption from before WinRAR 2.9. */
            val salt: ByteArray?

            init {
                val salted = flags and 0x400 != 0
                if (raw.size < nameEnd + if (salted) 8 else 0) damaged()
                salt = if (salted && (raw[24].toInt() and 0xFF) >= 29) raw.copyOfRange(nameEnd, nameEnd + 8) else null
            }

            override fun header(size: Long): ByteArray {
                val tail = raw.copyOfRange(nameEnd + if (flags and 0x400 != 0) 8 else 0, raw.size)
                val high = ByteArray(8).also { Cursor4.put32(it, 0, size ushr 32); Cursor4.put32(it, 4, unpacked ushr 32) }
                val out = raw.copyOf(32) + high + raw.copyOfRange(fixed, nameEnd) + tail
                Cursor4.put16(out, 3, flags and 0x407.inv() or 0x8100)
                Cursor4.put16(out, 5, out.size)
                Cursor4.put32(out, 7, size)
                Cursor4.put32(out, 16, crc)
                return out.sealed()
            }

            // When compressed, libarchive stops at the final size and the padding does no harm; when stored uncompressed, it does.
            override fun exactSize(peek: (Long, Int) -> ByteArray): Long = (total / 16 * 16).let { if (raw[25].toInt() == 0x30) minOf(unpacked, it) else it }
        }

        private fun ByteArray.sealed() = apply { Cursor4.put16(this, 0, (crc(this, 2) and 0xFFFF).toInt()) }

        override fun start() = RAR4 + ByteArray(13).also { it[2] = 0x73; it[3] = if (solid) 8 else 0; it[5] = 13 }.sealed()
        override fun end() = ByteArray(7).also { it[2] = 0x7B; it[4] = 0x40; it[5] = 7 }.sealed()
    }
}

/** The RAR without its password, to be read from start to end. [listing]: only the names matter, not the content. */
internal class PlainRar(private val volumes: RarCrypt.Volumes, private val reader: RarCrypt.Reader, private val listing: Boolean) : Closeable {
    private var next = -1
    private var content: Content? = null
    private val chunk = ByteArray(256 * 1024)
    private var out: ByteBuffer = ByteBuffer.allocateDirect(chunk.size)

    /** What failed while reading: it cannot cross the native code, so it is collected afterwards. */
    var failure: Throwable? = null
        private set

    private inner class Content(val file: RarCrypt.Packed) {
        val keys = file.keys
        val size = if (keys == null) file.total else if (listing) file.total / 16 * 16 else file.exactSize(::peek)
        var at = 0L
        private var cipher = keys?.let { RarCrypt.cipher(it.key, it.iv) }

        private fun raw(from: Long, target: ByteArray, count: Int) {
            var skip = from
            var done = 0
            for (r in file.ranges) {
                if (done == count) return
                if (skip >= r.size) { skip -= r.size; continue }
                val n = minOf(r.size - skip, (count - done).toLong()).toInt()
                volumes.readInto(r.part, r.offset + skip, target, done, n)
                done += n
                skip = 0
            }
            if (done < count) RarCrypt.damaged()
        }

        private fun ivAt(block: Long) = if (block == 0L) keys!!.iv else ByteArray(16).also { raw(block - 16, it, 16) }

        /** Decrypts a loose piece: each 16-byte block only depends on the previous one. */
        private fun peek(from: Long, count: Int): ByteArray {
            val start = from / 16 * 16
            val data = ByteArray(((from + count + 15) / 16 * 16 - start).toInt()).also { raw(start, it, it.size) }
            return RarCrypt.cipher(keys!!.key, ivAt(start)).update(data).copyOfRange((from - start).toInt(), (from - start).toInt() + count)
        }

        fun read(): Int {
            val n = minOf(size - at, chunk.size.toLong()).toInt()
            val cipher = cipher
            if (cipher == null) raw(at, chunk, n)
            else {
                val whole = (n + 15) / 16 * 16
                raw(at, chunk, whole)
                cipher.update(chunk, 0, whole, chunk, 0)
            }
            at += n
            return n
        }

        fun skip(request: Long): Long {
            val n = minOf(request, size - at) / 16 * 16
            if (n <= 0) return 0
            at += n
            if (keys != null && at < size) cipher = RarCrypt.cipher(keys.key, ivAt(at))
            return n
        }
    }

    /** The next piece, or null when finished or if something fails. Valid until the next call. */
    fun read(): ByteBuffer? = try {
        val c = content
        if (c != null && c.at < c.size) give(chunk, c.read()) else when {
            next == -1 -> { next++; give(reader.start()) }
            next < reader.files.size -> {
                val file = reader.files[next++]
                val fresh = Content(file)
                content = fresh
                give(file.header(fresh.size))
            }
            next == reader.files.size -> { next++; content = null; give(reader.end()) }
            else -> null
        }
    } catch (e: Throwable) {
        failure = e
        null
    }

    private fun give(data: ByteArray, size: Int = data.size): ByteBuffer {
        if (size > out.capacity()) out = ByteBuffer.allocateDirect(size)
        out.clear()
        out.put(data, 0, size).flip()
        return out
    }

    /** Moves forward without decrypting. It may skip less than asked. */
    fun skip(request: Long): Long = try { content?.skip(request) ?: 0 } catch (e: Throwable) { failure = e; 0 }

    /** [index]: which file it is, in order. */
    fun matches(index: Int, crc: Long): Boolean = reader.files.getOrNull(index)?.matches(crc) ?: true

    override fun close() = volumes.close()
}
