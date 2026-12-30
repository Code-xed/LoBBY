package app.localbridge.shared.core

import app.localbridge.shared.PairBenchmark
import app.localbridge.shared.TransferTuning
import app.localbridge.shared.TrustedPeerInfo
import org.json.JSONObject
import java.io.FileInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.crypto.spec.SecretKeySpec
import kotlin.math.ceil

/**
 * Sender-side transfer approval polling and encrypted chunk upload retries
 * shared by the Android and desktop clients. Callers provide the HTTP status
 * fetch, file input positioning, and platform UI/cancellation callbacks.
 */
object LobbyTransferFlow {
    data class VerifiedPeer(val deviceId: String, val publicKey: String)

    data class SendSchedule(
        val maxWorkers: Int,
        val parallelFiles: Int,
        val connectionsPerFile: Int,
        val benchmarkConnections: Int?
    )

    /**
     * Resolves parallel files, per-file connections and adaptive worker target
     * from a tuning profile and the saved send benchmark. Both senders use the
     * same caps so adaptive scheduling cannot drift between platforms.
     */
    fun sendSchedule(tuning: TransferTuning, savedBenchmark: PairBenchmark?): SendSchedule {
        val normalized = tuning.normalized()
        val maxWorkers = normalized.maxConnections.coerceIn(1, 24)
        val parallelFiles = minOf(
            normalized.maxParallelFiles,
            savedBenchmark?.optimalParallelFiles ?: normalized.maxParallelFiles
        ).coerceAtLeast(1)
        val connectionsPerFile = if (savedBenchmark != null && normalized.adaptive) {
            minOf(
                normalized.connectionsPerFile,
                ceil(
                    savedBenchmark.optimalConnections.toDouble() /
                        savedBenchmark.optimalParallelFiles.coerceAtLeast(1)
                ).toInt()
            ).coerceAtLeast(1)
        } else {
            normalized.connectionsPerFile.coerceAtMost(maxWorkers).coerceAtLeast(1)
        }
        val benchmarkConnections = if (normalized.adaptive) {
            savedBenchmark?.optimalConnections?.coerceIn(1, maxWorkers)
        } else {
            null
        }
        return SendSchedule(
            maxWorkers = maxWorkers,
            parallelFiles = parallelFiles,
            connectionsPerFile = connectionsPerFile,
            benchmarkConnections = benchmarkConnections
        )
    }

    /**
     * Verifies the discovered peer's identity response for a normal send and
     * rejects changed or conflicting trusted keys with the same messages on
     * every client.
     */
    fun verifySendPeer(
        identityJson: JSONObject,
        discoveredDeviceId: String?,
        findTrustedPeer: (String) -> TrustedPeerInfo?
    ): VerifiedPeer {
        val remoteId = identityJson.getString("deviceId")
        val remoteKey = identityJson.getString("publicKey")
        if (LobbyIdentityCrypto.deviceId(remoteKey) != remoteId ||
            (discoveredDeviceId != null && discoveredDeviceId != remoteId)
        ) {
            throw IOException("Discovered device identity changed. Pair it again.")
        }
        val trusted = findTrustedPeer(remoteId)
        if (trusted != null && trusted.publicKey != remoteKey) {
            throw IOException("Trusted identity mismatch. Revoke and pair this device again.")
        }
        return VerifiedPeer(remoteId, remoteKey)
    }

    /** Verifies that a benchmark target is a trusted, consistent peer. */
    fun verifyBenchmarkPeer(
        identityJson: JSONObject,
        fallbackDeviceId: String,
        discoveredDeviceId: String? = null,
        checkDiscoveredDeviceId: Boolean = false,
        findTrustedPeer: (String) -> TrustedPeerInfo?
    ): VerifiedPeer {
        val remoteId = identityJson.optString("deviceId", fallbackDeviceId)
        val remoteKey = identityJson.getString("publicKey")
        if (LobbyIdentityCrypto.deviceId(remoteKey) != remoteId) {
            throw IOException("Benchmark peer identity is invalid")
        }
        if (checkDiscoveredDeviceId && discoveredDeviceId != null && discoveredDeviceId != remoteId) {
            throw IOException("Benchmark peer identity changed")
        }
        val trusted = findTrustedPeer(remoteId)
            ?: throw IOException("Pair with this device before benchmarking")
        if (trusted.publicKey != remoteKey) throw IOException("Trusted identity mismatch")
        return VerifiedPeer(remoteId, remoteKey)
    }

    fun awaitAcceptance(
        transferId: String,
        initialState: String,
        expectedReceiverId: String,
        senderId: String,
        trustedReceiverKey: String,
        fetchTransferStatus: () -> JSONObject,
        isCancelled: () -> Boolean,
        onWaiting: () -> Unit = {},
        sleep: (Long) -> Unit = { Thread.sleep(it) }
    ): JSONObject {
        var state = initialState
        repeat(300) {
            if (isCancelled()) throw InterruptedException("Transfer cancelled")
            when (state) {
                "declined" -> throw IOException("The receiving device declined the transfer")
                "failed", "cancelled" ->
                    throw IOException("Receiver could not prepare the transfer")
                "accepted", "receiving", "paused" -> {
                    val response = fetchTransferStatus()
                    return LobbyProtocolJson.requireAcceptedReceiver(
                        response = response,
                        transferId = transferId,
                        expectedReceiverId = expectedReceiverId,
                        senderId = senderId,
                        trustedReceiverKey = trustedReceiverKey
                    )
                }
            }
            onWaiting()
            sleep(1_000L)
            state = fetchTransferStatus().optString("status", "pending")
        }
        throw IOException("Receiver did not respond to the transfer request")
    }

    /** Best-effort authenticated pause/resume notification to the receiving peer. */
    fun setRemotePaused(
        baseUrl: String,
        transferId: String,
        sessionKey: SecretKeySpec,
        paused: Boolean
    ): Boolean {
        if (!LobbyRoutes.TRANSFER_ID.matches(transferId)) return false
        val path = if (paused) LobbyApi.transferPause(transferId) else LobbyApi.transferResume(transferId)
        return try {
            val response = LobbyHttp.requestJson(baseUrl + path, "POST", null, sessionKey, 8_000)
            val status = response.optString("status")
            if (paused) status == "paused" else status in setOf("accepted", "receiving", "finalizing")
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Sends the completion request, waiting out receiver pauses and transient
     * lock/network races without dropping the durable sender checkpoint.
     */
    fun completeTransfer(
        baseUrl: String,
        transferId: String,
        sessionKey: SecretKeySpec,
        isCancelled: () -> Boolean,
        sleep: (Long) -> Unit = { Thread.sleep(it) }
    ): JSONObject {
        if (!LobbyRoutes.TRANSFER_ID.matches(transferId)) throw IOException("Invalid transfer id")
        var attempt = 0
        while (true) {
            if (isCancelled()) throw InterruptedException("Transfer cancelled")
            attempt++
            try {
                return LobbyHttp.requestJson(
                    baseUrl + LobbyApi.transferComplete(transferId),
                    "POST",
                    "{}",
                    sessionKey,
                    300_000
                )
            } catch (error: IOException) {
                val message = error.message.orEmpty()
                val pausedConflict = message.contains("HTTP 409") &&
                    message.contains("paused", ignoreCase = true)
                val retryableConflict = message.contains("HTTP 409") &&
                    (message.contains("being finalized", ignoreCase = true) ||
                        message.contains("still being written", ignoreCase = true))
                val retryableNetwork = !message.startsWith("HTTP ")
                if (!pausedConflict && !retryableConflict && !(retryableNetwork && attempt < 5)) {
                    throw error
                }
                val delay = when {
                    pausedConflict -> 1_000L
                    retryableConflict -> 750L
                    else -> minOf(4_000L, 300L * (1L shl (attempt - 1).coerceAtMost(10)))
                }
                try {
                    sleep(delay)
                } catch (_: InterruptedException) {
                    throw InterruptedException("Transfer cancelled")
                }
            }
        }
    }

    fun uploadChunk(
        baseUrl: String,
        transferId: String,
        fileIndex: Int,
        chunkIndex: Int,
        offset: Long,
        length: Long,
        sessionKey: SecretKeySpec,
        bufferSize: Int,
        maxAttempts: Int = 8,
        connectionHeader: String = "keep-alive",
        isCancelled: () -> Boolean,
        openInputStream: (block: (FileInputStream) -> Unit) -> Unit,
        onBytesDelta: (Long) -> Unit = {},
        onConnectionOpened: (HttpURLConnection) -> Unit = {},
        onConnectionClosed: (HttpURLConnection) -> Unit = {},
        retryDelayMs: (Int) -> Long = { attempt ->
            minOf(4_000L, 300L * (1L shl (attempt - 1).coerceAtMost(10)))
        },
        errorDetailMaxChars: Int? = 300,
        sleep: (Long) -> Unit = { Thread.sleep(it) },
        maxPausedWaitMs: Long = Long.MAX_VALUE,
        onReceiverPaused: () -> Unit = {}
    ) {
        val path = LobbyApi.transferChunk(transferId, fileIndex, chunkIndex)
        val encryptedLength = LobbyCrypto.encryptedLength(length)
        val keepAliveRequested = !connectionHeader.equals("close", ignoreCase = true)
        var attempt = 0
        var pausedWaitMs = 0L
        var lastError: Exception? = null
        while (attempt < maxAttempts) {
            if (isCancelled()) throw InterruptedException("Transfer cancelled")
            attempt++
            var attemptBytes = 0L
            var reusable = false
            val connection = (URL(baseUrl + path).openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                instanceFollowRedirects = false
                setRequestProperty(
                    LobbyWire.SESSION_HEADER,
                    LobbyCrypto.createSessionAuthHeader(sessionKey, "PUT", path)
                )
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 120_000
                setFixedLengthStreamingMode(encryptedLength)
                setRequestProperty("Content-Type", "application/octet-stream")
                setRequestProperty("Connection", connectionHeader)
            }
            onConnectionOpened(connection)
            try {
                connection.outputStream.use { output ->
                    val onPlainBytes: (Int) -> Unit = { count ->
                        attemptBytes += count
                        onBytesDelta(count.toLong())
                    }
                    openInputStream { input ->
                        input.channel.position(offset)
                        LobbyCrypto.encryptRange(
                            input = input,
                            output = output,
                            length = length,
                            key = sessionKey,
                            transferId = transferId,
                            fileIndex = fileIndex,
                            chunkIndex = chunkIndex,
                            offset = offset,
                            bufferSize = bufferSize,
                            cancelled = isCancelled,
                            onPlainBytes = onPlainBytes
                        )
                    }
                }
                val code = connection.responseCode
                if (code !in 200..299) {
                    val detail = try {
                        LobbyHttpLimits.readTruncatedUtf8(
                            connection.errorStream,
                            LobbyHttpLimits.MAX_ERROR_RESPONSE_BYTES
                        )
                    } catch (_: Exception) {
                        null
                    }
                    if (code == 409 && detail?.contains("paused", ignoreCase = true) == true && pausedWaitMs < maxPausedWaitMs) {
                        if (attemptBytes > 0L) onBytesDelta(-attemptBytes)
                        attempt--
                        if (pausedWaitMs <= Long.MAX_VALUE - 1_000L) pausedWaitMs += 1_000L
                        onReceiverPaused()
                        try {
                            sleep(1_000L)
                        } catch (_: InterruptedException) {
                            throw InterruptedException("Transfer cancelled")
                        }
                        continue
                    }
                    val trimmed = detail?.takeIf { it.isNotBlank() }?.let { text ->
                        errorDetailMaxChars?.let { limit -> text.take(limit) } ?: text
                    }
                    throw IOException("Chunk upload HTTP $code${trimmed?.let { ": $it" } ?: ""}")
                }
                reusable = drainReusableResponse(connection) && keepAliveRequested
                return
            } catch (error: Exception) {
                lastError = error
                if (attemptBytes > 0L) onBytesDelta(-attemptBytes)
                if (error is InterruptedException || isCancelled() || attempt >= maxAttempts) throw error
                try {
                    sleep(retryDelayMs(attempt))
                } catch (_: InterruptedException) {
                    throw InterruptedException("Transfer cancelled")
                }
            } finally {
                onConnectionClosed(connection)
                if (!reusable) connection.disconnect()
            }
        }
        throw lastError ?: IOException("Chunk upload failed")
    }
}

/**
 * Drains a successful HTTP response so the JVM/Android connection pool can
 * reuse the socket for the next chunk. Returns false when the response asked
 * to close or was unexpectedly large.
 */
internal fun drainReusableResponse(
    connection: HttpURLConnection,
    maxBytes: Int = 64 * 1024
): Boolean {
    val responseConnection = connection.getHeaderField("Connection")
    val stream = connection.inputStream
    var total = 0
    try {
        val buffer = ByteArray(4 * 1024)
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) return false
        }
    } finally {
        stream.close()
    }
    return responseConnection?.contains("close", ignoreCase = true) != true
}
