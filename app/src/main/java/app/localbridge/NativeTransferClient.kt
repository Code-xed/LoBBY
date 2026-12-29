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
import app.localbridge.shared.core.LobbyBenchmarkFlow
import app.localbridge.shared.core.LobbyBenchmarkTransport
import app.localbridge.shared.core.LobbyCrypto
import app.localbridge.shared.core.LobbyHttp
import app.localbridge.shared.core.LobbyOutgoingRecovery
import app.localbridge.shared.core.LobbyOutgoingStore
import app.localbridge.shared.core.LobbyPairingFlow
import app.localbridge.shared.core.LobbyPorts
import app.localbridge.shared.core.LobbySessionCheckpoint
import app.localbridge.shared.core.LobbyTransferFlow
import app.localbridge.shared.core.LobbyTransferProtocol
import app.localbridge.shared.core.LobbyWire
import app.localbridge.shared.core.OutgoingCheckpoint
import app.localbridge.shared.core.OutgoingFileCheckpoint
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
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.spec.SecretKeySpec
import kotlin.math.max

internal data class TransferPayload(val uri: Uri, val name: String, val mimeType: String, val size: Long)

internal typealias TransferProgress = app.localbridge.shared.TransferProgress

internal class TransferOperation internal constructor(
    private val worker: Thread,
    private val cancelled: AtomicBoolean,
    private val paused: AtomicBoolean = AtomicBoolean(false),
    private val onPauseChanged: ((Boolean) -> Unit)? = null,
    private val cancelAction: (() -> Unit)? = null
) {
    fun cancel() {
        paused.set(false)
        cancelled.set(true)
        try { cancelAction?.invoke() } catch (_: Exception) { }
        worker.interrupt()
    }

    fun pause() {
        if (paused.compareAndSet(false, true)) onPauseChanged?.invoke(true)
    }

    fun resume() {
        if (paused.compareAndSet(true, false)) onPauseChanged?.invoke(false)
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
                val paired = LobbyPairingFlow.requestPairing(
                    fallbackPeerName = device.name,
                    localIdentity = local,
                    senderName = "LoBBY-${profile.displayName}",
                    avatarId = profile.avatarId,
                    avatarColorId = profile.avatarColorId,
                    nonce = nonce,
                    sign = { LobbyIdentity.sign(context, it) },
                    sendRequest = { body -> requestJson(device.baseUrl + LobbyApi.PAIR_REQUEST, "POST", body) },
                    fetchStatus = { requestJson(device.baseUrl + LobbyApi.pairStatus(nonce), "GET") },
                    isCancelled = { cancelled.get() },
                    onStarted = { peer ->
                        onPeerProfile(
                            device.copy(
                                deviceId = peer.deviceId,
                                name = peer.name,
                                avatarId = peer.avatarId,
                                avatarColorId = peer.avatarColorId
                            )
                        )
                        onCode(peer.code, peer.name, peer.deviceId)
                    }
                )
                LobbyIdentity.trustPeer(
                    context,
                    TrustedPeerInfo(
                        deviceId = paired.deviceId,
                        name = paired.name,
                        publicKey = paired.publicKey,
                        addedAt = System.currentTimeMillis(),
                        avatarId = paired.avatarId,
                        avatarColorId = paired.avatarColorId
                    )
                )
                onFinished(true, "Paired with ${paired.name.removePrefix("LoBBY-")}")
            } catch (error: Exception) {
                onFinished(false, error.message ?: "Pairing failed")
            }
        }.apply { name = "LoBBY-Pairing"; start() }
        return TransferOperation(worker, cancelled)
    }

    private val outgoingStore = LobbyOutgoingStore(File(context.filesDir, "lobby-outgoing"))

    fun startTransfer(
        peer: app.localbridge.shared.DiscoveredDevice,
        files: List<TransferPayload>,
        tuningInput: TransferTuning,
        onProgress: (TransferProgress) -> Unit
    ): TransferOperation = runTransfer(
        peer = peer,
        files = files,
        tuningInput = tuningInput,
        resumeFrom = null,
        onProgress = onProgress
    )

    fun resumeTransfer(
        checkpoint: OutgoingCheckpoint,
        tuningInput: TransferTuning,
        onProgress: (TransferProgress) -> Unit,
        resolveDevice: () -> app.localbridge.shared.DiscoveredDevice? = { null }
    ): TransferOperation {
        checkpoint.files.forEach { file ->
            runCatching {
                val uri = Uri.parse(file.sourceRef)
                if (uri.scheme == "content") {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
        }
        val files = checkpoint.files.map {
            TransferPayload(Uri.parse(it.sourceRef), it.name, it.mimeType, it.size)
        }
        return runTransfer(
            peer = deviceForBaseUrl(checkpoint.receiverName, checkpoint.receiverDeviceId, checkpoint.baseUrl),
            files = files,
            tuningInput = tuningInput,
            resumeFrom = checkpoint,
            resolveResumeDevice = resolveDevice,
            onProgress = onProgress
        )
    }

    private fun deviceForBaseUrl(
        name: String,
        deviceId: String,
        baseUrl: String
    ): app.localbridge.shared.DiscoveredDevice {
        val uri = runCatching { java.net.URI(baseUrl) }.getOrNull()
        return app.localbridge.shared.DiscoveredDevice(
            name = name,
            host = uri?.host ?: "127.0.0.1",
            port = uri?.port?.takeIf { it > 0 } ?: LobbyPorts.DEFAULT,
            sharePath = "/files",
            deviceId = deviceId
        )
    }

    private fun runTransfer(
        peer: app.localbridge.shared.DiscoveredDevice,
        files: List<TransferPayload>,
        tuningInput: TransferTuning,
        resumeFrom: OutgoingCheckpoint?,
        onProgress: (TransferProgress) -> Unit,
        resolveResumeDevice: () -> app.localbridge.shared.DiscoveredDevice? = { null }
    ): TransferOperation {
        val cancelled = AtomicBoolean(false)
        val paused = AtomicBoolean(false)
        val activeConnections = java.util.concurrent.ConcurrentHashMap.newKeySet<HttpURLConnection>()
        val activeCheckpoint = AtomicReference<OutgoingCheckpoint?>(null)
        val checkpointLock = Any()
        fun notifyPause(checkpoint: OutgoingCheckpoint, pausedNow: Boolean) {
            if (checkpoint.isPending()) return
            runCatching {
                val key = LobbyCrypto.decodeKey(checkpoint.sessionKeyBase64)
                LobbyTransferFlow.setRemotePaused(checkpoint.baseUrl, checkpoint.transferId, key, pausedNow)
            }
        }
        fun updateCheckpoint(transform: (OutgoingCheckpoint) -> OutgoingCheckpoint): OutgoingCheckpoint? =
            synchronized(checkpointLock) {
                val current = activeCheckpoint.get() ?: return@synchronized null
                val next = transform(current)
                activeCheckpoint.set(next)
                outgoingStore.save(next)
                next
            }
        fun clearCheckpoint(id: String) {
            synchronized(checkpointLock) {
                activeCheckpoint.set(null)
                outgoingStore.remove(id)
            }
        }
        fun handlePauseChanged(pausedNow: Boolean) {
            Thread({
                val updated = updateCheckpoint { current ->
                    current.copy(paused = pausedNow, updatedAt = System.currentTimeMillis())
                } ?: return@Thread
                notifyPause(updated, pausedNow)
            }, "LoBBY-pause-notify").apply {
                isDaemon = true
                start()
            }
        }
        val worker = Thread {
            val stagedFiles = mutableListOf<File>()
            var transferId: String? = resumeFrom?.transferId
            var localSenderId: String? = null
            var transferSessionKey: SecretKeySpec? = null
            var device = if (resumeFrom != null) peer else resolvePeer(peer)
            try {
                val tuning = tuningInput.normalized()
                val localIdentity = LobbyIdentity.get(context)
                localSenderId = localIdentity.deviceId
                val remoteId: String
                val chunkSize: Long
                val prepared: List<PreparedFile>
                val totalBytes: Long
                val sessionKey: SecretKeySpec
                val activeTransferId: String
                val initialCompleted: Map<Int, Set<Int>>

                if (resumeFrom != null) {
                    activeTransferId = resumeFrom.transferId
                    transferId = activeTransferId
                    remoteId = resumeFrom.receiverDeviceId
                    chunkSize = resumeFrom.chunkSize
                    val discovered = resolveResumeDevice()?.takeIf {
                        (it.deviceId == null || it.deviceId == resumeFrom.receiverDeviceId) &&
                            !it.host.startsWith("remotep2p://")
                    }
                    val candidates = listOfNotNull(discovered?.baseUrl, resumeFrom.baseUrl).distinct()
                    var activeBaseUrl = resumeFrom.baseUrl
                    var statusJson: JSONObject? = null
                    var lastError: Exception? = null
                    for (candidate in candidates) {
                        try {
                            val response = requestJson(candidate + LobbyApi.transfer(activeTransferId), "GET")
                            LobbyOutgoingRecovery.verifyReceiver(resumeFrom, response, localIdentity.deviceId)
                            activeBaseUrl = candidate
                            statusJson = response
                            break
                        } catch (error: Exception) {
                            lastError = error
                        }
                    }
                    val resolvedStatus = statusJson
                        ?: throw (lastError ?: IOException("Receiver is unreachable"))
                    val remoteStatus = resolvedStatus.optString("status", "")
                    device = deviceForBaseUrl(resumeFrom.receiverName, resumeFrom.receiverDeviceId, activeBaseUrl)
                    if (remoteStatus == "completed") {
                        clearCheckpoint(activeTransferId)
                        onProgress(
                            TransferProgress(
                                status = "Transfer complete",
                                transferredBytes = resumeFrom.totalBytes,
                                totalBytes = resumeFrom.totalBytes,
                                finished = true,
                                fileCount = resumeFrom.files.size,
                                completedFiles = resumeFrom.files.size,
                                fileBytes = resumeFrom.files.map { it.size },
                                fileTotalBytes = resumeFrom.files.map { it.size },
                                phase = app.localbridge.shared.SendPhase.COMPLETED
                            )
                        )
                        return@Thread
                    }
                    if (!LobbySessionCheckpoint.isActiveOrPausedState(remoteStatus)) {
                        clearCheckpoint(activeTransferId)
                        throw IOException("Receiver transfer is no longer resumable ($remoteStatus)")
                    }
                    val acceptedStatus = if (remoteStatus == "pending") {
                        LobbyTransferFlow.awaitAcceptance(
                            transferId = activeTransferId,
                            initialState = remoteStatus,
                            expectedReceiverId = remoteId,
                            senderId = localIdentity.deviceId,
                            trustedReceiverKey = resumeFrom.receiverPublicKey,
                            fetchTransferStatus = {
                                requestJson(activeBaseUrl + LobbyApi.transfer(activeTransferId), "GET")
                            },
                            isCancelled = { cancelled.get() },
                            onWaiting = {
                                onProgress(
                                    TransferProgress(
                                        status = "Waiting for approval…",
                                        totalBytes = resumeFrom.totalBytes,
                                        fileCount = resumeFrom.files.size,
                                        fileTotalBytes = resumeFrom.files.map { it.size }
                                    )
                                )
                            }
                        )
                    } else {
                        resolvedStatus
                    }
                    initialCompleted = LobbySessionCheckpoint.parseCompletedChunks(acceptedStatus)
                    sessionKey = LobbyOutgoingRecovery.resolveSessionKey(
                        resumeFrom,
                        acceptedStatus,
                        localIdentity.deviceId
                    )
                    transferSessionKey = sessionKey
                    val resolvedCheckpoint = LobbyOutgoingRecovery.withSessionKey(resumeFrom, sessionKey).copy(
                        baseUrl = activeBaseUrl,
                        updatedAt = System.currentTimeMillis(),
                        paused = paused.get()
                    )
                    synchronized(checkpointLock) {
                        activeCheckpoint.set(resolvedCheckpoint)
                        outgoingStore.save(resolvedCheckpoint)
                    }
                    notifyPause(resolvedCheckpoint, resolvedCheckpoint.paused)
                    prepared = files.map { item -> prepareFile(item).also { it.staged?.let(stagedFiles::add) } }
                    totalBytes = prepared.sumOf { it.size }
                } else {
                    val verified = LobbyTransferFlow.verifySendPeer(
                        identityJson = requestJson(device.baseUrl + LobbyApi.IDENTITY, "GET"),
                        discoveredDeviceId = device.deviceId,
                        findTrustedPeer = { LobbyIdentity.findTrustedPeer(context, it) }
                    )
                    remoteId = verified.deviceId
                    val remoteKey = verified.publicKey
                    prepared = files.map { item -> prepareFile(item).also { it.staged?.let(stagedFiles::add) } }
                    totalBytes = prepared.sumOf { it.size }
                    activeTransferId = UUID.randomUUID().toString().replace("-", "")
                    transferId = activeTransferId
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
                    val timestamp = System.currentTimeMillis()
                    chunkSize = tuning.chunkSizeMiB * 1024L * 1024L
                    val outgoing = LobbyTransferProtocol.createRequest(
                        transferId = activeTransferId,
                        timestamp = timestamp,
                        senderId = localIdentity.deviceId,
                        senderPublicKey = localIdentity.publicKey,
                        senderName = "LoBBY-${localProfile().displayName}",
                        chunkSize = chunkSize,
                        files = wireFiles,
                        sign = { LobbyIdentity.sign(context, it) }
                    )
                    val senderEphemeral = outgoing.ephemeralKey
                    val pendingCheckpoint = OutgoingCheckpoint(
                        transferId = activeTransferId,
                        baseUrl = device.baseUrl,
                        receiverDeviceId = remoteId,
                        receiverName = device.name,
                        receiverPublicKey = remoteKey,
                        chunkSize = chunkSize,
                        sessionKeyBase64 = "",
                        totalBytes = totalBytes,
                        files = prepared.map { file ->
                            OutgoingFileCheckpoint(
                                name = file.item.name,
                                size = file.size,
                                mimeType = file.item.mimeType,
                                sourceRef = file.item.uri.toString()
                            )
                        },
                        createdAt = timestamp,
                        updatedAt = System.currentTimeMillis(),
                        paused = paused.get(),
                        pendingPrivateKeyBase64 = LobbyCrypto.encodePrivateKey(senderEphemeral.private)
                    )
                    synchronized(checkpointLock) {
                        activeCheckpoint.set(pendingCheckpoint)
                        outgoingStore.save(pendingCheckpoint)
                    }
                    val created = requestJson(device.baseUrl + LobbyApi.TRANSFER_REQUEST, "POST", outgoing.requestJson)
                    val accepted = awaitAcceptance(device, activeTransferId, cancelled, created.optString("status", "pending"), remoteId, localIdentity.deviceId, remoteKey)
                    val receiverEphemeralPublicKey = accepted.getString("receiverEphemeralPublicKey")
                    sessionKey = LobbyCrypto.deriveSessionKey(senderEphemeral.private, receiverEphemeralPublicKey, activeTransferId, localIdentity.deviceId, remoteId)
                    transferSessionKey = sessionKey
                    initialCompleted = emptyMap()
                    val finalized = synchronized(checkpointLock) {
                        val current = activeCheckpoint.get() ?: pendingCheckpoint
                        val next = LobbyOutgoingRecovery.withSessionKey(current, sessionKey).copy(
                            updatedAt = System.currentTimeMillis(),
                            paused = paused.get()
                        )
                        activeCheckpoint.set(next)
                        outgoingStore.save(next)
                        next
                    }
                    if (finalized.paused) notifyPause(finalized, true)
                }

                val fileBytes = AtomicLongArray(prepared.size)
                val wireBytes = AtomicLong(0L)
                val queues = prepared.mapIndexed { fileIndex, file ->
                    val doneSet = initialCompleted[fileIndex].orEmpty()
                    val alreadyDone = LobbyWire.receivedBytesForChunks(doneSet, chunkSize, file.size)
                    fileBytes.set(fileIndex, alreadyDone)
                    wireBytes.addAndGet(alreadyDone)
                    val missing = LobbySessionCheckpoint.missingChunkIndices(file.size, chunkSize, doneSet)
                    ArrayDeque<Chunk>().apply {
                        missing.forEach { chunkIndex ->
                            LobbyWire.chunkRange(file.size, chunkSize, chunkIndex)?.let { range ->
                                add(Chunk(fileIndex, chunkIndex, range.offset, range.length))
                            }
                        }
                    }
                }
                val totalChunks = queues.sumOf { it.size }
                val activeFileName = arrayOf("")
                val activeFileIndex = AtomicLong(0L)
                val samples = ArrayDeque<Pair<Long, Long>>()
                var lastTick = System.nanoTime()
                var lastBytes = wireBytes.get()
                var lastAdaptTick = lastTick
                var lastAdaptBytes = lastBytes
                var previousWindowSpeed = 0.0
                val savedBenchmark = if (tuning.automaticBenchmark) TransferPerformance.loadBenchmarks(context)
                    .firstOrNull { it.peerId == remoteId && it.direction == "send" } else null
                val schedule = LobbyTransferFlow.sendSchedule(tuning, savedBenchmark)
                val maxWorkers = schedule.maxWorkers
                val effectiveParallelFiles = schedule.parallelFiles
                val effectiveConnectionsPerFile = schedule.connectionsPerFile
                val benchmarkConnections = schedule.benchmarkConnections
                var targetWorkers = when {
                    !tuning.adaptive -> maxWorkers
                    benchmarkConnections != null -> benchmarkConnections
                    else -> minOf(4, maxWorkers)
                }
                val executor = Executors.newFixedThreadPool(maxWorkers)
                val completion = ExecutorCompletionService<Pair<Chunk, Exception?>>(executor)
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
                    val completedFiles = prepared.indices.count { fileBytes.get(it) >= prepared[it].size }
                    onProgress(TransferProgress(
                        status = "Sending",
                        transferredBytes = currentBytes,
                        totalBytes = totalBytes,
                        speedBytesPerSecond = speed,
                        etaSeconds = LobbyWire.transferEtaSeconds(totalBytes, currentBytes, speed),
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
                                        uploadChunk(device, activeTransferId, prepared[chunk.fileIndex], chunk, tuning, sessionKey, cancelled, activeConnections) { delta ->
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
                while (paused.get()) {
                    if (cancelled.get()) throw InterruptedException("Transfer cancelled")
                    Thread.sleep(150L)
                }
                LobbyTransferFlow.completeTransfer(
                    baseUrl = device.baseUrl,
                    transferId = activeTransferId,
                    sessionKey = sessionKey,
                    isCancelled = { cancelled.get() }
                )
                clearCheckpoint(activeTransferId)
                val now = System.currentTimeMillis()
                prepared.forEach { file ->
                    TransferHistoryStore.add(
                        context,
                        TransferHistoryEntry(
                            id = activeTransferId,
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
                val explicitCancel = error is InterruptedException || cancelled.get()
                if (explicitCancel) {
                    transferId?.let { id ->
                        try {
                            val senderId = localSenderId
                            if (senderId != null) {
                                val timestamp = System.currentTimeMillis()
                                val cancelBody = LobbyTransferProtocol.cancellationRequestJson(
                                    transferId = id,
                                    senderId = senderId,
                                    timestamp = timestamp,
                                    sign = { LobbyIdentity.sign(context, it) }
                                )
                                requestJson(device.baseUrl + LobbyApi.transferCancel(id), "POST", cancelBody)
                            }
                        } catch (_: Exception) { }
                        clearCheckpoint(id)
                    }
                }
                val message = if (explicitCancel) "Transfer cancelled" else (error.message ?: "Transfer failed")
                val failurePhase = if (explicitCancel) app.localbridge.shared.SendPhase.CANCELLED else app.localbridge.shared.SendPhase.FAILED
                onProgress(TransferProgress(message, finished = true, error = message, fileCount = files.size, phase = failurePhase))
            } finally {
                stagedFiles.forEach { it.delete() }
            }
        }.apply { name = "LoBBY-Transfer"; start() }
        return TransferOperation(
            worker = worker,
            cancelled = cancelled,
            paused = paused,
            onPauseChanged = { pausedNow -> handlePauseChanged(pausedNow) }
        ) {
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
        return LobbyTransferFlow.awaitAcceptance(
            transferId = transferId,
            initialState = initialState,
            expectedReceiverId = expectedReceiverId,
            senderId = senderId,
            trustedReceiverKey = trustedReceiverKey,
            fetchTransferStatus = { requestJson(device.baseUrl + LobbyApi.transfer(transferId), "GET") },
            isCancelled = { cancelled.get() }
        )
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
        LobbyTransferFlow.uploadChunk(
            baseUrl = device.baseUrl,
            transferId = transferId,
            fileIndex = chunk.fileIndex,
            chunkIndex = chunk.chunkIndex,
            offset = chunk.offset,
            length = chunk.length,
            sessionKey = sessionKey,
            bufferSize = tuning.bufferKiB * 1024,
            maxAttempts = 8,
            connectionHeader = "keep-alive",
            retryDelayMs = { attempt ->
                when (attempt) {
                    1 -> 300L
                    2 -> 600L
                    3 -> 1_000L
                    4 -> 2_000L
                    else -> 4_000L
                }
            },
            errorDetailMaxChars = null,
            isCancelled = { cancelled.get() },
            openInputStream = { block ->
                if (file.staged != null) {
                    FileInputStream(file.staged).use(block)
                } else {
                    val pfd = context.contentResolver.openFileDescriptor(file.item.uri, "r")
                        ?: throw IOException("Cannot reopen ${file.item.name}")
                    try {
                        FileInputStream(pfd.fileDescriptor).use(block)
                    } finally {
                        pfd.close()
                    }
                }
            },
            onBytesDelta = onBytesDelta,
            onConnectionOpened = { activeConnections.add(it) },
            onConnectionClosed = { activeConnections.remove(it) }
        )
    }

    private fun requestJson(
        url: String,
        method: String,
        body: String? = null,
        sessionKey: SecretKeySpec? = null,
        readTimeoutMs: Int = 15_000
    ): JSONObject = LobbyHttp.requestJson(url, method, body, sessionKey, readTimeoutMs)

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

                val benchmarkPeer = LobbyTransferFlow.verifyBenchmarkPeer(
                    identityJson = requestJson(targetDevice.baseUrl + LobbyApi.IDENTITY, "GET"),
                    fallbackDeviceId = targetDevice.deviceId ?: targetDevice.name,
                    findTrustedPeer = { LobbyIdentity.findTrustedPeer(context, it) }
                )
                val remoteId = benchmarkPeer.deviceId

                val sampleBytes = payloadFileUri?.let { uri ->
                    context.contentResolver.openInputStream(uri)?.let { input ->
                        LobbyBenchmarkFlow.readSampleBytes(input)
                    }
                }?.takeIf { it.isNotEmpty() }
                val payload = LobbyBenchmarkFlow.payload(sampleBytes, payloadSizeBytes)
                val measured = LobbyBenchmarkFlow.run(
                    tuning = tuningInput,
                    payload = payload,
                    isCancelled = { cancelled.get() },
                    sendChunk = { testId, fileCount, chunksPerFile, fileIndex, chunkIndex, customBytes ->
                        sendBenchmarkChunk(
                            targetDevice,
                            testId,
                            fileCount,
                            chunksPerFile,
                            fileIndex,
                            chunkIndex,
                            payload.sizeBytes,
                            localIdentity,
                            cancelled,
                            activeConnections,
                            customBytes
                        )
                    },
                    cleanup = { testId -> cleanupBenchmark(targetDevice, testId, localIdentity) },
                    onProgress = onProgress
                )
                val result = PairBenchmark(
                    remoteId,
                    if (loopbackMode || device == null) "loopback" else "send",
                    measured.bestMedianMBps,
                    measured.optimalConnections,
                    measured.optimalParallelFiles,
                    measured.chunkSizeMiB,
                    System.currentTimeMillis()
                )
                TransferPerformance.saveBenchmark(context, result)
                onFinished(result, LobbyBenchmarkFlow.completeMessage(measured.bestMedianMBps))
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
        LobbyBenchmarkTransport.sendChunk(
            baseUrl = device.baseUrl,
            deviceId = identity.deviceId,
            testId = testId,
            fileCount = fileCount,
            chunksPerFile = chunksPerFile,
            fileIndex = fileIndex,
            chunkIndex = chunkIndex,
            payloadSize = payloadSize,
            sign = { LobbyIdentity.sign(context, it) },
            cancelled = { cancelled.get() },
            activeConnections = activeConnections,
            customBytes = customBytes,
            cacheResponse = true,
            closeConnection = false,
            errorDetailLimit = null
        )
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
        LobbyBenchmarkTransport.cleanup(
            baseUrl = device.baseUrl,
            deviceId = identity.deviceId,
            testId = testId,
            sign = { LobbyIdentity.sign(context, it) },
            cacheResponse = true,
            closeConnection = false
        )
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
                instanceFollowRedirects = false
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
