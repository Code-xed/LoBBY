package app.localbridge.desktop.core

import app.localbridge.shared.DeviceIdentity
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.PairBenchmark
import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.TransferFileInfo
import app.localbridge.shared.TransferProfile
import app.localbridge.shared.TransferTuning
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.core.LobbyApi
import app.localbridge.shared.core.LobbyBenchmarkFlow
import app.localbridge.shared.core.LobbyBenchmarkTransport
import app.localbridge.shared.core.LobbyCrypto
import app.localbridge.shared.core.LobbyHttp
import app.localbridge.shared.core.LobbyOutgoingRecovery
import app.localbridge.shared.core.LobbyOutgoingStore
import app.localbridge.shared.core.LobbyPairingFlow
import app.localbridge.shared.core.LobbySessionCheckpoint
import app.localbridge.shared.core.LobbyTransferFlow
import app.localbridge.shared.core.LobbyTransferProtocol
import app.localbridge.shared.core.LobbyWire
import app.localbridge.shared.core.OutgoingCheckpoint
import app.localbridge.shared.core.OutgoingFileCheckpoint
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.spec.SecretKeySpec

class BenchmarkOperation internal constructor(
    private val cancelled: AtomicBoolean,
    private val worker: Thread,
    private val cancelAction: () -> Unit
) {
    fun cancel() {
        cancelled.set(true)
        runCatching { cancelAction() }
        worker.interrupt()
    }
}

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
    private val avatarColorId: String = ProfileAvatarColorPreset.ACCENT.id,
    private val transferTuning: TransferTuning = TransferTuning.preset(TransferProfile.BALANCED),
    private val benchmarkStore: BenchmarkStore? = null,
    private val outgoingStore: LobbyOutgoingStore? = null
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
    ): TrustedPeerInfo {
        val local = identityStore.identity()
        val nonce = UUID.randomUUID().toString().replace("-", "")
        val paired = LobbyPairingFlow.requestPairing(
            fallbackPeerName = device.name,
            localIdentity = local,
            senderName = deviceName.take(80),
            avatarId = ProfileAvatarPreset.fromId(avatarId).id,
            avatarColorId = ProfileAvatarColorPreset.fromId(avatarColorId).id,
            nonce = nonce,
            sign = identityStore::sign,
            sendRequest = { body -> requestJson(device.baseUrl + LobbyApi.PAIR_REQUEST, "POST", body) },
            fetchStatus = { requestJson(device.baseUrl + LobbyApi.pairStatus(nonce), "GET") },
            isCancelled = cancelled,
            onStarted = { onCode(PairCodeUi(it.name, it.code)) }
        )
        val peer = TrustedPeerInfo(
            deviceId = paired.deviceId,
            name = paired.name,
            publicKey = paired.publicKey,
            addedAt = System.currentTimeMillis(),
            avatarId = paired.avatarId,
            avatarColorId = paired.avatarColorId
        )
        identityStore.trust(peer)
        return peer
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
        val tuning = transferTuning.normalized()
        var transferId: String? = null
        var completed = false
        var progressFiles = files.map { SendFileUi(it.name, it.length()) }
        try {
            onProgress(SendUiState(device.name, "Checking device…"))

            val verified = LobbyTransferFlow.verifySendPeer(
                identityJson = requestJson(device.baseUrl + LobbyApi.IDENTITY, "GET"),
                discoveredDeviceId = device.deviceId,
                findTrustedPeer = identityStore::findPeer
            )
            val remoteId = verified.deviceId
            val remoteKey = verified.publicKey
            val savedBenchmark = if (tuning.automaticBenchmark) benchmarkStore?.find(remoteId, "send") else null
            val schedule = LobbyTransferFlow.sendSchedule(tuning, savedBenchmark)
            val effectiveParallelFiles = schedule.parallelFiles
            val effectiveConnectionsPerFile = schedule.connectionsPerFile
            val effectiveMaxConnections = schedule.benchmarkConnections ?: schedule.maxWorkers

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
            val initialFiles = prepared.map { SendFileUi(name = it.name, size = it.size) }
            progressFiles = initialFiles
            val senderName = deviceName.take(80)
            val chunkSize = tuning.chunkSizeMiB.toLong() * 1024L * 1024L
            val newTransferId = UUID.randomUUID().toString().replace("-", "")
            transferId = newTransferId
            val timestamp = System.currentTimeMillis()
            val outgoing = LobbyTransferProtocol.createRequest(
                transferId = newTransferId,
                timestamp = timestamp,
                senderId = local.deviceId,
                senderPublicKey = local.publicKey,
                senderName = senderName,
                chunkSize = chunkSize,
                files = wireFiles,
                sign = identityStore::sign
            )
            val senderEphemeral = outgoing.ephemeralKey
            var activeCheckpoint = OutgoingCheckpoint(
                transferId = newTransferId,
                baseUrl = device.baseUrl,
                receiverDeviceId = remoteId,
                receiverName = device.name,
                receiverPublicKey = remoteKey,
                chunkSize = chunkSize,
                sessionKeyBase64 = "",
                totalBytes = totalBytes,
                files = prepared.mapIndexed { index, info ->
                    OutgoingFileCheckpoint(
                        name = info.name,
                        size = info.size,
                        mimeType = info.mimeType,
                        sourceRef = files[index].absolutePath
                    )
                },
                createdAt = timestamp,
                updatedAt = System.currentTimeMillis(),
                pendingPrivateKeyBase64 = LobbyCrypto.encodePrivateKey(senderEphemeral.private)
            )
            outgoingStore?.save(activeCheckpoint)
            val created = requestJson(device.baseUrl + LobbyApi.TRANSFER_REQUEST, "POST", outgoing.requestJson)
            onProgress(
                SendUiState(
                    deviceName = device.name,
                    status = "Waiting for approval…",
                    totalBytes = totalBytes,
                    files = initialFiles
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
                files = initialFiles,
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
            activeCheckpoint = LobbyOutgoingRecovery.withSessionKey(activeCheckpoint, sessionKey)
                .copy(updatedAt = System.currentTimeMillis())
            outgoingStore?.save(activeCheckpoint)
            val savedCheckpoint = activeCheckpoint
            val outcome = uploadChunksAndComplete(
                baseUrl = device.baseUrl,
                deviceName = device.name,
                transferId = newTransferId,
                files = files,
                prepared = prepared,
                totalBytes = totalBytes,
                chunkSize = chunkSize,
                sessionKey = sessionKey,
                bufferSize = tuning.bufferKiB * 1024,
                effectiveParallelFiles = effectiveParallelFiles,
                effectiveConnectionsPerFile = effectiveConnectionsPerFile,
                effectiveMaxConnections = effectiveMaxConnections,
                initialCompleted = emptyMap(),
                onProgress = { state ->
                    progressFiles = state.files
                    onProgress(state)
                },
                isPaused = isPaused,
                isCancelled = isCancelled,
                onPauseChanged = { paused ->
                    activeCheckpoint = savedCheckpoint.copy(
                        paused = paused,
                        updatedAt = System.currentTimeMillis()
                    )
                    outgoingStore?.save(activeCheckpoint)
                    notifyRemotePaused(activeCheckpoint.baseUrl, newTransferId, sessionKey, paused)
                }
            )
            completed = true
            outgoingStore?.remove(newTransferId)
            return outcome
        } catch (error: Exception) {
            if (!completed && transferId != null) {
                val explicitCancel = error is InterruptedException || isCancelled()
                if (explicitCancel || outgoingStore == null) {
                    runCatching { cancelRemote(device, transferId!!, local) }
                    outgoingStore?.remove(transferId!!)
                }
            }
            val message = if (error is InterruptedException || isCancelled()) "Transfer cancelled"
            else error.message ?: "Transfer failed"
            onProgress(
                SendUiState(
                    deviceName = device.name,
                    status = message,
                    files = progressFiles,
                    finished = true,
                    error = message
                )
            )
            throw error
        }
    }

    /**
     * Resumes a previously accepted outgoing transfer from a persisted
     * [OutgoingCheckpoint], skipping any chunks the receiver already holds.
     */
    fun resume(
        checkpoint: OutgoingCheckpoint,
        onProgress: (SendUiState) -> Unit,
        isPaused: () -> Boolean,
        isCancelled: () -> Boolean,
        resolveDevice: () -> DiscoveredDevice? = { null }
    ): SendOutcome {
        val local = identityStore.identity()
        val tuning = transferTuning.normalized()
        val files = checkpoint.files.map { File(it.sourceRef) }
        files.forEachIndexed { index, file ->
            val expected = checkpoint.files[index].size
            if (!file.isFile || file.length() != expected) {
                outgoingStore?.remove(checkpoint.transferId)
                throw IOException("Source file changed or missing: ${file.name}")
            }
        }
        val prepared = checkpoint.files.map {
            TransferFileInfo(name = it.name, size = it.size, mimeType = it.mimeType)
        }
        var progressFiles = prepared.map { SendFileUi(it.name, it.size) }
        var completed = false
        var activeBaseUrl = checkpoint.baseUrl
        try {
            onProgress(SendUiState(checkpoint.receiverName, "Checking remote progress…", totalBytes = checkpoint.totalBytes))
            val discovered = resolveDevice()?.takeIf {
                it.deviceId == null || it.deviceId == checkpoint.receiverDeviceId
            }
            val candidates = listOfNotNull(discovered?.baseUrl, checkpoint.baseUrl).distinct()
            var statusJson: JSONObject? = null
            var lastError: Exception? = null
            for (candidate in candidates) {
                try {
                    val response = requestJson(candidate + LobbyApi.transfer(checkpoint.transferId), "GET")
                    LobbyOutgoingRecovery.verifyReceiver(checkpoint, response, local.deviceId)
                    activeBaseUrl = candidate
                    statusJson = response
                    break
                } catch (error: Exception) {
                    lastError = error
                }
            }
            val resolvedStatus = statusJson ?: throw lastError ?: IOException("Receiver is unreachable")
            val remoteStatus = resolvedStatus.optString("status", "")
            if (remoteStatus == "completed") {
                outgoingStore?.remove(checkpoint.transferId)
                onProgress(
                    SendUiState(
                        deviceName = checkpoint.receiverName,
                        status = "Transfer complete",
                        totalBytes = checkpoint.totalBytes,
                        transferredBytes = checkpoint.totalBytes,
                        currentFile = prepared.lastOrNull()?.name.orEmpty(),
                        finished = true
                    )
                )
                return SendOutcome(checkpoint.transferId, files, checkpoint.totalBytes)
            }
            if (!LobbySessionCheckpoint.isActiveOrPausedState(remoteStatus)) {
                outgoingStore?.remove(checkpoint.transferId)
                throw IOException("Receiver transfer is no longer resumable ($remoteStatus)")
            }
            val acceptedStatus = if (remoteStatus == "pending") {
                LobbyTransferFlow.awaitAcceptance(
                    transferId = checkpoint.transferId,
                    initialState = remoteStatus,
                    expectedReceiverId = checkpoint.receiverDeviceId,
                    senderId = local.deviceId,
                    trustedReceiverKey = checkpoint.receiverPublicKey,
                    fetchTransferStatus = { requestJson(activeBaseUrl + LobbyApi.transfer(checkpoint.transferId), "GET") },
                    isCancelled = isCancelled,
                    onWaiting = {
                        onProgress(
                            SendUiState(
                                deviceName = checkpoint.receiverName,
                                status = "Waiting for approval…",
                                totalBytes = checkpoint.totalBytes,
                                files = progressFiles
                            )
                        )
                    }
                )
            } else {
                resolvedStatus
            }
            val remoteCompleted = LobbySessionCheckpoint.parseCompletedChunks(acceptedStatus)
            val savedBenchmark = if (tuning.automaticBenchmark) benchmarkStore?.find(checkpoint.receiverDeviceId, "send") else null
            val schedule = LobbyTransferFlow.sendSchedule(tuning, savedBenchmark)
            val sessionKey = LobbyOutgoingRecovery.resolveSessionKey(checkpoint, acceptedStatus, local.deviceId)
            var activeCheckpoint = LobbyOutgoingRecovery.withSessionKey(checkpoint, sessionKey).copy(
                baseUrl = activeBaseUrl,
                updatedAt = System.currentTimeMillis(),
                paused = false
            )
            outgoingStore?.save(activeCheckpoint)
            LobbyTransferFlow.setRemotePaused(activeBaseUrl, checkpoint.transferId, sessionKey, false)
            val savedCheckpoint = activeCheckpoint
            val outcome = uploadChunksAndComplete(
                baseUrl = activeBaseUrl,
                deviceName = checkpoint.receiverName,
                transferId = checkpoint.transferId,
                files = files,
                prepared = prepared,
                totalBytes = checkpoint.totalBytes,
                chunkSize = checkpoint.chunkSize,
                sessionKey = sessionKey,
                bufferSize = tuning.bufferKiB * 1024,
                effectiveParallelFiles = schedule.parallelFiles,
                effectiveConnectionsPerFile = schedule.connectionsPerFile,
                effectiveMaxConnections = schedule.benchmarkConnections ?: schedule.maxWorkers,
                initialCompleted = remoteCompleted,
                onProgress = { state ->
                    progressFiles = state.files
                    onProgress(state)
                },
                isPaused = isPaused,
                isCancelled = isCancelled,
                onPauseChanged = { paused ->
                    activeCheckpoint = savedCheckpoint.copy(
                        paused = paused,
                        updatedAt = System.currentTimeMillis()
                    )
                    outgoingStore?.save(activeCheckpoint)
                    notifyRemotePaused(activeBaseUrl, checkpoint.transferId, sessionKey, paused)
                }
            )
            completed = true
            outgoingStore?.remove(checkpoint.transferId)
            return outcome
        } catch (error: Exception) {
            if (!completed && (error is InterruptedException || isCancelled())) {
                runCatching {
                    val uri = runCatching { java.net.URI(activeBaseUrl) }.getOrNull()
                    cancelRemote(
                        DiscoveredDevice(
                            name = checkpoint.receiverName,
                            host = uri?.host ?: "127.0.0.1",
                            port = uri?.port?.takeIf { it > 0 } ?: 0,
                            sharePath = "/files",
                            deviceId = checkpoint.receiverDeviceId
                        ),
                        checkpoint.transferId,
                        local
                    )
                }
                outgoingStore?.remove(checkpoint.transferId)
            }
            val message = if (error is InterruptedException || isCancelled()) "Transfer cancelled"
            else error.message ?: "Resume failed"
            onProgress(
                SendUiState(
                    deviceName = checkpoint.receiverName,
                    status = message,
                    files = progressFiles,
                    finished = true,
                    error = message
                )
            )
            throw error
        }
    }

    private fun notifyRemotePaused(
        baseUrl: String,
        transferId: String,
        sessionKey: SecretKeySpec,
        paused: Boolean
    ) {
        Thread({
            runCatching { LobbyTransferFlow.setRemotePaused(baseUrl, transferId, sessionKey, paused) }
        }, "LoBBY-pause-notify").apply {
            isDaemon = true
            start()
        }
    }

    private fun uploadChunksAndComplete(
        baseUrl: String,
        deviceName: String,
        transferId: String,
        files: List<File>,
        prepared: List<TransferFileInfo>,
        totalBytes: Long,
        chunkSize: Long,
        sessionKey: SecretKeySpec,
        bufferSize: Int,
        effectiveParallelFiles: Int,
        effectiveConnectionsPerFile: Int,
        effectiveMaxConnections: Int,
        initialCompleted: Map<Int, Set<Int>>,
        onProgress: (SendUiState) -> Unit,
        isPaused: () -> Boolean,
        isCancelled: () -> Boolean,
        onPauseChanged: (Boolean) -> Unit = {}
    ): SendOutcome {
        val fileBytes = Array(prepared.size) { index ->
            val done = LobbyWire.receivedBytesForChunks(
                initialCompleted[index].orEmpty(),
                chunkSize,
                prepared[index].size
            )
            AtomicLong(done)
        }
        val initialTotalDone = fileBytes.sumOf { it.get() }
        val transferred = AtomicLong(initialTotalDone)
        val abort = AtomicBoolean(false)
        val pauseReported = AtomicBoolean(false)
        val startedAt = System.nanoTime()
        val progressLock = Any()
        var lastPublishAt = 0L

        fun reportPause(paused: Boolean) {
            if (if (paused) pauseReported.compareAndSet(false, true) else pauseReported.compareAndSet(true, false)) {
                onPauseChanged(paused)
            }
        }

        fun publish(statusText: String, paused: Boolean = false, force: Boolean = false) {
            synchronized(progressLock) {
                val now = System.nanoTime()
                if (!force && now - lastPublishAt < 90_000_000L) return
                lastPublishAt = now
                val doneBytes = transferred.get()
                val elapsed = ((now - startedAt) / 1_000_000_000.0).coerceAtLeast(0.001)
                val speed = if (paused) 0.0 else (doneBytes - initialTotalDone).coerceAtLeast(0L) / elapsed
                val progressList = prepared.mapIndexed { index, info ->
                    SendFileUi(
                        name = info.name,
                        size = info.size,
                        transferredBytes = fileBytes[index].get()
                    )
                }
                onProgress(
                    SendUiState(
                        deviceName = deviceName,
                        status = statusText,
                        totalBytes = totalBytes,
                        transferredBytes = doneBytes,
                        speedBytesPerSecond = speed,
                        etaSeconds = LobbyWire.transferEtaSeconds(totalBytes, doneBytes, speed),
                        currentFile = progressList.firstOrNull { !it.done }?.name
                            ?: progressList.lastOrNull()?.name.orEmpty(),
                        files = progressList,
                        paused = paused
                    )
                )
            }
        }

        fun awaitResume() {
            while (isPaused()) {
                if (abort.get() || isCancelled()) throw InterruptedException("Transfer cancelled")
                reportPause(true)
                publish("Paused", paused = true, force = true)
                Thread.sleep(150L)
            }
            reportPause(false)
        }

        publish("Sending…", force = true)
        val missingByFile = prepared.mapIndexed { index, meta ->
            LobbySessionCheckpoint.missingChunkIndices(
                fileSize = meta.size,
                chunkSize = chunkSize,
                completedChunks = initialCompleted[index].orEmpty()
            )
        }
        val pendingFiles = missingByFile.count { it.isNotEmpty() }
        if (pendingFiles > 0) {
            val filePool = Executors.newFixedThreadPool(
                minOf(effectiveParallelFiles, pendingFiles).coerceAtLeast(1)
            ) { runnable -> Thread(runnable, "LoBBY-send-file").apply { isDaemon = true } }
            val chunkPool = Executors.newFixedThreadPool(effectiveMaxConnections.coerceAtLeast(1)) { runnable ->
                Thread(runnable, "LoBBY-send-chunk").apply { isDaemon = true }
            }
            try {
                val futures = prepared.mapIndexedNotNull { fileIndex, meta ->
                    val missing = missingByFile[fileIndex]
                    if (missing.isEmpty()) return@mapIndexedNotNull null
                    val task = Runnable {
                        if (abort.get()) return@Runnable
                        val nextPosition = AtomicInteger(0)
                        val workers = minOf(effectiveConnectionsPerFile, missing.size).coerceAtLeast(1)
                        val latch = CountDownLatch(workers)
                        val errors = ConcurrentLinkedQueue<Throwable>()
                        repeat(workers) {
                            chunkPool.execute {
                                try {
                                    while (!abort.get()) {
                                        val pos = nextPosition.getAndIncrement()
                                        if (pos >= missing.size) break
                                        val chunkIndex = missing[pos]
                                        awaitResume()
                                        val range = LobbyWire.chunkRange(meta.size, chunkSize, chunkIndex) ?: break
                                        val offset = range.offset
                                        val length = range.length
                                        LobbyTransferFlow.uploadChunk(
                                            baseUrl = baseUrl,
                                            transferId = transferId,
                                            fileIndex = fileIndex,
                                            chunkIndex = chunkIndex,
                                            offset = offset,
                                            length = length,
                                            sessionKey = sessionKey,
                                            bufferSize = bufferSize,
                                            maxAttempts = 6,
                                            connectionHeader = "keep-alive",
                                            isCancelled = { abort.get() || isCancelled() },
                                            openInputStream = { block -> FileInputStream(files[fileIndex]).use(block) },
                                            onReceiverPaused = {
                                                reportPause(true)
                                                publish("Paused by receiver…", paused = true)
                                            }
                                        )
                                        fileBytes[fileIndex].addAndGet(length)
                                        transferred.addAndGet(length)
                                        if (!isPaused()) {
                                            reportPause(false)
                                            publish("Sending…")
                                        }
                                    }
                                } catch (error: Throwable) {
                                    errors.add(error)
                                    abort.set(true)
                                } finally {
                                    latch.countDown()
                                }
                            }
                        }
                        latch.await()
                        errors.peek()?.let { throw it }
                    }
                    filePool.submit(task)
                }
                futures.forEach { future ->
                    try {
                        future.get()
                    } catch (error: ExecutionException) {
                        throw error.cause ?: error
                    }
                }
            } finally {
                filePool.shutdownNow()
                chunkPool.shutdownNow()
            }
        }
        awaitResume()
        if (abort.get() || isCancelled()) throw InterruptedException("Transfer cancelled")
        publish("Finalizing…", force = true)
        LobbyTransferFlow.completeTransfer(
            baseUrl = baseUrl,
            transferId = transferId,
            sessionKey = sessionKey,
            isCancelled = { abort.get() || isCancelled() }
        )
        onProgress(
            SendUiState(
                deviceName = deviceName,
                status = "Transfer complete",
                totalBytes = totalBytes,
                transferredBytes = totalBytes,
                currentFile = prepared.lastOrNull()?.name.orEmpty(),
                finished = true
            )
        )
        return SendOutcome(transferId, files, totalBytes)
    }

    private fun awaitAcceptance(
        device: DiscoveredDevice,
        transferId: String,
        initialState: String,
        expectedReceiverId: String,
        senderId: String,
        trustedReceiverKey: String,
        totalBytes: Long,
        files: List<SendFileUi>,
        onProgress: (SendUiState) -> Unit,
        isCancelled: () -> Boolean
    ): JSONObject = LobbyTransferFlow.awaitAcceptance(
        transferId = transferId,
        initialState = initialState,
        expectedReceiverId = expectedReceiverId,
        senderId = senderId,
        trustedReceiverKey = trustedReceiverKey,
        fetchTransferStatus = { requestJson(device.baseUrl + LobbyApi.transfer(transferId), "GET") },
        isCancelled = isCancelled,
        onWaiting = {
            onProgress(
                SendUiState(
                    deviceName = device.name,
                    status = "Waiting for approval…",
                    totalBytes = totalBytes,
                    files = files
                )
            )
        }
    )

    fun runBenchmark(
        device: DiscoveredDevice?,
        tuningInput: TransferTuning,
        payloadSizeBytes: Int = 4 * 1024 * 1024,
        payloadFile: File? = null,
        loopbackMode: Boolean = false,
        onProgress: (String) -> Unit,
        onFinished: (PairBenchmark?, String) -> Unit
    ): BenchmarkOperation {
        val cancelled = AtomicBoolean(false)
        val activeConnections = ConcurrentHashMap.newKeySet<HttpURLConnection>()
        val useLoopback = loopbackMode || device == null
        val worker = Thread({
            var loopbackServer: TransferServer? = null
            var loopbackDir: File? = null
            var loopbackIdentity: DeviceIdentity? = null
            var forgetLoopbackTrust = false
            var result: PairBenchmark? = null
            var message = "Benchmark failed"
            try {
                val localIdentity = identityStore.identity()
                loopbackIdentity = localIdentity
                val wasAlreadyTrusted = identityStore.findPeer(localIdentity.deviceId) != null
                val targetDevice = if (useLoopback) {
                    val dir = File(
                        System.getProperty("java.io.tmpdir") ?: ".",
                        "lobby-bench-loopback-${UUID.randomUUID().toString().replace("-", "")}"
                    )
                    loopbackDir = dir
                    val downloadDir = File(dir, "downloads").apply { mkdirs() }
                    val server = TransferServer(
                        identityStore = identityStore,
                        downloadDir = downloadDir,
                        deviceName = "LOBBY-Loopback",
                        historyStore = HistoryStore(File(dir, "receiver-data")),
                        port = 0,
                        autoAcceptTrusted = true,
                        benchmarkRoot = File(dir, "benchmark-staging")
                    )
                    loopbackServer = server
                    val port = server.start(0)
                    if (!wasAlreadyTrusted) {
                        forgetLoopbackTrust = true
                        identityStore.trust(
                            TrustedPeerInfo(
                                deviceId = localIdentity.deviceId,
                                name = "LOBBY-Loopback",
                                publicKey = localIdentity.publicKey,
                                addedAt = System.currentTimeMillis()
                            )
                        )
                    }
                    DiscoveredDevice(
                        name = "LOBBY-Loopback",
                        host = "127.0.0.1",
                        port = port,
                        sharePath = "/files",
                        deviceId = localIdentity.deviceId
                    )
                } else {
                    device!!
                }

                val benchmarkPeer = LobbyTransferFlow.verifyBenchmarkPeer(
                    identityJson = requestJson(targetDevice.baseUrl + LobbyApi.IDENTITY, "GET"),
                    fallbackDeviceId = targetDevice.deviceId ?: targetDevice.name,
                    discoveredDeviceId = targetDevice.deviceId,
                    checkDiscoveredDeviceId = !useLoopback,
                    findTrustedPeer = identityStore::findPeer
                )
                val remoteId = benchmarkPeer.deviceId

                val sampleBytes = payloadFile
                    ?.takeIf { it.isFile && it.canRead() }
                    ?.inputStream()
                    ?.let { LobbyBenchmarkFlow.readSampleBytes(it) }
                    ?.takeIf { it.isNotEmpty() }
                val payload = LobbyBenchmarkFlow.payload(sampleBytes, payloadSizeBytes)
                val measured = LobbyBenchmarkFlow.run(
                    tuning = tuningInput,
                    payload = payload,
                    isCancelled = { cancelled.get() },
                    sendChunk = { testId, fileCount, chunksPerFile, fileIndex, chunkIndex, customBytes ->
                        sendBenchmarkChunk(
                            device = targetDevice,
                            testId = testId,
                            fileCount = fileCount,
                            chunksPerFile = chunksPerFile,
                            fileIndex = fileIndex,
                            chunkIndex = chunkIndex,
                            payloadSize = payload.sizeBytes,
                            identity = localIdentity,
                            cancelled = cancelled,
                            activeConnections = activeConnections,
                            customBytes = customBytes
                        )
                    },
                    cleanup = { testId -> cleanupBenchmark(targetDevice, testId, localIdentity) },
                    onProgress = onProgress
                )
                val benchmark = PairBenchmark(
                    peerId = remoteId,
                    direction = if (useLoopback) "loopback" else "send",
                    bestMedianMBps = measured.bestMedianMBps,
                    optimalConnections = measured.optimalConnections,
                    optimalParallelFiles = measured.optimalParallelFiles,
                    chunkSizeMiB = measured.chunkSizeMiB,
                    testedAt = System.currentTimeMillis()
                )
                benchmarkStore?.save(benchmark)
                result = benchmark
                message = LobbyBenchmarkFlow.completeMessage(measured.bestMedianMBps)
            } catch (error: Exception) {
                result = null
                message = if (cancelled.get()) {
                    "Benchmark cancelled"
                } else {
                    error.message ?: "Benchmark failed"
                }
            } finally {
                runCatching { loopbackServer?.stop() }
                runCatching { loopbackDir?.deleteRecursively() }
                // Remove loopback self-trust (and staging) before reporting completion so
                // callers and tests observe clean identity state.
                if (useLoopback && forgetLoopbackTrust) {
                    runCatching { loopbackIdentity?.let { identityStore.forget(it.deviceId) } }
                }
            }
            onFinished(result, message)
        }, "LoBBY-Benchmark").apply {
            isDaemon = true
            start()
        }
        return BenchmarkOperation(cancelled, worker) {
            activeConnections.toList().forEach { connection ->
                runCatching { connection.disconnect() }
            }
        }
    }

    private fun sendBenchmarkChunk(
        device: DiscoveredDevice,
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
            sign = identityStore::sign,
            cancelled = { cancelled.get() },
            activeConnections = activeConnections,
            customBytes = customBytes,
            cacheResponse = false,
            closeConnection = false,
            errorDetailLimit = 300
        )
    }

    private fun cleanupBenchmark(
        device: DiscoveredDevice,
        testId: String,
        identity: DeviceIdentity
    ) {
        LobbyBenchmarkTransport.cleanup(
            baseUrl = device.baseUrl,
            deviceId = identity.deviceId,
            testId = testId,
            sign = identityStore::sign,
            cacheResponse = false,
            closeConnection = true
        )
    }

    private fun cancelRemote(device: DiscoveredDevice, transferId: String, local: DeviceIdentity) {
        val timestamp = System.currentTimeMillis()
        val body = LobbyTransferProtocol.cancellationRequestJson(
            transferId = transferId,
            senderId = local.deviceId,
            timestamp = timestamp,
            sign = identityStore::sign
        )
        requestJson(device.baseUrl + LobbyApi.transferCancel(transferId), "POST", body)
    }

    private fun requestJson(
        url: String,
        method: String,
        body: String? = null,
        sessionKey: SecretKeySpec? = null,
        readTimeoutMs: Int = 15_000
    ): JSONObject = LobbyHttp.requestJson(url, method, body, sessionKey, readTimeoutMs)
}
