package app.localbridge.shared.core

import org.json.JSONArray
import org.json.JSONObject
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
