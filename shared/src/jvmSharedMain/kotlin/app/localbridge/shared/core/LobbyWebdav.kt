package app.localbridge.shared.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLDecoder

/**
 * WebDAV / browser-sharing helpers shared by the Android and desktop servers.
 *
 * Both handlers expose the same `/files` JSON listing, byte-range parsing and
 * static asset MIME table; only the platform storage abstraction differs.
 */
object LobbyWebdav {
    data class ByteRange(val start: Long, val end: Long)

    data class ListingEntry(
        val name: String,
        val size: Long,
        val directory: Boolean,
        val modified: Long,
        val type: String
    )

    fun parseRange(header: String?, length: Long): ByteRange? {
        if (header.isNullOrBlank()) return null
        if (!header.startsWith("bytes=") || header.contains(',')) {
            throw IllegalArgumentException("Only one byte range is supported")
        }
        val parts = header.removePrefix("bytes=").trim().split('-', limit = 2)
        if (parts.size != 2 || length <= 0L) throw IllegalArgumentException("Invalid byte range")
        val start: Long
        val end: Long
        if (parts[0].isBlank()) {
            val suffix = parts[1].toLongOrNull() ?: throw IllegalArgumentException("Invalid byte range")
            if (suffix <= 0L) throw IllegalArgumentException("Invalid byte range")
            start = (length - suffix).coerceAtLeast(0L)
            end = length - 1L
        } else {
            start = parts[0].toLongOrNull() ?: throw IllegalArgumentException("Invalid byte range")
            end = if (parts[1].isBlank()) length - 1L
            else (parts[1].toLongOrNull() ?: throw IllegalArgumentException("Invalid byte range"))
        }
        if (start >= length || end < start) throw IllegalArgumentException("Range not satisfiable")
        return ByteRange(start, end.coerceAtMost(length - 1L))
    }

    fun decodeSegments(path: String): List<String> = path.split('/')
        .filter { it.isNotBlank() }
        .map { URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }
        .also { parts ->
            require(parts.all { it != "." && it != ".." && !it.contains('/') && !it.contains('\\') }) {
                "Invalid path"
            }
        }

    /** Joins decoded, validated path segments back into a relative path. */
    fun decodeRelative(path: String): String = decodeSegments(path).joinToString("/")

    /**
     * Resolves decoded path segments under [root] and rejects anything that
     * canonicalizes outside the share root. Both server handlers use this
     * containment rule; Android SAF storage resolves document IDs separately.
     */
    fun resolveUnderRoot(root: File, segments: List<String>): File? {
        if (segments.any { it == "." || it == ".." || it.contains('/') || it.contains('\\') }) return null
        val canonicalRoot = root.canonicalFile
        val candidate = segments
            .filter { it.isNotBlank() }
            .fold(canonicalRoot) { parent, child -> File(parent, child) }
            .canonicalFile
        return candidate.takeIf { it.toPath().startsWith(canonicalRoot.toPath()) }
    }

    fun resolveUnderRoot(root: File, relativePath: String): File? =
        resolveUnderRoot(root, relativePath.split('/'))

    fun listingJsonArray(entries: List<ListingEntry>): JSONArray {
        val result = JSONArray()
        entries
            .sortedWith(compareByDescending<ListingEntry> { it.directory }.thenBy { it.name.lowercase() })
            .forEach { entry ->
                result.put(
                    JSONObject()
                        .put("name", entry.name)
                        .put("size", entry.size)
                        .put("directory", entry.directory)
                        .put("modified", entry.modified)
                        .put("type", entry.type)
                )
            }
        return result
    }

    fun listDirectoryEntries(directory: File, mimeResolver: (String) -> String): List<ListingEntry> =
        directory.listFiles()?.map { item ->
            ListingEntry(
                name = item.name,
                size = if (item.isFile) item.length() else -1L,
                directory = item.isDirectory,
                modified = item.lastModified(),
                type = if (item.isDirectory) "vnd.android.document/directory" else mimeResolver(item.name)
            )
        }.orEmpty()

    fun weakEtag(length: Long, modifiedAt: Long): String = "W/\"$length-$modifiedAt\""

    fun cleanWebsitePath(rawPath: String): String {
        val relative = rawPath.removePrefix("/").ifBlank { "index.html" }
        val segments = decodeSegments(relative)
        return if (segments.isEmpty()) "index.html" else segments.joinToString("/")
    }

    fun renderHtmlTemplate(rawHtml: String, sharePath: String): String =
        rawHtml.replace("__SHARE_PATH__", sharePath)

    fun listingJson(entries: List<ListingEntry>): String = listingJsonArray(entries).toString()

    /** Explicit MIME entries that must match on both platforms. */
    fun commonMimeType(name: String): String? {
        val extension = name.substringAfterLast('.', "").lowercase()
        return when (extension) {
            "html", "htm" -> "text/html; charset=utf-8"
            "js", "mjs" -> "application/javascript; charset=utf-8"
            "css" -> "text/css; charset=utf-8"
            "json" -> "application/json; charset=utf-8"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "woff2" -> "font/woff2"
            else -> null
        }
    }
}
