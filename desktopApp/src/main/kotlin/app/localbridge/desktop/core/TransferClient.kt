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
import app.localbridge.shared.core.LobbyCrypto
import app.localbridge.shared.core.LobbyWire
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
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
    private val benchmarkStore: BenchmarkStore? = null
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
                val peer = TrustedPeerInfo(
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
        val tuning = transferTuning.normalized()
        var transferId: String? = null
        var completed = false
        var progressFiles = files.map { SendFileUi(it.name, it.length()) }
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
            val savedBenchmark = if (tuning.automaticBenchmark) benchmarkStore?.find(remoteId, "send") else null
            val maxWorkers = tuning.maxConnections.coerceIn(1, 24)
            val effectiveParallelFiles = minOf(
                tuning.maxParallelFiles,
                savedBenchmark?.optimalParallelFiles ?: tuning.maxParallelFiles
            ).coerceAtLeast(1)
            val effectiveConnectionsPerFile = if (savedBenchmark != null && tuning.adaptive) {
                minOf(
                    tuning.connectionsPerFile,
                    kotlin.math.ceil(
                        savedBenchmark.optimalConnections.toDouble() /
                            savedBenchmark.optimalParallelFiles.coerceAtLeast(1)
                    ).toInt()
                ).coerceAtLeast(1)
            } else {
                tuning.connectionsPerFile.coerceAtMost(maxWorkers).coerceAtLeast(1)
            }
            val effectiveMaxConnections = if (savedBenchmark != null && tuning.adaptive) {
                savedBenchmark.optimalConnections.coerceIn(1, maxWorkers)
            } else {
                maxWorkers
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
            val initialFiles = prepared.map { SendFileUi(name = it.name, size = it.size) }
            progressFiles = initialFiles
            val filesText = filesArrayJson(wireFiles)
            val senderName = deviceName.take(80)
            val chunkSize = tuning.chunkSizeMiB.toLong() * 1024L * 1024L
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
            val fileBytes = Array(prepared.size) { AtomicLong(0L) }
            val transferred = AtomicLong(0L)
            val abort = AtomicBoolean(false)
            val startedAt = System.nanoTime()
            val progressLock = Any()
            var lastPublishAt = 0L

            fun publish(statusText: String, paused: Boolean = false, force: Boolean = false) {
                synchronized(progressLock) {
                    val now = System.nanoTime()
                    if (!force && now - lastPublishAt < 90_000_000L) return
                    lastPublishAt = now
                    val doneBytes = transferred.get()
                    val elapsed = ((now - startedAt) / 1_000_000_000.0).coerceAtLeast(0.001)
                    val speed = if (paused) 0.0 else doneBytes / elapsed
                    val progressList = prepared.mapIndexed { index, info ->
                        SendFileUi(
                            name = info.name,
                            size = info.size,
                            transferredBytes = fileBytes[index].get()
                        )
                    }
                    progressFiles = progressList
                    val remaining = (totalBytes - doneBytes).coerceAtLeast(0L)
                    onProgress(
                        SendUiState(
                            deviceName = device.name,
                            status = statusText,
                            totalBytes = totalBytes,
                            transferredBytes = doneBytes,
                            speedBytesPerSecond = speed,
                            etaSeconds = if (speed > 0.0 && !paused) (remaining / speed).toLong() else null,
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
                    publish("Paused", paused = true, force = true)
                    Thread.sleep(150L)
                }
            }

            publish("Sending…", force = true)
            val pendingFiles = prepared.count { it.size > 0L }
            val filePool = Executors.newFixedThreadPool(
                minOf(effectiveParallelFiles, pendingFiles.coerceAtLeast(1)).coerceAtLeast(1)
            ) { runnable -> Thread(runnable, "LoBBY-send-file").apply { isDaemon = true } }
            val chunkPool = Executors.newFixedThreadPool(effectiveMaxConnections.coerceAtLeast(1)) { runnable ->
                Thread(runnable, "LoBBY-send-chunk").apply { isDaemon = true }
            }
            try {
                val futures = prepared.mapIndexedNotNull { fileIndex, meta ->
                    if (meta.size <= 0L) return@mapIndexedNotNull null
                    val task = Runnable {
                        if (abort.get()) return@Runnable
                        val chunkCount = (((meta.size - 1L) / chunkSize) + 1L).toInt()
                        val nextChunk = AtomicInteger(0)
                        val workers = minOf(effectiveConnectionsPerFile, chunkCount).coerceAtLeast(1)
                        val latch = CountDownLatch(workers)
                        val errors = ConcurrentLinkedQueue<Throwable>()
                        repeat(workers) {
                            chunkPool.execute {
                                try {
                                    while (!abort.get()) {
                                        val chunkIndex = nextChunk.getAndIncrement()
                                        if (chunkIndex >= chunkCount) break
                                        awaitResume()
                                        val offset = chunkIndex.toLong() * chunkSize
                                        val length = minOf(chunkSize, meta.size - offset)
                                        uploadChunk(
                                            device = device,
                                            transferId = newTransferId,
                                            file = files[fileIndex],
                                            fileIndex = fileIndex,
                                            chunkIndex = chunkIndex,
                                            offset = offset,
                                            length = length,
                                            sessionKey = sessionKey,
                                            bufferSize = tuning.bufferKiB * 1024,
                                            isCancelled = { abort.get() || isCancelled() }
                                        )
                                        fileBytes[fileIndex].addAndGet(length)
                                        transferred.addAndGet(length)
                                        if (!isPaused()) publish("Sending…")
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
            publish("Finalizing…", force = true)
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
                    files = progressFiles,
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
        files: List<SendFileUi>,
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
                    totalBytes = totalBytes,
                    files = files
                )
            )
            Thread.sleep(1_000L)
            val response = requestJson(device.baseUrl + LobbyApi.transfer(transferId), "GET")
            state = response.optString("status", "pending")
        }
        throw IOException("Receiver did not respond to the transfer request")
    }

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

                val remoteIdentity = requestJson(targetDevice.baseUrl + LobbyApi.IDENTITY, "GET")
                val remoteId = remoteIdentity.optString("deviceId", targetDevice.deviceId ?: targetDevice.name)
                val remotePublicKey = remoteIdentity.getString("publicKey")
                if (IdentityStore.deviceId(remotePublicKey) != remoteId) {
                    throw IOException("Benchmark peer identity is invalid")
                }
                if (!useLoopback && targetDevice.deviceId != null && targetDevice.deviceId != remoteId) {
                    throw IOException("Benchmark peer identity changed")
                }
                val trusted = identityStore.findPeer(remoteId)
                    ?: throw IOException("Pair with this device before benchmarking")
                if (trusted.publicKey != remotePublicKey) throw IOException("Trusted identity mismatch")

                val sampleBytes: ByteArray? = payloadFile
                    ?.takeIf { it.isFile && it.canRead() }
                    ?.inputStream()
                    ?.use { input ->
                        val buffer = ByteArrayOutputStream()
                        val chunk = ByteArray(256 * 1024)
                        val maxCap = 16 * 1024 * 1024
                        while (buffer.size() < maxCap) {
                            val read = input.read(chunk, 0, minOf(chunk.size, maxCap - buffer.size()))
                            if (read <= 0) break
                            buffer.write(chunk, 0, read)
                        }
                        buffer.toByteArray()
                    }
                    ?.takeIf { it.isNotEmpty() }

                val payloadSize = when {
                    sampleBytes != null -> sampleBytes.size.coerceIn(64 * 1024, 16 * 1024 * 1024)
                    else -> payloadSizeBytes.coerceIn(64 * 1024, 16 * 1024 * 1024)
                }
                val fixedPayload = if (sampleBytes != null && sampleBytes.size < payloadSize) {
                    ByteArray(payloadSize) { index -> sampleBytes[index % sampleBytes.size] }
                } else sampleBytes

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
                        onProgress(
                            String.format(
                                Locale.ROOT,
                                "Testing %d file(s) × %d chunk connection(s) (%d KiB) · run %d/3…",
                                parallelFiles,
                                perFile,
                                payloadSize / 1024,
                                round + 1
                            )
                        )
                        val testId = UUID.randomUUID().toString().replace("-", "")
                        val pool = Executors.newFixedThreadPool(workers) { runnable ->
                            Thread(runnable, "LoBBY-benchmark-worker").apply { isDaemon = true }
                        }
                        var measuredSeconds: Double? = null
                        try {
                            val start = System.nanoTime()
                            val tasks = (0 until parallelFiles).flatMap { fileIndex ->
                                (0 until perFile).map { chunkIndex ->
                                    pool.submit {
                                        sendBenchmarkChunk(
                                            device = targetDevice,
                                            testId = testId,
                                            fileCount = parallelFiles,
                                            chunksPerFile = perFile,
                                            fileIndex = fileIndex,
                                            chunkIndex = chunkIndex,
                                            payloadSize = payloadSize,
                                            identity = localIdentity,
                                            cancelled = cancelled,
                                            activeConnections = activeConnections,
                                            customBytes = fixedPayload
                                        )
                                    }
                                }
                            }
                            tasks.forEach { future ->
                                try {
                                    future.get()
                                } catch (error: ExecutionException) {
                                    throw (error.cause as? Exception)
                                        ?: IOException(error.message ?: "Benchmark run failed")
                                }
                            }
                            measuredSeconds = ((System.nanoTime() - start) / 1_000_000_000.0).coerceAtLeast(0.001)
                        } finally {
                            pool.shutdownNow()
                            try {
                                pool.awaitTermination(10, TimeUnit.SECONDS)
                            } catch (_: InterruptedException) {
                                Thread.currentThread().interrupt()
                            }
                            cleanupBenchmark(targetDevice, testId, localIdentity)
                        }
                        if (cancelled.get()) throw InterruptedException("Benchmark cancelled")
                        val seconds = measuredSeconds ?: throw IOException("Benchmark run did not complete")
                        val medianSample = workers.toDouble() * payloadSize / seconds / 1_000_000.0
                        measurements += medianSample
                    }
                    val median = measurements.sorted()[measurements.size / 2]
                    onProgress(
                        String.format(
                            Locale.ROOT,
                            "%d connections (%d files × %d chunks/file): median %.1f MB/s",
                            workers,
                            parallelFiles,
                            perFile,
                            median
                        )
                    )
                    if (median > bestMedian) {
                        bestMedian = median
                        best = parallelFiles to perFile
                    }
                }
                if (cancelled.get()) throw InterruptedException("Benchmark cancelled")
                val benchmark = PairBenchmark(
                    peerId = remoteId,
                    direction = if (useLoopback) "loopback" else "send",
                    bestMedianMBps = bestMedian,
                    optimalConnections = best.first * best.second,
                    optimalParallelFiles = best.first,
                    chunkSizeMiB = (payloadSize / (1024 * 1024)).coerceAtLeast(1),
                    testedAt = System.currentTimeMillis()
                )
                benchmarkStore?.save(benchmark)
                result = benchmark
                message = String.format(
                    Locale.ROOT,
                    "Benchmark complete · best measured median %.1f MB/s",
                    bestMedian
                )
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
        if (cancelled.get()) throw InterruptedException("Benchmark cancelled")
        val timestamp = System.currentTimeMillis()
        val nonce = UUID.randomUUID().toString().replace("-", "")
        val canonical = "BENCH|${identity.deviceId}|$timestamp|$nonce|$testId|$fileCount|$chunksPerFile|$fileIndex|$chunkIndex|$payloadSize"
        val signature = identityStore.sign(canonical.toByteArray(Charsets.UTF_8))
        val path = LobbyApi.benchmarkChunk(testId, fileCount, chunksPerFile, fileIndex, chunkIndex)
        val connection = (URL(device.baseUrl + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            doOutput = true
            useCaches = false
            connectTimeout = 15_000
            readTimeout = 60_000
            setFixedLengthStreamingMode(payloadSize)
            setRequestProperty("Content-Type", "application/octet-stream")
            setRequestProperty("Connection", "close")
            setRequestProperty("X-LoBBY-Benchmark", "${identity.deviceId}:$timestamp:$nonce:$signature")
        }
        val data = customBytes
            ?: ByteArray(256 * 1024) { ((it * 31 + fileIndex * 7 + chunkIndex) and 0xff).toByte() }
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
                val detail = runCatching {
                    connection.errorStream?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
                throw IOException(
                    "Benchmark request failed: HTTP $code" +
                        (detail?.takeIf { it.isNotBlank() }?.let { ": ${it.take(300)}" } ?: "")
                )
            }
            connection.inputStream.close()
        } finally {
            activeConnections.remove(connection)
            connection.disconnect()
        }
    }

    private fun cleanupBenchmark(
        device: DiscoveredDevice,
        testId: String,
        identity: DeviceIdentity
    ) {
        val timestamp = System.currentTimeMillis()
        val nonce = UUID.randomUUID().toString().replace("-", "")
        val canonical = "BENCH-CLEAN|${identity.deviceId}|$timestamp|$nonce|$testId"
        val signature = identityStore.sign(canonical.toByteArray(Charsets.UTF_8))
        val connection = (URL(device.baseUrl + LobbyApi.benchmark(testId)).openConnection() as HttpURLConnection).apply {
            requestMethod = "DELETE"
            useCaches = false
            connectTimeout = 5_000
            readTimeout = 5_000
            setRequestProperty("Connection", "close")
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

    private fun uploadChunk(
        device: DiscoveredDevice,
        transferId: String,
        file: File,
        fileIndex: Int,
        chunkIndex: Int,
        offset: Long,
        length: Long,
        sessionKey: SecretKeySpec,
        bufferSize: Int,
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
                                bufferSize = bufferSize,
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

    private fun cancelRemote(device: DiscoveredDevice, transferId: String, local: DeviceIdentity) {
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
