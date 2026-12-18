package app.localbridge

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Base64
import app.localbridge.shared.DeviceIdentity
import app.localbridge.shared.LocalProfile
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.core.LobbyApi
import app.localbridge.shared.core.LobbyCrypto
import app.localbridge.shared.core.LobbyPorts
import app.localbridge.shared.core.LobbyWire
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.ArrayDeque
import java.util.UUID
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicLongArray
import javax.crypto.spec.SecretKeySpec
import kotlin.math.ceil
import kotlin.math.max

internal data class TransferPayload(val uri: Uri, val name: String, val mimeType: String, val size: Long)

internal typealias TransferProgress = app.localbridge.shared.TransferProgress

internal class TransferOperation internal constructor(
    private val worker: Thread,
    private val cancelled: AtomicBoolean,
    private val paused: AtomicBoolean = AtomicBoolean(false),
    private val cancelAction: (() -> Unit)? = null
) {
    fun cancel() {
        paused.set(false)
        cancelled.set(true)
        try { cancelAction?.invoke() } catch (_: Exception) { }
        worker.interrupt()
    }

    fun pause() {
        paused.set(true)
    }

    fun resume() {
        paused.set(false)
    }

    fun isPaused(): Boolean = paused.get()
}

internal class NativeTransferClient(context: Context) {
    private val context = context.applicationContext
    private data class PreparedFile(val item: TransferPayload, val size: Long, val staged: File?)
    private data class Chunk(val fileIndex: Int, val chunkIndex: Int, val offset: Long, val length: Long)

    private fun localProfile(): LocalProfile =
        LobbyPreferencesStore(context).loadLocalProfile(android.os.Build.MODEL ?: "LoBBY Device")

    fun beginPairing(
        peer: app.localbridge.shared.DiscoveredDevice,
        onCode: (String, String, String) -> Unit,
        onFinished: (Boolean, String) -> Unit,
        onPeerProfile: (app.localbridge.shared.DiscoveredDevice) -> Unit = {}
    ): TransferOperation {
        val cancelled = AtomicBoolean(false)
        val worker = Thread {
            try {
                val device = resolvePeer(peer)
                val local = LobbyIdentity.get(context)
                val profile = localProfile()
                val nonce = UUID.randomUUID().toString().replace("-", "") + UUID.randomUUID().toString().replace("-", "")
                val payload = LobbyWire.pairingPayload(local.deviceId, nonce, local.publicKey)
                val body = JSONObject()
                    .put("deviceId", local.deviceId)
                    .put("publicKey", local.publicKey)
                    .put("name", "LoBBY-${profile.displayName}")
                    .put("avatarId", profile.avatarId)
                    .put("avatarColorId", profile.avatarColorId)
                    .put("nonce", nonce)
                    .put("signature", LobbyIdentity.sign(context, payload.toByteArray(Charsets.UTF_8)))
                val start = requestJson(device.baseUrl + LobbyApi.PAIR_REQUEST, "POST", body)
                val remote = start.getJSONObject("identity")
                val remoteId = remote.getString("deviceId")
                val remoteKey = remote.getString("publicKey")
                if (LobbyIdentity.deviceId(remoteKey) != remoteId) throw IOException("Remote identity fingerprint is invalid")
                val expectedCode = LobbyIdentity.pairingCode(local.publicKey, remoteKey, nonce)
                if (start.getString("code") != expectedCode) throw IOException("Pairing verification code mismatch")
                val remoteName = remote.optString("name", device.name).ifBlank { device.name }
                val resolved = device.copy(
                    deviceId = remoteId,
                    name = remoteName,
                    avatarId = app.localbridge.shared.ProfileAvatarPreset.fromId(
                        remote.optString("avatarId", "")
                    ).id,
                    avatarColorId = app.localbridge.shared.ProfileAvatarColorPreset.fromId(
                        remote.optString("avatarColorId", "")
                    ).id
                )
                onPeerProfile(resolved)
                onCode(expectedCode, remoteName, remoteId)
                var status = "pending"
                for (attempt in 0 until 180) {
                    if (cancelled.get()) throw InterruptedException("Pairing cancelled")
                    val result = requestJson(device.baseUrl + LobbyApi.pairStatus(nonce), "GET")
                    status = result.optString("status", "pending")
                    if (status != "pending") break
                    Thread.sleep(1000)
                }
                if (status != "accepted") throw IOException(if (status == "declined") "Pairing was declined" else "Pairing timed out")
                LobbyIdentity.trustPeer(
                    context,
                    TrustedPeerInfo(
                        deviceId = remoteId,
                        name = remoteName,
                        publicKey = remoteKey,
                        addedAt = System.currentTimeMillis(),
                        avatarId = resolved.avatarId,
                        avatarColorId = resolved.avatarColorId
                    )
                )
                onFinished(true, "Paired with ${remoteName.removePrefix("LoBBY-")}")
            } catch (error: Exception) {
                onFinished(false, error.message ?: "Pairing failed")
            }
        }.apply { name = "LoBBY-Pairing"; start() }
        return TransferOperation(worker, cancelled)
    }

    fun startTransfer(
        peer: app.localbridge.shared.DiscoveredDevice,
        files: List<TransferPayload>,
        tuningInput: TransferTuning,
        onProgress: (TransferProgress) -> Unit
    ): TransferOperation {
        val cancelled = AtomicBoolean(false)
        val paused = AtomicBoolean(false)
        val activeConnections = java.util.concurrent.ConcurrentHashMap.newKeySet<HttpURLConnection>()
        val worker = Thread {
            val stagedFiles = mutableListOf<File>()
            var transferId: String? = null
            var localSenderId: String? = null
            var transferSessionKey: SecretKeySpec? = null
            val device = resolvePeer(peer)
            try {
                val tuning = tuningInput.normalized()
                val localIdentity = LobbyIdentity.get(context)
                localSenderId = localIdentity.deviceId
                val remoteIdentity = requestJson(device.baseUrl + LobbyApi.IDENTITY, "GET")
                val remoteId = remoteIdentity.getString("deviceId")
                val remoteKey = remoteIdentity.getString("publicKey")
                if (LobbyIdentity.deviceId(remoteKey) != remoteId || (device.deviceId != null && device.deviceId != remoteId)) {
                    throw IOException("Discovered device identity changed. Pair it again.")
                }
                val trusted = LobbyIdentity.findTrustedPeer(context, remoteId)
                if (trusted != null && trusted.publicKey != remoteKey) throw IOException("Trusted identity mismatch. Revoke and pair this device again.")
                val prepared = files.map { item -> prepareFile(item).also { it.staged?.let(stagedFiles::add) } }
                val totalBytes = prepared.sumOf { it.size }
                transferId = UUID.randomUUID().toString().replace("-", "")
                val previewIndex = prepared.indexOfFirst { it.item.mimeType.startsWith("image/") }
                val previewData = if (previewIndex >= 0) encodeTransferPreview(prepared[previewIndex].item) else null
                val wireFiles = prepared.mapIndexed { index, file ->
                    TransferFileInfo(
                        name = file.item.name,
                        size = file.size,
                        mimeType = file.item.mimeType,
                        preview = if (index == previewIndex) previewData else null
                    )
                }
                val filesJson = JSONArray().apply {
                    wireFiles.forEach { file ->
                        val json = JSONObject()
                            .put("name", file.name)
                            .put("size", file.size)
                            .put("mime", file.mimeType)
                        file.preview?.let { json.put("preview", it) }
                        put(json)
                    }
                }
                val timestamp = System.currentTimeMillis()
                val chunkSize = tuning.chunkSizeMiB * 1024L * 1024L
                val senderEphemeral = LobbyCrypto.createEphemeralKeyPair()
                val senderEphemeralPublicKey = LobbyCrypto.encodePublicKey(senderEphemeral)
                val senderName = "LoBBY-${localProfile().displayName}"
                val canonical = LobbyWire.transferCanonical(
                    transferId = transferId,
                    timestamp = timestamp,
                    senderId = localIdentity.deviceId,
                    senderPublicKey = localIdentity.publicKey,
                    files = wireFiles,
                    chunkSize = chunkSize,
                    senderEphemeralPublicKey = senderEphemeralPublicKey,
                    senderName = senderName
                )
                val request = JSONObject()
                    .put("transferId", transferId)
                    .put("timestamp", timestamp)
                    .put("senderId", localIdentity.deviceId)
                    .put("senderPublicKey", localIdentity.publicKey)
                    .put("senderName", senderName)
                    .put("senderEphemeralPublicKey", senderEphemeralPublicKey)
                    .put("chunkSize", chunkSize)
                    .put("files", filesJson)
                    .put("signature", LobbyIdentity.sign(context, canonical.toByteArray(Charsets.UTF_8)))
                val created = requestJson(device.baseUrl + LobbyApi.TRANSFER_REQUEST, "POST", request)
                val accepted = awaitAcceptance(device, transferId, cancelled, created.optString("status", "pending"), remoteId, localIdentity.deviceId, remoteKey)
                val receiverEphemeralPublicKey = accepted.getString("receiverEphemeralPublicKey")
                val sessionKey = LobbyCrypto.deriveSessionKey(senderEphemeral.private, receiverEphemeralPublicKey, transferId, localIdentity.deviceId, remoteId)
                transferSessionKey = sessionKey

                val totalChunks = prepared.sumOf { if (it.size == 0L) 0 else ceil(it.size.toDouble() / chunkSize).toInt() }
                val fileBytes = AtomicLongArray(prepared.size)
                val wireBytes = AtomicLong(0L)
                val activeFileName = arrayOf("")
                val activeFileIndex = AtomicLong(0L)
                val samples = ArrayDeque<Pair<Long, Long>>()
                var lastTick = System.nanoTime()
                var lastBytes = 0L
                var lastAdaptTick = lastTick
                var lastAdaptBytes = 0L
                var previousWindowSpeed = 0.0
                val savedBenchmark = if (tuning.automaticBenchmark) TransferPerformance.loadBenchmarks(context)
                    .firstOrNull { it.peerId == remoteId && it.direction == "send" } else null
                val maxWorkers = tuning.maxConnections.coerceIn(1, 24)
                val effectiveParallelFiles = minOf(tuning.maxParallelFiles, savedBenchmark?.optimalParallelFiles ?: tuning.maxParallelFiles).coerceAtLeast(1)
                val effectiveConnectionsPerFile = if (savedBenchmark != null && tuning.adaptive) {
                    minOf(tuning.connectionsPerFile, ceil(savedBenchmark.optimalConnections.toDouble() / savedBenchmark.optimalParallelFiles.coerceAtLeast(1)).toInt()).coerceAtLeast(1)
                } else tuning.connectionsPerFile.coerceAtMost(maxWorkers).coerceAtLeast(1)
                var targetWorkers = when {
                    !tuning.adaptive -> maxWorkers
                    savedBenchmark != null -> savedBenchmark.optimalConnections.coerceIn(1, maxWorkers)
                    else -> minOf(4, maxWorkers)
                }
                val executor = Executors.newFixedThreadPool(maxWorkers)
                val completion = ExecutorCompletionService<Pair<Chunk, Exception?>>(executor)
                val queues = prepared.mapIndexed { fileIndex, file ->
                    ArrayDeque<Chunk>().apply {
                        val count = if (file.size == 0L) 0 else ceil(file.size.toDouble() / chunkSize).toInt()
                        repeat(count) { chunkIndex ->
                            val offset = chunkIndex.toLong() * chunkSize
                            add(Chunk(fileIndex, chunkIndex, offset, minOf(chunkSize, file.size - offset)))
                        }
                    }
                }
                val activePerFile = IntArray(prepared.size)
                val chunkRetries = java.util.concurrent.ConcurrentHashMap<String, Int>()
                var activeFileCount = 0
                var activeWorkers = 0
                var nextFile = 0
                var finishedChunks = 0
                var publishedPaused = false
                fun publishProgress(now: Long, force: Boolean = false) {
                    if (!force && now - lastTick < 200_000_000L) return
                    val currentBytes = wireBytes.get().coerceIn(0L, totalBytes)
                    val elapsedMs = ((now - lastTick) / 1_000_000L).coerceAtLeast(1L)
                    val intervalBytes = (currentBytes - lastBytes).coerceAtLeast(0L)
                    samples.addLast(intervalBytes to elapsedMs)
                    while (samples.size > 5) samples.removeFirst()
                    val sampledBytes = samples.sumOf { it.first }
                    val sampledMs = samples.sumOf { it.second }.coerceAtLeast(1L)
                    val speed = sampledBytes * 1000.0 / sampledMs
                    val remaining = (totalBytes - currentBytes).coerceAtLeast(0L)
                    val completedFiles = prepared.indices.count { fileBytes.get(it) >= prepared[it].size }
                    onProgress(TransferProgress(
                        status = "Sending",
                        transferredBytes = currentBytes,
                        totalBytes = totalBytes,
                        speedBytesPerSecond = speed,
                        etaSeconds = if (speed > 0) (remaining / speed).toLong() else null,
                        currentFile = activeFileName[0],
                        currentFileIndex = activeFileIndex.get().toInt(),
                        fileCount = prepared.size,
                        completedFiles = completedFiles,
                        fileBytes = prepared.indices.map { fileBytes.get(it).coerceAtLeast(0L).coerceAtMost(prepared[it].size) },
                        fileTotalBytes = prepared.map { it.size },
                        phase = app.localbridge.shared.SendPhase.SENDING
                    ))
                    lastTick = now
                    lastBytes = currentBytes
                }
                try {
                    while (finishedChunks < totalChunks) {
                        if (cancelled.get()) throw InterruptedException("Transfer cancelled")
                        if (paused.get()) {
                            if (!publishedPaused) {
                                publishedPaused = true
                                val currentBytes = wireBytes.get().coerceIn(0L, totalBytes)
                                val completedFiles = prepared.indices.count { fileBytes.get(it) >= prepared[it].size }
                                onProgress(TransferProgress(
                                    status = "Paused",
                                    transferredBytes = currentBytes,
                                    totalBytes = totalBytes,
                                    speedBytesPerSecond = 0.0,
                                    etaSeconds = null,
                                    currentFile = activeFileName[0],
                                    currentFileIndex = activeFileIndex.get().toInt(),
                                    fileCount = prepared.size,
                                    completedFiles = completedFiles,
                                    fileBytes = prepared.indices.map { fileBytes.get(it).coerceAtLeast(0L).coerceAtMost(prepared[it].size) },
                                    fileTotalBytes = prepared.map { it.size },
                                    phase = app.localbridge.shared.SendPhase.SENDING
                                ))
                            }
                            if (activeWorkers > 0) {
                                val doneFuture = completion.poll(150, TimeUnit.MILLISECONDS)
                                if (doneFuture != null) {
                                    val (completed, err) = doneFuture.get()
                                    activeWorkers--
                                    activePerFile[completed.fileIndex]--
                                    if (activePerFile[completed.fileIndex] == 0) activeFileCount--
                                    if (err != null && !cancelled.get()) {
                                        queues[completed.fileIndex].addFirst(completed)
                                    } else if (err == null) {
                                        finishedChunks++
                                    }
                                }
                            } else {
                                Thread.sleep(150)
                            }
                            lastTick = System.nanoTime()
                            lastBytes = wireBytes.get().coerceIn(0L, totalBytes)
                            continue
                        }
                        publishedPaused = false
                        var submitted = true
                        while (activeWorkers < targetWorkers && submitted) {
                            submitted = false
                            var selected = -1
                            for (offset in prepared.indices) {
                                val index = (nextFile + offset) % prepared.size
                                val alreadyActive = activePerFile[index] > 0
                                if (queues[index].isNotEmpty() && activePerFile[index] < effectiveConnectionsPerFile && (alreadyActive || activeFileCount < effectiveParallelFiles)) {
                                    selected = index
                                    nextFile = (index + 1) % prepared.size
                                    break
                                }
                            }
                            if (selected >= 0) {
                                val chunk = queues[selected].removeFirst()
                                if (activePerFile[selected] == 0) activeFileCount++
                                activePerFile[selected]++
                                activeWorkers++
                                activeFileName[0] = prepared[chunk.fileIndex].item.name
                                activeFileIndex.set(chunk.fileIndex.toLong())
                                completion.submit {
                                    var deltaSoFar = 0L
                                    try {
                                        uploadChunk(device, transferId, prepared[chunk.fileIndex], chunk, tuning, sessionKey, cancelled, activeConnections) { delta ->
                                            deltaSoFar += delta
                                            wireBytes.addAndGet(delta)
                                            fileBytes.addAndGet(chunk.fileIndex, delta)
                                        }
                                        chunk to null
                                    } catch (e: Exception) {
                                        if (deltaSoFar > 0L) {
                                            wireBytes.addAndGet(-deltaSoFar)
                                            fileBytes.addAndGet(chunk.fileIndex, -deltaSoFar)
                                        }
                                        chunk to e
                                    }
                                }
                                submitted = true
                            }
                        }
                        if (activeWorkers == 0) throw IOException("Transfer scheduler stalled")
                        val completedFuture = completion.poll(200, TimeUnit.MILLISECONDS)
                        val now = System.nanoTime()
                        if (completedFuture != null) {
                            val (completed, err) = completedFuture.get()
                            activeWorkers--
                            activePerFile[completed.fileIndex]--
                            if (activePerFile[completed.fileIndex] == 0) activeFileCount--
                            if (err != null) {
                                val key = "${completed.fileIndex}:${completed.chunkIndex}"
                                val tries = chunkRetries.getOrDefault(key, 0)
                                if (err is IOException && tries < 3 && !cancelled.get()) {
                                    chunkRetries[key] = tries + 1
                                    Thread.sleep(600)
                                    queues[completed.fileIndex].addFirst(completed)
                                } else {
                                    throw err
                                }
                            } else {
                                finishedChunks++
                                activeFileName[0] = prepared[completed.fileIndex].item.name
                                activeFileIndex.set(completed.fileIndex.toLong())
                            }
                        }
                        publishProgress(now)
                        if (tuning.adaptive && now - lastAdaptTick >= 1_500_000_000L) {
                            val currentAdaptBytes = wireBytes.get()
                            val windowBytes = (currentAdaptBytes - lastAdaptBytes).coerceAtLeast(0L)
                            val windowSeconds = ((now - lastAdaptTick) / 1_000_000_000.0).coerceAtLeast(0.1)
                            val windowSpeed = windowBytes / windowSeconds
                            if (previousWindowSpeed > 0.0) {
                                when {
                                    windowSpeed > previousWindowSpeed * 1.06 && targetWorkers < maxWorkers -> targetWorkers++
                                    windowSpeed < previousWindowSpeed * 0.88 && targetWorkers > 1 -> targetWorkers--
                                }
                            } else if (targetWorkers < maxWorkers && savedBenchmark == null) {
                                targetWorkers++
                            }
                            previousWindowSpeed = windowSpeed
                            lastAdaptBytes = currentAdaptBytes
                            lastAdaptTick = now
                        }
                    }
                } finally {
                    executor.shutdownNow()
                }
                if (totalChunks == 0) {
                    onProgress(TransferProgress("Sending", 0L, totalBytes, fileCount = prepared.size, fileBytes = prepared.map { it.size }, fileTotalBytes = prepared.map { it.size }, phase = app.localbridge.shared.SendPhase.SENDING))
                } else {
                    publishProgress(System.nanoTime(), true)
                }
                if (cancelled.get()) throw InterruptedException("Transfer cancelled")
                requestJson(device.baseUrl + LobbyApi.transferComplete(transferId), "POST", JSONObject(), sessionKey, readTimeoutMs = 300_000)
                val now = System.currentTimeMillis()
                prepared.forEach { file ->
                    TransferHistoryStore.add(
                        context,
                        TransferHistoryEntry(
                            id = transferId ?: now.toString(),
                            name = file.item.name,
                            sender = device.name.removePrefix("LoBBY-"),
                            size = file.size,
                            mimeType = file.item.mimeType,
                            timestamp = now,
                            status = "completed",
                            uri = "",
                            direction = "out"
                        )
                    )
                }
                onProgress(TransferProgress("Transfer complete", totalBytes, totalBytes, finished = true, fileCount = prepared.size, completedFiles = prepared.size, fileBytes = prepared.map { it.size }, fileTotalBytes = prepared.map { it.size }, phase = app.localbridge.shared.SendPhase.COMPLETED))
            } catch (error: Exception) {
                transferId?.let { id ->
                    try {
                        val senderId = localSenderId
                        if (senderId != null) {
                            val timestamp = System.currentTimeMillis()
                            val canonical = LobbyWire.cancellationCanonical(id, senderId, timestamp).toByteArray(Charsets.UTF_8)
                            val cancelBody = JSONObject().put("senderId", senderId).put("timestamp", timestamp)
                                .put("signature", LobbyIdentity.sign(context, canonical))
                            requestJson(device.baseUrl + LobbyApi.transferCancel(id), "POST", cancelBody)
                        }
                    } catch (_: Exception) { }
                }
                val message = if (error is InterruptedException || cancelled.get()) "Transfer cancelled" else (error.message ?: "Transfer failed")
                val failurePhase = if (error is InterruptedException || cancelled.get()) app.localbridge.shared.SendPhase.CANCELLED else app.localbridge.shared.SendPhase.FAILED
                onProgress(TransferProgress(message, finished = true, error = message, fileCount = files.size, phase = failurePhase))
            } finally {
                stagedFiles.forEach { it.delete() }
            }
        }.apply { name = "LoBBY-Transfer"; start() }
        return TransferOperation(worker, cancelled, paused) {
            activeConnections.toList().forEach { it.disconnect() }
        }
    }

    private fun awaitAcceptance(
        device: app.localbridge.shared.DiscoveredDevice,
        transferId: String,
        cancelled: AtomicBoolean,
        initialState: String,
        expectedReceiverId: String,
        senderId: String,
        trustedReceiverKey: String
    ): JSONObject {
        var state = initialState
        var response = JSONObject()
        repeat(300) {
            if (cancelled.get()) throw InterruptedException("Transfer cancelled")
            if (state == "declined") throw IOException("The receiving device declined the transfer")
            if (state == "failed" || state == "cancelled") throw IOException("Receiver could not prepare the transfer")
            if (state == "accepted" || state == "receiving") {
                response = requestJson(device.baseUrl + LobbyApi.transfer(transferId), "GET")
                val receiverId = response.optString("receiverDeviceId")
                val ephemeralPublicKey = response.optString("receiverEphemeralPublicKey")
                val signature = response.optString("receiverEphemeralSignature")
                if (receiverId != expectedReceiverId || ephemeralPublicKey.isBlank() || signature.isBlank()) {
                    throw IOException("Receiver session identity is incomplete")
                }
                val transcript = "SESSION|$transferId|$senderId|$receiverId|$ephemeralPublicKey".toByteArray(Charsets.UTF_8)
                if (!LobbyIdentity.verify(trustedReceiverKey, transcript, signature)) {
                    throw IOException("Receiver session authentication failed")
                }
                return response
            }
            Thread.sleep(1000)
            response = requestJson(device.baseUrl + LobbyApi.transfer(transferId), "GET")
            state = response.optString("status", "pending")
        }
        throw IOException("Receiver did not respond to the transfer request")
    }

    private fun prepareFile(item: TransferPayload): PreparedFile {
        if (item.size < 0L) {
            val staged = File.createTempFile("lobby-send-", ".stage", context.cacheDir)
            try {
                context.contentResolver.openInputStream(item.uri)?.use { input -> staged.outputStream().use { output -> input.copyTo(output, 1024 * 1024) } }
                    ?: throw IOException("Cannot open ${item.name}")
                return PreparedFile(item, staged.length(), staged)
            } catch (error: Exception) {
                staged.delete()
                throw error
            }
        }
        val pfd = try { context.contentResolver.openFileDescriptor(item.uri, "r") } catch (_: Exception) { null }
        var seekable = false
        if (pfd != null) {
            try {
                val channel = FileInputStream(pfd.fileDescriptor).channel
                channel.position(0L)
                if (item.size > 0) channel.position(minOf(1L, item.size - 1L))
                channel.position(0L)
                seekable = true
            } catch (_: Exception) {
                seekable = false
            } finally {
                try { pfd.close() } catch (_: Exception) { }
            }
        }
        if (seekable) return PreparedFile(item, item.size, null)

        val staged = File.createTempFile("lobby-send-", ".stage", context.cacheDir)
        try {
            context.contentResolver.openInputStream(item.uri)?.use { input -> staged.outputStream().use { output -> input.copyTo(output, 1024 * 1024) } }
                ?: throw IOException("Cannot open ${item.name}")
            if (item.size >= 0L && staged.length() != item.size) throw IOException("${item.name} changed while preparing")
            return PreparedFile(item, staged.length(), staged)
        } catch (error: Exception) {
            staged.delete()
            throw error
        }
    }

    private fun uploadChunk(
        device: app.localbridge.shared.DiscoveredDevice,
        transferId: String,
        file: PreparedFile,
        chunk: Chunk,
        tuning: TransferTuning,
        sessionKey: SecretKeySpec,
        cancelled: AtomicBoolean,
        activeConnections: MutableSet<HttpURLConnection>,
        onBytesDelta: (Long) -> Unit
    ) {
        var attempt = 0
        var lastError: Exception? = null
        while (attempt < 8) {
            if (cancelled.get()) throw InterruptedException("Transfer cancelled")
            attempt++
            var attemptBytes = 0L
            val encryptedLength = LobbyCrypto.encryptedLength(chunk.length)
            val connection = (URL(
                device.baseUrl + LobbyApi.transferChunk(transferId, chunk.fileIndex, chunk.chunkIndex)
            ).openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                val requestPath = LobbyApi.transferChunk(transferId, chunk.fileIndex, chunk.chunkIndex)
                setRequestProperty("X-LoBBY-Session", LobbyCrypto.createSessionAuthHeader(sessionKey, "PUT", requestPath))
                doOutput = true
                connectTimeout = 15_000
                readTimeout = 120_000
                setFixedLengthStreamingMode(encryptedLength)
                setRequestProperty("Content-Type", "application/octet-stream")
                setRequestProperty("Connection", "keep-alive")
            }
            activeConnections.add(connection)
            try {
                connection.outputStream.use { output ->
                    val onPlainBytes: (Int) -> Unit = { count ->
                        attemptBytes += count
                        onBytesDelta(count.toLong())
                    }
                    if (file.staged != null) {
                        FileInputStream(file.staged).use { input ->
                            input.channel.position(chunk.offset)
                            LobbyCrypto.encryptRange(
                                input, output, chunk.length, sessionKey, transferId,
                                chunk.fileIndex, chunk.chunkIndex, chunk.offset,
                                tuning.bufferKiB * 1024, { cancelled.get() }, onPlainBytes
                            )
                        }
                    } else {
                        val pfd = context.contentResolver.openFileDescriptor(file.item.uri, "r")
                            ?: throw IOException("Cannot reopen ${file.item.name}")
                        try {
                            FileInputStream(pfd.fileDescriptor).use { input ->
                                input.channel.position(chunk.offset)
                                LobbyCrypto.encryptRange(
                                    input, output, chunk.length, sessionKey, transferId,
                                    chunk.fileIndex, chunk.chunkIndex, chunk.offset,
                                    tuning.bufferKiB * 1024, { cancelled.get() }, onPlainBytes
                                )
                            }
                        } finally { pfd.close() }
                    }
                }
                val code = connection.responseCode
                if (code !in 200..299) {
                    val detail = try { connection.errorStream?.bufferedReader()?.use { it.readText() } } catch (_: Exception) { null }
                    throw IOException("Chunk upload HTTP $code${detail?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: ""}")
                }
                return
            } catch (error: Exception) {
                lastError = error
                if (attemptBytes > 0L) onBytesDelta(-attemptBytes)
                if (error is InterruptedException || cancelled.get() || attempt >= 8) throw error
                val delay = when (attempt) { 1 -> 300L; 2 -> 600L; 3 -> 1_000L; 4 -> 2_000L; else -> 4_000L }
                try { Thread.sleep(delay) } catch (_: InterruptedException) { throw InterruptedException("Transfer cancelled") }
            } finally {
                activeConnections.remove(connection)
                connection.disconnect()
            }
        }
        throw lastError ?: IOException("Chunk upload failed")
    }

    private fun requestJson(url: String, method: String, body: JSONObject? = null, sessionKey: SecretKeySpec? = null, readTimeoutMs: Int = 15_000): JSONObject {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            // NanoHTTPD 2.3.1 can misparse a subsequent request when a JSON POST
            // body and a keep-alive socket are reused. Isolate each API exchange.
            connection.setRequestProperty("Connection", "close")
            connection.useCaches = false
            if (sessionKey != null) {
                val requestPath = URL(url).path
                connection.setRequestProperty("X-LoBBY-Session", LobbyCrypto.createSessionAuthHeader(sessionKey, method, requestPath))
            }
            connection.connectTimeout = 10_000
            connection.readTimeout = readTimeoutMs
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                val bytes = body.toString().toByteArray(Charsets.UTF_8)
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = try {
                    JSONObject(text).optString("error").takeIf { it.isNotBlank() } ?: text.takeIf { it.isNotBlank() } ?: "HTTP $code"
                } catch (_: Exception) {
                    text.takeIf { it.isNotBlank() } ?: "HTTP $code"
                }
                throw IOException("HTTP $code: ${message.take(500)}")
            }
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally {
            connection.disconnect()
        }
    }

    fun runBenchmark(
        device: app.localbridge.shared.DiscoveredDevice?,
        tuningInput: TransferTuning,
        payloadSizeBytes: Int = 4 * 1024 * 1024,
        payloadFileUri: Uri? = null,
        loopbackMode: Boolean = false,
        onProgress: (String) -> Unit,
        onFinished: (PairBenchmark?, String) -> Unit
    ): TransferOperation {
        val cancelled = AtomicBoolean(false)
        val activeConnections = java.util.concurrent.ConcurrentHashMap.newKeySet<HttpURLConnection>()
        val worker = Thread {
            var loopbackServer: LocalBridgeServer? = null
            var loopbackDir: File? = null
            val localIdentity = LobbyIdentity.get(context)
            val wasAlreadyTrusted = LobbyIdentity.findTrustedPeer(context, localIdentity.deviceId) != null
            try {
                val targetDevice = if (loopbackMode || device == null) {
                    val dir = File(context.cacheDir, "lobby-bench-loopback-${System.currentTimeMillis()}").apply { mkdirs() }
                    loopbackDir = dir
                    val server = LocalBridgeServer(
                        context = context,
                        sharedTreeUri = null,
                        websiteTreeUri = null,
                        sharePathInput = "/files",
                        selectedFileRoot = dir,
                        port = 0,
                        recordHistory = false,
                        suppressNotifications = true
                    )
                    server.start()
                    loopbackServer = server
                    if (!wasAlreadyTrusted) {
                        LobbyIdentity.trustPeer(
                            context,
                            TrustedPeerInfo(localIdentity.deviceId, "LoBBY-Loopback", localIdentity.publicKey, System.currentTimeMillis())
                        )
                    }
                    app.localbridge.shared.DiscoveredDevice("LoBBY-Loopback", "127.0.0.1", server.listeningPort, "/files", localIdentity.deviceId)
                } else {
                    resolvePeer(device)
                }

                val remoteIdentity = requestJson(targetDevice.baseUrl + LobbyApi.IDENTITY, "GET")
                val remoteId = remoteIdentity.optString("deviceId", targetDevice.deviceId ?: targetDevice.name)
                val remotePublicKey = remoteIdentity.getString("publicKey")
                if (LobbyIdentity.deviceId(remotePublicKey) != remoteId) throw IOException("Benchmark peer identity is invalid")
                val trusted = LobbyIdentity.findTrustedPeer(context, remoteId)
                    ?: throw IOException("Pair with this device before benchmarking")
                if (trusted.publicKey != remotePublicKey) throw IOException("Trusted identity mismatch")

                val sampleBytes: ByteArray? = payloadFileUri?.let { uri ->
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        val buffer = java.io.ByteArrayOutputStream()
                        val chunk = ByteArray(256 * 1024)
                        val maxCap = 16 * 1024 * 1024
                        while (buffer.size() < maxCap) {
                            val read = input.read(chunk, 0, minOf(chunk.size, maxCap - buffer.size()))
                            if (read <= 0) break
                            buffer.write(chunk, 0, read)
                        }
                        buffer.toByteArray()
                    }
                }?.takeIf { it.isNotEmpty() }

                val payloadSize = when {
                    sampleBytes != null -> sampleBytes.size.coerceIn(64 * 1024, 16 * 1024 * 1024)
                    else -> payloadSizeBytes.coerceIn(64 * 1024, 16 * 1024 * 1024)
                }
                val fixedPayload = if (sampleBytes != null && sampleBytes.size < payloadSize) {
                    ByteArray(payloadSize) { idx -> sampleBytes[idx % sampleBytes.size] }
                } else sampleBytes

                // A focused matrix keeps the probe useful without needlessly writing gigabytes of test data.
                val limits = tuningInput.normalized()
                val configs = listOf(
                    1 to 1, 1 to 2, 1 to 4,
                    2 to 2, 2 to 4, 2 to 8,
                    3 to 2, 3 to 3, 3 to 4,
                    4 to 2, 4 to 3, 4 to 4,
                    8 to 2
                ).filter {
                    it.first <= limits.maxParallelFiles &&
                        it.second <= limits.connectionsPerFile &&
                        it.first * it.second <= limits.maxConnections
                }.ifEmpty { listOf(1 to 1) }
                var bestMedian = 0.0
                var best = configs.first()

                configs.shuffled().forEach { (parallelFiles, perFile) ->
                    if (cancelled.get()) throw InterruptedException("Benchmark cancelled")
                    val workers = parallelFiles * perFile
                    val measurements = mutableListOf<Double>()
                    repeat(3) { round ->
                        if (cancelled.get()) throw InterruptedException("Benchmark cancelled")
                        onProgress("Testing $parallelFiles file(s) × $perFile chunk connection(s) (${payloadSize / 1024} KiB) · run ${round + 1}/3…")
                        val testId = UUID.randomUUID().toString().replace("-", "")
                        val pool = Executors.newFixedThreadPool(workers)
                        var measuredSeconds: Double? = null
                        try {
                            val start = System.nanoTime()
                            val tasks = (0 until parallelFiles).flatMap { fileIndex ->
                                (0 until perFile).map { chunkIndex ->
                                    pool.submit {
                                        sendBenchmarkChunk(
                                            targetDevice, testId, parallelFiles, perFile, fileIndex, chunkIndex,
                                            payloadSize, localIdentity, cancelled, activeConnections, fixedPayload
                                        )
                                    }
                                }
                            }
                            tasks.forEach { it.get() }
                            measuredSeconds = ((System.nanoTime() - start) / 1_000_000_000.0).coerceAtLeast(0.001)
                        } finally {
                            pool.shutdownNow()
                            try { pool.awaitTermination(10, TimeUnit.SECONDS) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
                            cleanupBenchmark(targetDevice, testId, localIdentity)
                        }
                        val seconds = measuredSeconds ?: throw IOException("Benchmark run did not complete")
                        val medianSample = workers * payloadSize / seconds / 1_000_000.0
                        measurements += medianSample
                    }
                    val median = measurements.sorted()[measurements.size / 2]
                    onProgress("$workers connections ($parallelFiles files × $perFile chunks/file): median %.1f MB/s".format(median))
                    if (median > bestMedian) { bestMedian = median; best = parallelFiles to perFile }
                }
                val result = PairBenchmark(
                    remoteId,
                    if (loopbackMode || device == null) "loopback" else "send",
                    bestMedian,
                    best.first * best.second,
                    best.first,
                    (payloadSize / (1024 * 1024)).coerceAtLeast(1),
                    System.currentTimeMillis()
                )
                TransferPerformance.saveBenchmark(context, result)
                onFinished(result, "Benchmark complete · best measured median %.1f MB/s".format(bestMedian))
            } catch (error: Exception) {
                onFinished(null, error.message ?: "Benchmark failed")
            } finally {
                try { loopbackServer?.stop() } catch (_: Exception) { }
                loopbackDir?.deleteRecursively()
                if ((loopbackMode || device == null) && !wasAlreadyTrusted) {
                    LobbyIdentity.removeTrustedPeer(context, localIdentity.deviceId)
                }
            }
        }.apply { name = "LoBBY-Benchmark"; start() }
        return TransferOperation(worker, cancelled) {
            activeConnections.toList().forEach { it.disconnect() }
        }
    }

    private fun sendBenchmarkChunk(
        device: app.localbridge.shared.DiscoveredDevice,
        testId: String,
        fileCount: Int,
        chunksPerFile: Int,
        fileIndex: Int,
        chunkIndex: Int,
        payloadSize: Int,
        identity: DeviceIdentity,
        cancelled: AtomicBoolean,
        activeConnections: MutableSet<HttpURLConnection>,
        customBytes: ByteArray? = null
    ) {
        if (cancelled.get()) throw InterruptedException("Benchmark cancelled")
        val timestamp = System.currentTimeMillis()
        val nonce = UUID.randomUUID().toString().replace("-", "")
        val canonical = "BENCH|${identity.deviceId}|$timestamp|$nonce|$testId|$fileCount|$chunksPerFile|$fileIndex|$chunkIndex|$payloadSize"
        val signature = LobbyIdentity.sign(context, canonical.toByteArray(Charsets.UTF_8))
        val path = LobbyApi.benchmarkChunk(testId, fileCount, chunksPerFile, fileIndex, chunkIndex)
        val connection = (URL(device.baseUrl + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 60_000
            setFixedLengthStreamingMode(payloadSize)
            setRequestProperty("Content-Type", "application/octet-stream")
            setRequestProperty("X-LoBBY-Benchmark", "${identity.deviceId}:$timestamp:$nonce:$signature")
        }
        val data = customBytes ?: ByteArray(256 * 1024) { ((it * 31 + fileIndex * 7 + chunkIndex) and 0xff).toByte() }
        activeConnections.add(connection)
        try {
            connection.outputStream.use { output ->
                if (customBytes != null) {
                    output.write(customBytes, 0, payloadSize)
                } else {
                    var remaining = payloadSize.toLong()
                    while (remaining > 0L) {
                        if (cancelled.get()) throw InterruptedException("Benchmark cancelled")
                        val count = minOf(data.size.toLong(), remaining).toInt()
                        output.write(data, 0, count)
                        remaining -= count
                    }
                }
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                val detail = try { connection.errorStream?.bufferedReader()?.use { it.readText() } } catch (_: Exception) { null }
                throw IOException("Benchmark request failed: HTTP $code${detail?.takeIf { it.isNotBlank() }?.let { ": $it" } ?: ""}")
            }
            connection.inputStream.close()
        } finally {
            activeConnections.remove(connection)
            connection.disconnect()
        }
    }

    internal fun probeBenchmarkChunk(device: app.localbridge.shared.DiscoveredDevice) {
        val identity = LobbyIdentity.get(context)
        val testId = UUID.randomUUID().toString().replace("-", "")
        val cancelled = AtomicBoolean(false)
        val activeConnections = java.util.concurrent.ConcurrentHashMap.newKeySet<HttpURLConnection>()
        try {
            sendBenchmarkChunk(device, testId, 1, 1, 0, 0, 4 * 1024 * 1024, identity, cancelled, activeConnections)
        } finally {
            cleanupBenchmark(device, testId, identity)
        }
    }

    private fun cleanupBenchmark(device: app.localbridge.shared.DiscoveredDevice, testId: String, identity: DeviceIdentity) {
        val timestamp = System.currentTimeMillis()
        val nonce = UUID.randomUUID().toString().replace("-", "")
        val canonical = "BENCH-CLEAN|${identity.deviceId}|$timestamp|$nonce|$testId"
        val signature = LobbyIdentity.sign(context, canonical.toByteArray(Charsets.UTF_8))
        val connection = (URL(device.baseUrl + LobbyApi.benchmark(testId)).openConnection() as HttpURLConnection).apply {
            requestMethod = "DELETE"
            connectTimeout = 5_000
            readTimeout = 5_000
            setRequestProperty("X-LoBBY-Benchmark", "${identity.deviceId}:$timestamp:$nonce:$signature")
        }
        try {
            val code = connection.responseCode
            if (code in 200..299) connection.inputStream.close() else connection.errorStream?.close()
        } catch (_: Exception) {
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Senders attach a small JPEG preview for the first image in the request.
     * Receivers can show it in the incoming-transfer notification before any
     * bytes have arrived, while old peers simply ignore the extra JSON field.
     */
    private fun encodeTransferPreview(item: TransferPayload): String? {
        val bitmap = FileSelectorRepository.loadBitmap(
            context = context,
            id = item.uri.toString(),
            name = item.name,
            mimeType = item.mimeType,
            targetPx = 512
        ) ?: return null
        val longest = max(bitmap.width, bitmap.height)
        val scaled = if (longest > 480) {
            val ratio = 480f / longest
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).toInt().coerceAtLeast(1),
                (bitmap.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        } else bitmap
        var quality = 78
        while (quality >= 52) {
            val bytes = ByteArrayOutputStream().use { output ->
                if (!scaled.compress(Bitmap.CompressFormat.JPEG, quality, output)) return null
                output.toByteArray()
            }
            if (bytes.size <= 220_000) return Base64.encodeToString(bytes, Base64.NO_WRAP)
            quality -= 13
        }
        return null
    }

    /**
     * Wi-Fi Direct peers only know the preferred port because the platform
     * does not carry LoBBY's mDNS metadata. If that port is not a LoBBY
     * receiver, walk the adaptive candidates and use the first real one.
     */
    private fun resolvePeer(peer: app.localbridge.shared.DiscoveredDevice): app.localbridge.shared.DiscoveredDevice {
        if (peer.port != LobbyPorts.DEFAULT) return peer
        if (probeIdentity(peer.baseUrl)) return peer
        for (port in LobbyPorts.candidates(peer.port).drop(1)) {
            val candidate = peer.copy(port = port)
            if (probeIdentity(candidate.baseUrl)) return candidate
        }
        return peer
    }

    private fun probeIdentity(baseUrl: String): Boolean {
        val connection = try {
            (URL("$baseUrl${LobbyApi.IDENTITY}").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 250
                readTimeout = 300
            }
        } catch (_: Exception) {
            return false
        }
        return try {
            connection.responseCode in 200..299
        } catch (_: Exception) {
            false
        } finally {
            connection.disconnect()
        }
    }
}
