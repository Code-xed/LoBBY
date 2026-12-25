package app.localbridge.shared.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLDecoder
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes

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

    /**
     * Deletes [target] without following symbolic links. A link inside a shared
     * folder is removed as a link instead of recursively deleting its target.
     */
    fun deleteTreeSafely(target: File): Boolean {
        val path = target.toPath()
        return try {
            if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return true
            if (!Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
                Files.deleteIfExists(path)
                return true
            }
            Files.walkFileTree(path, object : SimpleFileVisitor<Path>() {
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    Files.deleteIfExists(file)
                    return FileVisitResult.CONTINUE
                }

                override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
                    if (exc != null) throw exc
                    Files.deleteIfExists(dir)
                    return FileVisitResult.CONTINUE
                }
            })
            true
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    /**
     * Accepts only loopback/LAN host headers. Rejecting arbitrary hostnames
     * prevents a public DNS name rebound to a local address from becoming a
     * same-origin browser context for the LAN server.
     */
    fun allowsLocalHostHeader(header: String?): Boolean {
        val raw = header?.trim().orEmpty()
        if (raw.isEmpty()) return false
        if (raw.any { it.isWhitespace() || it in "/\\@?#" }) return false
        if (raw.startsWith("[")) {
            val closing = raw.indexOf(']')
            if (closing <= 1) return false
            val literal = raw.substring(1, closing)
            if (!literal.contains(':') || !literal.matches(Regex("[0-9A-Fa-f:.%A-Za-z_-]+"))) return false
            val suffix = raw.substring(closing + 1)
            if (suffix.isEmpty()) return true
            if (!suffix.startsWith(":")) return false
            return suffix.substring(1).toIntOrNull()?.let { it in 1..65535 } == true
        }
        val colon = raw.indexOf(':')
        val host: String
        if (colon >= 0) {
            if (raw.indexOf(':', colon + 1) >= 0) return false
            val port = raw.substring(colon + 1).toIntOrNull() ?: return false
            if (port !in 1..65535) return false
            host = raw.substring(0, colon)
        } else {
            host = raw
        }
        if (host.isEmpty()) return false
        if (host.equals("localhost", ignoreCase = true)) return true
        if (host.matches(Regex("\\d{1,3}(\\.\\d{1,3}){3}"))) {
            return host.split('.').all { it.toInt() in 0..255 }
        }
        val normalized = host.trimEnd('.')
        if (normalized.isEmpty() || normalized.length > 253) return false
        val validDnsName = normalized.split('.').all { label ->
            label.isNotEmpty() && label.length <= 63 &&
                label.all { it.isLetterOrDigit() || it == '-' } &&
                !label.startsWith("-") && !label.endsWith("-")
        }
        if (!validDnsName) return false
        val lower = normalized.lowercase()
        if (lower.endsWith(".localhost")) return lower.length > ".localhost".length
        if (!normalized.contains('.')) return true
        return listOf(".local", ".lan", ".internal", ".home.arpa").any { suffix ->
            lower.endsWith(suffix) && lower.length > suffix.length
        }
    }

    private val activeDownloadExtensions = setOf(
        "html", "htm", "xhtml", "xht",
        "svg", "svgz", "xml", "xsl", "xslt",
        "js", "mjs", "mhtml", "mht", "pdf"
    )

    /** Files browsers could execute or render as an active document must be forced to download. */
    fun requiresAttachmentDownload(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase() in activeDownloadExtensions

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
