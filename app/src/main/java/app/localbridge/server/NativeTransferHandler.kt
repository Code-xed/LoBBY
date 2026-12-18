package app.localbridge.server

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import app.localbridge.IncomingTransferInfo
import app.localbridge.LobbyIdentity
import app.localbridge.LobbyNotifications
import app.localbridge.LobbyPreferencesStore
import app.localbridge.TransferFileInfo
import app.localbridge.TransferHistoryEntry
import app.localbridge.TransferHistoryStore
import app.localbridge.shared.DeviceIdentity
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.core.LobbyApi
import app.localbridge.shared.core.LobbyCrypto
import app.localbridge.shared.core.LobbyProtocolJson
import app.localbridge.shared.core.LobbyWire
import app.localbridge.shared.formatFileSize
import app.localbridge.shared.screens.PairingRequestUi
import fi.iki.elonen.NanoHTTPD.IHTTPSession
import fi.iki.elonen.NanoHTTPD.Method
import fi.iki.elonen.NanoHTTPD.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.spec.SecretKeySpec

/**
 * Handles native LoBBY device-to-device pairing, encrypted chunked transfers,
 * session persistence/recovery, history logging, and link-speed benchmarks.
 */
internal class NativeTransferHandler(
    private val context: Context,
    private val sharedFileRoot: File?,
    private val sharedRoot: DocumentFile?,
    private val recordHistory: Boolean,
    private val suppressNotifications: Boolean,
    private val onTransferChanged: (() -> Unit)?,
    private val extraActiveTransfers: () -> Collection<IncomingTransferInfo>
) {
    private val pendingPairs = ConcurrentHashMap<String, PendingPair>()
    private val incomingTransfers = ConcurrentHashMap<String, IncomingTransfer>()
    private val usedTransferIds = ConcurrentHashMap.newKeySet<String>()
    private val usedSessionNonces = ConcurrentHashMap<String, Long>()
    private val benchmarkSessions = ConcurrentHashMap<String, BenchmarkSession>()

    private data class PendingPair(
        val nonce: String,
        val peerId: String,
        val peerName: String,
        val peerAvatarId: String,
        val peerAvatarColorId: String,
        val publicKey: String,
        val code: String,
        val createdAt: Long,
        @Volatile var state: String = "pending"
    )

    private data class IncomingFile(
        val name: String,
        val size: Long,
        val mime: String,
        val temp: File,
        val completedChunks: MutableSet<Int> = ConcurrentHashMap.newKeySet(),
        val inFlightChunks: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    )

    private data class BenchmarkSession(
        val id: String,
        val senderId: String,
        val fileCount: Int,
        val chunksPerFile: Int,
        val directory: File,
        val files: ConcurrentHashMap<Int, File> = ConcurrentHashMap(),
        val completed: ConcurrentHashMap<Int, MutableSet<Int>> = ConcurrentHashMap(),
        val inFlight: ConcurrentHashMap<Int, MutableSet<Int>> = ConcurrentHashMap(),
        val createdAt: Long = System.currentTimeMillis()
    )

    private data class PreparedDestination(
        val name: String,
        val stagingFile: File? = null,
        val stagingDocument: DocumentFile? = null,
        var committedFile: File? = null,
        var committedDocument: DocumentFile? = null
    )

    private data class IncomingTransfer(
        val info: IncomingTransferInfo,
        val senderPublicKey: String,
        val chunkSize: Long,
        val sessionKey: SecretKeySpec,
        val receiverEphemeralPublicKey: String,
        val receiverEphemeralSignature: String,
        @Volatile var files: List<IncomingFile>,
        @Volatile var state: String,
        val completedBytes: AtomicLong = AtomicLong(0L),
        val finalizing: AtomicBoolean = AtomicBoolean(false),
        @Volatile var speedBytesPerSecond: Double = 0.0,
        @Volatile var lastSpeedBytes: Long = 0L,
        @Volatile var lastSpeedAtNanos: Long = System.nanoTime(),
        @Volatile var lastPersistAtNanos: Long = 0L
    )

    init {
        cleanupStaleBenchmarkFiles()
        restoreIncomingTransfers()
    }

    private fun cleanupStaleBenchmarkFiles() {
        val cutoff = System.currentTimeMillis() - 15L * 60L * 1000L
        context.cacheDir.listFiles()
            ?.filter { it.isDirectory && it.name.startsWith("lobby-bench-") && it.lastModified() < cutoff }
            ?.forEach { it.deleteRecursively() }
    }

    fun handle(session: IHTTPSession, path: String): Response = when {
        session.method == Method.GET && path == LobbyApi.IDENTITY ->
            identityResponse()
        session.method == Method.POST && path == LobbyApi.PAIR_REQUEST ->
            createPairRequest(session)
        session.method == Method.GET && path == LobbyApi.PAIR_REQUESTS ->
            jsonResponse(JSONArray().apply { pendingPairJson().forEach { put(it) } })
        session.method == Method.GET && path == LobbyApi.PAIR_STATUS ->
            pairStatus(session.parameters["nonce"]?.firstOrNull().orEmpty())
        session.method == Method.POST && path == LobbyApi.TRANSFER_REQUEST ->
            createTransferRequest(session)
        session.method == Method.GET && path == LobbyApi.TRANSFER_PENDING ->
            jsonResponse(JSONArray().apply { pendingTransfers().forEach { put(LobbyProtocolJson.incomingTransferJson(it)) } })
        path.startsWith("${LobbyApi.ROOT}/transfers/") && path.contains("/files/") && session.method == Method.PUT ->
            receiveChunk(session, path)
        path.startsWith("${LobbyApi.ROOT}/transfers/") && path.endsWith("/complete") && session.method == Method.POST ->
            completeTransfer(session, path)
        path.startsWith("${LobbyApi.ROOT}/transfers/") && path.endsWith("/cancel") && session.method == Method.POST ->
            cancelTransfer(session, path)
        path.startsWith("${LobbyApi.ROOT}/transfers/") && session.method == Method.GET ->
            transferStatus(path)
        session.method == Method.PUT && path.startsWith("${LobbyApi.ROOT}/benchmark/") ->
            benchmarkChunk(session, path)
        session.method == Method.DELETE && path.startsWith("${LobbyApi.ROOT}/benchmark/") ->
            cleanupBenchmark(session, path)
        else ->
            textResponse(Response.Status.NOT_FOUND, "Unknown LoBBY API route")
    }

    private fun notify(
        id: Int,
        title: String,
        text: String,
        transferId: String? = null,
        openInbox: Boolean = transferId != null,
        previewCandidates: List<LobbyNotifications.PreviewCandidate> = emptyList()
    ) {
        showServerNotification(context, suppressNotifications, id, title, text, transferId, openInbox, previewCandidates)
    }

    private fun ownIdentity(): DeviceIdentity = LobbyIdentity.get(context)

    private fun identityJson(identity: DeviceIdentity): JSONObject {
        val profile = LobbyPreferencesStore(context).loadLocalProfile(android.os.Build.MODEL ?: "LoBBY Device")
        return LobbyProtocolJson.identityJson(
            identity = identity,
            name = "LoBBY-${profile.displayName}",
            avatarId = profile.avatarId,
            avatarColorId = profile.avatarColorId
        )
    }

    private fun identityResponse(): Response {
        val identity = ownIdentity()
        return jsonResponse(identityJson(identity).put("protocol", 1))
    }

    private fun createPairRequest(session: IHTTPSession): Response {
        val now = System.currentTimeMillis()
        pendingPairs.entries.removeIf { now - it.value.createdAt > 180_000L }
        val body = readJsonBody(session)
        val peerId = body.getString("deviceId")
        val publicKey = body.getString("publicKey")
        val nonce = body.getString("nonce")
        val signature = body.getString("signature")
        if (LobbyIdentity.deviceId(publicKey) != peerId || nonce.length !in 16..128) {
            return errorResponse(Response.Status.FORBIDDEN, "Invalid device identity")
        }
        val signed = LobbyWire.pairingPayload(peerId, nonce, publicKey).toByteArray(Charsets.UTF_8)
        if (!LobbyIdentity.verify(publicKey, signed, signature)) {
            return errorResponse(Response.Status.FORBIDDEN, "Identity signature failed")
        }
        val own = ownIdentity()
        val code = LobbyIdentity.pairingCode(publicKey, own.publicKey, nonce)
        val request = PendingPair(
            nonce = nonce,
            peerId = peerId,
            peerName = body.optString("name", "LoBBY device"),
            peerAvatarId = app.localbridge.shared.ProfileAvatarPreset.fromId(body.optString("avatarId", "")).id,
            peerAvatarColorId = app.localbridge.shared.ProfileAvatarColorPreset.fromId(body.optString("avatarColorId", "")).id,
            publicKey = publicKey,
            code = code,
            createdAt = System.currentTimeMillis()
        )
        pendingPairs[nonce] = request
        onTransferChanged?.invoke()
        notify(nonce.hashCode(), "LoBBY pairing request", "${request.peerName} · verification code ${request.code}", openInbox = false)
        return jsonResponse(JSONObject().put("status", "pending").put("nonce", nonce).put("code", code).put("identity", identityJson(own))).apply {
            addHeader("Connection", "close")
        }
    }

    private fun activePendingPairs(): List<PendingPair> = pendingPairs.values
        .filter { it.state == "pending" && System.currentTimeMillis() - it.createdAt < 180_000L }
        .sortedBy { it.createdAt }

    private fun pendingPairJson(): List<JSONObject> = activePendingPairs().map {
        LobbyProtocolJson.pendingPairJson(
            nonce = it.nonce,
            peerId = it.peerId,
            name = it.peerName,
            avatarId = it.peerAvatarId,
            avatarColorId = it.peerAvatarColorId,
            code = it.code,
            createdAt = it.createdAt
        )
    }

    fun pendingPairRequests(): List<PairingRequestUi> = activePendingPairs().map {
        PairingRequestUi(
            nonce = it.nonce,
            name = it.peerName,
            code = it.code,
            peerId = it.peerId,
            avatarId = it.peerAvatarId,
            avatarColorId = it.peerAvatarColorId
        )
    }

    private fun pairStatus(nonce: String): Response {
        val request = pendingPairs[nonce] ?: return errorResponse(Response.Status.NOT_FOUND, "Pairing request not found")
        if (System.currentTimeMillis() - request.createdAt > 180_000L) {
            pendingPairs.remove(nonce)
            return jsonResponse(JSONObject().put("status", "expired"))
        }
        return jsonResponse(JSONObject().put("status", request.state).put("identity", identityJson(ownIdentity())))
    }

    private fun createTransferRequest(session: IHTTPSession): Response {
        val body = readJsonBody(session)
        val transferId = body.getString("transferId")
        val timestamp = body.getLong("timestamp")
        val senderId = body.getString("senderId")
        val senderPublicKey = body.getString("senderPublicKey")
        val requestedChunkSize = body.optLong("chunkSize", 8L * 1024L * 1024L)
        val senderEphemeralPublicKey = body.getString("senderEphemeralPublicKey")
        val senderNameClaim = body.optString("senderName", "LoBBY-${senderId.take(8)}").take(80)
        val signature = body.getString("signature")
        val filesJson = body.getJSONArray("files")
        if (transferId.length !in 16..80 ||
            timestamp < System.currentTimeMillis() - 300_000L ||
            timestamp > System.currentTimeMillis() + 300_000L ||
            filesJson.length() !in 1..64
        ) {
            return errorResponse(Response.Status.BAD_REQUEST, "Invalid transfer request")
        }
        if (LobbyIdentity.deviceId(senderPublicKey) != senderId) return errorResponse(Response.Status.FORBIDDEN, "Invalid sender identity")
        val trusted = LobbyIdentity.findTrustedPeer(context, senderId)
        if (trusted != null && trusted.publicKey != senderPublicKey) return errorResponse(Response.Status.FORBIDDEN, "Trusted identity mismatch")
        if (requestedChunkSize !in (1L * 1024L * 1024L)..(32L * 1024L * 1024L)) return errorResponse(Response.Status.BAD_REQUEST, "Invalid chunk size")
        val signedPayload = LobbyWire.transferCanonicalWithFilesJson(
            transferId = transferId,
            timestamp = timestamp,
            senderId = senderId,
            senderPublicKey = senderPublicKey,
            filesJson = filesJson.toString(),
            chunkSize = requestedChunkSize,
            senderEphemeralPublicKey = senderEphemeralPublicKey,
            senderName = senderNameClaim
        ).toByteArray(Charsets.UTF_8)
        if (!LobbyIdentity.verify(senderPublicKey, signedPayload, signature)) return errorResponse(Response.Status.FORBIDDEN, "Transfer request signature failed")
        if (!usedTransferIds.add(transferId)) return errorResponse(Response.Status.CONFLICT, "Transfer request was already used")

        val files = mutableListOf<TransferFileInfo>()
        var total = 0L
        for (index in 0 until filesJson.length()) {
            val item = filesJson.getJSONObject(index)
            val name = app.localbridge.shared.sanitizeIncomingFileName(item.getString("name"))
            val size = item.getLong("size")
            if (size < 0L || size > Long.MAX_VALUE - total) {
                return errorResponse(Response.Status.BAD_REQUEST, "File size is invalid or total size overflows")
            }
            total += size
            val preview = item.optString("preview", "")
                .takeIf { it.length in 32..400_000 }
            files += TransferFileInfo(
                name = name,
                size = size,
                mimeType = item.optString("mime", "application/octet-stream"),
                preview = preview
            )
        }
        val nowForCleanup = System.currentTimeMillis()
        incomingTransfers.entries.removeIf {
            nowForCleanup - it.value.info.createdAt > 24L * 60L * 60L * 1000L &&
                it.value.state in setOf("completed", "declined", "cancelled", "failed")
        }
        val own = ownIdentity()
        val receiverEphemeral = LobbyCrypto.createEphemeralKeyPair()
        val receiverEphemeralPublicKey = LobbyCrypto.encodePublicKey(receiverEphemeral)
        val sessionKey = try {
            LobbyCrypto.deriveSessionKey(receiverEphemeral.private, senderEphemeralPublicKey, transferId, senderId, own.deviceId)
        } catch (_: Exception) {
            return errorResponse(Response.Status.BAD_REQUEST, "Invalid ephemeral session key")
        }
        val sessionTranscript = LobbyWire.sessionTranscript(
            transferId = transferId,
            senderId = senderId,
            receiverId = own.deviceId,
            receiverEphemeralPublicKey = receiverEphemeralPublicKey
        )
        val receiverEphemeralSignature = LobbyIdentity.sign(context, sessionTranscript.toByteArray(Charsets.UTF_8))
        val senderName = trusted?.name ?: senderNameClaim
        val info = IncomingTransferInfo(
            id = transferId,
            senderName = senderName,
            files = files,
            totalBytes = total,
            status = "pending",
            senderId = senderId,
            createdAt = System.currentTimeMillis()
        )
        val securityPrefs = context.getSharedPreferences("lobby_security", Context.MODE_PRIVATE)
        val autoAcceptAll = securityPrefs.getBoolean("receive_without_confirmation", false)
        val autoAcceptTrusted = securityPrefs.getBoolean("auto_accept_trusted", false) && trusted != null
        val autoAccept = autoAcceptAll || autoAcceptTrusted
        val transfer = IncomingTransfer(
            info, senderPublicKey, requestedChunkSize, sessionKey, receiverEphemeralPublicKey,
            receiverEphemeralSignature, emptyList(), if (autoAccept) "accepted" else "pending"
        )
        incomingTransfers[transferId] = transfer
        if (autoAccept) {
            try {
                allocateTransferFiles(transfer)
                persistIncomingTransfer(transfer)
                notify(
                    transferId.hashCode(),
                    "Receiving LoBBY files",
                    "$senderName: ${files.size} file(s) · ${formatFileSize(total)}",
                    transferId,
                    openInbox = false,
                    previewCandidates = files.map {
                        LobbyNotifications.PreviewCandidate("", it.name, it.mimeType, it.size, it.preview)
                    }
                )
            } catch (e: Exception) {
                transfer.state = "failed"
                appendHistory(transfer, "failed", null)
                incomingTransfers.remove(transferId)
                incomingSessionFolder(transferId).deleteRecursively()
                onTransferChanged?.invoke()
                return errorResponse(Response.Status.INTERNAL_ERROR, e.message ?: "Not enough temporary storage")
            }
        } else {
            persistIncomingTransfer(transfer)
            notify(
                transferId.hashCode(),
                "Incoming LoBBY transfer",
                "$senderName: ${files.size} file(s) · ${formatFileSize(total)}",
                transferId,
                openInbox = false,
                previewCandidates = files.map {
                    LobbyNotifications.PreviewCandidate("", it.name, it.mimeType, it.size, it.preview)
                }
            )
        }
        onTransferChanged?.invoke()
        return jsonResponse(JSONObject().put("transferId", transferId).put("status", transfer.state)).apply {
            // Do not let NanoHTTPD reuse a socket after consuming a JSON request body.
            addHeader("Connection", "close")
        }
    }

    fun decideTransferLocally(id: String, accept: Boolean): String {
        val transfer = incomingTransfers[id] ?: return "expired"
        if (transfer.state != "pending") return transfer.state
        if (!accept) {
            transfer.state = "declined"
            appendHistory(transfer, "declined", null)
            persistIncomingTransfer(transfer)
            onTransferChanged?.invoke()
            return "declined"
        }
        return try {
            allocateTransferFiles(transfer)
            transfer.state = "accepted"
            persistIncomingTransfer(transfer)
            notify(
                transfer.info.id.hashCode(),
                "LoBBY transfer accepted",
                "Receiving ${transfer.info.files.size} file(s) from ${transfer.info.senderName}",
                transfer.info.id,
                openInbox = false
            )
            onTransferChanged?.invoke()
            "accepted"
        } catch (error: Exception) {
            transfer.state = "failed"
            appendHistory(transfer, "failed", null)
            persistIncomingTransfer(transfer)
            onTransferChanged?.invoke()
            "failed: ${error.message ?: "Could not prepare destination"}"
        }
    }

    fun decidePairingLocally(nonce: String, accept: Boolean): String {
        val request = pendingPairs[nonce] ?: return "expired"
        if (request.state != "pending") return request.state
        request.state = if (accept) "accepted" else "declined"
        if (accept) {
            LobbyIdentity.trustPeer(
                context,
                TrustedPeerInfo(
                    deviceId = request.peerId,
                    name = request.peerName,
                    publicKey = request.publicKey,
                    addedAt = System.currentTimeMillis(),
                    avatarId = request.peerAvatarId,
                    avatarColorId = request.peerAvatarColorId
                )
            )
        }
        onTransferChanged?.invoke()
        return request.state
    }

    fun pendingTransfers(): List<IncomingTransferInfo> {
        val native = incomingTransfers.values
            .filter { it.state in setOf("pending", "accepted", "receiving") }
            .map { transfer ->
                val perFile = transfer.info.files.mapIndexed { index, fileInfo ->
                    val incomingFile = transfer.files.getOrNull(index) ?: return@mapIndexed 0L
                    incomingFile.completedChunks.sumOf { chunkIndex ->
                        val offset = chunkIndex.toLong() * transfer.chunkSize
                        if (offset < fileInfo.size) minOf(transfer.chunkSize, fileInfo.size - offset) else 0L
                    }
                }
                transfer.info.copy(
                    status = transfer.state,
                    receivedBytes = transfer.completedBytes.get(),
                    fileReceivedBytes = perFile,
                    speedBytesPerSecond = transfer.speedBytesPerSecond,
                    etaSeconds = if (transfer.speedBytesPerSecond > 0.0) {
                        ((transfer.info.totalBytes - transfer.completedBytes.get()).coerceAtLeast(0L) / transfer.speedBytesPerSecond).toLong()
                    } else null
                )
            }
        return (native + extraActiveTransfers()).sortedBy { it.createdAt }
    }

    private fun incomingSessionFolder(id: String): File = File(File(context.filesDir, "lobby-incoming"), id)

    private fun allocateTransferFiles(transfer: IncomingTransfer) {
        val folder = incomingSessionFolder(transfer.info.id)
        if (!folder.exists() && !folder.mkdirs()) throw IllegalStateException("Cannot create temporary transfer folder")
        val targetFolder = sharedFileRoot?.takeIf { (it.exists() || it.mkdirs()) && it.canWrite() } ?: folder
        val needed = transfer.info.totalBytes
        val safetyReserve = 32L * 1024L * 1024L
        if (needed > (targetFolder.usableSpace - safetyReserve).coerceAtLeast(0L)) {
            throw IllegalStateException("Not enough free storage for this transfer")
        }
        val allocated = transfer.info.files.mapIndexed { index, meta ->
            val temp = if (targetFolder == sharedFileRoot) {
                File(targetFolder, ".lobby-${transfer.info.id}-$index.part")
            } else {
                File(targetFolder, "file-$index.part")
            }
            if (!temp.exists() || temp.length() != meta.size) {
                RandomAccessFile(temp, "rw").use { it.setLength(meta.size) }
            }
            IncomingFile(meta.name, meta.size, meta.mimeType, temp)
        }
        transfer.files = allocated
        persistIncomingTransfer(transfer)
    }

    private fun receiveChunk(session: IHTTPSession, path: String): Response {
        val match = Regex("^/api/lobby/v1/transfers/([A-Za-z0-9_-]+)/files/(\\d+)/chunks/(\\d+)$").matchEntire(path)
            ?: return errorResponse(Response.Status.BAD_REQUEST, "Invalid chunk route")
        val id = match.groupValues[1]
        val fileIndex = match.groupValues[2].toInt()
        val chunkIndex = match.groupValues[3].toInt()
        val transfer = incomingTransfers[id] ?: return errorResponse(Response.Status.NOT_FOUND, "Transfer session not found")
        if (!verifySessionRequest(transfer, session, path)) {
            return errorResponse(Response.Status.FORBIDDEN, "Transfer session authentication failed")
        }
        val file = transfer.files.getOrNull(fileIndex) ?: return errorResponse(Response.Status.NOT_FOUND, "File index not found")
        val offset = chunkIndex.toLong() * transfer.chunkSize
        if (file.size == 0L || offset < 0L || offset >= file.size) {
            return errorResponse(Response.Status.BAD_REQUEST, "Chunk index is out of range")
        }
        val expectedLength = minOf(transfer.chunkSize, file.size - offset)
        val expectedEncryptedLength = LobbyCrypto.encryptedLength(expectedLength)
        val contentLength = session.headers["content-length"]?.toLongOrNull()
            ?: return errorResponse(Response.Status.LENGTH_REQUIRED, "Chunk content length is required")
        if (contentLength != expectedEncryptedLength) return errorResponse(Response.Status.BAD_REQUEST, "Chunk content length mismatch")

        // Register the request before reading its body. Cancellation/finalization uses
        // the same monitor, so it cannot remove the session directory under an upload.
        synchronized(transfer) {
            if (transfer.state !in setOf("accepted", "receiving") || transfer.finalizing.get()) {
                return errorResponse(Response.Status.CONFLICT, "Transfer is not accepting chunks")
            }
            if (!file.inFlightChunks.add(chunkIndex)) {
                return errorResponse(Response.Status.CONFLICT, "This chunk is already being written")
            }
        }

        try {
            if (file.completedChunks.contains(chunkIndex)) {
                var remaining = expectedEncryptedLength
                val drain = ByteArray(64 * 1024)
                while (remaining > 0L) {
                    val read = session.inputStream.read(drain, 0, minOf(drain.size.toLong(), remaining).toInt())
                    if (read < 0) break
                    remaining -= read
                }
                return jsonResponse(JSONObject().put("status", "receiving").put("receivedBytes", transfer.completedBytes.get()).put("totalBytes", transfer.info.totalBytes))
            }

            LobbyCrypto.decryptStreamToFile(
                session.inputStream, file.temp, expectedLength, transfer.sessionKey,
                transfer.info.id, fileIndex, chunkIndex, offset
            )
            if (file.completedChunks.add(chunkIndex)) transfer.completedBytes.addAndGet(expectedLength)
            updateReceiveSpeed(transfer)
            transfer.state = "receiving"
            val nowNanos = System.nanoTime()
            if (nowNanos - transfer.lastPersistAtNanos >= 1_000_000_000L) {
                transfer.lastPersistAtNanos = nowNanos
                persistIncomingTransfer(transfer)
            }
            onTransferChanged?.invoke()
            return jsonResponse(JSONObject().put("status", "receiving").put("receivedBytes", transfer.completedBytes.get()).put("totalBytes", transfer.info.totalBytes))
        } catch (error: Exception) {
            return errorResponse(Response.Status.BAD_REQUEST, error.message ?: "Could not authenticate chunk")
        } finally {
            file.inFlightChunks.remove(chunkIndex)
        }
    }

    private fun updateReceiveSpeed(transfer: IncomingTransfer) {
        synchronized(transfer) {
            val now = System.nanoTime()
            val bytes = transfer.completedBytes.get()
            val elapsed = now - transfer.lastSpeedAtNanos
            if (elapsed >= 250_000_000L) {
                val delta = (bytes - transfer.lastSpeedBytes).coerceAtLeast(0L)
                val sample = delta * 1_000_000_000.0 / elapsed.toDouble()
                transfer.speedBytesPerSecond = if (transfer.speedBytesPerSecond <= 0.0) {
                    sample
                } else {
                    transfer.speedBytesPerSecond * 0.65 + sample * 0.35
                }
                transfer.lastSpeedBytes = bytes
                transfer.lastSpeedAtNanos = now
            }
        }
    }

    private fun completeTransfer(session: IHTTPSession, path: String): Response {
        val id = path.removePrefix("${LobbyApi.ROOT}/transfers/").removeSuffix("/complete")
        val transfer = incomingTransfers[id] ?: return errorResponse(Response.Status.NOT_FOUND, "Transfer not found")
        if (!verifySessionRequest(transfer, session, path)) {
            return errorResponse(Response.Status.FORBIDDEN, "Transfer session authentication failed")
        }
        try {
            val parsed = HashMap<String, String>()
            session.parseBody(parsed)
            parsed["content"]?.let(::File)?.delete()
        } catch (_: Exception) {
        }
        synchronized(transfer) {
            if (transfer.state == "completed") return jsonResponse(JSONObject().put("status", "completed")).apply { addHeader("Connection", "close") }
            if (transfer.state !in setOf("accepted", "receiving")) return errorResponse(Response.Status.CONFLICT, "Transfer is not active")
            if (!transfer.finalizing.compareAndSet(false, true)) return errorResponse(Response.Status.CONFLICT, "Transfer is already being finalized")
        }
        return try {
            val deadline = System.currentTimeMillis() + 10_000L
            while (transfer.files.any { it.inFlightChunks.isNotEmpty() } && System.currentTimeMillis() < deadline) {
                Thread.sleep(40L)
            }
            if (transfer.files.any { it.inFlightChunks.isNotEmpty() }) {
                return errorResponse(Response.Status.CONFLICT, "Transfer chunks are still being written; retry completion")
            }
            val allChunksPresent = transfer.files.all { file -> file.completedChunks.size >= LobbyWire.chunkCount(file.size, transfer.chunkSize) }
            if (!allChunksPresent) return errorResponse(Response.Status.CONFLICT, "Some chunks are still missing")
            val destinations = finalizeTransfer(transfer)
            transfer.state = "completed"
            appendHistory(transfer, "completed", destinations)
            incomingSessionFolder(id).deleteRecursively()
            notify(
                id.hashCode(),
                "LoBBY transfer complete",
                "Received ${transfer.info.files.size} file(s) from ${transfer.info.senderName}",
                id,
                previewCandidates = transfer.info.files.mapIndexed { idx, spec ->
                    LobbyNotifications.PreviewCandidate(destinations.getOrElse(idx) { "" }, spec.name, spec.mimeType, spec.size, spec.preview)
                }
            )
            onTransferChanged?.invoke()
            jsonResponse(JSONObject().put("status", "completed")).apply {
                addHeader("Connection", "close")
            }
        } catch (e: Exception) {
            transfer.state = "failed"
            appendHistory(transfer, "failed", null)
            persistIncomingTransfer(transfer)
            onTransferChanged?.invoke()
            errorResponse(Response.Status.INTERNAL_ERROR, e.message ?: "Could not finalize received files")
        } finally {
            transfer.finalizing.set(false)
        }
    }

    private fun finalizeTransfer(transfer: IncomingTransfer): List<String> {
        val prepared = mutableListOf<PreparedDestination>()
        val reservedNames = mutableSetOf<String>()
        val fileRoot = sharedFileRoot
        val documentRoot = if (fileRoot == null) sharedRoot?.takeIf { it.exists() && it.isDirectory } else null
        if (fileRoot == null && documentRoot == null) throw IllegalStateException("Choose a shared folder in LoBBY")

        try {
            transfer.files.forEachIndexed { index, incoming ->
                val finalName = uniqueDestinationName(incoming.name, reservedNames)
                reservedNames += finalName
                if (fileRoot != null) {
                    if (!fileRoot.exists() && !fileRoot.mkdirs()) throw IllegalStateException("Shared folder is unavailable")
                    val staging = File(fileRoot, ".lobby-${transfer.info.id}-$index.part")
                    if (incoming.temp.canonicalFile != staging.canonicalFile) {
                        if (staging.exists() && !staging.delete()) throw IllegalStateException("Could not clear previous staging file")
                        if (!incoming.temp.renameTo(staging)) {
                            FileInputStream(incoming.temp).use { input ->
                                FileOutputStream(staging).use { output ->
                                    input.copyTo(output, 1024 * 1024)
                                    output.fd.sync()
                                }
                            }
                        }
                    }
                    prepared += PreparedDestination(finalName, stagingFile = staging)
                } else {
                    val root = documentRoot!!
                    val stagingName = ".lobby-${transfer.info.id}-$index.part"
                    root.findFile(stagingName)?.let { if (!it.delete()) throw IllegalStateException("Could not clear previous staging document") }
                    val staging = root.createFile(incoming.mime, stagingName)
                        ?: throw IllegalStateException("Could not create staging document for ${incoming.name}")
                    try {
                        context.contentResolver.openOutputStream(staging.uri, "w")?.use { output ->
                            FileInputStream(incoming.temp).use { input -> input.copyTo(output, 1024 * 1024) }
                            output.flush()
                        } ?: throw IllegalStateException("Could not write staging document for ${incoming.name}")
                    } catch (error: Exception) {
                        staging.delete()
                        throw error
                    }
                    prepared += PreparedDestination(finalName, stagingDocument = staging)
                }
            }

            prepared.forEach { entry ->
                if (fileRoot != null) {
                    val staging = entry.stagingFile ?: throw IllegalStateException("Missing staged file")
                    val destination = File(fileRoot, entry.name)
                    if (destination.exists()) throw IllegalStateException("A file named ${entry.name} appeared during transfer finalization")
                    if (!staging.renameTo(destination)) throw IllegalStateException("Could not finalize ${entry.name}")
                    entry.committedFile = destination
                } else {
                    val root = documentRoot!!
                    if (root.findFile(entry.name) != null) throw IllegalStateException("A file named ${entry.name} appeared during transfer finalization")
                    val staging = entry.stagingDocument ?: throw IllegalStateException("Missing staged document")
                    if (!staging.renameTo(entry.name)) throw IllegalStateException("Could not finalize ${entry.name}")
                    entry.committedDocument = root.findFile(entry.name)
                        ?: throw IllegalStateException("Finalized document ${entry.name} cannot be found")
                }
            }

            return prepared.map { entry ->
                entry.committedFile?.let { Uri.fromFile(it).toString() }
                    ?: entry.committedDocument?.uri?.toString()
                    ?: throw IllegalStateException("Finalized file ${entry.name} is unavailable")
            }
        } catch (error: Exception) {
            prepared.forEach { entry ->
                entry.stagingFile?.delete()
                entry.stagingDocument?.delete()
                entry.committedFile?.delete()
                entry.committedDocument?.delete()
            }
            throw error
        }
    }

    private fun uniqueDestinationName(original: String, reserved: Set<String> = emptySet()): String {
        val root = sharedFileRoot?.let { DocumentFile.fromFile(it) } ?: sharedRoot ?: return original
        fun available(name: String): Boolean = name !in reserved && root.findFile(name) == null
        if (available(original)) return original
        val dot = original.lastIndexOf('.')
        val base = if (dot > 0) original.substring(0, dot) else original
        val extension = if (dot > 0) original.substring(dot) else ""
        var index = 1
        while (index < 10000) {
            val candidate = "$base ($index)$extension"
            if (available(candidate)) return candidate
            index++
        }
        throw IllegalStateException("Too many files with the same name")
    }

    private fun cancelTransfer(session: IHTTPSession, path: String): Response {
        val id = path.removePrefix("${LobbyApi.ROOT}/transfers/").removeSuffix("/cancel")
        val transfer = incomingTransfers[id] ?: return errorResponse(Response.Status.NOT_FOUND, "Transfer not found")
        val body = try {
            readJsonBody(session)
        } catch (error: Exception) {
            return errorResponse(Response.Status.BAD_REQUEST, error.message ?: "Invalid cancellation request")
        }
        val senderId = body.optString("senderId")
        val timestamp = body.optLong("timestamp", 0L)
        val signature = body.optString("signature")
        if (senderId != transfer.info.senderId || kotlin.math.abs(System.currentTimeMillis() - timestamp) > 120_000L) {
            return errorResponse(Response.Status.FORBIDDEN, "Transfer cancellation identity is invalid")
        }
        val canonical = LobbyWire.cancellationCanonical(id, senderId, timestamp).toByteArray(Charsets.UTF_8)
        if (!LobbyIdentity.verify(transfer.senderPublicKey, canonical, signature)) {
            return errorResponse(Response.Status.FORBIDDEN, "Transfer cancellation signature failed")
        }
        synchronized(transfer) {
            if (transfer.state == "completed") return jsonResponse(JSONObject().put("status", "completed"))
            if (transfer.state in setOf("declined", "cancelled", "failed")) return jsonResponse(JSONObject().put("status", transfer.state))
            if (!transfer.finalizing.compareAndSet(false, true)) return errorResponse(Response.Status.CONFLICT, "Transfer is being finalized")
        }
        try {
            val deadline = System.currentTimeMillis() + 10_000L
            while (transfer.files.any { it.inFlightChunks.isNotEmpty() } && System.currentTimeMillis() < deadline) {
                Thread.sleep(40L)
            }
            if (transfer.files.any { it.inFlightChunks.isNotEmpty() }) {
                return errorResponse(Response.Status.CONFLICT, "Transfer chunks are still closing; retry cancellation")
            }
            transfer.state = "cancelled"
            appendHistory(transfer, "cancelled", null)
            incomingSessionFolder(id).deleteRecursively()
            onTransferChanged?.invoke()
            return jsonResponse(JSONObject().put("status", "cancelled")).apply {
                addHeader("Connection", "close")
            }
        } finally {
            transfer.finalizing.set(false)
        }
    }

    private fun verifySessionRequest(transfer: IncomingTransfer, session: IHTTPSession, path: String): Boolean {
        val header = session.headers["x-lobby-session"]
        val nonce = LobbyCrypto.verifySessionAuthHeader(transfer.sessionKey, header, session.method.name, path) ?: return false
        val now = System.currentTimeMillis()
        usedSessionNonces.entries.removeIf { now - it.value > 180_000L }
        return usedSessionNonces.putIfAbsent("${transfer.info.id}:$nonce", now) == null
    }

    private fun transferStatus(path: String): Response {
        val id = path.removePrefix("${LobbyApi.ROOT}/transfers/")
        val transfer = incomingTransfers[id] ?: return errorResponse(Response.Status.NOT_FOUND, "Transfer not found")
        return jsonResponse(
            LobbyProtocolJson.transferStatusJson(
                status = transfer.state,
                receivedBytes = transfer.completedBytes.get(),
                totalBytes = transfer.info.totalBytes,
                fileCount = transfer.info.files.size,
                receiverDeviceId = ownIdentity().deviceId,
                receiverEphemeralPublicKey = transfer.receiverEphemeralPublicKey,
                receiverEphemeralSignature = transfer.receiverEphemeralSignature
            )
        )
    }

    @Synchronized
    private fun persistIncomingTransfer(transfer: IncomingTransfer) {
        if (transfer.state in setOf("completed", "declined", "cancelled", "failed")) {
            incomingSessionFolder(transfer.info.id).deleteRecursively()
            return
        }
        val folder = incomingSessionFolder(transfer.info.id)
        if (!folder.exists() && !folder.mkdirs()) return
        val fileArray = JSONArray()
        transfer.info.files.forEachIndexed { index, fileInfo ->
            val completed = transfer.files.getOrNull(index)?.completedChunks.orEmpty()
            fileArray.put(
                JSONObject()
                    .put("name", fileInfo.name)
                    .put("size", fileInfo.size)
                    .put("mime", fileInfo.mimeType)
                    .put("completed", JSONArray().apply { completed.sorted().forEach { put(it) } })
            )
        }
        val manifest = JSONObject()
            .put("id", transfer.info.id)
            .put("senderId", transfer.info.senderId)
            .put("senderName", transfer.info.senderName)
            .put("senderPublicKey", transfer.senderPublicKey)
            .put("chunkSize", transfer.chunkSize)
            .put("sessionKey", LobbyCrypto.encodeKey(transfer.sessionKey))
            .put("receiverEphemeralPublicKey", transfer.receiverEphemeralPublicKey)
            .put("receiverEphemeralSignature", transfer.receiverEphemeralSignature)
            .put("totalBytes", transfer.info.totalBytes)
            .put("createdAt", transfer.info.createdAt)
            .put("state", transfer.state)
            .put("files", fileArray)
        val temp = File(folder, "session.json.tmp")
        val target = File(folder, "session.json")
        try {
            temp.writeText(manifest.toString(), Charsets.UTF_8)
            if (!temp.renameTo(target)) {
                target.delete()
                if (!temp.renameTo(target)) temp.delete()
            }
        } catch (_: Exception) {
            temp.delete()
        }
    }

    private fun restoreIncomingTransfers() {
        val root = File(context.filesDir, "lobby-incoming")
        if (!root.exists()) return
        root.listFiles()?.filter { it.isDirectory }?.forEach { folder ->
            try {
                val manifestFile = File(folder, "session.json")
                if (!manifestFile.isFile) return@forEach
                val manifest = JSONObject(manifestFile.readText(Charsets.UTF_8))
                val id = manifest.getString("id")
                if (!id.matches(Regex("[A-Za-z0-9_-]{16,80}"))) return@forEach
                val state = manifest.optString("state", "pending")
                if (state !in setOf("pending", "accepted", "receiving")) {
                    folder.deleteRecursively()
                    return@forEach
                }
                val filesJson = manifest.getJSONArray("files")
                val infos = mutableListOf<TransferFileInfo>()
                val incomingFiles = mutableListOf<IncomingFile>()
                var received = 0L
                for (index in 0 until filesJson.length()) {
                    val item = filesJson.getJSONObject(index)
                    val name = app.localbridge.shared.sanitizeIncomingFileName(item.getString("name"))
                    val size = item.getLong("size")
                    val mime = item.optString("mime", "application/octet-stream")
                    val temp = File(folder, "file-$index.part")
                    val completed = ConcurrentHashMap.newKeySet<Int>()
                    val completedArray = item.optJSONArray("completed") ?: JSONArray()
                    for (chunkIndex in 0 until completedArray.length()) {
                        val value = completedArray.optInt(chunkIndex, -1)
                        if (value >= 0) completed.add(value)
                    }
                    if (state != "pending") {
                        if (!temp.isFile || temp.length() != size) {
                            RandomAccessFile(temp, "rw").use { it.setLength(size) }
                            completed.clear()
                        }
                        val chunkSize = manifest.getLong("chunkSize")
                        received += completed.sumOf { chunk ->
                            val offset = chunk.toLong() * chunkSize
                            if (offset < size) minOf(chunkSize, size - offset) else 0L
                        }
                    }
                    infos += TransferFileInfo(name, size, mime)
                    incomingFiles += IncomingFile(name, size, mime, temp, completed)
                }
                val total = manifest.optLong("totalBytes", infos.sumOf { it.size })
                val info = IncomingTransferInfo(
                    id = id,
                    senderName = manifest.optString("senderName", "LoBBY device"),
                    files = infos,
                    totalBytes = total,
                    status = state,
                    senderId = manifest.getString("senderId"),
                    createdAt = manifest.optLong("createdAt", System.currentTimeMillis())
                )
                val transfer = IncomingTransfer(
                    info,
                    manifest.getString("senderPublicKey"),
                    manifest.getLong("chunkSize"),
                    LobbyCrypto.decodeKey(manifest.getString("sessionKey")),
                    manifest.getString("receiverEphemeralPublicKey"),
                    manifest.getString("receiverEphemeralSignature"),
                    if (state == "pending") emptyList() else incomingFiles,
                    state
                )
                transfer.completedBytes.set(received)
                incomingTransfers[id] = transfer
                usedTransferIds.add(id)
            } catch (error: Exception) {
                android.util.Log.w("LoBBY", "Skipping an invalid saved transfer session", error)
            }
        }
    }

    private fun appendHistory(transfer: IncomingTransfer, status: String, destinations: List<String>?) {
        if (!recordHistory) return
        transfer.info.files.forEachIndexed { index, file ->
            TransferHistoryStore.add(
                context,
                TransferHistoryEntry(
                    transfer.info.id, file.name, transfer.info.senderName, file.size, file.mimeType,
                    System.currentTimeMillis(), status, destinations?.getOrNull(index).orEmpty()
                )
            )
        }
    }

    private fun verifyBenchmarkCaller(session: IHTTPSession, canonical: String): String? {
        val parts = session.headers[LobbyWire.BENCHMARK_HEADER.lowercase()]?.split(':') ?: return null
        if (parts.size != 4) return null
        val senderId = parts[0]
        val timestamp = parts[1].toLongOrNull() ?: return null
        val nonce = parts[2]
        if (!senderId.matches(Regex("[a-fA-F0-9]{32}")) ||
            !nonce.matches(Regex("[A-Za-z0-9]{16,64}")) ||
            kotlin.math.abs(System.currentTimeMillis() - timestamp) > 120_000L
        ) return null
        val trusted = LobbyIdentity.findTrustedPeer(context, senderId) ?: return null
        if (!LobbyIdentity.verify(trusted.publicKey, canonical.toByteArray(Charsets.UTF_8), parts[3])) return null
        val now = System.currentTimeMillis()
        usedSessionNonces.entries.removeIf { now - it.value > 180_000L }
        if (usedSessionNonces.putIfAbsent("bench:$senderId:$nonce", now) != null) return null
        return senderId
    }

    private fun benchmarkChunk(session: IHTTPSession, path: String): Response {
        val match = Regex("^/api/lobby/v1/benchmark/([A-Fa-f0-9]{32})/(\\d+)/(\\d+)/(\\d+)/(\\d+)$").matchEntire(path)
            ?: return errorResponse(Response.Status.BAD_REQUEST, "Invalid benchmark route")
        val id = match.groupValues[1]
        val fileCount = match.groupValues[2].toIntOrNull() ?: return errorResponse(Response.Status.BAD_REQUEST, "Invalid benchmark file count")
        val chunksPerFile = match.groupValues[3].toIntOrNull() ?: return errorResponse(Response.Status.BAD_REQUEST, "Invalid benchmark chunk count")
        val fileIndex = match.groupValues[4].toIntOrNull() ?: return errorResponse(Response.Status.BAD_REQUEST, "Invalid benchmark file index")
        val chunkIndex = match.groupValues[5].toIntOrNull() ?: return errorResponse(Response.Status.BAD_REQUEST, "Invalid benchmark chunk index")
        val payloadSize = session.headers["content-length"]?.toIntOrNull()
            ?: return errorResponse(Response.Status.LENGTH_REQUIRED, "Benchmark content length is required")
        if (!LobbyWire.validBenchmarkPayloadSize(payloadSize.toLong())) {
            return errorResponse(Response.Status.BAD_REQUEST, "Benchmark payload size is out of range")
        }
        if (!LobbyWire.validBenchmarkChunkConfig(fileCount, chunksPerFile, fileIndex, chunkIndex)) {
            return errorResponse(Response.Status.BAD_REQUEST, "Benchmark configuration is out of range")
        }
        val parts = session.headers[LobbyWire.BENCHMARK_HEADER.lowercase()]?.split(':') ?: return errorResponse(Response.Status.FORBIDDEN, "Benchmark identity is required")
        if (parts.size != 4) return errorResponse(Response.Status.FORBIDDEN, "Invalid benchmark identity")
        val timestamp = parts[1].toLongOrNull() ?: return errorResponse(Response.Status.FORBIDDEN, "Invalid benchmark timestamp")
        val nonce = parts[2]
        val canonical = LobbyWire.benchmarkCanonical(
            deviceId = parts[0],
            timestamp = timestamp,
            nonce = nonce,
            testId = id,
            fileCount = fileCount,
            chunksPerFile = chunksPerFile,
            fileIndex = fileIndex,
            chunkIndex = chunkIndex,
            payloadSize = payloadSize
        )
        val senderId = verifyBenchmarkCaller(session, canonical)
            ?: return errorResponse(Response.Status.FORBIDDEN, "Benchmark identity or signature is invalid")

        val now = System.currentTimeMillis()
        benchmarkSessions.entries.removeIf { entry ->
            val expired = now - entry.value.createdAt > 15L * 60L * 1000L
            if (expired) entry.value.directory.deleteRecursively()
            expired
        }
        val benchmark = try {
            benchmarkSessions.computeIfAbsent(id) {
                val directory = File(context.cacheDir, "lobby-bench-$id")
                if (directory.exists()) directory.deleteRecursively()
                if (!directory.mkdirs()) throw IllegalStateException("Could not create benchmark staging folder")
                BenchmarkSession(id, senderId, fileCount, chunksPerFile, directory)
            }
        } catch (error: Exception) {
            return errorResponse(Response.Status.INTERNAL_ERROR, error.message ?: "Could not prepare benchmark")
        }
        if (benchmark.senderId != senderId || benchmark.fileCount != fileCount || benchmark.chunksPerFile != chunksPerFile) {
            return errorResponse(Response.Status.CONFLICT, "Benchmark session configuration changed")
        }

        val parsed = HashMap<String, String>()
        session.parseBody(parsed)
        val payloadPath = parsed["content"] ?: return errorResponse(Response.Status.BAD_REQUEST, "Missing benchmark payload")
        val payload = File(payloadPath)
        if (payload.length() != payloadSize.toLong()) {
            payload.delete()
            return errorResponse(Response.Status.BAD_REQUEST, "Benchmark payload size mismatch")
        }
        val completed = benchmark.completed.computeIfAbsent(fileIndex) { ConcurrentHashMap.newKeySet<Int>() }
        val inFlight = benchmark.inFlight.computeIfAbsent(fileIndex) { ConcurrentHashMap.newKeySet<Int>() }
        if (chunkIndex in completed) {
            payload.delete()
            return jsonResponse(JSONObject().put("ok", true).put("duplicate", true))
        }
        if (!inFlight.add(chunkIndex)) {
            payload.delete()
            return errorResponse(Response.Status.CONFLICT, "Benchmark chunk is already in progress")
        }
        return try {
            val target = benchmark.files.computeIfAbsent(fileIndex) {
                File(benchmark.directory, "file-$fileIndex.part").also { file ->
                    RandomAccessFile(file, "rw").use { it.setLength(chunksPerFile.toLong() * payloadSize) }
                }
            }
            RandomAccessFile(target, "rw").use { output ->
                output.seek(chunkIndex.toLong() * payloadSize)
                FileInputStream(payload).use { input ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                }
                output.fd.sync()
            }
            completed.add(chunkIndex)
            jsonResponse(JSONObject().put("ok", true).put("receivedBytes", payloadSize))
        } catch (error: Exception) {
            errorResponse(Response.Status.INTERNAL_ERROR, error.message ?: "Benchmark write failed")
        } finally {
            inFlight.remove(chunkIndex)
            payload.delete()
        }
    }

    private fun cleanupBenchmark(session: IHTTPSession, path: String): Response {
        val match = Regex("^/api/lobby/v1/benchmark/([A-Fa-f0-9]{32})$").matchEntire(path)
            ?: return errorResponse(Response.Status.BAD_REQUEST, "Invalid benchmark cleanup route")
        val id = match.groupValues[1]
        val parts = session.headers[LobbyWire.BENCHMARK_HEADER.lowercase()]?.split(':') ?: return errorResponse(Response.Status.FORBIDDEN, "Benchmark identity is required")
        if (parts.size != 4) return errorResponse(Response.Status.FORBIDDEN, "Invalid benchmark identity")
        val timestamp = parts[1].toLongOrNull() ?: return errorResponse(Response.Status.FORBIDDEN, "Invalid benchmark timestamp")
        val nonce = parts[2]
        val canonical = LobbyWire.benchmarkCleanupCanonical(
            deviceId = parts[0],
            timestamp = timestamp,
            nonce = nonce,
            testId = id
        )
        val senderId = verifyBenchmarkCaller(session, canonical)
            ?: return errorResponse(Response.Status.FORBIDDEN, "Benchmark cleanup authentication failed")
        val benchmark = benchmarkSessions[id]
        if (benchmark != null && benchmark.senderId != senderId) return errorResponse(Response.Status.FORBIDDEN, "Benchmark owner mismatch")
        benchmarkSessions.remove(id)?.directory?.deleteRecursively()
        return jsonResponse(JSONObject().put("ok", true))
    }
}
