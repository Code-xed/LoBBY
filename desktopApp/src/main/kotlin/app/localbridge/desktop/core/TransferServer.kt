package app.localbridge.desktop.core

import app.localbridge.shared.IncomingTransferInfo
import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.TransferFileInfo
import app.localbridge.shared.TransferHistoryEntry
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.core.LobbyApi
import app.localbridge.shared.core.LobbyBenchmarkProtocol
import app.localbridge.shared.core.LobbyBenchmarkStore
import app.localbridge.shared.core.LobbyChunkProtocol
import app.localbridge.shared.core.LobbyCrypto
import app.localbridge.shared.core.LobbyFileSafety
import app.localbridge.shared.core.LobbyHttpLimits
import app.localbridge.shared.core.LobbyIdentityCrypto
import app.localbridge.shared.core.LobbyJsonIntegrity
import app.localbridge.shared.core.LobbyPairingProtocol
import app.localbridge.shared.core.LobbyPorts
import app.localbridge.shared.core.LobbyProtocolJson
import app.localbridge.shared.core.LobbyRequestAuth
import app.localbridge.shared.core.LobbyRoutes
import app.localbridge.shared.core.LobbySessionCheckpoint
import app.localbridge.shared.core.LobbyTransferProtocol
import app.localbridge.shared.core.LobbyWebdav
import app.localbridge.shared.core.LobbyWire
import app.localbridge.shared.screens.PairingRequestUi
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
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

    private data class IncomingFile(
        val meta: TransferFileInfo,
        val temp: File,
        val completedChunks: MutableSet<Int> = ConcurrentHashMap.newKeySet(),
        val inFlightChunks: MutableSet<Int> = ConcurrentHashMap.newKeySet(),
        @Volatile var destinationName: String? = null
    ) {
        fun receivedBytes(chunkSize: Long): Long =
            LobbyWire.receivedBytesForChunks(completedChunks, chunkSize, meta.size)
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
        @Volatile var lastPersistAtNanos: Long = 0L
    }

    @Volatile var onIncomingChanged: (() -> Unit)? = null
    @Volatile var onPairRequest: ((PairingRequestUi) -> Unit)? = null

    private val pendingPairs = ConcurrentHashMap<String, PendingPair>()
    private val incomingTransfers = ConcurrentHashMap<String, Incoming>()
    private val usedTransferIds = ConcurrentHashMap.newKeySet<String>()
    private val usedSessionNonces = ConcurrentHashMap<String, Long>()
    private val benchmarkStore = LobbyBenchmarkStore(benchmarkRoot)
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
                // Keep-alive connections stay bound to a worker thread, so the
                // pool must cover concurrent chunk lanes plus control requests.
                server.executor = Executors.newFixedThreadPool(64) { runnable ->
                    Thread(runnable, "LoBBY-http").apply { isDaemon = true }
                }
                server.createContext(API) { exchange -> handle(exchange) }
                webdav?.let { handler ->
                    server.createContext("/") { exchange -> handler.handle(exchange) }
                }
                server.start()
                http = server
                restoreIncomingTransfers()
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
        incomingTransfers.values.forEach { incoming ->
            if (LobbySessionCheckpoint.isActiveOrPausedState(incoming.state)) {
                runCatching { persistIncomingTransfer(incoming) }
            }
        }
        incomingTransfers.clear()
        pendingPairs.clear()
        usedTransferIds.clear()
        usedSessionNonces.clear()
        benchmarkStore.clear()
    }

    fun pendingOffers(): List<IncomingTransferInfo> = incomingTransfers.values
        .filter { it.state != "finalizing" && LobbySessionCheckpoint.isActiveOrPausedState(it.state) }
        .sortedBy { it.createdAt }
        .map {
            IncomingTransferInfo(
                id = it.id,
                senderId = it.senderId,
                senderName = it.senderName,
                files = it.files,
                totalBytes = it.totalBytes,
                status = it.state,
                createdAt = it.createdAt,
                receivedBytes = it.completedBytes.get(),
                fileReceivedBytes = it.fileStates.map { file -> file.receivedBytes(it.chunkSize) },
                speedBytesPerSecond = it.speedBytesPerSecond,
                etaSeconds = LobbyWire.transferEtaSeconds(
                    it.totalBytes,
                    it.completedBytes.get(),
                    it.speedBytesPerSecond
                )
            )
        }

    fun hasActiveTransfers(): Boolean = incomingTransfers.values.any {
        it.state in setOf("accepted", "receiving")
    } || webdav?.hasActiveUploads() == true

    fun pendingPairRequests(): List<PairingRequestUi> {
        val now = System.currentTimeMillis()
        return pendingPairs.values
            .filter { LobbyPairingProtocol.isActive(it.state, it.createdAt, now) }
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

    fun setTransferPaused(id: String, paused: Boolean): String {
        val incoming = incomingTransfers[id] ?: return "expired"
        synchronized(incoming) {
            if (paused) {
                if (incoming.state !in setOf("accepted", "receiving") || incoming.finalizing.get()) return incoming.state
                incoming.state = "paused"
                incoming.speedBytesPerSecond = 0.0
            } else {
                if (incoming.state != "paused") return incoming.state
                incoming.state = "receiving"
                incoming.lastSpeedBytes = incoming.completedBytes.get()
                incoming.lastSpeedAt = System.nanoTime()
            }
            persistIncomingTransfer(incoming)
        }
        onIncomingChanged?.invoke()
        return incoming.state
    }

    private fun handlePause(exchange: HttpExchange, path: String, paused: Boolean) {
        val suffix = if (paused) "/pause" else "/resume"
        val id = path.removePrefix("$API/transfers/").removeSuffix(suffix)
        if (!LobbyRoutes.TRANSFER_ID.matches(id)) {
            return respondError(exchange, 404, "Transfer not found")
        }
        val incoming = incomingTransfers[id]
            ?: return respondError(exchange, 404, "Transfer not found")
        if (!verifySession(incoming, exchange, path)) {
            return respondError(exchange, 403, "Transfer session authentication failed")
        }
        synchronized(incoming) {
            if (paused) {
                if (incoming.state in setOf("accepted", "receiving") && !incoming.finalizing.get()) {
                    incoming.state = "paused"
                    incoming.speedBytesPerSecond = 0.0
                    persistIncomingTransfer(incoming)
                } else if (incoming.state == "paused") {
                    // Already paused: idempotent.
                } else if (incoming.state == "finalizing" || incoming.finalizing.get()) {
                    return respondError(exchange, 409, "Transfer is being finalized")
                } else {
                    return respondError(exchange, 409, "Transfer is not active")
                }
            } else {
                if (incoming.state == "paused") {
                    incoming.state = "receiving"
                    incoming.lastSpeedBytes = incoming.completedBytes.get()
                    incoming.lastSpeedAt = System.nanoTime()
                    persistIncomingTransfer(incoming)
                } else if (incoming.state !in setOf("accepted", "receiving", "finalizing")) {
                    return respondError(exchange, 409, "Transfer is not active")
                }
            }
        }
        onIncomingChanged?.invoke()
        respondJson(exchange, JSONObject().put("status", incoming.state))
    }

    fun decideTransfer(id: String, accept: Boolean): String {
        val incoming = incomingTransfers[id] ?: return "expired"
        if (incoming.state != "pending") return incoming.state
        if (!accept) {
            incoming.state = "declined"
            incoming.fileStates.forEach { it.temp.delete() }
            persistIncomingTransfer(incoming)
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
            persistIncomingTransfer(incoming)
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
            exchange.responseHeaders.set("X-Content-Type-Options", "nosniff")
            exchange.responseHeaders.set("Cross-Origin-Resource-Policy", "same-origin")
            exchange.responseHeaders.set("Referrer-Policy", "no-referrer")
            if (!LobbyWebdav.allowsLocalHostHeader(exchange.requestHeaders.getFirst("Host"))) {
                respondError(exchange, 400, "Invalid Host header")
                return
            }
            onActivity?.invoke()
            val path = exchange.requestURI.path
            val method = exchange.requestMethod.uppercase()
            when {
                method == "GET" && path == "$API/identity" ->
                    respondJson(exchange, LobbyProtocolJson.identityJson(identityStore.identity(), deviceName, avatarId, avatarColorId, protocol = 1))

                method == "POST" && path == "$API/pair/request" ->
                    handlePairRequest(exchange)

                method == "GET" && path == "$API/pair/requests" ->
                    respondJson(exchange, JSONArray().apply { pendingPairJson().forEach { put(it) } })

                method == "GET" && path == "$API/pair/status" ->
                    handlePairStatus(exchange)

                method == "POST" && path == "$API/transfers/request" ->
                    handleTransferRequest(exchange)

                method == "GET" && path == "$API/transfers/pending" ->
                    respondJson(exchange, JSONArray().apply { pendingOffers().forEach { put(LobbyProtocolJson.incomingTransferJson(it)) } })

                method == "PUT" && LobbyRoutes.TRANSFER_CHUNK.matches(path) ->
                    handleChunk(exchange, path)

                method == "POST" && path.startsWith("$API/transfers/") && path.endsWith("/complete") ->
                    handleComplete(exchange, path)

                method == "POST" && path.startsWith("$API/transfers/") && path.endsWith("/cancel") ->
                    handleCancel(exchange, path)

                method == "POST" && path.startsWith("$API/transfers/") && path.endsWith("/pause") ->
                    handlePause(exchange, path, paused = true)

                method == "POST" && path.startsWith("$API/transfers/") && path.endsWith("/resume") ->
                    handlePause(exchange, path, paused = false)

                method == "GET" && path.startsWith("$API/transfers/") ->
                    handleStatus(exchange, path)

                method == "PUT" && path.startsWith("$API/benchmark/") ->
                    handleBenchmarkChunk(exchange, path)

                method == "DELETE" && path.startsWith("$API/benchmark/") ->
                    handleBenchmarkCleanup(exchange, path)

                else ->
                    respondError(exchange, 404, "Unknown LoBBY API route")
            }
        } catch (error: RequestBodyTooLargeException) {
            runCatching { respondError(exchange, 413, error.message ?: "Request body is too large") }
        } catch (error: IllegalArgumentException) {
            runCatching { respondError(exchange, 400, error.message ?: "Bad request") }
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
        val verified = when (val check = LobbyPairingProtocol.verifyRequest(
            peerId = peerId,
            publicKey = publicKey,
            nonce = nonce,
            signature = signature,
            name = peerName,
            rawAvatarId = body.optString("avatarId", ""),
            rawAvatarColorId = body.optString("avatarColorId", ""),
            invalidIdentityStatus = 400,
            invalidNonceStatus = 400,
            localIdentity = identityStore::identity
        )) {
            is LobbyPairingProtocol.RequestCheck.Valid -> check
            is LobbyPairingProtocol.RequestCheck.Rejected ->
                return respondError(exchange, check.statusCode, check.message)
        }
        val request = PendingPair(
            nonce = verified.request.nonce,
            peerId = verified.request.peerId,
            peerName = verified.request.peerName,
            publicKey = verified.request.publicKey,
            code = verified.request.code,
            createdAt = System.currentTimeMillis(),
            avatarId = verified.request.avatarId,
            avatarColorId = verified.request.avatarColorId
        )
        pendingPairs[request.nonce] = request
        if (autoAcceptPairs) {
            request.state = "accepted"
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
        } else {
            onPairRequest?.invoke(
                PairingRequestUi(
                    nonce = request.nonce,
                    name = request.peerName,
                    code = request.code,
                    peerId = request.peerId,
                    avatarId = request.avatarId,
                    avatarColorId = request.avatarColorId
                )
            )
        }
        respondJson(
            exchange,
            JSONObject()
                .put("status", request.state)
                .put("nonce", request.nonce)
                .put("code", request.code)
                .put(
                    "identity",
                    LobbyProtocolJson.identityJson(
                        verified.localIdentity,
                        deviceName,
                        avatarId,
                        avatarColorId,
                        protocol = 1
                    )
                )
        )
    }

    private fun handlePairStatus(exchange: HttpExchange) {
        val nonce = queryParameter(exchange.requestURI.rawQuery, "nonce").orEmpty()
        val request = pendingPairs[nonce]
            ?: return respondError(exchange, 404, "Pairing request not found")
        if (LobbyPairingProtocol.isExpired(request.createdAt)) {
            pendingPairs.remove(nonce)
            return respondJson(exchange, JSONObject().put("status", "expired"))
        }
        respondJson(
            exchange,
            JSONObject()
                .put("status", request.state)
                .put("identity", LobbyProtocolJson.identityJson(identityStore.identity(), deviceName, avatarId, avatarColorId, protocol = 1))
        )
    }

    private fun pendingPairJson(): List<JSONObject> = pendingPairs.values
        .filter { it.state == "pending" }
        .sortedBy { it.createdAt }
        .map {
            LobbyProtocolJson.pendingPairJson(
                nonce = it.nonce,
                peerId = it.peerId,
                name = it.peerName,
                avatarId = it.avatarId,
                avatarColorId = it.avatarColorId,
                code = it.code,
                createdAt = it.createdAt
            )
        }

    private fun handleTransferRequest(exchange: HttpExchange) {
        val rawBody = readBoundedText(exchange, LobbyHttpLimits.MAX_JSON_BODY_BYTES)
        if (rawBody.isNotBlank()) {
            LobbyJsonIntegrity.validateUniqueObjectKeys(rawBody)
        }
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
        val trusted = identityStore.findPeer(senderId)
        val request = when (val check = LobbyTransferProtocol.verifyRequest(
            transferId = transferId,
            timestamp = timestamp,
            senderId = senderId,
            senderPublicKey = senderPublicKey,
            chunkSize = chunkSize,
            senderEphemeralPublicKey = senderEphemeralPublicKey,
            senderName = senderName,
            signature = signature,
            filesJson = filesJson,
            rawFilesJson = rawFilesJson,
            trustedPeer = trusted,
            usedTransferIds = usedTransferIds,
            sanitizeName = ::sanitizeFileName,
            normalizePreview = LobbyTransferProtocol::normalizedPreview
        )) {
            is LobbyTransferProtocol.RequestCheck.Valid -> check
            is LobbyTransferProtocol.RequestCheck.Rejected -> return respondError(
                exchange,
                check.statusCode,
                check.message
            )
        }
        val files = request.files
        val total = request.totalBytes

        val own = identityStore.identity()
        val session = when (val setup = LobbyTransferProtocol.establishReceiverSession(
            transferId = transferId,
            senderId = senderId,
            senderEphemeralPublicKey = senderEphemeralPublicKey,
            receiverId = own.deviceId,
            sign = identityStore::sign
        )) {
            is LobbyTransferProtocol.SessionSetup.Valid -> setup.session
            is LobbyTransferProtocol.SessionSetup.Rejected ->
                return respondError(exchange, setup.statusCode, setup.message)
        }
        val sessionKey = session.sessionKey
        val receiverPublicKey = session.receiverEphemeralPublicKey
        val receiverSignature = session.receiverEphemeralSignature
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
            persistIncomingTransfer(incoming)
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
            if (!temp.exists() || temp.length() != meta.size) {
                RandomAccessFile(temp, "rw").use { it.setLength(meta.size) }
            }
            IncomingFile(meta, temp)
        }
        incoming.state = "accepted"
        persistIncomingTransfer(incoming)
    }

    private fun handleChunk(exchange: HttpExchange, path: String) {
        val route = when (val parsed = LobbyChunkProtocol.parseRoute(path)) {
            is LobbyChunkProtocol.RouteCheck.Valid -> parsed.route
            is LobbyChunkProtocol.RouteCheck.Rejected ->
                return respondError(exchange, parsed.statusCode, parsed.message)
        }
        val incoming = incomingTransfers[route.transferId]
            ?: return respondError(exchange, 404, "Transfer session not found")
        if (!verifySession(incoming, exchange, path)) {
            return respondError(exchange, 403, "Transfer session authentication failed")
        }
        val file = incoming.fileStates.getOrNull(route.fileIndex)
            ?: return respondError(exchange, 404, "File index not found")
        val window = when (val checked = LobbyChunkProtocol.validateWindow(
            route = route,
            fileSize = file.meta.size,
            chunkSize = incoming.chunkSize,
            contentLengthHeader = exchange.requestHeaders.getFirst("Content-Length")
        )) {
            is LobbyChunkProtocol.WindowCheck.Valid -> checked.window
            is LobbyChunkProtocol.WindowCheck.Rejected ->
                return respondError(exchange, checked.statusCode, checked.message)
        }
        val fileIndex = route.fileIndex
        val chunkIndex = route.chunkIndex
        val offset = window.offset
        val expectedLength = window.length
        val expectedEncryptedLength = window.encryptedLength
        val contentLength = window.contentLength

        synchronized(incoming) {
            if (incoming.state == "paused") {
                return respondError(exchange, 409, "Transfer is paused")
            }
            if (!LobbySessionCheckpoint.isAcceptingChunksState(incoming.state) || incoming.finalizing.get()) {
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
                    LobbyProtocolJson.chunkProgressJson(incoming.completedBytes.get(), incoming.totalBytes)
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
            synchronized(incoming) {
                if (incoming.state == "accepted" || incoming.state == "receiving") {
                    incoming.state = "receiving"
                }
            }
            updateSpeed(incoming)
            val nowNanos = System.nanoTime()
            if (nowNanos - incoming.lastPersistAtNanos >= 1_000_000_000L) {
                incoming.lastPersistAtNanos = nowNanos
                persistIncomingTransfer(incoming)
            }
            onIncomingChanged?.invoke()
            respondJson(
                exchange,
                LobbyProtocolJson.chunkProgressJson(incoming.completedBytes.get(), incoming.totalBytes)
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
            when (val check = LobbyChunkProtocol.checkCompletionStart(incoming.state)) {
                LobbyChunkProtocol.CompletionCheck.AlreadyCompleted ->
                    return respondJson(exchange, JSONObject().put("status", "completed"))
                is LobbyChunkProtocol.CompletionCheck.Rejected ->
                    return respondError(exchange, check.statusCode, check.message)
                LobbyChunkProtocol.CompletionCheck.Ready -> Unit
            }
            if (!incoming.finalizing.compareAndSet(false, true)) {
                return respondError(exchange, 409, "Transfer is already being finalized")
            }
        }
        try {
            if (!LobbyChunkProtocol.awaitInFlightChunks { incoming.fileStates.any { it.inFlightChunks.isNotEmpty() } }) {
                return respondError(exchange, 409, "Transfer chunks are still being written; retry completion")
            }
            if (incoming.state != "finalizing") {
                val allPresent = LobbyChunkProtocol.hasAllChunks(
                    incoming.fileStates.map { LobbyChunkProtocol.FileChunkState(it.meta.size, it.completedChunks.size) },
                    incoming.chunkSize
                )
                if (!allPresent) {
                    return respondError(exchange, 409, "Some chunks are still missing")
                }
                val reserved = mutableSetOf<String>()
                synchronized(incoming) {
                    incoming.fileStates.forEach { file ->
                        val planned = uniqueFile(downloadDir, file.meta.name, reserved)
                        val safeName = LobbyFileSafety.directChild(downloadDir, planned.name).name
                        file.destinationName = safeName
                        reserved += safeName
                    }
                    incoming.state = "finalizing"
                }
                persistIncomingTransfer(incoming)
            } else if (incoming.fileStates.any { it.destinationName.isNullOrBlank() }) {
                throw IllegalStateException("Missing finalization plan")
            }
            val destinations = completeFinalization(incoming)
            incoming.state = "completed"
            persistIncomingTransfer(incoming)
            destinations.forEachIndexed { index, destination ->
                val file = incoming.fileStates[index]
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
            onIncomingChanged?.invoke()
            onTransferCompleted?.invoke(incoming.senderName, destinations)
            respondJson(exchange, JSONObject().put("status", "completed").put("files", destinations.size))
        } catch (error: Exception) {
            if (incoming.state == "finalizing") {
                runCatching { persistIncomingTransfer(incoming) }
            }
            onIncomingChanged?.invoke()
            respondError(exchange, 500, error.message ?: "Could not finalize received files")
        } finally {
            incoming.finalizing.set(false)
        }
    }

    private fun completeFinalization(incoming: Incoming): List<File> {
        if (incoming.fileStates.isEmpty()) throw IllegalStateException("Transfer has no staged files")
        val seen = mutableSetOf<String>()
        val destinations = mutableListOf<File>()
        incoming.fileStates.forEachIndexed { index, file ->
            val rawName = file.destinationName?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Missing finalization plan for ${file.meta.name}")
            val destination = LobbyFileSafety.directChild(downloadDir, rawName)
            if (!seen.add(destination.name)) throw IllegalStateException("Duplicate finalization target ${destination.name}")
            if (destination.exists()) {
                val committed = !LobbyFileSafety.isSymbolicLink(destination) &&
                    destination.isFile &&
                    destination.length() == file.meta.size
                if (!committed) throw IllegalStateException("A file named ${destination.name} appeared during transfer finalization")
                if (file.temp.exists() &&
                    runCatching { file.temp.canonicalFile != destination.canonicalFile }.getOrDefault(true)
                ) {
                    if (!LobbyFileSafety.isSymbolicLink(file.temp)) runCatching { file.temp.delete() }
                }
                destinations += destination
                return@forEachIndexed
            }
            val temp = file.temp
            if (!temp.isFile || LobbyFileSafety.isSymbolicLink(temp) || temp.length() != file.meta.size) {
                throw IllegalStateException("Missing staged data for ${file.meta.name}")
            }
            if (!temp.renameTo(destination)) {
                val copyTemp = LobbyFileSafety.safeChildFile(
                    downloadDir,
                    ".lobby-${incoming.id}-$index.copy.part"
                )
                try {
                    if (copyTemp.exists() && !copyTemp.delete()) {
                        throw IllegalStateException("Could not clear previous copy staging file")
                    }
                    FileInputStream(temp).use { input ->
                        FileOutputStream(copyTemp).use { output ->
                            input.copyTo(output, 1024 * 1024)
                            output.flush()
                            output.fd.sync()
                        }
                    }
                    if (!copyTemp.isFile || copyTemp.length() != file.meta.size) {
                        throw IllegalStateException("Could not stage ${destination.name}")
                    }
                    if (!copyTemp.renameTo(destination)) {
                        throw IllegalStateException("Could not finalize ${destination.name}")
                    }
                } catch (error: Exception) {
                    runCatching { copyTemp.delete() }
                    throw error
                }
                if (temp.isFile && !LobbyFileSafety.isSymbolicLink(temp)) runCatching { temp.delete() }
            }
            if (!destination.isFile || LobbyFileSafety.isSymbolicLink(destination) || destination.length() != file.meta.size) {
                throw IllegalStateException("Could not finalize ${destination.name}")
            }
            destinations += destination
        }
        return destinations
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
        val cancelCheck = LobbyTransferProtocol.verifyCancellation(
            transferId = id,
            senderId = senderId,
            timestamp = timestamp,
            signature = signature,
            expectedSenderId = incoming.senderId,
            senderPublicKey = incoming.senderPublicKey
        )
        if (cancelCheck is LobbyTransferProtocol.CancellationCheck.Rejected) {
            return respondError(exchange, cancelCheck.statusCode, cancelCheck.message)
        }
        synchronized(incoming) {
            if (incoming.state == "completed") {
                return respondJson(exchange, JSONObject().put("status", "completed"))
            }
            if (incoming.state in setOf("declined", "cancelled", "failed")) {
                return respondJson(exchange, JSONObject().put("status", incoming.state))
            }
            if (incoming.state == "finalizing" || incoming.finalizing.get()) {
                return respondError(exchange, 409, "Transfer is being finalized")
            }
        }
        incoming.state = "cancelled"
        incoming.fileStates.forEach { it.temp.delete() }
        persistIncomingTransfer(incoming)
        onIncomingChanged?.invoke()
        respondJson(exchange, JSONObject().put("status", "cancelled"))
    }

    private fun handleStatus(exchange: HttpExchange, path: String) {
        val id = path.removePrefix("$API/transfers/")
        val incoming = incomingTransfers[id]
            ?: return respondError(exchange, 404, "Transfer not found")
        val completedChunks = if (incoming.fileStates.isNotEmpty()) {
            incoming.fileStates.map { it.completedChunks.toList() }
        } else {
            null
        }
        respondJson(
            exchange,
            LobbyProtocolJson.transferStatusJson(
                status = incoming.state,
                receivedBytes = incoming.completedBytes.get(),
                totalBytes = incoming.totalBytes,
                fileCount = incoming.files.size,
                receiverDeviceId = identityStore.identity().deviceId,
                receiverEphemeralPublicKey = incoming.receiverEphemeralPublicKey,
                receiverEphemeralSignature = incoming.receiverEphemeralSignature,
                completedChunks = completedChunks
            )
        )
    }

    private fun sessionRoot(): File = File(downloadDir, ".lobby-incoming")

    private fun sessionFolder(id: String): File = File(sessionRoot(), id)

    @Synchronized
    private fun persistIncomingTransfer(incoming: Incoming) {
        if (!LobbySessionCheckpoint.isActiveOrPausedState(incoming.state)) {
            LobbyFileSafety.deleteRecursivelyNoFollow(sessionFolder(incoming.id))
            val root = sessionRoot()
            if (root.exists() && root.listFiles()?.isEmpty() == true) {
                root.delete()
            }
            return
        }
        val folder = sessionFolder(incoming.id)
        if (!folder.exists() && !folder.mkdirs()) return
        val fileArray = JSONArray()
        incoming.files.forEachIndexed { index, fileInfo ->
            val fileState = incoming.fileStates.getOrNull(index)
            val completed = fileState?.completedChunks.orEmpty()
            fileArray.put(
                JSONObject()
                    .put("name", fileInfo.name)
                    .put("size", fileInfo.size)
                    .put("mime", fileInfo.mimeType)
                    .apply {
                        fileState?.temp?.absolutePath?.let { put("tempPath", it) }
                        fileState?.destinationName?.let { put("destination", it) }
                    }
                    .put("completed", JSONArray().apply { completed.sorted().forEach { put(it) } })
            )
        }
        val manifest = JSONObject()
            .put("id", incoming.id)
            .put("senderId", incoming.senderId)
            .put("senderName", incoming.senderName)
            .put("senderPublicKey", incoming.senderPublicKey)
            .put("chunkSize", incoming.chunkSize)
            .put("sessionKey", LobbyCrypto.encodeKey(incoming.sessionKey))
            .put("receiverEphemeralPublicKey", incoming.receiverEphemeralPublicKey)
            .put("receiverEphemeralSignature", incoming.receiverEphemeralSignature)
            .put("totalBytes", incoming.totalBytes)
            .put("createdAt", incoming.createdAt)
            .put("updatedAt", System.currentTimeMillis())
            .put("state", incoming.state)
            .put("files", fileArray)
        LobbySessionCheckpoint.writeAtomic(
            File(folder, LobbySessionCheckpoint.INCOMING_MANIFEST_FILE),
            manifest.toString()
        )
    }

    private fun restoreIncomingTransfers() {
        val root = sessionRoot()
        if (!root.exists()) return
        LobbySessionCheckpoint.cleanupOrphanedSessions(
            rootDir = root,
            manifestFileName = LobbySessionCheckpoint.INCOMING_MANIFEST_FILE
        )
        root.listFiles()?.filter { it.isDirectory }?.forEach { folder ->
            runCatching {
                if (LobbyFileSafety.isSymbolicLink(folder)) return@runCatching
                val manifestFile = LobbyFileSafety.directChild(folder, LobbySessionCheckpoint.INCOMING_MANIFEST_FILE)
                if (!manifestFile.isFile || LobbyFileSafety.isSymbolicLink(manifestFile)) return@runCatching
                if (manifestFile.length() > LobbySessionCheckpoint.MAX_MANIFEST_BYTES) return@runCatching
                val manifest = JSONObject(manifestFile.readText(Charsets.UTF_8))
                val id = manifest.getString("id")
                if (!LobbyRoutes.TRANSFER_ID.matches(id) || id != folder.name) return@runCatching
                val state = manifest.optString("state", "pending")
                if (!LobbySessionCheckpoint.isActiveOrPausedState(state)) {
                    LobbyFileSafety.deleteRecursivelyNoFollow(folder)
                    return@runCatching
                }
                val chunkSize = manifest.getLong("chunkSize")
                require(LobbySessionCheckpoint.isValidChunkSize(chunkSize))
                val filesJson = manifest.getJSONArray("files")
                require(filesJson.length() in 1..LobbySessionCheckpoint.MAX_SESSION_FILES)
                val metas = mutableListOf<TransferFileInfo>()
                val fileStates = mutableListOf<IncomingFile>()
                var received = 0L
                for (index in 0 until filesJson.length()) {
                    val item = filesJson.getJSONObject(index)
                    val rawName = item.getString("name")
                    require(rawName.isNotBlank() && rawName.length <= 1024)
                    val name = app.localbridge.shared.sanitizeIncomingFileName(rawName)
                    val size = item.getLong("size")
                    require(size >= 0L)
                    val mime = item.optString("mime", "application/octet-stream")
                    require(mime.isNotBlank() && mime.length <= 255)
                    val savedTempPath = item.optString("tempPath", "")
                    val temp = resolveRestoredTemp(id, index, savedTempPath)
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
                        LobbyFileSafety.directChild(downloadDir, raw).name
                    } else {
                        null
                    }
                    if (state != "pending") {
                        if (state != "finalizing") {
                            if (LobbyFileSafety.isSymbolicLink(temp)) throw IllegalStateException("Unsafe staging path")
                            if (!temp.isFile || temp.length() != size) {
                                downloadDir.mkdirs()
                                RandomAccessFile(temp, "rw").use { it.setLength(size) }
                                completed.clear()
                            }
                        }
                        received += LobbyWire.receivedBytesForChunks(completed, chunkSize, size)
                    }
                    val meta = TransferFileInfo(name, size, mime)
                    metas += meta
                    fileStates += IncomingFile(meta, temp, completed, destinationName = destinationName)
                }
                val expectedTotal = metas.sumOf { it.size }
                val total = manifest.optLong("totalBytes", expectedTotal)
                require(total == expectedTotal)
                val sessionKey = LobbyCrypto.decodeKey(manifest.getString("sessionKey"))
                require(sessionKey.encoded.size == 32)
                val senderId = manifest.getString("senderId")
                val senderPublicKey = manifest.getString("senderPublicKey")
                val receiverEphemeralPublicKey = manifest.getString("receiverEphemeralPublicKey")
                val receiverEphemeralSignature = manifest.getString("receiverEphemeralSignature")
                require(senderId.isNotBlank() && senderPublicKey.isNotBlank())
                require(receiverEphemeralPublicKey.isNotBlank() && receiverEphemeralSignature.isNotBlank())
                val createdAt = manifest.optLong("createdAt", System.currentTimeMillis())
                require(createdAt > 0L)
                val incoming = Incoming(
                    id = id,
                    senderId = senderId,
                    senderName = manifest.optString("senderName", "LoBBY device").take(256),
                    senderPublicKey = senderPublicKey,
                    files = metas,
                    totalBytes = total,
                    chunkSize = chunkSize,
                    sessionKey = sessionKey,
                    receiverEphemeralPublicKey = receiverEphemeralPublicKey,
                    receiverEphemeralSignature = receiverEphemeralSignature,
                    createdAt = createdAt
                ).apply {
                    this.state = state
                    this.fileStates = if (state == "pending") emptyList() else fileStates
                    this.completedBytes.set(received)
                }
                incomingTransfers[id] = incoming
                usedTransferIds.add(id)
            }
        }
        if (root.exists() && root.listFiles()?.isEmpty() == true) {
            root.delete()
        }
    }

    private fun resolveRestoredTemp(id: String, index: Int, savedPath: String): File? {
        val candidate = runCatching {
            LobbyFileSafety.safeChildFile(downloadDir, ".lobby-$id-$index.part")
        }.getOrNull() ?: return null
        if (savedPath.isNotBlank()) {
            val savedCanonical = runCatching { File(savedPath).canonicalFile }.getOrNull() ?: return null
            val candidateCanonical = runCatching { candidate.canonicalFile }.getOrNull() ?: return null
            if (savedCanonical != candidateCanonical) return null
        }
        return candidate
    }

    private fun verifySession(incoming: Incoming, exchange: HttpExchange, path: String): Boolean =
        LobbyRequestAuth.verifySessionRequest(
            sessionKey = incoming.sessionKey,
            header = exchange.requestHeaders.getFirst(LobbyWire.SESSION_HEADER),
            method = exchange.requestMethod,
            path = path,
            usedNonces = incoming.usedNonces
        )

    private fun updateSpeed(incoming: Incoming) {
        synchronized(incoming) {
            val sample = LobbyWire.nextSpeedSample(
                previousSpeed = incoming.speedBytesPerSecond,
                lastSpeedBytes = incoming.lastSpeedBytes,
                lastSpeedAtNanos = incoming.lastSpeedAt,
                completedBytes = incoming.completedBytes.get(),
                nowNanos = System.nanoTime()
            ) ?: return
            incoming.speedBytesPerSecond = sample.bytesPerSecond
            incoming.lastSpeedBytes = sample.lastSpeedBytes
            incoming.lastSpeedAt = sample.lastSpeedAtNanos
        }
    }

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
        val text = readBoundedText(exchange, LobbyHttpLimits.MAX_JSON_BODY_BYTES)
        if (text.isBlank()) return JSONObject()
        return JSONObject(text)
    }

    private fun readBoundedText(exchange: HttpExchange, maxBytes: Long): String {
        val declared = exchange.requestHeaders.getFirst("Content-Length")?.let { raw ->
            val parsed = raw.trim().toLongOrNull()
                ?: throw IllegalArgumentException("Invalid Content-Length")
            if (parsed < 0L) throw IllegalArgumentException("Invalid Content-Length")
            parsed
        }
        if (declared != null && declared > maxBytes) {
            throw RequestBodyTooLargeException("Request body is too large")
        }
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0L
        exchange.requestBody.use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read.toLong()
                if (total > maxBytes) {
                    throw RequestBodyTooLargeException("Request body is too large")
                }
                output.write(buffer, 0, read)
            }
        }
        return output.toString(Charsets.UTF_8.name())
    }

    private class RequestBodyTooLargeException(message: String) : Exception(message)

    private fun drain(input: InputStream, length: Long) {
        LobbyChunkProtocol.drainStream(input, length)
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
        if (status !in 200..299) {
            exchange.responseHeaders.set("Connection", "close")
        }
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private fun respondError(exchange: HttpExchange, status: Int, message: String) {
        respondJson(exchange, JSONObject().put("error", message), status)
    }

    private fun handleBenchmarkChunk(exchange: HttpExchange, path: String) {
        val contentLength = exchange.requestHeaders.getFirst("Content-Length")?.toLongOrNull()
        val auth = when (val result = LobbyBenchmarkProtocol.authorizeChunk(
            path = path,
            contentLength = contentLength,
            benchmarkHeader = exchange.requestHeaders.getFirst(LobbyWire.BENCHMARK_HEADER),
            trustedPublicKey = { id -> identityStore.findPeer(id)?.publicKey },
            usedNonces = usedSessionNonces
        )) {
            is LobbyBenchmarkProtocol.ChunkAuth.Authorized -> result
            is LobbyBenchmarkProtocol.ChunkAuth.Rejected ->
                return respondError(exchange, result.statusCode, result.message)
        }
        benchmarkStore.prepare(auth)?.let { prepareError ->
            return respondError(exchange, prepareError.statusCode, prepareError.message)
        }
        var payload: File? = null
        return try {
            val tempPayload = File.createTempFile("benchmark-", ".part", benchmarkRoot)
            payload = tempPayload
            val received = copyLimited(exchange.requestBody, tempPayload, auth.payloadSize.toLong())
            if (received != auth.payloadSize.toLong()) {
                return respondError(exchange, 400, "Benchmark payload size mismatch")
            }
            when (val stored = benchmarkStore.storeChunk(auth, tempPayload)) {
                LobbyBenchmarkStore.ChunkResult.Duplicate ->
                    respondJson(exchange, JSONObject().put("ok", true).put("duplicate", true))
                is LobbyBenchmarkStore.ChunkResult.Stored ->
                    respondJson(exchange, JSONObject().put("ok", true).put("receivedBytes", stored.receivedBytes))
                is LobbyBenchmarkStore.ChunkResult.Rejected ->
                    respondError(exchange, stored.statusCode, stored.message)
            }
        } catch (error: Exception) {
            respondError(exchange, 500, error.message ?: "Benchmark write failed")
        } finally {
            payload?.delete()
        }
    }

    private fun handleBenchmarkCleanup(exchange: HttpExchange, path: String) {
        val auth = when (val result = LobbyBenchmarkProtocol.authorizeCleanup(
            path = path,
            benchmarkHeader = exchange.requestHeaders.getFirst(LobbyWire.BENCHMARK_HEADER),
            trustedPublicKey = { id -> identityStore.findPeer(id)?.publicKey },
            usedNonces = usedSessionNonces
        )) {
            is LobbyBenchmarkProtocol.CleanupAuth.Authorized -> result
            is LobbyBenchmarkProtocol.CleanupAuth.Rejected ->
                return respondError(exchange, result.statusCode, result.message)
        }
        when (val cleaned = benchmarkStore.cleanup(auth)) {
            LobbyBenchmarkStore.CleanupResult.Cleared ->
                respondJson(exchange, JSONObject().put("ok", true))
            is LobbyBenchmarkStore.CleanupResult.Rejected ->
                respondError(exchange, cleaned.statusCode, cleaned.message)
        }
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
}
