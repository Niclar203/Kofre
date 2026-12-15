package io.github.niclar203.kofre.core

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import io.github.niclar203.kofre.R
import java.io.File

/** Files another app sends with "Share". */
object Incoming {
    /** [size] is -1 if the other app does not say. */
    data class Item(val uri: Uri, val name: String, val size: Long) {
        val kind: MediaKind get() = MediaTypes.kindOf(name)
    }

    /**
     * Only content:// addresses, which Android checks. With a direct path, another app could ask us to copy into plain view one
     * of our own files it cannot read, like those in the private folder.
     */
    fun read(resolver: ContentResolver, uris: List<Uri>, fallback: String): List<Item> = uris.filter { it.scheme == "content" }.distinct().mapIndexed { i, uri ->
        var name: String? = null
        var size = -1L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    name = c.getString(0)
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        }
        Item(uri, cleanName(name ?: uri.lastPathSegment?.substringAfterLast('/'), runCatching { resolver.getType(uri) }.getOrNull(), "$fallback ${i + 1}"), size)
    }

    /** The name comes from the other app: it may contain slashes, invalid symbols, or have no extension. */
    internal fun cleanName(raw: String?, mime: String?, fallback: String): String {
        var name = raw.orEmpty().replace('\\', '/').substringAfterLast('/').map { if (it in ":*?\"<>|" || it.code < 32) '_' else it }.joinToString("").trim().trimStart('.')
        if (FileOps.validateName(name) != null) name = fallback
        if (MediaTypes.extension(name).isEmpty()) mime?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }?.let { name = "$name.$it" }
        return name
    }

    /** Copies to [dir] without overwriting anything. If it fails or is cancelled, no half-written file is left. */
    fun save(resolver: ContentResolver, item: Item, dir: File, isCancelled: () -> Boolean = { false }, onBytes: (Long) -> Unit = {}): File {
        if (!dir.isDirectory && !dir.mkdirs()) throw UserError(R.string.err_mkdir)
        if (item.size > 0 && dir.usableSpace in 1 until item.size + 20L * 1024 * 1024) throw UserError(R.string.err_no_space)
        val temp = File(dir, ".${item.name}.parcial")
        try {
            val input = runCatching { resolver.openInputStream(item.uri) }.getOrNull() ?: throw UserError(R.string.err_read, item.name)
            input.use { from ->
                temp.outputStream().use { to ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        if (isCancelled()) throw CancelledError()
                        val n = from.read(buffer)
                        if (n < 0) break
                        to.write(buffer, 0, n)
                        onBytes(n.toLong())
                    }
                }
            }
            val target = FileOps.uniqueTarget(dir, item.name)
            if (!temp.renameTo(target)) throw UserError(R.string.err_create, item.name)
            return target
        } finally {
            temp.delete()
        }
    }
}
