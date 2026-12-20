package app.localbridge.shared.core

import app.localbridge.shared.TrustedPeerInfo
import org.json.JSONObject
import java.io.FileInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.crypto.spec.SecretKeySpec

/**
 * Sender-side transfer approval polling and encrypted chunk upload retries
 * shared by the Android and desktop clients. Callers provide the HTTP status
 * fetch, file input positioning, and platform UI/cancellation callbacks.
 */
object LobbyTransferFlow {
    data class VerifiedPeer(val deviceId: String, val publicKey: String)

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
                "accepted", "receiving" -> {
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
        sleep: (Long) -> Unit = { Thread.sleep(it) }
    ) {
        val path = LobbyApi.transferChunk(transferId, fileIndex, chunkIndex)
        val encryptedLength = LobbyCrypto.encryptedLength(length)
        var attempt = 0
        var lastError: Exception? = null
        while (attempt < maxAttempts) {
            if (isCancelled()) throw InterruptedException("Transfer cancelled")
            attempt++
            var attemptBytes = 0L
            val connection = (URL(baseUrl + path).openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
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
                        connection.errorStream?.bufferedReader()?.use { it.readText() }
                    } catch (_: Exception) {
                        null
                    }
                    val trimmed = detail?.takeIf { it.isNotBlank() }?.let { text ->
                        errorDetailMaxChars?.let { limit -> text.take(limit) } ?: text
                    }
                    throw IOException("Chunk upload HTTP $code${trimmed?.let { ": $it" } ?: ""}")
                }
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
                connection.disconnect()
            }
        }
        throw lastError ?: IOException("Chunk upload failed")
    }
}
