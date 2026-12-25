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
import app.localbridge.shared.core.LobbyHttpLimits
import app.localbridge.shared.core.LobbyWebdav
import app.localbridge.shared.core.LobbyWire
import app.localbridge.shared.formatFileSize
import fi.iki.elonen.NanoHTTPD
import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Method
import fi.iki.elonen.NanoHTTPD.Response
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.io.OutputStream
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

    private fun resolveDocument(path: String): DocumentFile? {
        var current = webdavRoot?.takeIf { it.exists() && it.isDirectory } ?: return null
        LobbyWebdav.decodeSegments(path).forEach { segment -> current = current.findFile(segment) ?: return null }
        return current
    }

    private fun resolveFile(path: String): File? {
        val root = webdavFileRoot ?: return null
        return LobbyWebdav.resolveUnderRoot(root, LobbyWebdav.decodeSegments(path))
    }

    /** Uses DocumentsContract's children query for one directory only. */
    private fun listing(relativePath: String): Response {
        if (webdavFileRoot != null) {
            val directory = resolveFile(relativePath) ?: return textResponse(Response.Status.NOT_FOUND, "Folder not found")
            if (!directory.exists() || !directory.isDirectory) return textResponse(Response.Status.NOT_FOUND, "Folder not found")
            val entries = LobbyWebdav.listDirectoryEntries(directory, ::mimeType)
            return NanoHTTPD.newFixedLengthResponse(
                Response.Status.OK,
                "application/json; charset=utf-8",
                LobbyWebdav.listingJson(entries)
            )
        }
        val directory = if (relativePath.isBlank()) webdavRoot else resolveDocument(relativePath)
            ?: return textResponse(Response.Status.NOT_FOUND, "Folder not found")
        if (directory == null || !directory.exists() || !directory.isDirectory) {
            return textResponse(Response.Status.NOT_FOUND, "Folder not found")
        }
        val entries = mutableListOf<LobbyWebdav.ListingEntry>()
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
                        entries += LobbyWebdav.ListingEntry(
                            name = name,
                            size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else -1L,
                            directory = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                            modified = if (modifiedCol >= 0 && !cursor.isNull(modifiedCol)) cursor.getLong(modifiedCol) else 0L,
                            type = mime ?: "application/octet-stream"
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
                entries += LobbyWebdav.ListingEntry(
                    name = item.name ?: "",
                    size = item.length(),
                    directory = item.isDirectory,
                    modified = item.lastModified(),
                    type = item.type ?: "application/octet-stream"
                )
            }
        }
        // Sort only the immediate children; no recursive scan or database dependency.
        return NanoHTTPD.newFixedLengthResponse(
            Response.Status.OK,
            "application/json; charset=utf-8",
            LobbyWebdav.listingJson(entries)
        )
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
        name: String,
        stream: InputStream,
        length: Long,
        lastModified: Long,
        range: LobbyWebdav.ByteRange?
    ): Response {
        val count = range?.let { it.end - it.start + 1 } ?: length
        val status = if (range == null) Response.Status.OK else Response.Status.PARTIAL_CONTENT
        return NanoHTTPD.newFixedLengthResponse(status, mime, boundedStream(stream, count), count).apply {
            addHeader("Accept-Ranges", "bytes")
            addHeader("Content-Length", count.toString())
            if (range != null) addHeader("Content-Range", "bytes ${range.start}-${range.end}/$length")
            addHeader("ETag", LobbyWebdav.weakEtag(length, lastModified))
            addHeader("Cache-Control", "no-cache")
            addSafeFileHeaders(name)
        }
    }

    private fun Response.addSafeFileHeaders(name: String) {
        // Shared files are untrusted content. If opened directly, a sandboxed
        // document cannot run scripts or access the share origin; active
        // document types are forced to download instead.
        addHeader("Content-Security-Policy", "sandbox")
        if (LobbyWebdav.requiresAttachmentDownload(name)) addHeader("Content-Disposition", "attachment")
    }

    private fun transfer(relativePath: String, rangeHeader: String?): Response {
        if (sharedFileRoot != null) {
            val file = resolveFile(relativePath)?.takeIf { it.exists() } ?: return textResponse(Response.Status.NOT_FOUND, "Not found")
            if (file.isDirectory) return listing(relativePath)
            if (!file.isFile) return textResponse(Response.Status.NOT_FOUND, "Not found")
            val length = file.length()
            val range = try {
                LobbyWebdav.parseRange(rangeHeader, length)
            } catch (_: IllegalArgumentException) {
                return rangeNotSatisfiable(length)
            }
            val input = FileInputStream(file)
            input.channel.position(range?.start ?: 0L)
            return rangeResponse(mimeType(file.name), file.name, input, length, file.lastModified(), range)
        }
        val doc = resolveDocument(relativePath) ?: return textResponse(Response.Status.NOT_FOUND, "Not found")
        if (doc.isDirectory) return listing(relativePath)
        val length = documentLength(doc)
        val name = doc.name ?: "file"
        val mime = doc.type ?: mimeType(name)
        if (length < 0) {
            if (!rangeHeader.isNullOrBlank()) return rangeNotSatisfiable(-1)
            val stream = context.contentResolver.openInputStream(doc.uri) ?: return textResponse(Response.Status.NOT_FOUND, "Not found")
            return NanoHTTPD.newChunkedResponse(Response.Status.OK, mime, stream).apply {
                addHeader("Accept-Ranges", "none")
                addSafeFileHeaders(name)
            }
        }
        val range = try {
            LobbyWebdav.parseRange(rangeHeader, length)
        } catch (_: IllegalArgumentException) {
            return rangeNotSatisfiable(length)
        }
        val stream = openAt(doc.uri, range?.start ?: 0L)
            ?: return textResponse(Response.Status.INTERNAL_ERROR, "Storage provider cannot open this file")
        return rangeResponse(mime, name, stream, length, doc.lastModified(), range)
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
                addHeader("ETag", LobbyWebdav.weakEtag(file.length(), file.lastModified()))
                addSafeFileHeaders(file.name)
            }
        }
        val doc = resolveDocument(relativePath) ?: return textResponse(Response.Status.NOT_FOUND, "Not found")
        if (doc.isDirectory) return textResponse(Response.Status.OK, "Directory")
        val length = documentLength(doc)
        val name = doc.name ?: "file"
        return NanoHTTPD.newFixedLengthResponse(Response.Status.OK, doc.type ?: mimeType(name), "").apply {
            if (length >= 0) addHeader("Content-Length", length.toString())
            addHeader("Accept-Ranges", if (length >= 0) "bytes" else "none")
            addHeader("ETag", LobbyWebdav.weakEtag(length, doc.lastModified()))
            addSafeFileHeaders(name)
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
            if (!force && now - lastTick < 200_000_000L) return
            LobbyWire.nextSpeedSample(
                previousSpeed = speed,
                lastSpeedBytes = lastSpeedBytes,
                lastSpeedAtNanos = lastTick,
                completedBytes = received,
                nowNanos = now,
                minIntervalNanos = 200_000_000L
            )?.let { sample ->
                speed = sample.bytesPerSecond
                lastSpeedBytes = sample.lastSpeedBytes
                lastTick = sample.lastSpeedAtNanos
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
        val contentLength = try {
            parseContentLength(session)
        } catch (error: IllegalArgumentException) {
            return textResponse(Response.Status.BAD_REQUEST, error.message ?: "Invalid Content-Length")
        }
        if (contentLength != null && contentLength > LobbyHttpLimits.MAX_BROWSER_UPLOAD_BYTES) {
            return textResponse(Response.Status.BAD_REQUEST, "Upload is too large")
        }
        val segments = LobbyWebdav.decodeSegments(relativePath)
        if (segments.isEmpty()) return textResponse(Response.Status.BAD_REQUEST, "Missing filename")

        if (webdavFileRoot != null) {
            val destination = resolveFile(relativePath) ?: return textResponse(Response.Status.BAD_REQUEST, "Invalid destination")
            val parent = destination.parentFile ?: return textResponse(Response.Status.BAD_REQUEST, "Invalid destination")
            if (!parent.exists() || !parent.isDirectory) return textResponse(Response.Status.NOT_FOUND, "Folder does not exist")
            if (destination.isDirectory) return textResponse(Response.Status.CONFLICT, "A folder already exists at that path")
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
            if (size > LobbyHttpLimits.MAX_BROWSER_UPLOAD_BYTES) {
                tempFile.delete()
                return textResponse(Response.Status.BAD_REQUEST, "Upload is too large")
            }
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
        if (size > LobbyHttpLimits.MAX_BROWSER_UPLOAD_BYTES) {
            tempFile.delete()
            destination.delete()
            return textResponse(Response.Status.BAD_REQUEST, "Upload is too large")
        }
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
        if (LobbyWebdav.decodeSegments(relativePath).isEmpty()) {
            return textResponse(Response.Status.BAD_REQUEST, "Cannot delete the share root")
        }
        if (webdavFileRoot != null) {
            val file = resolveFile(relativePath)?.takeIf { it.exists() }
                ?: return textResponse(Response.Status.NOT_FOUND, "Not found")
            if (file.canonicalFile == webdavFileRoot.canonicalFile) {
                return textResponse(Response.Status.BAD_REQUEST, "Cannot delete the share root")
            }
            return if (LobbyWebdav.deleteTreeSafely(file)) {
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
            val cleanRelative = LobbyWebdav.cleanWebsitePath(rawPath)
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
                val html = LobbyWebdav.renderHtmlTemplate(stream.bufferedReader().use { it.readText() }, sharePath)
                NanoHTTPD.newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", html)
            } else {
                NanoHTTPD.newChunkedResponse(Response.Status.OK, mime, stream)
            }
        }
        val relative = rawPath.removePrefix("/").ifBlank { "index.html" }
        val segments = LobbyWebdav.decodeSegments(relative)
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
        LobbyWebdav.commonMimeType(name)?.let { return it }
        val ext = name.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }
}
