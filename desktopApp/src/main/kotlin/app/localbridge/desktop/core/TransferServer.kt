package app.localbridge.desktop.core

import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.TransferFileInfo
import app.localbridge.shared.TransferHistoryEntry
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.core.LobbyApi
import app.localbridge.shared.core.LobbyCrypto
import app.localbridge.shared.core.LobbyPorts
import app.localbridge.shared.core.LobbyWire
import app.localbridge.shared.screens.IncomingTransferUi
import app.localbridge.shared.screens.PairingRequestUi
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.spec.SecretKeySpec

/**
 * Desktop-side receiver for the LoBBY native protocol.
 *
 * Implements the same `/api/lobby/v1` routes as the Android server for identity,
 * pairing, transfer approval, encrypted chunks, completion and cancellation.
 * When [webdavEnabled] is set, the same listener also serves the Android-compatible
 * browser/WebDAV surface (`/api/files` and `/files/...`) from a plain folder.
 */
class TransferServer(
    private val identityStore: IdentityStore,
    private val downloadDir: File,
    private val deviceName: String,
    private val historyStore: HistoryStore,
    private val port: Int = LobbyPorts.DEFAULT,
    private val autoAcceptTrusted: Boolean = false,
    private val autoAcceptAll: Boolean = false,
    private val autoAcceptPairs: Boolean = false,
    private val avatarId: String = ProfileAvatarPreset.SIGIL.id,
    private val avatarColorId: String = ProfileAvatarColorPreset.ACCENT.id,
    private val onTransferCompleted: ((String, List<File>) -> Unit)? = null,
    private val onActivity: (() -> Unit)? = null,
    private val webdavEnabled: Boolean = false,
    private val webdavDir: File? = null,
    private val webdavAuth: DesktopWebdavHandler.Auth? = null,
    private val webdavHttps: Boolean = false,
    private val webdavKeystorePath: String = "",
    private val webdavKeystorePassword: String = "",
    private val onWebdavUpload: ((File) -> Unit)? = null,
    private val benchmarkRoot: File = File(System.getProperty("java.io.tmpdir") ?: ".", "lobby-benchmarks")
) {
    private val webdav = if (webdavEnabled) {
        webdavDir?.let { root ->
            DesktopWebdavHandler(
                rootProvider = { root },
                historyStore = historyStore,
                auth = webdavAuth,
                onActivity = { onActivity?.invoke() },
                onUploadCompleted = onWebdavUpload
            )
        }
    } else null
    private companion object {
        val CHUNK_ROUTE = Regex("^${LobbyApi.ROOT}/transfers/([A-Za-z0-9_-]+)/files/(\\d+)/chunks/(\\d+)$")
        val BENCHMARK_CHUNK_ROUTE = Regex("^${LobbyApi.ROOT}/benchmark/([A-Fa-f0-9]{32})/(\\d+)/(\\d+)/(\\d+)/(\\d+)$")
        val BENCHMARK_CLEANUP_ROUTE = Regex("^${LobbyApi.ROOT}/benchmark/([A-Fa-f0-9]{32})$")
        const val API = LobbyApi.ROOT
    }

    private data class PendingPair(
        val nonce: String,
        val peerId: String,
        val peerName: String,
        val publicKey: String,
        val code: String,
        val createdAt: Long,
        val avatarId: String = ProfileAvatarPreset.SIGIL.id,
        val avatarColorId: String = ProfileAvatarColorPreset.ACCENT.id,
        @Volatile var state: String = "pending"
    )

    private class BenchmarkSession(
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

    private data class IncomingFile(
        val meta: TransferFileInfo,
        val temp: File,
        val completedChunks: MutableSet<Int> = ConcurrentHashMap.newKeySet(),
        val inFlightChunks: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    ) {
        fun receivedBytes(chunkSize: Long): Long = completedChunks.sumOf { index ->
            val offset = index.toLong() * chunkSize
            if (offset >= meta.size) 0L else minOf(chunkSize, meta.size - offset)
        }
    }

    private class Incoming(
        val id: String,
        val senderId: String,
        val senderName: String,
        val senderPublicKey: String,
        val files: List<TransferFileInfo>,
        val totalBytes: Long,
        val chunkSize: Long,
        val sessionKey: SecretKeySpec,
        val receiverEphemeralPublicKey: String,
        val receiverEphemeralSignature: String,
        val createdAt: Long
    ) {
        @Volatile var state: String = "pending"
        @Volatile var fileStates: List<IncomingFile> = emptyList()
        @Volatile var speedBytesPerSecond: Double = 0.0
        val completedBytes = AtomicLong(0L)
        val usedNonces = ConcurrentHashMap<String, Long>()
        val finalizing = AtomicBoolean(false)
        @Volatile var lastSpeedAt: Long = System.nanoTime()
        @Volatile var lastSpeedBytes: Long = 0L
    }

    @Volatile var onIncomingChanged: (() -> Unit)? = null
    @Volatile var onPairRequest: ((PairingRequestUi) -> Unit)? = null

    private val pendingPairs = ConcurrentHashMap<String, PendingPair>()
    private val incomingTransfers = ConcurrentHashMap<String, Incoming>()
    private val usedTransferIds = ConcurrentHashMap.newKeySet<String>()
    private val usedSessionNonces = ConcurrentHashMap<String, Long>()
    private val benchmarkSessions = ConcurrentHashMap<String, BenchmarkSession>()
    @Volatile private var http: HttpServer? = null
    @Volatile private var https: HttpsServer? = null
    @Volatile var webdavTlsPort: Int? = null
        private set
    @Volatile var webdavTlsError: String? = null
        private set

    val webdavTlsActive: Boolean get() = https != null

    @Synchronized
    fun start(preferredPort: Int = port): Int {
        stop()
        var lastError: Exception? = null
        val candidates = if (preferredPort == 0) listOf(0) else LobbyPorts.withEphemeral(preferredPort)
        for (candidate in candidates) {
            try {
                val server = HttpServer.create(InetSocketAddress("0.0.0.0", candidate), 0)
                server.executor = Executors.newFixedThreadPool(24) { runnable ->
                    Thread(runnable, "LoBBY-http").apply { isDaemon = true }
                }
                server.createContext(API) { exchange -> handle(exchange) }
                webdav?.let { handler ->
                    server.createContext("/") { exchange -> handler.handle(exchange) }
                }
                server.start()
                http = server
                startSecureWebdav()
                return server.address.port
            } catch (error: Exception) {
                lastError = error
            }
        }
        throw lastError ?: IllegalStateException("No free LoBBY server port")
    }

    /**
     * Android exposes HTTPS WebDAV on a second, WebDAV-only listener so the
     * native transfer endpoint stays on plain HTTP for older peers. Mirror that
     * here instead of turning the main listener into TLS-only.
     */
    private fun startSecureWebdav() {
        if (!webdavEnabled || !webdavHttps) return
        val handler = webdav ?: return
        webdavTlsError = null
        runCatching {
            val secure = HttpsServer.create(InetSocketAddress("0.0.0.0", 0), 0)
            secure.executor = Executors.newFixedThreadPool(12) { runnable ->
                Thread(runnable, "LoBBY-https").apply { isDaemon = true }
            }
            secure.createContext("/") { exchange -> handler.handle(exchange) }
            secure.setHttpsConfigurator(
                HttpsConfigurator(webdavSslContext(webdavKeystorePath, webdavKeystorePassword))
            )
            secure.start()
            https = secure
            webdavTlsPort = secure.address.port
        }.onFailure {
            https = null
            webdavTlsPort = null
            webdavTlsError = it.message ?: "The HTTPS WebDAV listener could not start"
        }
    }

    @Synchronized
    fun stop() {
        http?.stop(0)
        http = null
        https?.stop(0)
        https = null
        webdavTlsPort = null
        webdavTlsError = null
        incomingTransfers.clear()
        pendingPairs.clear()
        usedTransferIds.clear()
        usedSessionNonces.clear()
        benchmarkSessions.values.forEach { runCatching { it.directory.deleteRecursively() } }
        benchmarkSessions.clear()
    }

    fun pendingOffers(): List<IncomingTransferUi> = incomingTransfers.values
        .filter { it.state in setOf("pending", "accepted", "receiving") }
        .sortedBy { it.createdAt }
        .map {
            IncomingTransferUi(
                id = it.id,
                senderName = it.senderName,
                files = it.files,
                totalBytes = it.totalBytes,
                receivedBytes = it.completedBytes.get(),
                speedBytesPerSecond = it.speedBytesPerSecond,
                etaSeconds = if (it.speedBytesPerSecond > 0.0) {
                    ((it.totalBytes - it.completedBytes.get()).coerceAtLeast(0L) / it.speedBytesPerSecond).toLong()
                } else null,
                status = it.state,
                fileReceivedBytes = it.fileStates.map { file -> file.receivedBytes(it.chunkSize) }
            )
        }

    fun hasActiveTransfers(): Boolean = incomingTransfers.values.any {
        it.state in setOf("accepted", "receiving")
    } || webdav?.hasActiveUploads() == true

    fun pendingPairRequests(): List<PairingRequestUi> {
        val now = System.currentTimeMillis()
        return pendingPairs.values
            .filter { it.state == "pending" && now - it.createdAt < 180_000L }
            .sortedBy { it.createdAt }
            .map {
                PairingRequestUi(
                    nonce = it.nonce,
                    name = it.peerName,
                    code = it.code,
                    peerId = it.peerId,
                    avatarId = it.avatarId,
                    avatarColorId = it.avatarColorId
                )
            }
    }

    fun decideTransfer(id: String, accept: Boolean): String {
        val incoming = incomingTransfers[id] ?: return "expired"
        if (incoming.state != "pending") return incoming.state
        if (!accept) {
            incoming.state = "declined"
            incoming.fileStates.forEach { it.temp.delete() }
            onIncomingChanged?.invoke()
            return "declined"
        }
        return try {
            allocate(incoming)
            onIncomingChanged?.invoke()
            "accepted"
        } catch (error: Exception) {
            incoming.state = "failed"
            incoming.fileStates.forEach { it.temp.delete() }
            onIncomingChanged?.invoke()
            "failed: ${error.message ?: "Could not prepare download folder"}"
        }
    }

    fun decidePairing(nonce: String, accept: Boolean): String {
        val request = pendingPairs[nonce] ?: return "expired"
        if (request.state != "pending") return request.state
        request.state = if (accept) "accepted" else "declined"
        if (accept) {
            identityStore.trust(
                TrustedPeerInfo(
                    deviceId = request.peerId,
                    name = request.peerName,
                    publicKey = request.publicKey,
                    addedAt = System.currentTimeMillis(),
                    avatarId = request.avatarId,
                    avatarColorId = request.avatarColorId
                )
            )
        }
        return request.state
    }

    private fun handle(exchange: HttpExchange) {
        try {
            onActivity?.invoke()
            val path = exchange.requestURI.path
            val method = exchange.requestMethod.uppercase()
            when {
                method == "GET" && path == "$API/identity" ->
                    respondJson(exchange, identityJson(identityStore.identity(), deviceName, avatarId, avatarColorId))

                method == "POST" && path == "$API/pair/request" ->
                    handlePairRequest(exchange)

                method == "GET" && path == "$API/pair/requests" ->
                    respondJson(exchange, JSONArray().apply { pendingPairJson().forEach { put(it) } })

                method == "GET" && path == "$API/pair/status" ->
                    handlePairStatus(exchange)

                method == "POST" && path == "$API/transfers/request" ->
                    handleTransferRequest(exchange)

                method == "GET" && path == "$API/transfers/pending" ->
                    respondJson(exchange, JSONArray().apply { pendingOffers().forEach { put(it.toJson()) } })

                method == "PUT" && CHUNK_ROUTE.matches(path) ->
                    handleChunk(exchange, path)

                method == "POST" && path.startsWith("$API/transfers/") && path.endsWith("/complete") ->
                    handleComplete(exchange, path)

                method == "POST" && path.startsWith("$API/transfers/") && path.endsWith("/cancel") ->
                    handleCancel(exchange, path)

                method == "GET" && path.startsWith("$API/transfers/") ->
                    handleStatus(exchange, path)

                method == "PUT" && path.startsWith("$API/benchmark/") ->
                    handleBenchmarkChunk(exchange, path)

                method == "DELETE" && path.startsWith("$API/benchmark/") ->
                    handleBenchmarkCleanup(exchange, path)

                else ->
                    respondError(exchange, 404, "Unknown LoBBY API route")
            }
        } catch (error: Exception) {
            runCatching { respondError(exchange, 500, error.message ?: "Server error") }
        } finally {
            exchange.close()
        }
    }

    private fun handlePairRequest(exchange: HttpExchange) {
        val body = readJson(exchange)
        val peerId = body.optString("deviceId")
        val publicKey = body.optString("publicKey")
        val nonce = body.optString("nonce")
        val signature = body.optString("signature")
        val peerName = body.optString("name", "LoBBY device").take(80)
        val peerAvatarId = ProfileAvatarPreset.fromId(body.optString("avatarId", "")).id
        val peerAvatarColorId = ProfileAvatarColorPreset.fromId(body.optString("avatarColorId", "")).id
        if (peerId.isBlank() || publicKey.isBlank() || nonce.length !in 16..128) {
            return respondError(exchange, 400, "Invalid device identity")
        }
        if (IdentityStore.deviceId(publicKey) != peerId) {
            return respondError(exchange, 403, "Invalid device identity")
        }
        val signed = LobbyWire.pairingPayload(peerId, nonce, publicKey).toByteArray(Charsets.UTF_8)
        if (!IdentityStore.verify(publicKey, signed, signature)) {
            return respondError(exchange, 403, "Identity signature failed")
        }
        val own = identityStore.identity()
        val code = IdentityStore.pairingCode(publicKey, own.publicKey, nonce)
        val request = PendingPair(
            nonce = nonce,
            peerId = peerId,
            peerName = peerName,
            publicKey = publicKey,
            code = code,
            createdAt = System.currentTimeMillis(),
            avatarId = peerAvatarId,
            avatarColorId = peerAvatarColorId
        )
        pendingPairs[nonce] = request
        if (autoAcceptPairs) {
            request.state = "accepted"
            identityStore.trust(
                TrustedPeerInfo(
                    deviceId = peerId,
                    name = peerName,
                    publicKey = publicKey,
                    addedAt = System.currentTimeMillis(),
                    avatarId = peerAvatarId,
                    avatarColorId = peerAvatarColorId
                )
            )
        } else {
            onPairRequest?.invoke(
                PairingRequestUi(
                    nonce = nonce,
                    name = peerName,
                    code = code,
                    peerId = peerId,
                    avatarId = peerAvatarId,
                    avatarColorId = peerAvatarColorId
                )
            )
        }
        respondJson(
            exchange,
            JSONObject()
                .put("status", request.state)
                .put("nonce", nonce)
                .put("code", code)
                .put("identity", identityJson(own, deviceName, avatarId, avatarColorId))
        )
    }

    private fun handlePairStatus(exchange: HttpExchange) {
        val nonce = queryParameter(exchange.requestURI.rawQuery, "nonce").orEmpty()
        val request = pendingPairs[nonce]
            ?: return respondError(exchange, 404, "Pairing request not found")
        if (System.currentTimeMillis() - request.createdAt > 180_000L) {
            pendingPairs.remove(nonce)
            return respondJson(exchange, JSONObject().put("status", "expired"))
        }
        respondJson(
            exchange,
            JSONObject()
                .put("status", request.state)
                .put("identity", identityJson(identityStore.identity(), deviceName, avatarId, avatarColorId))
        )
    }

    private fun pendingPairJson(): List<JSONObject> = pendingPairs.values
        .filter { it.state == "pending" }
        .sortedBy { it.createdAt }
        .map {
            JSONObject()
                .put("nonce", it.nonce)
                .put("deviceId", it.peerId)
                .put("name", it.peerName)
                .put("code", it.code)
                .put("createdAt", it.createdAt)
                .put("avatarId", it.avatarId)
                .put("avatarColorId", it.avatarColorId)
        }

    private fun handleTransferRequest(exchange: HttpExchange) {
        val rawBody = exchange.requestBody.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val body = if (rawBody.isBlank()) JSONObject() else JSONObject(rawBody)
        val transferId = body.optString("transferId")
        val timestamp = body.optLong("timestamp", 0L)
        val senderId = body.optString("senderId")
        val senderPublicKey = body.optString("senderPublicKey")
        val chunkSize = body.optLong("chunkSize", 8L * 1024L * 1024L)
        val senderEphemeralPublicKey = body.optString("senderEphemeralPublicKey")
        val senderName = body.optString("senderName", "LoBBY-${senderId.take(8)}").take(80)
        val signature = body.optString("signature")
        val filesJson = body.optJSONArray("files")
        // Android's org.json keeps object insertion order, but the JVM org.json uses a
        // HashMap. Re-serializing `files` here would reorder keys and break the signature,
        // so verify against the exact JSON array text from the request body.
        val rawFilesJson = extractTopLevelArray(rawBody, "files")
        if (transferId.length !in 16..80 ||
            kotlin.math.abs(System.currentTimeMillis() - timestamp) > 300_000L ||
            filesJson == null ||
            rawFilesJson == null ||
            filesJson.length() !in 1..64
        ) {
            return respondError(exchange, 400, "Invalid transfer request")
        }
        if (IdentityStore.deviceId(senderPublicKey) != senderId) {
            return respondError(exchange, 403, "Invalid sender identity")
        }
        val trusted = identityStore.findPeer(senderId)
        if (trusted != null && trusted.publicKey != senderPublicKey) {
            return respondError(exchange, 403, "Trusted identity mismatch")
        }
        if (chunkSize !in (1L * 1024L * 1024L)..(32L * 1024L * 1024L)) {
            return respondError(exchange, 400, "Invalid chunk size")
        }
        val canonical = LobbyWire.transferCanonicalWithFilesJson(
            transferId = transferId,
            timestamp = timestamp,
            senderId = senderId,
            senderPublicKey = senderPublicKey,
            filesJson = rawFilesJson,
            chunkSize = chunkSize,
            senderEphemeralPublicKey = senderEphemeralPublicKey,
            senderName = senderName
        )
        if (!IdentityStore.verify(senderPublicKey, canonical.toByteArray(Charsets.UTF_8), signature)) {
            return respondError(exchange, 403, "Transfer request signature failed")
        }
        if (!usedTransferIds.add(transferId)) {
            return respondError(exchange, 409, "Transfer request was already used")
        }

        val files = mutableListOf<TransferFileInfo>()
        var total = 0L
        for (index in 0 until filesJson.length()) {
            val item = filesJson.getJSONObject(index)
            val size = item.getLong("size")
            if (size < 0L || size > Long.MAX_VALUE - total) {
                return respondError(exchange, 400, "File size is invalid or total size overflows")
            }
            total += size
            files += TransferFileInfo(
                name = sanitizeFileName(item.getString("name")),
                size = size,
                mimeType = item.optString("mime", "application/octet-stream"),
                preview = item.optString("preview", "").takeIf { it.isNotBlank() }
            )
        }

        val own = identityStore.identity()
        val receiverEphemeral = LobbyCrypto.createEphemeralKeyPair()
        val receiverPublicKey = LobbyCrypto.encodePublicKey(receiverEphemeral)
        val sessionKey = runCatching {
            LobbyCrypto.deriveSessionKey(
                receiverEphemeral.private,
                senderEphemeralPublicKey,
                transferId,
                senderId,
                own.deviceId
            )
        }.getOrElse {
            return respondError(exchange, 400, "Invalid ephemeral session key")
        }
        val transcript = "SESSION|$transferId|$senderId|${own.deviceId}|$receiverPublicKey"
        val receiverSignature = identityStore.sign(transcript.toByteArray(Charsets.UTF_8))
        val incoming = Incoming(
            id = transferId,
            senderId = senderId,
            senderName = trusted?.name ?: senderName,
            senderPublicKey = senderPublicKey,
            files = files,
            totalBytes = total,
            chunkSize = chunkSize,
            sessionKey = sessionKey,
            receiverEphemeralPublicKey = receiverPublicKey,
            receiverEphemeralSignature = receiverSignature,
            createdAt = System.currentTimeMillis()
        )
        incomingTransfers[transferId] = incoming
        if (autoAcceptAll || (autoAcceptTrusted && trusted != null)) {
            runCatching { allocate(incoming) }.onFailure {
                incoming.state = "failed"
                incomingTransfers.remove(transferId)
                return respondError(exchange, 500, it.message ?: "Could not prepare download folder")
            }
        } else {
            incoming.state = "pending"
        }
        onIncomingChanged?.invoke()
        respondJson(exchange, JSONObject().put("transferId", transferId).put("status", incoming.state))
    }

    private fun allocate(incoming: Incoming) {
        val directory = downloadDir.apply { mkdirs() }
        if (!directory.isDirectory || !directory.canWrite()) {
            throw IllegalStateException("Download folder is not writable")
        }
        val reserve = 32L * 1024L * 1024L
        if (incoming.totalBytes > (directory.usableSpace - reserve).coerceAtLeast(0L)) {
            throw IllegalStateException("Not enough free storage for this transfer")
        }
        incoming.fileStates = incoming.files.mapIndexed { index, meta ->
            val temp = File(directory, ".lobby-${incoming.id}-$index.part")
            RandomAccessFile(temp, "rw").use { it.setLength(meta.size) }
            IncomingFile(meta, temp)
        }
        incoming.state = "accepted"
    }

    private fun handleChunk(exchange: HttpExchange, path: String) {
        val match = CHUNK_ROUTE.matchEntire(path)
            ?: return respondError(exchange, 400, "Invalid chunk route")
        val id = match.groupValues[1]
        val fileIndex = match.groupValues[2].toInt()
        val chunkIndex = match.groupValues[3].toInt()
        val incoming = incomingTransfers[id]
            ?: return respondError(exchange, 404, "Transfer session not found")
        if (!verifySession(incoming, exchange, path)) {
            return respondError(exchange, 403, "Transfer session authentication failed")
        }
        val file = incoming.fileStates.getOrNull(fileIndex)
            ?: return respondError(exchange, 404, "File index not found")
        val offset = chunkIndex.toLong() * incoming.chunkSize
        if (file.meta.size == 0L || offset < 0L || offset >= file.meta.size) {
            return respondError(exchange, 400, "Chunk index is out of range")
        }
        val expectedLength = minOf(incoming.chunkSize, file.meta.size - offset)
        val expectedEncryptedLength = LobbyCrypto.encryptedLength(expectedLength)
        val contentLength = exchange.requestHeaders.getFirst("Content-Length")?.toLongOrNull()
            ?: return respondError(exchange, 411, "Chunk content length is required")
        if (contentLength != expectedEncryptedLength) {
            return respondError(exchange, 400, "Chunk content length mismatch")
        }

        synchronized(incoming) {
            if (incoming.state !in setOf("accepted", "receiving") || incoming.finalizing.get()) {
                return respondError(exchange, 409, "Transfer is not accepting chunks")
            }
            if (!file.inFlightChunks.add(chunkIndex)) {
                return respondError(exchange, 409, "This chunk is already being written")
            }
        }

        try {
            if (file.completedChunks.contains(chunkIndex)) {
                drain(exchange.requestBody, contentLength)
                return respondJson(
                    exchange,
                    JSONObject()
                        .put("status", "receiving")
                        .put("receivedBytes", incoming.completedBytes.get())
                        .put("totalBytes", incoming.totalBytes)
                )
            }
            LobbyCrypto.decryptStreamToFile(
                exchange.requestBody,
                file.temp,
                expectedLength,
                incoming.sessionKey,
                incoming.id,
                fileIndex,
                chunkIndex,
                offset
            )
            if (file.completedChunks.add(chunkIndex)) {
                incoming.completedBytes.addAndGet(expectedLength)
            }
            incoming.state = "receiving"
            updateSpeed(incoming)
            onIncomingChanged?.invoke()
            respondJson(
                exchange,
                JSONObject()
                    .put("status", "receiving")
                    .put("receivedBytes", incoming.completedBytes.get())
                    .put("totalBytes", incoming.totalBytes)
            )
        } catch (error: Exception) {
            respondError(exchange, 400, error.message ?: "Could not authenticate chunk")
        } finally {
            file.inFlightChunks.remove(chunkIndex)
        }
    }

    private fun handleComplete(exchange: HttpExchange, path: String) {
        val id = path.removePrefix("$API/transfers/").removeSuffix("/complete")
        val incoming = incomingTransfers[id]
            ?: return respondError(exchange, 404, "Transfer not found")
        if (!verifySession(incoming, exchange, path)) {
            return respondError(exchange, 403, "Transfer session authentication failed")
        }
        synchronized(incoming) {
            if (incoming.state == "completed") {
                return respondJson(exchange, JSONObject().put("status", "completed"))
            }
            if (incoming.state !in setOf("accepted", "receiving")) {
                return respondError(exchange, 409, "Transfer is not active")
            }
            if (!incoming.finalizing.compareAndSet(false, true)) {
                return respondError(exchange, 409, "Transfer is already being finalized")
            }
        }
        try {
            val deadline = System.currentTimeMillis() + 10_000L
            while (incoming.fileStates.any { it.inFlightChunks.isNotEmpty() } && System.currentTimeMillis() < deadline) {
                Thread.sleep(40L)
            }
            if (incoming.fileStates.any { it.inFlightChunks.isNotEmpty() }) {
                return respondError(exchange, 409, "Transfer chunks are still being written; retry completion")
            }
            val allPresent = incoming.fileStates.all {
                it.completedChunks.size >= chunkCount(it.meta.size, incoming.chunkSize)
            }
            if (!allPresent) {
                return respondError(exchange, 409, "Some chunks are still missing")
            }
            val destinations = mutableListOf<File>()
            incoming.fileStates.forEach { file ->
                val destination = uniqueFile(downloadDir, file.meta.name)
                if (!file.temp.renameTo(destination)) {
                    file.temp.copyTo(destination, overwrite = true)
                    file.temp.delete()
                }
                destinations += destination
                historyStore.add(
                    TransferHistoryEntry(
                        id = incoming.id,
                        name = destination.name,
                        sender = incoming.senderName,
                        size = file.meta.size,
                        mimeType = file.meta.mimeType,
                        timestamp = System.currentTimeMillis(),
                        status = "completed",
                        uri = destination.absolutePath,
                        direction = "in"
                    )
                )
            }
            incoming.state = "completed"
            onIncomingChanged?.invoke()
            onTransferCompleted?.invoke(incoming.senderName, destinations)
            respondJson(exchange, JSONObject().put("status", "completed").put("files", destinations.size))
        } catch (error: Exception) {
            incoming.state = "failed"
            onIncomingChanged?.invoke()
            respondError(exchange, 500, error.message ?: "Could not finalize received files")
        } finally {
            incoming.finalizing.set(false)
        }
    }

    private fun handleCancel(exchange: HttpExchange, path: String) {
        val id = path.removePrefix("$API/transfers/").removeSuffix("/cancel")
        val incoming = incomingTransfers[id]
            ?: return respondError(exchange, 404, "Transfer not found")
        val body = runCatching { readJson(exchange) }.getOrElse {
            return respondError(exchange, 400, "Invalid cancellation request")
        }
        val senderId = body.optString("senderId")
        val timestamp = body.optLong("timestamp", 0L)
        val signature = body.optString("signature")
        if (senderId != incoming.senderId || kotlin.math.abs(System.currentTimeMillis() - timestamp) > 120_000L) {
            return respondError(exchange, 403, "Transfer cancellation identity is invalid")
        }
        val canonical = LobbyWire.cancellationCanonical(id, senderId, timestamp).toByteArray(Charsets.UTF_8)
        if (!IdentityStore.verify(incoming.senderPublicKey, canonical, signature)) {
            return respondError(exchange, 403, "Transfer cancellation signature failed")
        }
        synchronized(incoming) {
            if (incoming.state == "completed") {
                return respondJson(exchange, JSONObject().put("status", "completed"))
            }
            if (incoming.state in setOf("declined", "cancelled", "failed")) {
                return respondJson(exchange, JSONObject().put("status", incoming.state))
            }
        }
        incoming.state = "cancelled"
        incoming.fileStates.forEach { it.temp.delete() }
        onIncomingChanged?.invoke()
        respondJson(exchange, JSONObject().put("status", "cancelled"))
    }

    private fun handleStatus(exchange: HttpExchange, path: String) {
        val id = path.removePrefix("$API/transfers/")
        val incoming = incomingTransfers[id]
            ?: return respondError(exchange, 404, "Transfer not found")
        respondJson(
            exchange,
            JSONObject()
                .put("status", incoming.state)
                .put("receivedBytes", incoming.completedBytes.get())
                .put("totalBytes", incoming.totalBytes)
                .put("fileCount", incoming.files.size)
                .put("receiverDeviceId", identityStore.identity().deviceId)
                .put("receiverEphemeralPublicKey", incoming.receiverEphemeralPublicKey)
                .put("receiverEphemeralSignature", incoming.receiverEphemeralSignature)
        )
    }

    private fun verifySession(incoming: Incoming, exchange: HttpExchange, path: String): Boolean {
        val header = exchange.requestHeaders.getFirst("X-LoBBY-Session")
        val nonce = LobbyCrypto.verifySessionAuthHeader(
            incoming.sessionKey,
            header,
            exchange.requestMethod,
            path
        ) ?: return false
        val now = System.currentTimeMillis()
        incoming.usedNonces.entries.removeIf { now - it.value > 180_000L }
        return incoming.usedNonces.putIfAbsent(nonce, now) == null
    }

    private fun updateSpeed(incoming: Incoming) {
        synchronized(incoming) {
            val now = System.nanoTime()
            val bytes = incoming.completedBytes.get()
            val elapsed = now - incoming.lastSpeedAt
            if (elapsed >= 250_000_000L) {
                val delta = (bytes - incoming.lastSpeedBytes).coerceAtLeast(0L)
                val sample = delta * 1_000_000_000.0 / elapsed.toDouble()
                incoming.speedBytesPerSecond = if (incoming.speedBytesPerSecond <= 0.0) sample
                else incoming.speedBytesPerSecond * 0.65 + sample * 0.35
                incoming.lastSpeedBytes = bytes
                incoming.lastSpeedAt = now
            }
        }
    }

    private fun chunkCount(size: Long, chunkSize: Long): Int =
        if (size <= 0L) 0 else (((size - 1L) / chunkSize) + 1L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    /** Extracts the exact text of a top-level array member without reformatting it. */
    private fun extractTopLevelArray(text: String, key: String): String? {
        var index = text.indexOf('{')
        if (index < 0) return null
        index++
        val length = text.length
        fun skipWhitespace() {
            while (index < length && text[index].isWhitespace()) index++
        }
        fun skipString() {
            if (index >= length || text[index] != '"') throw IllegalArgumentException("Expected string")
            index++
            while (index < length) {
                when (text[index]) {
                    '\\' -> index += 2
                    '"' -> {
                        index++
                        return
                    }
                    else -> index++
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }
        fun skipValue() {
            skipWhitespace()
            if (index >= length) throw IllegalArgumentException("Missing value")
            when (text[index]) {
                '"' -> skipString()
                '{', '[' -> {
                    val open = text[index]
                    val close = if (open == '{') '}' else ']'
                    var depth = 0
                    while (index < length) {
                        val c = text[index]
                        if (c == '"') {
                            skipString()
                            continue
                        }
                        if (c == open) {
                            depth++
                        } else if (c == close) {
                            depth--
                            index++
                            if (depth == 0) return
                            continue
                        }
                        index++
                    }
                    throw IllegalArgumentException("Unterminated value")
                }
                else -> while (index < length && text[index] !in ",}] \t\r\n") index++
            }
        }
        skipWhitespace()
        while (index < length && text[index] == '"') {
            val keyStart = index + 1
            skipString()
            val currentKey = text.substring(keyStart, index - 1)
            skipWhitespace()
            if (index >= length || text[index] != ':') throw IllegalArgumentException("Expected colon")
            index++
            skipWhitespace()
            val valueStart = index
            skipValue()
            val valueEnd = index
            if (currentKey == key) {
                return if (valueStart < length && text[valueStart] == '[') {
                    text.substring(valueStart, valueEnd)
                } else {
                    null
                }
            }
            skipWhitespace()
            if (index < length && text[index] == ',') {
                index++
                skipWhitespace()
            } else {
                break
            }
        }
        return null
    }

    private fun readJson(exchange: HttpExchange): JSONObject {
        val text = exchange.requestBody.bufferedReader(Charsets.UTF_8).use { it.readText() }
        if (text.isBlank()) return JSONObject()
        return JSONObject(text)
    }

    private fun drain(input: InputStream, length: Long) {
        var remaining = length
        val buffer = ByteArray(64 * 1024)
        while (remaining > 0L) {
            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (read < 0) break
            remaining -= read
        }
    }

    private fun respondJson(exchange: HttpExchange, body: JSONObject, status: Int = 200) {
        respondJsonText(exchange, body.toString(), status)
    }

    private fun respondJson(exchange: HttpExchange, body: JSONArray, status: Int = 200) {
        respondJsonText(exchange, body.toString(), status)
    }

    private fun respondJsonText(exchange: HttpExchange, text: String, status: Int) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        exchange.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
        exchange.responseHeaders.set("Connection", "close")
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private fun respondError(exchange: HttpExchange, status: Int, message: String) {
        respondJson(exchange, JSONObject().put("error", message), status)
    }

    private fun verifyBenchmarkCaller(
        parts: List<String>,
        timestamp: Long,
        nonce: String,
        canonical: String
    ): String? {
        if (parts.size != 4) return null
        val senderId = parts[0]
        if (!senderId.matches(Regex("[a-fA-F0-9]{32}")) ||
            !nonce.matches(Regex("[A-Za-z0-9]{16,64}")) ||
            kotlin.math.abs(System.currentTimeMillis() - timestamp) > 120_000L
        ) return null
        val trusted = identityStore.findPeer(senderId) ?: return null
        if (!IdentityStore.verify(trusted.publicKey, canonical.toByteArray(Charsets.UTF_8), parts[3])) return null
        val now = System.currentTimeMillis()
        usedSessionNonces.entries.removeIf { now - it.value > 180_000L }
        if (usedSessionNonces.putIfAbsent("bench:$senderId:$nonce", now) != null) return null
        return senderId
    }

    private fun handleBenchmarkChunk(exchange: HttpExchange, path: String) {
        val match = BENCHMARK_CHUNK_ROUTE.matchEntire(path)
            ?: return respondError(exchange, 400, "Invalid benchmark route")
        val id = match.groupValues[1]
        val fileCount = match.groupValues[2].toIntOrNull()
            ?: return respondError(exchange, 400, "Invalid benchmark file count")
        val chunksPerFile = match.groupValues[3].toIntOrNull()
            ?: return respondError(exchange, 400, "Invalid benchmark chunk count")
        val fileIndex = match.groupValues[4].toIntOrNull()
            ?: return respondError(exchange, 400, "Invalid benchmark file index")
        val chunkIndex = match.groupValues[5].toIntOrNull()
            ?: return respondError(exchange, 400, "Invalid benchmark chunk index")
        val contentLength = exchange.requestHeaders.getFirst("Content-Length")?.toLongOrNull()
            ?: return respondError(exchange, 411, "Benchmark content length is required")
        if (contentLength !in (64L * 1024L)..(16L * 1024L * 1024L)) {
            return respondError(exchange, 400, "Benchmark payload size is out of range")
        }
        val payloadSize = contentLength.toInt()
        if (fileCount !in 1..8 || chunksPerFile !in 1..8 ||
            fileCount * chunksPerFile !in 1..24 ||
            fileIndex !in 0 until fileCount || chunkIndex !in 0 until chunksPerFile
        ) {
            return respondError(exchange, 400, "Benchmark configuration is out of range")
        }
        val header = exchange.requestHeaders.getFirst("X-LoBBY-Benchmark")
            ?: return respondError(exchange, 403, "Benchmark identity is required")
        val parts = header.split(':')
        if (parts.size != 4) return respondError(exchange, 403, "Invalid benchmark identity")
        val timestamp = parts[1].toLongOrNull()
            ?: return respondError(exchange, 403, "Invalid benchmark timestamp")
        val nonce = parts[2]
        val canonical = "BENCH|${parts[0]}|$timestamp|$nonce|$id|$fileCount|$chunksPerFile|$fileIndex|$chunkIndex|$payloadSize"
        val senderId = verifyBenchmarkCaller(parts, timestamp, nonce, canonical)
            ?: return respondError(exchange, 403, "Benchmark identity or signature is invalid")

        val now = System.currentTimeMillis()
        benchmarkSessions.entries.removeIf { entry ->
            val expired = now - entry.value.createdAt > 15L * 60L * 1000L
            if (expired) runCatching { entry.value.directory.deleteRecursively() }
            expired
        }
        val benchmark = try {
            benchmarkSessions.computeIfAbsent(id) {
                val directory = File(benchmarkRoot, "lobby-bench-$id")
                if (directory.exists()) directory.deleteRecursively()
                if (!directory.mkdirs()) throw IllegalStateException("Could not create benchmark staging folder")
                BenchmarkSession(id, senderId, fileCount, chunksPerFile, directory)
            }
        } catch (error: Exception) {
            return respondError(exchange, 500, error.message ?: "Could not prepare benchmark")
        }
        if (benchmark.senderId != senderId || benchmark.fileCount != fileCount || benchmark.chunksPerFile != chunksPerFile) {
            return respondError(exchange, 409, "Benchmark session configuration changed")
        }

        var payload: File? = null
        val completed = benchmark.completed.computeIfAbsent(fileIndex) { ConcurrentHashMap.newKeySet() }
        val inFlight = benchmark.inFlight.computeIfAbsent(fileIndex) { ConcurrentHashMap.newKeySet() }
        return try {
            payload = File.createTempFile("benchmark-", ".part", benchmark.directory)
            val received = copyLimited(exchange.requestBody, payload, payloadSize.toLong())
            if (received != payloadSize.toLong()) {
                return respondError(exchange, 400, "Benchmark payload size mismatch")
            }
            if (chunkIndex in completed) {
                return respondJson(exchange, JSONObject().put("ok", true).put("duplicate", true))
            }
            if (!inFlight.add(chunkIndex)) {
                return respondError(exchange, 409, "Benchmark chunk is already in progress")
            }
            try {
                val target = benchmark.files.computeIfAbsent(fileIndex) { index ->
                    File(benchmark.directory, "file-$index.part").also { file ->
                        RandomAccessFile(file, "rw").use { it.setLength(chunksPerFile.toLong() * payloadSize) }
                    }
                }
                RandomAccessFile(target, "rw").use { output ->
                    output.seek(chunkIndex.toLong() * payloadSize)
                    FileInputStream(payload!!).use { input ->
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
                respondJson(exchange, JSONObject().put("ok", true).put("receivedBytes", payloadSize))
            } catch (error: Exception) {
                respondError(exchange, 500, error.message ?: "Benchmark write failed")
            } finally {
                inFlight.remove(chunkIndex)
            }
        } catch (error: Exception) {
            respondError(exchange, 500, error.message ?: "Benchmark write failed")
        } finally {
            payload?.delete()
        }
    }

    private fun handleBenchmarkCleanup(exchange: HttpExchange, path: String) {
        val match = BENCHMARK_CLEANUP_ROUTE.matchEntire(path)
            ?: return respondError(exchange, 400, "Invalid benchmark cleanup route")
        val id = match.groupValues[1]
        val header = exchange.requestHeaders.getFirst("X-LoBBY-Benchmark")
            ?: return respondError(exchange, 403, "Benchmark identity is required")
        val parts = header.split(':')
        if (parts.size != 4) return respondError(exchange, 403, "Invalid benchmark identity")
        val timestamp = parts[1].toLongOrNull()
            ?: return respondError(exchange, 403, "Invalid benchmark timestamp")
        val nonce = parts[2]
        val canonical = "BENCH-CLEAN|${parts[0]}|$timestamp|$nonce|$id"
        val senderId = verifyBenchmarkCaller(parts, timestamp, nonce, canonical)
            ?: return respondError(exchange, 403, "Benchmark cleanup authentication failed")
        val benchmark = benchmarkSessions[id]
        if (benchmark != null && benchmark.senderId != senderId) {
            return respondError(exchange, 403, "Benchmark owner mismatch")
        }
        benchmarkSessions.remove(id)?.let { runCatching { it.directory.deleteRecursively() } }
        respondJson(exchange, JSONObject().put("ok", true))
    }

    private fun copyLimited(input: InputStream, target: File, limit: Long): Long {
        var received = 0L
        target.outputStream().use { output ->
            val buffer = ByteArray(256 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                output.write(buffer, 0, count)
                received += count
                if (received > limit) break
            }
        }
        return received
    }

    private fun IncomingTransferUi.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("senderName", senderName)
        .put("totalBytes", totalBytes)
        .put("receivedBytes", receivedBytes)
        .put("status", status)
        .put(
            "files",
            JSONArray().apply {
                files.forEach {
                    put(
                        JSONObject()
                            .put("name", it.name)
                            .put("size", it.size)
                            .put("mime", it.mimeType)
                    )
                }
            }
        )
}
