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
import app.localbridge.shared.core.LobbyBenchmarkProtocol
import app.localbridge.shared.core.LobbyBenchmarkStore
import app.localbridge.shared.core.LobbyChunkProtocol
import app.localbridge.shared.core.LobbyCrypto
import app.localbridge.shared.core.LobbyFileNames
import app.localbridge.shared.core.LobbyFileSafety
import app.localbridge.shared.core.LobbyIdentityCrypto
import app.localbridge.shared.core.LobbyPairingProtocol
import app.localbridge.shared.core.LobbyProtocolJson
import app.localbridge.shared.core.LobbyRequestAuth
import app.localbridge.shared.core.LobbyRoutes
import app.localbridge.shared.core.LobbySessionCheckpoint
import app.localbridge.shared.core.LobbyTransferProtocol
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
    private val sharePath: String,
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
    private val benchmarkStore = LobbyBenchmarkStore(context.cacheDir)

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
        val inFlightChunks: MutableSet<Int> = ConcurrentHashMap.newKeySet(),
        @Volatile var destinationName: String? = null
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
        LobbyBenchmarkStore.cleanupStaleDirectories(context.cacheDir)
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
        path.startsWith("${LobbyApi.ROOT}/transfers/") && path.endsWith("/pause") && session.method == Method.POST ->
            handlePauseRoute(session, path, paused = true)
        path.startsWith("${LobbyApi.ROOT}/transfers/") && path.endsWith("/resume") && session.method == Method.POST ->
            handlePauseRoute(session, path, paused = false)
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
        return jsonResponse(identityJson(identity).put("protocol", 1).put("sharePath", sharePath))
    }

    private fun createPairRequest(session: IHTTPSession): Response {
        val now = System.currentTimeMillis()
        pendingPairs.entries.removeIf { LobbyPairingProtocol.isExpired(it.value.createdAt, now) }
        val body = readJsonBody(session)
        val verified = when (val check = LobbyPairingProtocol.verifyRequest(
            peerId = body.getString("deviceId"),
            publicKey = body.getString("publicKey"),
            nonce = body.getString("nonce"),
            signature = body.getString("signature"),
            name = body.optString("name", "LoBBY device"),
            rawAvatarId = body.optString("avatarId", ""),
            rawAvatarColorId = body.optString("avatarColorId", ""),
            invalidIdentityStatus = 403,
            invalidNonceStatus = 403,
            rejectBlankIdentity = false,
            localIdentity = ::ownIdentity
        )) {
            is LobbyPairingProtocol.RequestCheck.Valid -> check
            is LobbyPairingProtocol.RequestCheck.Rejected ->
                return errorResponse(responseStatus(check.statusCode), check.message)
        }
        val request = PendingPair(
            nonce = verified.request.nonce,
            peerId = verified.request.peerId,
            peerName = verified.request.peerName,
            peerAvatarId = verified.request.avatarId,
            peerAvatarColorId = verified.request.avatarColorId,
            publicKey = verified.request.publicKey,
            code = verified.request.code,
            createdAt = System.currentTimeMillis()
        )
        pendingPairs[request.nonce] = request
        onTransferChanged?.invoke()
        notify(request.nonce.hashCode(), "LoBBY pairing request", "${request.peerName} · verification code ${request.code}", openInbox = false)
        return jsonResponse(
            JSONObject()
                .put("status", "pending")
                .put("nonce", request.nonce)
                .put("code", request.code)
                .put("identity", identityJson(verified.localIdentity))
        ).apply {
            addHeader("Connection", "close")
        }
    }

    private fun activePendingPairs(): List<PendingPair> {
        val now = System.currentTimeMillis()
        return pendingPairs.values
            .filter { LobbyPairingProtocol.isActive(it.state, it.createdAt, now) }
            .sortedBy { it.createdAt }
    }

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
        if (LobbyPairingProtocol.isExpired(request.createdAt)) {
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
        val trusted = LobbyIdentity.findTrustedPeer(context, senderId)
        val request = when (val check = LobbyTransferProtocol.verifyRequest(
            transferId = transferId,
            timestamp = timestamp,
            senderId = senderId,
            senderPublicKey = senderPublicKey,
            chunkSize = requestedChunkSize,
            senderEphemeralPublicKey = senderEphemeralPublicKey,
            senderName = senderNameClaim,
            signature = signature,
            filesJson = filesJson,
            rawFilesJson = filesJson.toString(),
            trustedPeer = trusted,
            usedTransferIds = usedTransferIds,
            sanitizeName = { app.localbridge.shared.sanitizeIncomingFileName(it) },
            normalizePreview = LobbyTransferProtocol::normalizedPreview
        )) {
            is LobbyTransferProtocol.RequestCheck.Valid -> check
            is LobbyTransferProtocol.RequestCheck.Rejected -> return errorResponse(
                responseStatus(check.statusCode),
                check.message
            )
        }
        val files = request.files
        val total = request.totalBytes
        val nowForCleanup = System.currentTimeMillis()
        incomingTransfers.entries.removeIf {
            nowForCleanup - it.value.info.createdAt > 24L * 60L * 60L * 1000L &&
                it.value.state in setOf("completed", "declined", "cancelled", "failed")
        }
        val own = ownIdentity()
        val session = when (val setup = LobbyTransferProtocol.establishReceiverSession(
            transferId = transferId,
            senderId = senderId,
            senderEphemeralPublicKey = senderEphemeralPublicKey,
            receiverId = own.deviceId,
            sign = { LobbyIdentity.sign(context, it) }
        )) {
            is LobbyTransferProtocol.SessionSetup.Valid -> setup.session
            is LobbyTransferProtocol.SessionSetup.Rejected ->
                return errorResponse(responseStatus(setup.statusCode), setup.message)
        }
        val sessionKey = session.sessionKey
        val receiverEphemeralPublicKey = session.receiverEphemeralPublicKey
        val receiverEphemeralSignature = session.receiverEphemeralSignature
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
                LobbyFileSafety.deleteRecursivelyNoFollow(incomingSessionFolder(transferId))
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

    fun setTransferPaused(id: String, paused: Boolean): String {
        val transfer = incomingTransfers[id] ?: return "expired"
        synchronized(transfer) {
            if (paused) {
                if (transfer.state !in setOf("accepted", "receiving") || transfer.finalizing.get()) return transfer.state
                transfer.state = "paused"
                transfer.speedBytesPerSecond = 0.0
            } else {
                if (transfer.state != "paused") return transfer.state
                transfer.state = "receiving"
                transfer.lastSpeedBytes = transfer.completedBytes.get()
                transfer.lastSpeedAtNanos = System.nanoTime()
            }
            persistIncomingTransfer(transfer)
        }
        onTransferChanged?.invoke()
        return transfer.state
    }

    private fun handlePauseRoute(session: IHTTPSession, path: String, paused: Boolean): Response {
        val suffix = if (paused) "/pause" else "/resume"
        val id = path.removePrefix("${LobbyApi.ROOT}/transfers/").removeSuffix(suffix)
        if (!LobbyRoutes.TRANSFER_ID.matches(id)) {
            return errorResponse(Response.Status.NOT_FOUND, "Transfer not found")
        }
        val transfer = incomingTransfers[id]
            ?: return errorResponse(Response.Status.NOT_FOUND, "Transfer not found")
        if (!verifySessionRequest(transfer, session, path)) {
            return errorResponse(Response.Status.FORBIDDEN, "Transfer session authentication failed")
        }
        synchronized(transfer) {
            if (paused) {
                if (transfer.state in setOf("accepted", "receiving") && !transfer.finalizing.get()) {
                    transfer.state = "paused"
                    transfer.speedBytesPerSecond = 0.0
                    persistIncomingTransfer(transfer)
                } else if (transfer.state == "paused") {
                    // Already paused: idempotent.
                } else if (transfer.state == "finalizing" || transfer.finalizing.get()) {
                    return errorResponse(Response.Status.CONFLICT, "Transfer is being finalized")
                } else {
                    return errorResponse(Response.Status.CONFLICT, "Transfer is not active")
                }
            } else {
                if (transfer.state == "paused") {
                    transfer.state = "receiving"
                    transfer.lastSpeedBytes = transfer.completedBytes.get()
                    transfer.lastSpeedAtNanos = System.nanoTime()
                    persistIncomingTransfer(transfer)
                } else if (transfer.state !in setOf("accepted", "receiving", "finalizing")) {
                    return errorResponse(Response.Status.CONFLICT, "Transfer is not active")
                }
            }
        }
        onTransferChanged?.invoke()
        return jsonResponse(JSONObject().put("status", transfer.state))
    }

    fun pendingTransfers(): List<IncomingTransferInfo> {
        val native = incomingTransfers.values
            .filter { it.state != "finalizing" && LobbySessionCheckpoint.isActiveOrPausedState(it.state) }
            .map { transfer ->
                val perFile = transfer.info.files.mapIndexed { index, fileInfo ->
                    val incomingFile = transfer.files.getOrNull(index) ?: return@mapIndexed 0L
                    LobbyWire.receivedBytesForChunks(incomingFile.completedChunks, transfer.chunkSize, fileInfo.size)
                }
                transfer.info.copy(
                    status = transfer.state,
                    receivedBytes = transfer.completedBytes.get(),
                    fileReceivedBytes = perFile,
                    speedBytesPerSecond = transfer.speedBytesPerSecond,
                    etaSeconds = LobbyWire.transferEtaSeconds(
                        transfer.info.totalBytes,
                        transfer.completedBytes.get(),
                        transfer.speedBytesPerSecond
                    )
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
        val route = when (val parsed = LobbyChunkProtocol.parseRoute(path)) {
            is LobbyChunkProtocol.RouteCheck.Valid -> parsed.route
            is LobbyChunkProtocol.RouteCheck.Rejected ->
                return errorResponse(responseStatus(parsed.statusCode), parsed.message)
        }
        val transfer = incomingTransfers[route.transferId]
            ?: return errorResponse(Response.Status.NOT_FOUND, "Transfer session not found")
        if (!verifySessionRequest(transfer, session, path)) {
            return errorResponse(Response.Status.FORBIDDEN, "Transfer session authentication failed")
        }
        val file = transfer.files.getOrNull(route.fileIndex)
            ?: return errorResponse(Response.Status.NOT_FOUND, "File index not found")
        val window = when (val checked = LobbyChunkProtocol.validateWindow(
            route = route,
            fileSize = file.size,
            chunkSize = transfer.chunkSize,
            contentLengthHeader = session.headers["content-length"]
        )) {
            is LobbyChunkProtocol.WindowCheck.Valid -> checked.window
            is LobbyChunkProtocol.WindowCheck.Rejected ->
                return errorResponse(responseStatus(checked.statusCode), checked.message)
        }
        val fileIndex = route.fileIndex
        val chunkIndex = route.chunkIndex
        val offset = window.offset
        val expectedLength = window.length
        val expectedEncryptedLength = window.encryptedLength
        val contentLength = window.contentLength

        // Register the request before reading its body. Cancellation/finalization uses
        // the same monitor, so it cannot remove the session directory under an upload.
        synchronized(transfer) {
            if (transfer.state == "paused") {
                return errorResponse(Response.Status.CONFLICT, "Transfer is paused")
            }
            if (!LobbySessionCheckpoint.isAcceptingChunksState(transfer.state) || transfer.finalizing.get()) {
                return errorResponse(Response.Status.CONFLICT, "Transfer is not accepting chunks")
            }
            if (!file.inFlightChunks.add(chunkIndex)) {
                return errorResponse(Response.Status.CONFLICT, "This chunk is already being written")
            }
        }

        try {
            if (file.completedChunks.contains(chunkIndex)) {
                LobbyChunkProtocol.drainStream(session.inputStream, expectedEncryptedLength)
                return jsonResponse(
                    LobbyProtocolJson.chunkProgressJson(transfer.completedBytes.get(), transfer.info.totalBytes)
                )
            }

            LobbyCrypto.decryptStreamToFile(
                session.inputStream, file.temp, expectedLength, transfer.sessionKey,
                transfer.info.id, fileIndex, chunkIndex, offset
            )
            if (file.completedChunks.add(chunkIndex)) transfer.completedBytes.addAndGet(expectedLength)
            updateReceiveSpeed(transfer)
            synchronized(transfer) {
                if (transfer.state == "accepted" || transfer.state == "receiving") {
                    transfer.state = "receiving"
                }
            }
            val nowNanos = System.nanoTime()
            if (nowNanos - transfer.lastPersistAtNanos >= 1_000_000_000L) {
                transfer.lastPersistAtNanos = nowNanos
                persistIncomingTransfer(transfer)
            }
            onTransferChanged?.invoke()
            return jsonResponse(
                LobbyProtocolJson.chunkProgressJson(transfer.completedBytes.get(), transfer.info.totalBytes)
            )
        } catch (error: Exception) {
            return errorResponse(Response.Status.BAD_REQUEST, error.message ?: "Could not authenticate chunk")
        } finally {
            file.inFlightChunks.remove(chunkIndex)
        }
    }

    private fun updateReceiveSpeed(transfer: IncomingTransfer) {
        synchronized(transfer) {
            val sample = LobbyWire.nextSpeedSample(
                previousSpeed = transfer.speedBytesPerSecond,
                lastSpeedBytes = transfer.lastSpeedBytes,
                lastSpeedAtNanos = transfer.lastSpeedAtNanos,
                completedBytes = transfer.completedBytes.get(),
                nowNanos = System.nanoTime()
            ) ?: return
            transfer.speedBytesPerSecond = sample.bytesPerSecond
            transfer.lastSpeedBytes = sample.lastSpeedBytes
            transfer.lastSpeedAtNanos = sample.lastSpeedAtNanos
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
            when (val check = LobbyChunkProtocol.checkCompletionStart(transfer.state)) {
                LobbyChunkProtocol.CompletionCheck.AlreadyCompleted -> {
                    LobbyFileSafety.deleteRecursivelyNoFollow(incomingSessionFolder(id))
                    return jsonResponse(JSONObject().put("status", "completed")).apply { addHeader("Connection", "close") }
                }
                is LobbyChunkProtocol.CompletionCheck.Rejected ->
                    return errorResponse(responseStatus(check.statusCode), check.message)
                LobbyChunkProtocol.CompletionCheck.Ready -> Unit
            }
            if (!transfer.finalizing.compareAndSet(false, true)) return errorResponse(Response.Status.CONFLICT, "Transfer is already being finalized")
        }
        return try {
            if (!LobbyChunkProtocol.awaitInFlightChunks { transfer.files.any { it.inFlightChunks.isNotEmpty() } }) {
                return errorResponse(Response.Status.CONFLICT, "Transfer chunks are still being written; retry completion")
            }
            if (transfer.state != "finalizing") {
                val allChunksPresent = LobbyChunkProtocol.hasAllChunks(
                    transfer.files.map { LobbyChunkProtocol.FileChunkState(it.size, it.completedChunks.size) },
                    transfer.chunkSize
                )
                if (!allChunksPresent) return errorResponse(Response.Status.CONFLICT, "Some chunks are still missing")
                synchronized(transfer) {
                    planFinalization(transfer)
                    transfer.state = "finalizing"
                }
                persistIncomingTransfer(transfer)
            } else if (transfer.files.any { it.destinationName.isNullOrBlank() }) {
                throw IllegalStateException("Missing finalization plan")
            }
            val destinations = finalizeTransfer(transfer)
            transfer.state = "completed"
            appendHistory(transfer, "completed", destinations)
            LobbyFileSafety.deleteRecursivelyNoFollow(incomingSessionFolder(id))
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
            if (transfer.state == "finalizing") {
                runCatching { persistIncomingTransfer(transfer) }
            }
            onTransferChanged?.invoke()
            errorResponse(Response.Status.INTERNAL_ERROR, e.message ?: "Could not finalize received files")
        } finally {
            transfer.finalizing.set(false)
        }
    }

    private fun planFinalization(transfer: IncomingTransfer) {
        val fileRoot = sharedFileRoot
        val documentRoot = if (fileRoot == null) sharedRoot?.takeIf { it.exists() && it.isDirectory } else null
        if (fileRoot == null && documentRoot == null) throw IllegalStateException("Choose a shared folder in LoBBY")
        if (fileRoot != null) {
            if (LobbyFileSafety.isSymbolicLink(fileRoot)) throw IllegalStateException("Shared folder is unavailable")
            if (!fileRoot.exists() && !fileRoot.mkdirs()) throw IllegalStateException("Shared folder is unavailable")
        }
        val reserved = mutableSetOf<String>()
        transfer.files.forEach { incoming ->
            val finalName = uniqueDestinationName(incoming.name, reserved)
            val safeName = if (fileRoot != null) {
                LobbyFileSafety.directChild(fileRoot, finalName).name
            } else {
                requireSafeDocumentName(finalName)
            }
            reserved += safeName
            incoming.destinationName = safeName
        }
    }

    private fun requireSafeDocumentName(name: String): String {
        require(
            name.isNotBlank() &&
                name.length <= 1024 &&
                name != "." &&
                name != ".." &&
                '/' !in name &&
                '\\' !in name &&
                '\u0000' !in name
        ) { "Unsafe destination name" }
        return name
    }

    private fun finalizeTransfer(transfer: IncomingTransfer): List<String> {
        val fileRoot = sharedFileRoot
        val documentRoot = if (fileRoot == null) sharedRoot?.takeIf { it.exists() && it.isDirectory } else null
        if (fileRoot == null && documentRoot == null) throw IllegalStateException("Choose a shared folder in LoBBY")
        val results = mutableListOf<String>()
        transfer.files.forEachIndexed { index, incoming ->
            val destinationName = incoming.destinationName
                ?: throw IllegalStateException("Missing finalization plan for ${incoming.name}")
            if (fileRoot != null) {
                val staging = LobbyFileSafety.safeChildFile(fileRoot, ".lobby-${transfer.info.id}-$index.part")
                val destination = LobbyFileSafety.directChild(fileRoot, destinationName)
                if (destination.exists()) {
                    val committed = !LobbyFileSafety.isSymbolicLink(destination) &&
                        destination.isFile &&
                        destination.length() == incoming.size
                    if (!committed) throw IllegalStateException("A file named $destinationName appeared during transfer finalization")
                    if (staging.exists()) {
                        if (LobbyFileSafety.isSymbolicLink(staging)) throw IllegalStateException("Unsafe staging file")
                        staging.delete()
                    }
                    results += Uri.fromFile(destination).toString()
                    return@forEachIndexed
                }
                val sameAsStaging = runCatching {
                    incoming.temp.canonicalFile == staging.canonicalFile
                }.getOrDefault(false)
                if (!sameAsStaging) {
                    val stagingReady = staging.isFile &&
                        !LobbyFileSafety.isSymbolicLink(staging) &&
                        staging.length() == incoming.size
                    if (!stagingReady) {
                        if (staging.exists()) {
                            if (LobbyFileSafety.isSymbolicLink(staging)) throw IllegalStateException("Unsafe staging file")
                            if (!staging.delete()) throw IllegalStateException("Could not clear previous staging file")
                        }
                        val tempUsable = incoming.temp.isFile &&
                            !LobbyFileSafety.isSymbolicLink(incoming.temp) &&
                            incoming.temp.length() == incoming.size
                        if (!tempUsable) throw IllegalStateException("Missing staged data for ${incoming.name}")
                        if (!incoming.temp.renameTo(staging)) {
                            try {
                                FileInputStream(incoming.temp).use { input ->
                                    FileOutputStream(staging).use { output ->
                                        input.copyTo(output, 1024 * 1024)
                                        output.fd.sync()
                                    }
                                }
                            } catch (error: Exception) {
                                runCatching { staging.delete() }
                                throw error
                            }
                        }
                    }
                }
                if (!staging.isFile || LobbyFileSafety.isSymbolicLink(staging) || staging.length() != incoming.size) {
                    throw IllegalStateException("Missing staged data for ${incoming.name}")
                }
                if (!staging.renameTo(destination)) {
                    throw IllegalStateException("Could not finalize $destinationName")
                }
                if (!destination.isFile || LobbyFileSafety.isSymbolicLink(destination) || destination.length() != incoming.size) {
                    throw IllegalStateException("Could not finalize $destinationName")
                }
                if (!sameAsStaging && incoming.temp.exists() && !LobbyFileSafety.isSymbolicLink(incoming.temp)) {
                    runCatching { incoming.temp.delete() }
                }
                results += Uri.fromFile(destination).toString()
            } else {
                val root = documentRoot!!
                val safeName = requireSafeDocumentName(destinationName)
                val stagingName = ".lobby-${transfer.info.id}-$index.part"
                val existingDestination = root.findFile(safeName)
                if (existingDestination != null) {
                    val committed = !existingDestination.isDirectory &&
                        existingDestination.length() == incoming.size
                    if (!committed) throw IllegalStateException("A file named $safeName appeared during transfer finalization")
                    root.findFile(stagingName)?.delete()
                    results += existingDestination.uri.toString()
                    return@forEachIndexed
                }
                var staging = root.findFile(stagingName)?.takeIf {
                    !it.isDirectory && it.length() == incoming.size
                }
                if (staging == null) {
                    root.findFile(stagingName)?.delete()
                    val tempUsable = incoming.temp.isFile &&
                        !LobbyFileSafety.isSymbolicLink(incoming.temp) &&
                        incoming.temp.length() == incoming.size
                    if (!tempUsable) throw IllegalStateException("Missing staged data for ${incoming.name}")
                    val created = root.createFile(incoming.mime, stagingName)
                        ?: throw IllegalStateException("Could not create staging document for ${incoming.name}")
                    try {
                        context.contentResolver.openOutputStream(created.uri, "w")?.use { output ->
                            FileInputStream(incoming.temp).use { input -> input.copyTo(output, 1024 * 1024) }
                            output.flush()
                        } ?: throw IllegalStateException("Could not write staging document for ${incoming.name}")
                        if (created.length() != incoming.size) {
                            throw IllegalStateException("Could not write staging document for ${incoming.name}")
                        }
                    } catch (error: Exception) {
                        runCatching { created.delete() }
                        throw error
                    }
                    staging = created
                }
                val staged = staging
                    ?: throw IllegalStateException("Could not create staging document for ${incoming.name}")
                if (!staged.renameTo(safeName)) {
                    throw IllegalStateException("Could not finalize $safeName")
                }
                val committed = root.findFile(safeName)
                    ?: throw IllegalStateException("Finalized document $safeName cannot be found")
                results += committed.uri.toString()
            }
        }
        return results
    }

    private fun uniqueDestinationName(original: String, reserved: Set<String> = emptySet()): String {
        val root = sharedFileRoot?.let { DocumentFile.fromFile(it) } ?: sharedRoot ?: return original
        return LobbyFileNames.uniqueName(original) { name ->
            name in reserved || root.findFile(name) != null
        }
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
        val cancelCheck = LobbyTransferProtocol.verifyCancellation(
            transferId = id,
            senderId = senderId,
            timestamp = timestamp,
            signature = signature,
            expectedSenderId = transfer.info.senderId,
            senderPublicKey = transfer.senderPublicKey
        )
        if (cancelCheck is LobbyTransferProtocol.CancellationCheck.Rejected) {
            return errorResponse(responseStatus(cancelCheck.statusCode), cancelCheck.message)
        }
        synchronized(transfer) {
            if (transfer.state == "completed") return jsonResponse(JSONObject().put("status", "completed"))
            if (transfer.state in setOf("declined", "cancelled", "failed")) return jsonResponse(JSONObject().put("status", transfer.state))
            if (transfer.state == "finalizing" || !transfer.finalizing.compareAndSet(false, true)) {
                return errorResponse(Response.Status.CONFLICT, "Transfer is being finalized")
            }
        }
        try {
            if (!LobbyChunkProtocol.awaitInFlightChunks { transfer.files.any { it.inFlightChunks.isNotEmpty() } }) {
                return errorResponse(Response.Status.CONFLICT, "Transfer chunks are still closing; retry cancellation")
            }
            transfer.state = "cancelled"
            appendHistory(transfer, "cancelled", null)
            LobbyFileSafety.deleteRecursivelyNoFollow(incomingSessionFolder(id))
            onTransferChanged?.invoke()
            return jsonResponse(JSONObject().put("status", "cancelled")).apply {
                addHeader("Connection", "close")
            }
        } finally {
            transfer.finalizing.set(false)
        }
    }

    private fun verifySessionRequest(transfer: IncomingTransfer, session: IHTTPSession, path: String): Boolean =
        LobbyRequestAuth.verifySessionRequest(
            sessionKey = transfer.sessionKey,
            header = session.headers[LobbyWire.SESSION_HEADER.lowercase()],
            method = session.method.name,
            path = path,
            usedNonces = usedSessionNonces,
            nonceKeyPrefix = "${transfer.info.id}:"
        )

    private fun transferStatus(path: String): Response {
        val id = path.removePrefix("${LobbyApi.ROOT}/transfers/")
        val transfer = incomingTransfers[id] ?: return errorResponse(Response.Status.NOT_FOUND, "Transfer not found")
        val completedChunks = if (transfer.files.isNotEmpty()) {
            transfer.files.map { it.completedChunks.toList() }
        } else {
            null
        }
        return jsonResponse(
            LobbyProtocolJson.transferStatusJson(
                status = transfer.state,
                receivedBytes = transfer.completedBytes.get(),
                totalBytes = transfer.info.totalBytes,
                fileCount = transfer.info.files.size,
                receiverDeviceId = ownIdentity().deviceId,
                receiverEphemeralPublicKey = transfer.receiverEphemeralPublicKey,
                receiverEphemeralSignature = transfer.receiverEphemeralSignature,
                completedChunks = completedChunks
            )
        )
    }

    @Synchronized
    private fun persistIncomingTransfer(transfer: IncomingTransfer) {
        if (!LobbySessionCheckpoint.isActiveOrPausedState(transfer.state)) {
            LobbyFileSafety.deleteRecursivelyNoFollow(incomingSessionFolder(transfer.info.id))
            return
        }
        val folder = incomingSessionFolder(transfer.info.id)
        if (!folder.exists() && !folder.mkdirs()) return
        val fileArray = JSONArray()
        transfer.info.files.forEachIndexed { index, fileInfo ->
            val incomingFile = transfer.files.getOrNull(index)
            val completed = incomingFile?.completedChunks.orEmpty()
            fileArray.put(
                JSONObject()
                    .put("name", fileInfo.name)
                    .put("size", fileInfo.size)
                    .put("mime", fileInfo.mimeType)
                    .apply {
                        incomingFile?.temp?.absolutePath?.let { put("tempPath", it) }
                        incomingFile?.destinationName?.let { put("destination", it) }
                    }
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
            .put("updatedAt", System.currentTimeMillis())
            .put("state", transfer.state)
            .put("files", fileArray)
        LobbySessionCheckpoint.writeAtomic(
            File(folder, LobbySessionCheckpoint.INCOMING_MANIFEST_FILE),
            manifest.toString()
        )
    }

    private fun restoreIncomingTransfers() {
        val root = File(context.filesDir, "lobby-incoming")
        if (!root.exists()) return
        LobbySessionCheckpoint.cleanupOrphanedSessions(
            rootDir = root,
            manifestFileName = LobbySessionCheckpoint.INCOMING_MANIFEST_FILE
        )
        root.listFiles()?.filter { it.isDirectory }?.forEach { folder ->
            try {
                if (LobbyFileSafety.isSymbolicLink(folder)) return@forEach
                val manifestFile = LobbyFileSafety.directChild(folder, LobbySessionCheckpoint.INCOMING_MANIFEST_FILE)
                if (!manifestFile.isFile || LobbyFileSafety.isSymbolicLink(manifestFile)) return@forEach
                if (manifestFile.length() > LobbySessionCheckpoint.MAX_MANIFEST_BYTES) return@forEach
                val manifest = JSONObject(manifestFile.readText(Charsets.UTF_8))
                val id = manifest.getString("id")
                if (!LobbyRoutes.TRANSFER_ID.matches(id) || id != folder.name) return@forEach
                val state = manifest.optString("state", "pending")
                if (!LobbySessionCheckpoint.isActiveOrPausedState(state)) {
                    LobbyFileSafety.deleteRecursivelyNoFollow(folder)
                    return@forEach
                }
                val chunkSize = manifest.getLong("chunkSize")
                require(LobbySessionCheckpoint.isValidChunkSize(chunkSize))
                val filesJson = manifest.getJSONArray("files")
                require(filesJson.length() in 1..LobbySessionCheckpoint.MAX_SESSION_FILES)
                val infos = mutableListOf<TransferFileInfo>()
                val incomingFiles = mutableListOf<IncomingFile>()
                var received = 0L
                for (index in 0 until filesJson.length()) {
                    val item = filesJson.getJSONObject(index)
                    val rawName = item.getString("name")
                    require(rawName.isNotBlank() && rawName.length <= 1024)
                    val name = app.localbridge.shared.sanitizeIncomingFileName(rawName)
                    val size = item.getLong("size")
                    require(size >= 0L)
                    val rawMime = item.optString("mime", "application/octet-stream")
                    require(rawMime.isNotBlank() && rawMime.length <= 255)
                    val savedTempPath = item.optString("tempPath", "")
                    val temp = resolveRestoredTemp(folder, id, index, savedTempPath)
                        ?: throw IllegalStateException("Unsafe staging path")
                    val rawCompleted = mutableListOf<Int>()
                    val completedArray = item.optJSONArray("completed") ?: JSONArray()
                    for (chunkIndex in 0 until completedArray.length()) {
                        val value = completedArray.optInt(chunkIndex, -1)
                        if (value >= 0) rawCompleted += value
                    }
                    val completed = LobbySessionCheckpoint.validatedCompletedChunks(size, chunkSize, rawCompleted)
                    val destinationName = if (state == "finalizing") {
                        val raw = item.optString("destination", "")
                        require(raw.isNotBlank())
                        val fileRoot = sharedFileRoot
                        if (fileRoot != null) {
                            if (LobbyFileSafety.isSymbolicLink(fileRoot)) throw IllegalStateException("Shared folder is unavailable")
                            LobbyFileSafety.directChild(fileRoot, raw).name
                        } else {
                            requireSafeDocumentName(raw)
                        }
                    } else {
                        null
                    }
                    if (state != "pending") {
                        if (state != "finalizing") {
                            if (!temp.isFile || LobbyFileSafety.isSymbolicLink(temp) || temp.length() != size) {
                                if (LobbyFileSafety.isSymbolicLink(temp) || temp.exists() && !temp.isFile) {
                                    throw IllegalStateException("Unsafe staging path")
                                }
                                temp.parentFile?.mkdirs()
                                RandomAccessFile(temp, "rw").use { it.setLength(size) }
                                completed.clear()
                            }
                        }
                        received += LobbyWire.receivedBytesForChunks(completed, chunkSize, size)
                    }
                    infos += TransferFileInfo(name, size, rawMime)
                    incomingFiles += IncomingFile(
                        name = name,
                        size = size,
                        mime = rawMime,
                        temp = temp,
                        completedChunks = completed,
                        destinationName = destinationName
                    )
                }
                val expectedTotal = infos.sumOf { it.size }
                val total = manifest.optLong("totalBytes", expectedTotal)
                require(total == expectedTotal)
                val sessionKey = LobbyCrypto.decodeKey(manifest.getString("sessionKey"))
                require(sessionKey.encoded.size == 32)
                val senderId = manifest.getString("senderId")
                val senderPublicKey = manifest.getString("senderPublicKey")
                val receiverEphemeralPublicKey = manifest.getString("receiverEphemeralPublicKey")
                val receiverEphemeralSignature = manifest.getString("receiverEphemeralSignature")
                require(senderId.isNotBlank() && senderId.length <= 256)
                require(senderPublicKey.isNotBlank() && senderPublicKey.length <= 8192)
                require(receiverEphemeralPublicKey.isNotBlank() && receiverEphemeralPublicKey.length <= 8192)
                require(receiverEphemeralSignature.isNotBlank() && receiverEphemeralSignature.length <= 8192)
                val createdAt = manifest.optLong("createdAt", System.currentTimeMillis())
                require(createdAt > 0L)
                val senderName = manifest.optString("senderName", "LoBBY device").take(256)
                val info = IncomingTransferInfo(
                    id = id,
                    senderName = senderName,
                    files = infos,
                    totalBytes = total,
                    status = state,
                    senderId = senderId,
                    createdAt = createdAt
                )
                val transfer = IncomingTransfer(
                    info,
                    senderPublicKey,
                    chunkSize,
                    sessionKey,
                    receiverEphemeralPublicKey,
                    receiverEphemeralSignature,
                    if (state == "pending") emptyList() else incomingFiles,
                    state
                )
                transfer.completedBytes.set(if (state == "pending") 0L else received)
                incomingTransfers[id] = transfer
                usedTransferIds.add(id)
            } catch (error: Exception) {
                android.util.Log.w("LoBBY", "Skipping an invalid saved transfer session", error)
            }
        }
    }

    private fun resolveRestoredTemp(folder: File, id: String, index: Int, savedPath: String): File? {
        val sessionCandidate = runCatching {
            LobbyFileSafety.safeChildFile(folder, "file-$index.part")
        }.getOrNull()
        val root = sharedFileRoot?.takeIf { !LobbyFileSafety.isSymbolicLink(it) }
        val sharedCandidate = root?.let {
            runCatching {
                LobbyFileSafety.safeChildFile(it, ".lobby-$id-$index.part")
            }.getOrNull()
        }
        val candidates = listOfNotNull(sessionCandidate, sharedCandidate)
            .filter { it.isFile || !it.exists() }
        if (candidates.isEmpty()) return null
        if (savedPath.isBlank()) return candidates.first()
        val savedCanonical = runCatching { File(savedPath).canonicalFile }.getOrNull() ?: return null
        return candidates.firstOrNull { candidate ->
            val canonical = runCatching { candidate.canonicalFile }.getOrNull()
            canonical != null && canonical == savedCanonical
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

    private fun responseStatus(code: Int): Response.Status = when (code) {
        400 -> Response.Status.BAD_REQUEST
        403 -> Response.Status.FORBIDDEN
        409 -> Response.Status.CONFLICT
        411 -> Response.Status.LENGTH_REQUIRED
        else -> Response.Status.INTERNAL_ERROR
    }

    private fun benchmarkChunk(session: IHTTPSession, path: String): Response {
        val contentLength = session.headers["content-length"]?.toIntOrNull()?.toLong()
        val auth = when (val result = LobbyBenchmarkProtocol.authorizeChunk(
            path = path,
            contentLength = contentLength,
            benchmarkHeader = session.headers[LobbyWire.BENCHMARK_HEADER.lowercase()],
            trustedPublicKey = { id -> LobbyIdentity.findTrustedPeer(context, id)?.publicKey },
            usedNonces = usedSessionNonces
        )) {
            is LobbyBenchmarkProtocol.ChunkAuth.Authorized -> result
            is LobbyBenchmarkProtocol.ChunkAuth.Rejected ->
                return errorResponse(responseStatus(result.statusCode), result.message)
        }
        benchmarkStore.prepare(auth)?.let { prepareError ->
            return errorResponse(responseStatus(prepareError.statusCode), prepareError.message)
        }
        val parsed = HashMap<String, String>()
        session.parseBody(parsed)
        val payloadPath = parsed["content"]
            ?: return errorResponse(Response.Status.BAD_REQUEST, "Missing benchmark payload")
        val payload = File(payloadPath)
        if (payload.length() != auth.payloadSize.toLong()) {
            payload.delete()
            return errorResponse(Response.Status.BAD_REQUEST, "Benchmark payload size mismatch")
        }
        return try {
            when (val stored = benchmarkStore.storeChunk(auth, payload)) {
                LobbyBenchmarkStore.ChunkResult.Duplicate ->
                    jsonResponse(JSONObject().put("ok", true).put("duplicate", true))
                is LobbyBenchmarkStore.ChunkResult.Stored ->
                    jsonResponse(JSONObject().put("ok", true).put("receivedBytes", stored.receivedBytes))
                is LobbyBenchmarkStore.ChunkResult.Rejected ->
                    errorResponse(responseStatus(stored.statusCode), stored.message)
            }
        } finally {
            payload.delete()
        }
    }

    private fun cleanupBenchmark(session: IHTTPSession, path: String): Response {
        val auth = when (val result = LobbyBenchmarkProtocol.authorizeCleanup(
            path = path,
            benchmarkHeader = session.headers[LobbyWire.BENCHMARK_HEADER.lowercase()],
            trustedPublicKey = { id -> LobbyIdentity.findTrustedPeer(context, id)?.publicKey },
            usedNonces = usedSessionNonces
        )) {
            is LobbyBenchmarkProtocol.CleanupAuth.Authorized -> result
            is LobbyBenchmarkProtocol.CleanupAuth.Rejected ->
                return errorResponse(responseStatus(result.statusCode), result.message)
        }
        return when (val cleaned = benchmarkStore.cleanup(auth)) {
            LobbyBenchmarkStore.CleanupResult.Cleared ->
                jsonResponse(JSONObject().put("ok", true))
            is LobbyBenchmarkStore.CleanupResult.Rejected ->
                errorResponse(responseStatus(cleaned.statusCode), cleaned.message)
        }
    }
}
