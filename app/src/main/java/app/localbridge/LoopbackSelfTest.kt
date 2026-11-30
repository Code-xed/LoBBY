package app.localbridge

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * In-app loopback self-test that exercises the native-to-native HTTP/AES-GCM
 * transfer stack over 127.0.0.1 on a single device.
 */
internal object LoopbackSelfTest {
    data class State(
        val running: Boolean = false,
        val passed: Boolean? = null,
        val steps: List<String> = emptyList()
    )

    fun run(context: Context, onUpdate: (State) -> Unit) {
        val appContext = context.applicationContext
        val steps = java.util.Collections.synchronizedList(mutableListOf<String>())
        val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT)

        fun log(line: String, running: Boolean = true, passed: Boolean? = null) {
            val stamped = "[${timeFmt.format(Date())}] $line"
            synchronized(steps) {
                steps += stamped
                onUpdate(State(running = running, passed = passed, steps = steps.toList()))
            }
        }

        Thread {
            val rootDir = File(appContext.cacheDir, "lobby-loopback-${System.currentTimeMillis()}")
            val receiveDir = File(rootDir, "received").apply { mkdirs() }
            val sourceFile = File(rootDir, "loopback-test.bin")
            var server: LocalBridgeServer? = null
            val ownIdentity = LobbyIdentity.get(appContext)
            val wasAlreadyTrusted = LobbyIdentity.findTrustedPeer(appContext, ownIdentity.deviceId) != null

            try {
                log("1/5 Starting isolated loopback server (port=0, recordHistory=false, suppressNotifications=true)…")
                val localServer = LocalBridgeServer(
                    context = appContext,
                    sharedTreeUri = null,
                    websiteTreeUri = null,
                    sharePathInput = "/files",
                    selectedFileRoot = receiveDir,
                    port = 0,
                    recordHistory = false,
                    suppressNotifications = true
                )
                localServer.start()
                server = localServer
                val port = localServer.listeningPort
                if (port <= 0) throw IOException("Loopback server did not bind to a port (listeningPort=$port)")
                val device = app.localbridge.shared.DiscoveredDevice(
                    name = "LoBBY-Loopback",
                    host = "127.0.0.1",
                    port = port,
                    sharePath = "/files",
                    deviceId = ownIdentity.deviceId
                )
                log("✓ Server listening at ${device.baseUrl} (deviceId=${ownIdentity.deviceId.take(12)}…)")

                val client = NativeTransferClient(appContext)

                log("2/5 POST /api/lobby/v1/pair/request -> awaiting pairing code…")
                val codeRef = AtomicReference<String?>(null)
                val pairDone = CountDownLatch(1)
                val pairResult = AtomicReference<Pair<Boolean, String>?>(null)
                val pairOp = client.beginPairing(
                    device = device,
                    onCode = { code, name, remoteId ->
                        codeRef.set(code)
                        log("  -> Received pairing code=$code from $name (${remoteId.take(12)}…)")
                        val pending = localServer.pendingPairRequests().firstOrNull { it.optString("code") == code }
                        if (pending != null) {
                            val decision = localServer.decidePairingLocally(pending.getString("nonce"), true)
                            log("  -> decidePairingLocally -> $decision")
                        } else {
                            log("  -> Warning: no pending pairing request matched code=$code")
                        }
                    },
                    onFinished = { ok, msg ->
                        log("  -> Pairing finished: ok=$ok, message=$msg")
                        pairResult.set(ok to msg)
                        pairDone.countDown()
                    }
                )
                if (!pairDone.await(20, TimeUnit.SECONDS)) {
                    pairOp.cancel()
                    throw IOException("Pairing timed out after 20s")
                }
                val pairOutcome = pairResult.get() ?: throw IOException("Missing pairing result")
                if (!pairOutcome.first) throw IOException("Pairing failed: ${pairOutcome.second}")
                log("✓ Pairing verified (code ${codeRef.get()})")

                log("3/5 Creating 2 test payloads (1.5 MiB + 256 KiB)…")
                val payloadSize = (1.5 * 1024 * 1024).toInt()
                val expectedBytes = ByteArray(payloadSize) { ((it * 37 + 13) and 0xff).toByte() }
                sourceFile.writeBytes(expectedBytes)
                val secondFile = File(rootDir, "loopback-second.bin")
                val secondBytes = ByteArray(256 * 1024) { ((it * 19 + 7) and 0xff).toByte() }
                secondFile.writeBytes(secondBytes)
                log("✓ Payloads created (${sourceFile.length() + secondFile.length()} bytes)")

                log("4/5 POST /api/lobby/v1/transfers/request -> starting multi-file encrypted transfer…")
                val transferDone = CountDownLatch(1)
                val finalProgress = AtomicReference<TransferProgress?>(null)
                var lastLoggedStatus = ""
                val tuning = TransferTuning(
                    maxParallelFiles = 2,
                    connectionsPerFile = 2,
                    maxConnections = 4,
                    chunkSizeMiB = 1,
                    bufferKiB = 256,
                    adaptive = false,
                    automaticBenchmark = false
                )
                val transferOp = client.startTransfer(
                    device = device,
                    files = listOf(
                        TransferPayload(Uri.fromFile(sourceFile), sourceFile.name, "application/octet-stream", sourceFile.length()),
                        TransferPayload(Uri.fromFile(secondFile), secondFile.name, "application/octet-stream", secondFile.length())
                    ),
                    tuningInput = tuning
                ) { progress ->
                    val statusLine = "${progress.status} (${progress.transferredBytes}/${progress.totalBytes} B)"
                    if (statusLine != lastLoggedStatus && (progress.finished || progress.transferredBytes == 0L || progress.transferredBytes == progress.totalBytes)) {
                        lastLoggedStatus = statusLine
                        log("  -> Client progress: $statusLine")
                    }
                    if (progress.finished) {
                        finalProgress.set(progress)
                        transferDone.countDown()
                    }
                }

                // Wait for the transfer to appear on the server (or finish if auto-accepted immediately).
                var handledApproval = false
                val approveDeadline = System.currentTimeMillis() + 10_000L
                while (!handledApproval && transferDone.count > 0 && System.currentTimeMillis() < approveDeadline) {
                    val active = localServer.pendingTransfers().firstOrNull()
                    if (active != null) {
                        when (active.status) {
                            "pending" -> {
                                val decision = localServer.decideTransferLocally(active.id, true)
                                log("  -> Server transfer ${active.id.take(8)}… status=pending -> decideTransferLocally(true)=$decision")
                                handledApproval = true
                            }
                            "accepted", "receiving" -> {
                                log("  -> Server transfer ${active.id.take(8)}… auto-accepted (status=${active.status})")
                                handledApproval = true
                            }
                        }
                    } else {
                        Thread.sleep(25)
                    }
                }
                if (!handledApproval && transferDone.count > 0) {
                    transferOp.cancel()
                    throw IOException("Loopback transfer request never appeared on server (pendingTransfers=${localServer.pendingTransfers().size})")
                }
                if (!transferDone.await(30, TimeUnit.SECONDS)) {
                    transferOp.cancel()
                    throw IOException("Loopback transfer timed out after 30s")
                }
                val outcome = finalProgress.get() ?: throw IOException("Missing transfer result")
                if (outcome.error != null) throw IOException("Transfer failed: ${outcome.error}")
                val receivedFile = File(receiveDir, sourceFile.name)
                if (!receivedFile.isFile) {
                    throw IOException("Received file missing at ${receivedFile.absolutePath}")
                }
                if (receivedFile.length() != expectedBytes.size.toLong()) {
                    throw IOException("Received file size mismatch: expected=${expectedBytes.size}, actual=${receivedFile.length()}")
                }
                if (!receivedFile.readBytes().contentEquals(expectedBytes)) {
                    throw IOException("Received file content mismatch (byte-for-byte check failed)")
                }
                val receivedSecond = File(receiveDir, secondFile.name)
                if (!receivedSecond.isFile || !receivedSecond.readBytes().contentEquals(secondBytes)) {
                    throw IOException("Second received file content mismatch")
                }
                log("✓ Multi-file encrypted transfer & byte-for-byte check passed (${receivedFile.length() + receivedSecond.length()} bytes)")

                log("5/5 PUT /api/lobby/v1/benchmark/… (4 MiB) + DELETE cleanup…")
                client.probeBenchmarkChunk(device)
                log("✓ Benchmark PUT & DELETE cleanup passed", running = false, passed = true)
            } catch (error: Exception) {
                val detail = buildString {
                    append("✗ Self-test failed: ")
                    append(error::class.java.simpleName)
                    append(": ")
                    append(error.message ?: "Unknown error")
                    val trace = error.stackTraceToString().lineSequence().take(8).joinToString("\n")
                    if (trace.isNotBlank()) {
                        append('\n')
                        append(trace)
                    }
                }
                log(detail, running = false, passed = false)
            } finally {
                try { server?.stop() } catch (_: Exception) { }
                if (!wasAlreadyTrusted) {
                    LobbyIdentity.removeTrustedPeer(appContext, ownIdentity.deviceId)
                }
                rootDir.deleteRecursively()
            }
        }.apply {
            name = "LoBBY-Loopback-Test"
            start()
        }
    }
}
