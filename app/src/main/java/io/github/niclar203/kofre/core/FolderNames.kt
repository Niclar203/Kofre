package io.github.niclar203.kofre.core

import java.util.Locale

/**
 * Where each folder is from, to tell apart those with the same name in different places, like WhatsApp's two "Private" folders
 * (one in "WhatsApp Video" and another in "WhatsApp Animated Gifs"). Only those sharing a name get an origin, and it climbs the
 * path just enough so they cannot be confused.
 */
object FolderNames {
    private val internal = Regex("/storage/emulated/\\d+")
    private val volume = Regex("/storage/[^/]+")

    /**
     * [storage]: the root of the storage (internal storage, SD card), when it needs to be named.
     * [parents]: the folders above, from the outside in.
     */
    data class Origin(val storage: String?, val parents: List<String>)

    /** The root of the storage [path] is on, or null if it is not on any known one. */
    fun root(path: String): String? =
        internal.find(path)?.value?.takeIf { path == it || path.startsWith("$it/") }
            ?: volume.find(path)?.value?.takeIf { path.startsWith("/storage/") && (path == it || path.startsWith("$it/")) }

    /** Origin of each folder in [folders] that shares its name with another; the rest are left out. */
    fun origins(folders: List<String>): Map<String, Origin> =
        folders.distinct().groupBy(::shownName).values.filter { it.size > 1 }.flatMap(::originsOf).toMap()

    /** The name as shown in the list: roots are shown as "Internal storage" or "SD card". */
    private fun shownName(path: String): String = when {
        root(path) == path -> if (internal.matches(path)) "\u0000interna" else "\u0000tarjeta"
        else -> path.substringAfterLast('/').lowercase(Locale.ROOT)
    }

    private fun originsOf(same: List<String>): List<Pair<String, Origin>> {
        // What lies above each one, starting with its storage. A root is told apart by its volume number.
        val above = same.associateWith { path ->
            val root = root(path)
            when {
                root == path -> listOf(Part(path.substringAfterLast('/'), storage = false))
                root != null -> listOf(Part(root, storage = true)) + path.removePrefix(root).trim('/').split('/').dropLast(1).map { Part(it, false) }
                else -> path.trim('/').split('/').dropLast(1).map { Part(it, false) }
            }
        }
        val longest = above.values.maxOf { it.size }
        val depth = (1..longest).firstOrNull { k -> above.values.map { key(it.takeLast(k)) }.toSet().size == same.size } ?: longest
        return same.map { path ->
            val parts = above.getValue(path).takeLast(depth)
            path to Origin(parts.firstOrNull { it.storage }?.name, parts.filterNot { it.storage }.map { it.name })
        }
    }

    private data class Part(val name: String, val storage: Boolean)

    private fun key(parts: List<Part>) = parts.joinToString("/") { it.name.lowercase(Locale.ROOT) }
}
