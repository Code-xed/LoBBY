package app.localbridge.desktop.core

import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.TransferFileInfo
import app.localbridge.shared.core.LobbyApi
import app.localbridge.shared.core.LobbyCrypto
import app.localbridge.shared.core.LobbyWire
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.UUID
import javax.crypto.spec.SecretKeySpec

/**
 * Desktop-side sender for the LoBBY native protocol.
 *
 * The request shapes, signatures, ECDH derivation, chunk format and session
 * authentication header are identical to the Android [NativeTransferClient].
 */
class TransferClient(
    private val identityStore: IdentityStore,
    private val deviceName: String,
    private val avatarId: String = ProfileAvatarPreset.SIGIL.id,
    private val avatarColorId: String = ProfileAvatarColorPreset.ACCENT.id
) {
    data class SendOutcome(
        val transferId: String,
        val files: List<File>,
        val totalBytes: Long
    )

    fun pair(
        device: DiscoveredDevice,
        onCode: (PairCodeUi) -> Unit,
        cancelled: () -> Boolean
    ): TrustedPeer {
        val local = identityStore.identity()
        val nonce = UUID.randomUUID().toString().replace("-", "")
        val body = JSONObject()
            .put("deviceId", local.deviceId)
            .put("publicKey", local.publicKey)
            .put("name", deviceName.take(80))
            .put("avatarId", ProfileAvatarPreset.fromId(avatarId).id)
            .put("avatarColorId", ProfileAvatarColorPreset.fromId(avatarColorId).id)
            .put("nonce", nonce)
            .put(
                "signature",
                identityStore.sign(LobbyWire.pairingPayload(local.deviceId, nonce, local.publicKey).toByteArray(Charsets.UTF_8))
            )
        val started = requestJson(device.baseUrl + LobbyApi.PAIR_REQUEST, "POST", body.toString())
        val remote = started.getJSONObject("identity")
        val remoteId = remote.getString("deviceId")
        val remoteKey = remote.getString("publicKey")
        val remoteName = remote.optString("name", device.name)
        if (IdentityStore.deviceId(remoteKey) != remoteId) {
            throw IOException("Remote identity fingerprint is invalid")
        }
        val expectedCode = IdentityStore.pairingCode(local.publicKey, remoteKey, nonce)
        if (started.optString("code") != expectedCode) {
            throw IOException("Pairing verification code mismatch")
        }
        onCode(PairCodeUi(remoteName, expectedCode))

        var status = started.optString("status", "pending")
        for (attempt in 0 until 180) {
            if (cancelled()) throw InterruptedException("Pairing cancelled")
            if (status == "accepted") {
                val peer = TrustedPeer(
                    deviceId = remoteId,
                    name = remoteName,
                    publicKey = remoteKey,
                    addedAt = System.currentTimeMillis(),
                    avatarId = ProfileAvatarPreset.fromId(remote.optString("avatarId", "")).id,
                    avatarColorId = ProfileAvatarColorPreset.fromId(remote.optString("avatarColorId", "")).id
                )
                identityStore.trust(peer)
                return peer
            }
            if (status == "declined") throw IOException("Pairing was declined")
            Thread.sleep(1_000L)
            val result = requestJson(device.baseUrl + LobbyApi.pairStatus(nonce), "GET")
            status = result.optString("status", "pending")
        }
        throw IOException("Pairing timed out")
    }

    fun send(
        device: DiscoveredDevice,
        files: List<File>,
        onProgress: (SendUiState) -> Unit,
        isPaused: () -> Boolean,
        isCancelled: () -> Boolean
    ): SendOutcome {
        require(files.isNotEmpty()) { "Choose at least one file" }
        val local = identityStore.identity()
        var transferId: String? = null
        var completed = false
        try {
            onProgress(SendUiState(device.name, "Checking device…"))

            val remoteIdentity = requestJson(device.baseUrl + LobbyApi.IDENTITY, "GET")
            val remoteId = remoteIdentity.getString("deviceId")
            val remoteKey = remoteIdentity.getString("publicKey")
            if (IdentityStore.deviceId(remoteKey) != remoteId ||
                (device.deviceId != null && device.deviceId != remoteId)
            ) {
                throw IOException("Discovered device identity changed. Pair it again.")
            }
            val trusted = identityStore.findPeer(remoteId)
            if (trusted != null && trusted.publicKey != remoteKey) {
                throw IOException("Trusted identity mismatch. Revoke and pair this device again.")
            }

            val prepared = files.map {
                TransferFileInfo(
                    name = sanitizeFileName(it.name),
                    size = it.length(),
                    mimeType = mimeTypeOf(it)
                )
            }
            val totalBytes = prepared.sumOf { it.size }
            val previewIndex = prepared.indexOfFirst { it.mimeType.startsWith("image/") }
            val preview = if (previewIndex >= 0) {
                encodeTransferPreview(files[previewIndex], prepared[previewIndex].mimeType)
            } else null
            val wireFiles = prepared.mapIndexed { index, meta ->
                if (index == previewIndex && preview != null) meta.copy(preview = preview) else meta
            }
            val filesText = filesArrayJson(wireFiles)
            val senderName = deviceName.take(80)
            val chunkSize = 8L * 1024L * 1024L
            val newTransferId = UUID.randomUUID().toString().replace("-", "")
            transferId = newTransferId
            val timestamp = System.currentTimeMillis()
            val senderEphemeral = LobbyCrypto.createEphemeralKeyPair()
            val senderEphemeralPublicKey = LobbyCrypto.encodePublicKey(senderEphemeral)
            val canonical = LobbyWire.transferCanonical(
                transferId = newTransferId,
                timestamp = timestamp,
                senderId = local.deviceId,
                senderPublicKey = local.publicKey,
                files = wireFiles,
                chunkSize = chunkSize,
                senderEphemeralPublicKey = senderEphemeralPublicKey,
                senderName = senderName
            )
            val requestBody = buildString {
                append('{')
                append("\"transferId\":").append(androidJsonQuote(newTransferId)).append(',')
                append("\"timestamp\":").append(timestamp).append(',')
                append("\"senderId\":").append(androidJsonQuote(local.deviceId)).append(',')
                append("\"senderPublicKey\":").append(androidJsonQuote(local.publicKey)).append(',')
                append("\"senderName\":").append(androidJsonQuote(senderName)).append(',')
                append("\"senderEphemeralPublicKey\":").append(androidJsonQuote(senderEphemeralPublicKey)).append(',')
                append("\"chunkSize\":").append(chunkSize).append(',')
                append("\"files\":").append(filesText).append(',')
                append("\"signature\":")
                    .append(androidJsonQuote(identityStore.sign(canonical.toByteArray(Charsets.UTF_8))))
                    .append('}')
            }
            val created = requestJson(device.baseUrl + LobbyApi.TRANSFER_REQUEST, "POST", requestBody)
            onProgress(
                SendUiState(
                    deviceName = device.name,
                    status = "Waiting for approval…",
                    totalBytes = totalBytes
                )
            )
            val accepted = awaitAcceptance(
                device = device,
                transferId = newTransferId,
                initialState = created.optString("status", "pending"),
                expectedReceiverId = remoteId,
                senderId = local.deviceId,
                trustedReceiverKey = remoteKey,
                totalBytes = totalBytes,
                onProgress = onProgress,
                isCancelled = isCancelled
            )
            val receiverEphemeralPublicKey = accepted.getString("receiverEphemeralPublicKey")
            val sessionKey = LobbyCrypto.deriveSessionKey(
                senderEphemeral.private,
                receiverEphemeralPublicKey,
                newTransferId,
                local.deviceId,
                remoteId
            )
            var transferred = 0L
            val startedAt = System.nanoTime()
            onProgress(
                SendUiState(
                    deviceName = device.name,
                    status = "Sending…",
                    totalBytes = totalBytes
                )
            )
            prepared.forEachIndexed { fileIndex, meta ->
                val file = files[fileIndex]
                val chunkCount = if (meta.size <= 0L) 0 else (((meta.size - 1L) / chunkSize) + 1L).toInt()
                for (chunkIndex in 0 until chunkCount) {
                    while (isPaused()) {
                        if (isCancelled()) throw InterruptedException("Transfer cancelled")
                        onProgress(
                            SendUiState(
                                deviceName = device.name,
                                status = "Paused",
                                totalBytes = totalBytes,
                                transferredBytes = transferred,
                                speedBytesPerSecond = 0.0,
                                etaSeconds = null,
                                currentFile = meta.name,
                                paused = true
                            )
                        )
                        Thread.sleep(150L)
                    }
                    if (isCancelled()) throw InterruptedException("Transfer cancelled")
                    val offset = chunkIndex.toLong() * chunkSize
                    val length = minOf(chunkSize, meta.size - offset)
                    uploadChunk(
                        device = device,
                        transferId = newTransferId,
                        file = file,
                        fileIndex = fileIndex,
                        chunkIndex = chunkIndex,
                        offset = offset,
                        length = length,
                        sessionKey = sessionKey,
                        isCancelled = isCancelled
                    )
                    transferred += length
                    val elapsed = ((System.nanoTime() - startedAt) / 1_000_000_000.0).coerceAtLeast(0.001)
                    val speed = transferred / elapsed
                    val remaining = (totalBytes - transferred).coerceAtLeast(0L)
                    onProgress(
                        SendUiState(
                            deviceName = device.name,
                            status = "Sending…",
                            totalBytes = totalBytes,
                            transferredBytes = transferred,
                            speedBytesPerSecond = speed,
                            etaSeconds = if (speed > 0.0) (remaining / speed).toLong() else null,
                            currentFile = meta.name
                        )
                    )
                }
            }
            onProgress(
                SendUiState(
                    deviceName = device.name,
                    status = "Finalizing…",
                    totalBytes = totalBytes,
                    transferredBytes = totalBytes,
                    currentFile = prepared.lastOrNull()?.name.orEmpty()
                )
            )
            requestJson(
                device.baseUrl + LobbyApi.transferComplete(newTransferId),
                "POST",
                JSONObject().toString(),
                sessionKey,
                readTimeoutMs = 300_000
            )
            completed = true
            onProgress(
                SendUiState(
                    deviceName = device.name,
                    status = "Transfer complete",
                    totalBytes = totalBytes,
                    transferredBytes = totalBytes,
                    currentFile = prepared.lastOrNull()?.name.orEmpty(),
                    finished = true
                )
            )
            return SendOutcome(newTransferId, files, totalBytes)
        } catch (error: Exception) {
            if (!completed && transferId != null) {
                runCatching { cancelRemote(device, transferId!!, local) }
            }
            val message = if (error is InterruptedException || isCancelled()) "Transfer cancelled"
            else error.message ?: "Transfer failed"
            onProgress(
                SendUiState(
                    deviceName = device.name,
                    status = message,
                    finished = true,
                    error = message
                )
            )
            throw error
        }
    }

    private fun awaitAcceptance(
        device: DiscoveredDevice,
        transferId: String,
        initialState: String,
        expectedReceiverId: String,
        senderId: String,
        trustedReceiverKey: String,
        totalBytes: Long,
        onProgress: (SendUiState) -> Unit,
        isCancelled: () -> Boolean
    ): JSONObject {
        var state = initialState
        repeat(300) {
            if (isCancelled()) throw InterruptedException("Transfer cancelled")
            if (state == "declined") throw IOException("The receiving device declined the transfer")
            if (state == "failed" || state == "cancelled") {
                throw IOException("Receiver could not prepare the transfer")
            }
            if (state == "accepted" || state == "receiving") {
                val response = requestJson(device.baseUrl + LobbyApi.transfer(transferId), "GET")
                val receiverId = response.optString("receiverDeviceId")
                val ephemeralPublicKey = response.optString("receiverEphemeralPublicKey")
                val signature = response.optString("receiverEphemeralSignature")
                if (receiverId != expectedReceiverId || ephemeralPublicKey.isBlank() || signature.isBlank()) {
                    throw IOException("Receiver session identity is incomplete")
                }
                val transcript = "SESSION|$transferId|$senderId|$receiverId|$ephemeralPublicKey"
                if (!IdentityStore.verify(trustedReceiverKey, transcript.toByteArray(Charsets.UTF_8), signature)) {
                    throw IOException("Receiver session authentication failed")
                }
                return response
            }
            onProgress(
                SendUiState(
                    deviceName = device.name,
                    status = "Waiting for approval…",
                    totalBytes = totalBytes
                )
            )
            Thread.sleep(1_000L)
            val response = requestJson(device.baseUrl + LobbyApi.transfer(transferId), "GET")
            state = response.optString("status", "pending")
        }
        throw IOException("Receiver did not respond to the transfer request")
    }

    private fun uploadChunk(
        device: DiscoveredDevice,
        transferId: String,
        file: File,
        fileIndex: Int,
        chunkIndex: Int,
        offset: Long,
        length: Long,
        sessionKey: SecretKeySpec,
        isCancelled: () -> Boolean
    ) {
        val path = LobbyApi.transferChunk(transferId, fileIndex, chunkIndex)
        var attempt = 0
        var lastError: Exception? = null
        while (attempt < 6) {
            if (isCancelled()) throw InterruptedException("Transfer cancelled")
            attempt++
            try {
                val connection = (URL(device.baseUrl + path).openConnection() as HttpURLConnection).apply {
                    requestMethod = "PUT"
                    doOutput = true
                    connectTimeout = 15_000
                    readTimeout = 120_000
                    setFixedLengthStreamingMode(LobbyCrypto.encryptedLength(length))
                    setRequestProperty("Content-Type", "application/octet-stream")
                    setRequestProperty("Connection", "close")
                    setRequestProperty(
                        "X-LoBBY-Session",
                        LobbyCrypto.createSessionAuthHeader(sessionKey, "PUT", path)
                    )
                }
                try {
                    connection.outputStream.use { output ->
                        FileInputStream(file).use { input ->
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
                                bufferSize = 256 * 1024,
                                cancelled = isCancelled,
                                onPlainBytes = { }
                            )
                        }
                    }
                    val code = connection.responseCode
                    if (code !in 200..299) {
                        val detail = runCatching {
                            connection.errorStream?.bufferedReader()?.use { it.readText() }
                        }.getOrNull()
                        throw IOException("Chunk upload HTTP $code${detail?.takeIf { it.isNotBlank() }?.let { ": ${it.take(300)}" } ?: ""}")
                    }
                    return
                } finally {
                    connection.disconnect()
                }
            } catch (error: Exception) {
                lastError = error
                if (error is InterruptedException || isCancelled() || attempt >= 6) throw error
                Thread.sleep(minOf(4_000L, 300L * (1L shl (attempt - 1))))
            }
        }
        throw lastError ?: IOException("Chunk upload failed")
    }

    private fun cancelRemote(device: DiscoveredDevice, transferId: String, local: LocalIdentity) {
        val timestamp = System.currentTimeMillis()
        val canonical = LobbyWire.cancellationCanonical(transferId, local.deviceId, timestamp)
        val body = JSONObject()
            .put("senderId", local.deviceId)
            .put("timestamp", timestamp)
            .put("signature", identityStore.sign(canonical.toByteArray(Charsets.UTF_8)))
        requestJson(device.baseUrl + LobbyApi.transferCancel(transferId), "POST", body.toString())
    }

    private fun requestJson(
        url: String,
        method: String,
        body: String? = null,
        sessionKey: SecretKeySpec? = null,
        readTimeoutMs: Int = 15_000
    ): JSONObject {
        val parsed = URL(url)
        val connection = parsed.openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.setRequestProperty("Connection", "close")
            connection.useCaches = false
            connection.connectTimeout = 10_000
            connection.readTimeout = readTimeoutMs
            if (sessionKey != null) {
                connection.setRequestProperty(
                    "X-LoBBY-Session",
                    LobbyCrypto.createSessionAuthHeader(sessionKey, method, parsed.path)
                )
            }
            if (body != null) {
                val bytes = body.toString().toByteArray(Charsets.UTF_8)
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = runCatching {
                    JSONObject(text).optString("error").takeIf { it.isNotBlank() }
                }.getOrNull() ?: text.takeIf { it.isNotBlank() } ?: "HTTP $code"
                throw IOException("HTTP $code: ${message.take(500)}")
            }
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally {
            connection.disconnect()
        }
    }
}
