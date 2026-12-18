package app.localbridge.server

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import app.localbridge.IncomingTransferInfo
import app.localbridge.LobbyNotifications
import app.localbridge.TransferFileInfo
import app.localbridge.TransferHistoryEntry
import app.localbridge.TransferHistoryStore
import app.localbridge.WebdavInterfaces
import app.localbridge.shared.formatFileSize
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Method
import fi.iki.elonen.NanoHTTPD.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Handles WebDAV / browser file browsing, range downloads, uploads, deletions,
 * and static web portal serving.
 */
internal class WebdavRequestHandler(
    private val context: Context,
    private val sharePath: String,
    private val sharedFileRoot: File?,
    private val webdavFileRoot: File?,
    private val webdavRoot: DocumentFile?,
    private val websiteRoot: DocumentFile?,
    private val suppressNotifications: Boolean,
    private val onTransferChanged: (() -> Unit)?
) {
    @Volatile
    private var selectedWebdavInterface: String = WebdavInterfaces.selectedInterfaceId(context)

    private val activeBrowserUploads = ConcurrentHashMap<String, IncomingTransferInfo>()

    private data class ByteRange(val start: Long, val end: Long)

    fun activeUploads(): Collection<IncomingTransferInfo> = activeBrowserUploads.values

    fun updateSelectedInterface(interfaceId: String) {
        selectedWebdavInterface = interfaceId.ifBlank { "default" }
    }

    fun handle(session: IHTTPSession, rawPath: String): Response = when {
        session.method == Method.OPTIONS ->
            NanoHTTPD.newFixedLengthResponse(Response.Status.NO_CONTENT, "text/plain", "")
        session.method == Method.GET && rawPath == "/api/files" ->
            listing(session.parameters["path"]?.firstOrNull().orEmpty())
        session.method == Method.GET && rawPath.startsWith("$sharePath/") ->
            transfer(rawPath.removePrefix("$sharePath/"), session.headers["range"])
        session.method == Method.GET && rawPath == sharePath ->
            listing("")
        session.method == Method.HEAD && rawPath.startsWith("$sharePath/") ->
            head(rawPath.removePrefix("$sharePath/"))
        session.method == Method.PUT && rawPath.startsWith("$sharePath/") ->
            upload(session, rawPath.removePrefix("$sharePath/"))
        session.method == Method.DELETE && rawPath.startsWith("$sharePath/") ->
            delete(rawPath.removePrefix("$sharePath/"))
        session.method == Method.GET ->
            serveWebsite(rawPath)
        else ->
            textResponse(Response.Status.NOT_FOUND, "Not found")
    }

    private fun decodedSegments(path: String): List<String> = path.split('/')
        .filter { it.isNotBlank() }
        .map { URLDecoder.decode(it.replace("+", "%2B"), "UTF-8") }
        .also { parts ->
            require(parts.all { it != "." && it != ".." && !it.contains('/') && !it.contains('\\') }) { "Invalid path" }
        }

    private fun resolveDocument(path: String): DocumentFile? {
        var current = webdavRoot?.takeIf { it.exists() && it.isDirectory } ?: return null
        decodedSegments(path).forEach { segment -> current = current.findFile(segment) ?: return null }
        return current
    }

    private fun resolveFile(path: String): File? {
        val root = webdavFileRoot ?: return null
        val candidate = decodedSegments(path).fold(root) { parent, child -> File(parent, child) }
        val canonicalRoot = root.canonicalFile
        val canonical = candidate.canonicalFile
        return canonical.takeIf { it.path == canonicalRoot.path || it.path.startsWith(canonicalRoot.path + File.separator) }
    }

    /** Uses DocumentsContract's children query for one directory only. */
    private fun listing(relativePath: String): Response {
        if (webdavFileRoot != null) {
            val directory = resolveFile(relativePath) ?: return textResponse(Response.Status.NOT_FOUND, "Folder not found")
            if (!directory.exists() || !directory.isDirectory) return textResponse(Response.Status.NOT_FOUND, "Folder not found")
            val array = JSONArray()
            directory.listFiles()?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })?.forEach { item ->
                array.put(
                    JSONObject()
                        .put("name", item.name)
                        .put("size", if (item.isFile) item.length() else -1L)
                        .put("directory", item.isDirectory)
                        .put("modified", item.lastModified())
                        .put("type", if (item.isDirectory) "vnd.android.document/directory" else mimeType(item.name))
                )
            }
            return NanoHTTPD.newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", array.toString())
        }
        val directory = if (relativePath.isBlank()) webdavRoot else resolveDocument(relativePath)
            ?: return textResponse(Response.Status.NOT_FOUND, "Folder not found")
        if (directory == null || !directory.exists() || !directory.isDirectory) {
            return textResponse(Response.Status.NOT_FOUND, "Folder not found")
        }
        val rows = JSONArray()
        val childrenUri = try {
            DocumentsContract.buildChildDocumentsUriUsingTree(directory.uri, DocumentsContract.getDocumentId(directory.uri))
        } catch (_: Exception) {
            null
        }
        var queried = false
        if (childrenUri != null) {
            try {
                val projection = arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED
                )
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val modifiedCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                    while (cursor.moveToNext()) {
                        val name = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else ""
                        val mime = if (mimeCol >= 0) cursor.getString(mimeCol) else null
                        rows.put(
                            JSONObject()
                                .put("name", name)
                                .put("size", if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else -1L)
                                .put("directory", mime == DocumentsContract.Document.MIME_TYPE_DIR)
                                .put("modified", if (modifiedCol >= 0 && !cursor.isNull(modifiedCol)) cursor.getLong(modifiedCol) else 0L)
                                .put("type", mime ?: "application/octet-stream")
                        )
                    }
                    queried = true
                }
            } catch (_: Exception) {
                /* Some providers reject projections; use provider fallback. */
            }
        }
        if (!queried) {
            directory.listFiles().forEach { item ->
                rows.put(
                    JSONObject()
                        .put("name", item.name ?: "")
                        .put("size", item.length())
                        .put("directory", item.isDirectory)
                        .put("modified", item.lastModified())
                        .put("type", item.type ?: "application/octet-stream")
                )
            }
        }
        // Sort only the immediate children; no recursive scan or database dependency.
        val items = (0 until rows.length()).map { rows.getJSONObject(it) }
            .sortedWith(compareByDescending<JSONObject> { it.optBoolean("directory") }.thenBy { it.optString("name").lowercase() })
        val result = JSONArray()
        items.forEach { result.put(it) }
        return NanoHTTPD.newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", result.toString())
    }

    private fun parseRange(header: String?, length: Long): ByteRange? {
        if (header.isNullOrBlank()) return null
        if (!header.startsWith("bytes=") || header.contains(',')) throw IllegalArgumentException("Only one byte range is supported")
        val spec = header.removePrefix("bytes=").trim()
        val parts = spec.split('-', limit = 2)
        if (parts.size != 2 || length <= 0) throw IllegalArgumentException("Invalid byte range")
        val start: Long
        val end: Long
        if (parts[0].isBlank()) {
            val suffix = parts[1].toLongOrNull() ?: throw IllegalArgumentException("Invalid byte range")
            if (suffix <= 0) throw IllegalArgumentException("Invalid byte range")
            start = (length - suffix).coerceAtLeast(0)
            end = length - 1
        } else {
            start = parts[0].toLongOrNull() ?: throw IllegalArgumentException("Invalid byte range")
            end = if (parts[1].isBlank()) length - 1 else (parts[1].toLongOrNull() ?: throw IllegalArgumentException("Invalid byte range"))
        }
        if (start >= length || end < start) throw IllegalArgumentException("Range not satisfiable")
        return ByteRange(start, end.coerceAtMost(length - 1))
    }

    private fun boundedStream(input: InputStream, count: Long): InputStream = object : FilterInputStream(input) {
        private var remaining = count
        override fun read(): Int {
            if (remaining <= 0) return -1
            val value = super.read()
            if (value >= 0) remaining--
            return value
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0) return -1
            val read = super.read(b, off, minOf(len.toLong(), remaining).toInt())
            if (read > 0) remaining -= read
            return read
        }
    }

    private fun rangeResponse(
        mime: String,
        stream: InputStream,
        length: Long,
        lastModified: Long,
        range: ByteRange?
    ): Response {
        val count = range?.let { it.end - it.start + 1 } ?: length
        val status = if (range == null) Response.Status.OK else Response.Status.PARTIAL_CONTENT
        return NanoHTTPD.newFixedLengthResponse(status, mime, boundedStream(stream, count), count).apply {
            addHeader("Accept-Ranges", "bytes")
            addHeader("Content-Length", count.toString())
            if (range != null) addHeader("Content-Range", "bytes ${range.start}-${range.end}/$length")
            addHeader("ETag", "W/\"${length}-${lastModified}\"")
            addHeader("Cache-Control", "no-cache")
        }
    }

    private fun transfer(relativePath: String, rangeHeader: String?): Response {
        if (sharedFileRoot != null) {
            val file = resolveFile(relativePath)?.takeIf { it.exists() } ?: return textResponse(Response.Status.NOT_FOUND, "Not found")
            if (file.isDirectory) return listing(relativePath)
            if (!file.isFile) return textResponse(Response.Status.NOT_FOUND, "Not found")
            val length = file.length()
            val range = try {
                parseRange(rangeHeader, length)
            } catch (_: IllegalArgumentException) {
                return rangeNotSatisfiable(length)
            }
            val input = FileInputStream(file)
            input.channel.position(range?.start ?: 0L)
            return rangeResponse(mimeType(file.name), input, length, file.lastModified(), range)
        }
        val doc = resolveDocument(relativePath) ?: return textResponse(Response.Status.NOT_FOUND, "Not found")
        if (doc.isDirectory) return listing(relativePath)
        val length = documentLength(doc)
        val mime = doc.type ?: mimeType(doc.name ?: "file")
        if (length < 0) {
            if (!rangeHeader.isNullOrBlank()) return rangeNotSatisfiable(-1)
            val stream = context.contentResolver.openInputStream(doc.uri) ?: return textResponse(Response.Status.NOT_FOUND, "Not found")
            return NanoHTTPD.newChunkedResponse(Response.Status.OK, mime, stream)
                .apply { addHeader("Accept-Ranges", "none") }
        }
        val range = try {
            parseRange(rangeHeader, length)
        } catch (_: IllegalArgumentException) {
            return rangeNotSatisfiable(length)
        }
        val stream = openAt(doc.uri, range?.start ?: 0L)
            ?: return textResponse(Response.Status.INTERNAL_ERROR, "Storage provider cannot open this file")
        return rangeResponse(mime, stream, length, doc.lastModified(), range)
    }

    /** Resolve size from the document metadata, OpenableColumns, or a seekable descriptor. */
    private fun documentLength(doc: DocumentFile): Long {
        val direct = doc.length()
        if (direct >= 0) return direct
        try {
            context.contentResolver.query(doc.uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val column = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (column >= 0 && !cursor.isNull(column)) {
                        val size = cursor.getLong(column)
                        if (size >= 0) return size
                    }
                }
            }
        } catch (_: Exception) {
        }
        try {
            context.contentResolver.openAssetFileDescriptor(doc.uri, "r")?.use { afd ->
                if (afd.length >= 0) return afd.length
                val stat = afd.parcelFileDescriptor.statSize
                if (stat >= 0) return stat
            }
        } catch (_: Exception) {
        }
        return -1L
    }

    /** Seek using the provider's file descriptor when possible; sequential fallback otherwise. */
    private fun openAt(uri: Uri, offset: Long): InputStream? {
        val pfd = try {
            context.contentResolver.openFileDescriptor(uri, "r")
        } catch (_: Exception) {
            null
        }
        if (pfd != null) {
            val input = FileInputStream(pfd.fileDescriptor)
            try {
                input.channel.position(offset)
                return object : FilterInputStream(input) {
                    override fun close() {
                        try {
                            super.close()
                        } finally {
                            pfd.close()
                        }
                    }
                }
            } catch (_: Exception) {
                // A pipe-backed provider may not support seeking. Skip sequentially instead.
                try {
                    skipFully(input, offset)
                    return object : FilterInputStream(input) {
                        override fun close() {
                            try {
                                super.close()
                            } finally {
                                pfd.close()
                            }
                        }
                    }
                } catch (_: Exception) {
                    try {
                        pfd.close()
                    } catch (_: Exception) {
                    }
                    return null
                }
            }
        }
        val stream = context.contentResolver.openInputStream(uri) ?: return null
        skipFully(stream, offset)
        return stream
    }

    private fun skipFully(stream: InputStream, offset: Long) {
        var skipped = 0L
        while (skipped < offset) {
            val n = stream.skip(offset - skipped)
            if (n <= 0) {
                if (stream.read() == -1) break else skipped++
            } else {
                skipped += n
            }
        }
    }

    private fun rangeNotSatisfiable(length: Long): Response =
        NanoHTTPD.newFixedLengthResponse(Response.Status.RANGE_NOT_SATISFIABLE, "text/plain", "Range not satisfiable").apply {
            addHeader("Accept-Ranges", "bytes")
            if (length >= 0) addHeader("Content-Range", "bytes */$length")
        }

    private fun head(relativePath: String): Response {
        if (sharedFileRoot != null) {
            val file = resolveFile(relativePath)?.takeIf { it.exists() && it.isFile }
                ?: return textResponse(Response.Status.NOT_FOUND, "Not found")
            return NanoHTTPD.newFixedLengthResponse(Response.Status.OK, mimeType(file.name), "").apply {
                addHeader("Content-Length", file.length().toString())
                addHeader("Accept-Ranges", "bytes")
                addHeader("ETag", "W/\"${file.length()}-${file.lastModified()}\"")
            }
        }
        val doc = resolveDocument(relativePath) ?: return textResponse(Response.Status.NOT_FOUND, "Not found")
        if (doc.isDirectory) return textResponse(Response.Status.OK, "Directory")
        val length = documentLength(doc)
        return NanoHTTPD.newFixedLengthResponse(Response.Status.OK, doc.type ?: mimeType(doc.name ?: "file"), "").apply {
            if (length >= 0) addHeader("Content-Length", length.toString())
            addHeader("Accept-Ranges", if (length >= 0) "bytes" else "none")
            addHeader("ETag", "W/\"${length}-${doc.lastModified()}\"")
        }
    }

    private fun recordBrowserUpload(name: String, mime: String, size: Long, uri: Uri) {
        val id = UUID.randomUUID().toString().replace("-", "")
        TransferHistoryStore.add(
            context,
            TransferHistoryEntry(
                id,
                name,
                "Browser / local network",
                size,
                mime,
                System.currentTimeMillis(),
                "completed",
                uri.toString()
            )
        )
        showServerNotification(
            context = context,
            suppressNotifications = suppressNotifications,
            id = id.hashCode(),
            title = "LoBBY file received",
            text = "$name · ${formatFileSize(size)}",
            transferId = id,
            previewCandidates = listOf(LobbyNotifications.PreviewCandidate(uri.toString(), name, mime, size))
        )
        onTransferChanged?.invoke()
    }

    private fun streamWithProgress(
        uploadId: String,
        fileName: String,
        mime: String,
        totalBytes: Long,
        copyBlock: (onBytes: (Long) -> Unit) -> Long
    ): Long {
        val createdAt = System.currentTimeMillis()
        var received = 0L
        var speed = 0.0
        var lastSpeedBytes = 0L
        var lastTick = System.nanoTime()
        fun publish(force: Boolean = false) {
            val now = System.nanoTime()
            val elapsed = now - lastTick
            if (!force && elapsed < 200_000_000L) return
            if (elapsed >= 200_000_000L) {
                val delta = (received - lastSpeedBytes).coerceAtLeast(0L)
                val sample = delta * 1_000_000_000.0 / elapsed.toDouble()
                speed = if (speed <= 0.0) sample else speed * 0.65 + sample * 0.35
                lastSpeedBytes = received
                lastTick = now
            }
            val safeTotal = if (totalBytes > 0L) totalBytes else received
            val eta = if (speed > 0.0 && safeTotal > received) ((safeTotal - received) / speed).toLong() else null
            activeBrowserUploads[uploadId] = IncomingTransferInfo(
                id = uploadId,
                senderId = "webdav",
                senderName = "Browser / WebDAV",
                files = listOf(TransferFileInfo(fileName, safeTotal, mime)),
                totalBytes = safeTotal,
                status = "receiving",
                createdAt = createdAt,
                receivedBytes = received,
                fileReceivedBytes = listOf(received),
                speedBytesPerSecond = speed,
                etaSeconds = eta
            )
            onTransferChanged?.invoke()
        }
        publish(force = true)
        return try {
            copyBlock { delta ->
                received += delta
                publish(force = false)
            }
        } finally {
            activeBrowserUploads.remove(uploadId)
            onTransferChanged?.invoke()
        }
    }

    private fun copyExactFromStream(
        input: InputStream,
        output: OutputStream,
        expectedBytes: Long,
        onBytes: (Long) -> Unit
    ): Long {
        val buffer = ByteArray(256 * 1024)
        var remaining = expectedBytes
        var total = 0L
        while (remaining > 0L) {
            val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (count < 0) throw java.io.IOException("Upload stream ended before Content-Length")
            output.write(buffer, 0, count)
            remaining -= count
            total += count
            onBytes(count.toLong())
        }
        output.flush()
        return total
    }

    private fun upload(session: IHTTPSession, relativePath: String): Response {
        val uploadId = UUID.randomUUID().toString().replace("-", "")
        val contentLength = session.headers["content-length"]?.toLongOrNull()?.takeIf { it >= 0L }

        if (webdavFileRoot != null) {
            val destination = resolveFile(relativePath) ?: return textResponse(Response.Status.BAD_REQUEST, "Invalid destination")
            val parent = destination.parentFile ?: return textResponse(Response.Status.BAD_REQUEST, "Invalid destination")
            if (!parent.exists() || !parent.isDirectory) return textResponse(Response.Status.NOT_FOUND, "Folder does not exist")
            val mime = mimeType(destination.name)
            if (contentLength != null) {
                return try {
                    val size = streamWithProgress(uploadId, destination.name, mime, contentLength) { onBytes ->
                        destination.outputStream().use { output ->
                            copyExactFromStream(session.inputStream, output, contentLength, onBytes)
                        }
                    }
                    recordBrowserUpload(destination.name, mime, size, Uri.fromFile(destination))
                    NanoHTTPD.newFixedLengthResponse(Response.Status.CREATED, "application/json", "{\"ok\":true}")
                } catch (e: Exception) {
                    destination.delete()
                    textResponse(Response.Status.INTERNAL_ERROR, e.message ?: "Upload failed")
                }
            }
            val parsed = HashMap<String, String>()
            session.parseBody(parsed)
            val tempPath = parsed["content"] ?: return textResponse(Response.Status.BAD_REQUEST, "Missing upload body")
            val tempFile = File(tempPath)
            val size = tempFile.length()
            return try {
                streamWithProgress(uploadId, destination.name, mime, size) { onBytes ->
                    FileInputStream(tempFile).use { input ->
                        destination.outputStream().use { output ->
                            copyExactFromStream(input, output, size, onBytes)
                        }
                    }
                }
                recordBrowserUpload(destination.name, mime, size, Uri.fromFile(destination))
                NanoHTTPD.newFixedLengthResponse(Response.Status.CREATED, "application/json", "{\"ok\":true}")
            } catch (e: Exception) {
                textResponse(Response.Status.INTERNAL_ERROR, e.message ?: "Upload failed")
            } finally {
                tempFile.delete()
            }
        }

        val segments = decodedSegments(relativePath)
        if (segments.isEmpty()) return textResponse(Response.Status.BAD_REQUEST, "Missing filename")
        var parent = webdavRoot?.takeIf { it.exists() && it.isDirectory }
            ?: return textResponse(Response.Status.INTERNAL_ERROR, "Choose a shared folder in LoBBY")
        segments.dropLast(1).forEach { segment ->
            parent = parent.findFile(segment)?.takeIf { it.isDirectory }
                ?: return textResponse(Response.Status.NOT_FOUND, "Folder does not exist")
        }
        val name = segments.last()
        val mime = mimeType(name)
        val old = parent.findFile(name)
        if (old != null && !old.delete()) return textResponse(Response.Status.INTERNAL_ERROR, "Could not replace existing file")
        val destination = parent.createFile(mime, name)
            ?: return textResponse(Response.Status.INTERNAL_ERROR, "Could not create file")
        if (contentLength != null) {
            return try {
                val size = streamWithProgress(uploadId, name, mime, contentLength) { onBytes ->
                    context.contentResolver.openOutputStream(destination.uri, "w")?.use { output ->
                        copyExactFromStream(session.inputStream, output, contentLength, onBytes)
                    } ?: throw IllegalStateException("Could not open destination")
                }
                recordBrowserUpload(name, mime, size, destination.uri)
                NanoHTTPD.newFixedLengthResponse(Response.Status.CREATED, "application/json", "{\"ok\":true}")
            } catch (error: Exception) {
                destination.delete()
                textResponse(Response.Status.INTERNAL_ERROR, error.message ?: "Upload failed")
            }
        }
        val parsed = HashMap<String, String>()
        session.parseBody(parsed)
        val tempPath = parsed["content"] ?: return textResponse(Response.Status.BAD_REQUEST, "Missing upload body")
        val tempFile = File(tempPath)
        val size = tempFile.length()
        return try {
            streamWithProgress(uploadId, name, mime, size) { onBytes ->
                context.contentResolver.openOutputStream(destination.uri, "w")?.use { output ->
                    FileInputStream(tempFile).use { input ->
                        copyExactFromStream(input, output, size, onBytes)
                    }
                } ?: throw IllegalStateException("Could not open destination")
            }
            recordBrowserUpload(name, mime, size, destination.uri)
            NanoHTTPD.newFixedLengthResponse(Response.Status.CREATED, "application/json", "{\"ok\":true}")
        } catch (error: Exception) {
            destination.delete()
            textResponse(Response.Status.INTERNAL_ERROR, error.message ?: "Upload failed")
        } finally {
            tempFile.delete()
        }
    }

    private fun delete(relativePath: String): Response {
        if (webdavFileRoot != null) {
            val file = resolveFile(relativePath)?.takeIf { it.exists() }
                ?: return textResponse(Response.Status.NOT_FOUND, "Not found")
            return if (file.deleteRecursively()) {
                NanoHTTPD.newFixedLengthResponse(Response.Status.NO_CONTENT, "text/plain", "")
            } else {
                textResponse(Response.Status.INTERNAL_ERROR, "Could not delete")
            }
        }
        val doc = resolveDocument(relativePath) ?: return textResponse(Response.Status.NOT_FOUND, "Not found")
        return if (doc.delete()) {
            NanoHTTPD.newFixedLengthResponse(Response.Status.NO_CONTENT, "text/plain", "")
        } else {
            textResponse(Response.Status.INTERNAL_ERROR, "Could not delete")
        }
    }

    private fun openAssetStream(interfaceId: String, relativePath: String): InputStream? {
        val assetPath = "webdav/$interfaceId/$relativePath"
        return try {
            context.assets.open(assetPath)
        } catch (_: Exception) {
            null
        }
    }

    private fun serveWebsite(rawPath: String): Response {
        val root = websiteRoot?.takeIf { it.exists() && it.isDirectory }
        if (root == null) {
            val relative = rawPath.removePrefix("/").ifBlank { "index.html" }
            val segments = decodedSegments(relative)
            val cleanRelative = if (segments.isEmpty()) "index.html" else segments.joinToString("/")
            val activeInterface = selectedWebdavInterface
            val stream = openAssetStream(activeInterface, cleanRelative)
                ?: (if (activeInterface != "default") openAssetStream("default", cleanRelative) else null)
                ?: (if (!cleanRelative.contains('.')) openAssetStream(activeInterface, "index.html") ?: openAssetStream("default", "index.html") else null)
                ?: return textResponse(Response.Status.NOT_FOUND, "Not found")
            val resolvedName = if (!cleanRelative.contains('.') && openAssetStream(activeInterface, cleanRelative) == null) {
                "index.html"
            } else {
                cleanRelative
            }
            val mime = mimeType(resolvedName)
            return if (resolvedName.endsWith(".html", ignoreCase = true)) {
                val html = stream.bufferedReader().use { it.readText() }.replace("__SHARE_PATH__", sharePath)
                NanoHTTPD.newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html)
            } else {
                NanoHTTPD.newChunkedResponse(Response.Status.OK, mime, stream)
            }
        }
        val relative = rawPath.removePrefix("/").ifBlank { "index.html" }
        val segments = decodedSegments(relative)
        var current: DocumentFile? = root
        for (segment in segments) {
            current = current?.findFile(segment) ?: return textResponse(Response.Status.NOT_FOUND, "Not found")
        }
        var doc = current ?: return textResponse(Response.Status.NOT_FOUND, "Not found")
        if (doc.isDirectory) {
            doc = doc.findFile("index.html")
                ?: return textResponse(Response.Status.NOT_FOUND, "No index.html in this folder")
        }
        val length = doc.length()
        val input = context.contentResolver.openInputStream(doc.uri) ?: return textResponse(Response.Status.NOT_FOUND, "Not found")
        val mime = doc.type ?: mimeType(doc.name ?: "file")
        return if (length >= 0) {
            NanoHTTPD.newFixedLengthResponse(Response.Status.OK, mime, input, length)
        } else {
            NanoHTTPD.newChunkedResponse(Response.Status.OK, mime, input)
        }
    }

    private fun mimeType(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "html", "htm" -> "text/html; charset=utf-8"
            "js", "mjs" -> "application/javascript; charset=utf-8"
            "css" -> "text/css; charset=utf-8"
            "json" -> "application/json; charset=utf-8"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "woff2" -> "font/woff2"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }
}
