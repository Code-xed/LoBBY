package app.localbridge

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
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
        val steps = mutableListOf<String>()
        fun log(line: String, running: Boolean = true, passed: Boolean? = null) {
            steps += line
            onUpdate(State(running = running, passed = passed, steps = steps.toList()))
        }

        Thread {
            val rootDir = File(appContext.cacheDir, "lobby-loopback-${System.currentTimeMillis()}")
            val receiveDir = File(rootDir, "received").apply { mkdirs() }
            val sourceFile = File(rootDir, "loopback-test.bin")
            var server: LocalBridgeServer? = null
            val ownIdentity = LobbyIdentity.get(appContext)
            val wasAlreadyTrusted = LobbyIdentity.findTrustedPeer(appContext, ownIdentity.deviceId) != null

            try {
                log("1/5 Starting isolated loopback server…")
                val localServer = LocalBridgeServer(
                    context = appContext,
                    sharedTreeUri = null,
                    websiteTreeUri = null,
                    sharePathInput = "/files",
                    selectedFileRoot = receiveDir,
                    port = 0,
                    recordHistory = false
                )
                localServer.start()
                server = localServer
                val port = localServer.listeningPort
                if (port <= 0) throw IOException("Loopback server did not bind to a port")
                val device = LobbyDiscovery.Device(
                    name = "LoBBY-Loopback",
                    host = "127.0.0.1",
                    port = port,
                    sharePath = "/files",
                    deviceId = ownIdentity.deviceId
                )
                log("✓ Server listening on 127.0.0.1:$port")

                val client = NativeTransferClient(appContext)

                log("2/5 Testing pairing request & verification code…")
                val codeRef = AtomicReference<String?>(null)
                val pairDone = CountDownLatch(1)
                val pairResult = AtomicReference<Pair<Boolean, String>?>(null)
                val pairOp = client.beginPairing(
                    device = device,
                    onCode = { code, _, _ ->
                        codeRef.set(code)
                        val pending = localServer.pendingPairRequests().firstOrNull { it.optString("code") == code }
                        if (pending != null) {
                            localServer.decidePairingLocally(pending.getString("nonce"), true)
                        }
                    },
                    onFinished = { ok, msg ->
                        pairResult.set(ok to msg)
                        pairDone.countDown()
                    }
                )
                if (!pairDone.await(20, TimeUnit.SECONDS)) {
                    pairOp.cancel()
                    throw IOException("Pairing timed out")
                }
                val pairOutcome = pairResult.get() ?: throw IOException("Missing pairing result")
                if (!pairOutcome.first) throw IOException("Pairing failed: ${pairOutcome.second}")
                log("✓ Pairing verified (code ${codeRef.get()})")

                log("3/5 Creating 1.5 MiB test payload (2 chunks)…")
                val payloadSize = (1.5 * 1024 * 1024).toInt()
                val expectedBytes = ByteArray(payloadSize) { ((it * 37 + 13) and 0xff).toByte() }
                sourceFile.writeBytes(expectedBytes)

                log("4/5 Running native encrypted chunked transfer…")
                val transferDone = CountDownLatch(1)
                val finalProgress = AtomicReference<TransferProgress?>(null)
                val tuning = TransferTuning(
                    maxParallelFiles = 1,
                    connectionsPerFile = 2,
                    maxConnections = 2,
                    chunkSizeMiB = 1,
                    bufferKiB = 256,
                    adaptive = false,
                    automaticBenchmark = false
                )
                val transferOp = client.startTransfer(
                    device = device,
                    files = listOf(TransferPayload(Uri.fromFile(sourceFile), sourceFile.name, "application/octet-stream", sourceFile.length())),
                    tuningInput = tuning
                ) { progress ->
                    if (progress.finished) {
                        finalProgress.set(progress)
                        transferDone.countDown()
                    }
                }
                // Approve the pending incoming transfer on the loopback server.
                var approved = false
                val approveDeadline = System.currentTimeMillis() + 10_000L
                while (!approved && System.currentTimeMillis() < approveDeadline) {
                    val pending = localServer.pendingTransfers().firstOrNull { it.status == "pending" }
                    if (pending != null) {
                        val decision = localServer.decideTransferLocally(pending.id, true)
                        if (decision != "accepted") throw IOException("Could not accept loopback transfer: $decision")
                        approved = true
                    } else {
                        Thread.sleep(50)
                    }
                }
                if (!approved) {
                    transferOp.cancel()
                    throw IOException("Loopback transfer request never appeared on server")
                }
                if (!transferDone.await(30, TimeUnit.SECONDS)) {
                    transferOp.cancel()
                    throw IOException("Loopback transfer timed out")
                }
                val outcome = finalProgress.get() ?: throw IOException("Missing transfer result")
                if (outcome.error != null) throw IOException("Transfer failed: ${outcome.error}")
                val receivedFile = File(receiveDir, sourceFile.name)
                if (!receivedFile.isFile || !receivedFile.readBytes().contentEquals(expectedBytes)) {
                    throw IOException("Received file content mismatch")
                }
                log("✓ Encrypted transfer & byte-for-byte check passed")

                log("5/5 Testing 4 MiB benchmark PUT & cleanup…")
                client.probeBenchmarkChunk(device)
                log("✓ Benchmark PUT & DELETE cleanup passed", running = false, passed = true)
            } catch (error: Exception) {
                log("✗ Self-test failed: ${error.message ?: "Unknown error"}", running = false, passed = false)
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
