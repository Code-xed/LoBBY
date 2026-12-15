package app.localbridge

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.SendPhase
import app.localbridge.shared.TransferTuning
import app.localbridge.state.TransferSessionController
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * End-to-end diagnostic for the outgoing and incoming transfer lifecycle.
 *
 * It runs a real receiver on 127.0.0.1 and drives the same
 * [TransferSessionController] the Send screen uses, so the test covers pairing,
 * incoming preview metadata, approval, encrypted transfer, completion state,
 * history, decline, cancellation, and the benchmark probe. Temporary files and
 * test history rows are removed afterwards.
 */
internal object FullLifecycleSelfTest {
    data class State(
        val running: Boolean = false,
        val passed: Boolean? = null,
        val steps: List<String> = emptyList()
    )

    @Volatile private var running = false

    fun run(context: Context, onUpdate: (State) -> Unit) {
        synchronized(this) {
            if (running) return
            running = true
        }
        val appContext = context.applicationContext
        val steps = java.util.Collections.synchronizedList(mutableListOf<String>())
        val timeFmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT)

        fun log(line: String, runningNow: Boolean = true, passed: Boolean? = null) {
            val stamped = "[${timeFmt.format(Date())}] $line"
            synchronized(steps) {
                steps += stamped
                onUpdate(State(running = runningNow, passed = passed, steps = steps.toList()))
            }
        }

        onUpdate(State(running = true, steps = emptyList()))
        Thread {
            val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
            val rootDir = File(appContext.cacheDir, "lobby-lifecycle-$stamp")
            val receiveDir = File(rootDir, "received").apply { mkdirs() }
            val sourceDir = File(rootDir, "source").apply { mkdirs() }
            val binName = "lifecycle-$stamp.bin"
            val imageName = "lifecycle-$stamp.jpg"
            val declinedName = "declined-$stamp.bin"
            val cancelledName = "cancelled-$stamp.bin"
            val testNames = setOf(binName, imageName, declinedName, cancelledName)
            val ownIdentity = LobbyIdentity.get(appContext)
            val previousTrusted = LobbyIdentity.findTrustedPeer(appContext, ownIdentity.deviceId)
            val notificationId = 9201
            val notificationManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            var server: LocalBridgeServer? = null
            var controller: TransferSessionController? = null

            try {
                log("1/8 Starting an isolated receiver (port=0, history=on, popups=off)…")
                val localServer = LocalBridgeServer(
                    context = appContext,
                    sharedTreeUri = null,
                    websiteTreeUri = null,
                    sharePathInput = "/files",
                    selectedFileRoot = receiveDir,
                    port = 0,
                    recordHistory = true,
                    suppressNotifications = true
                )
                localServer.start()
                server = localServer
                val port = localServer.listeningPort
                if (port <= 0) throw IOException("Isolated receiver did not bind to a port (listeningPort=$port)")
                val device = DiscoveredDevice(
                    name = "LoBBY-Lifecycle",
                    host = "127.0.0.1",
                    port = port,
                    sharePath = "/files",
                    deviceId = ownIdentity.deviceId
                )
                log("✓ Receiver listening at ${device.baseUrl}")

                log("2/8 Pairing this device with the isolated receiver…")
                val client = NativeTransferClient(appContext)
                val pairingCode = AtomicReference<String?>(null)
                val resolvedPeer = AtomicReference<DiscoveredDevice?>(null)
                val pairDone = CountDownLatch(1)
                val pairResult = AtomicReference<Pair<Boolean, String>?>(null)
                val pairOp = client.beginPairing(
                    peer = device,
                    onCode = { code, name, remoteId ->
                        pairingCode.set(code)
                        log("  -> Pairing code=$code from $name (${remoteId.take(12)}…)")
                        val pending = localServer.pendingPairRequests().firstOrNull { it.optString("code") == code }
                        if (pending != null) {
                            log("  -> Receiver decision: ${localServer.decidePairingLocally(pending.getString("nonce"), true)}")
                        } else {
                            throw IOException("No pending pair request matched code=$code")
                        }
                    },
                    onFinished = { ok, message ->
                        pairResult.set(ok to message)
                        pairDone.countDown()
                    },
                    onPeerProfile = { resolved -> resolvedPeer.set(resolved) }
                )
                if (!pairDone.await(20, TimeUnit.SECONDS)) {
                    pairOp.cancel()
                    throw IOException("Pairing timed out after 20s")
                }
                val pairOutcome = pairResult.get() ?: throw IOException("Pairing finished without a result")
                if (!pairOutcome.first) throw IOException("Pairing failed: ${pairOutcome.second}")
                val profile = LobbyPreferencesStore(appContext).loadLocalProfile(Build.MODEL ?: "LoBBY Device")
                val expectedAvatar = ProfileAvatarPreset.fromId(profile.avatarId).id
                val resolved = resolvedPeer.get() ?: throw IOException("Pairing did not report the remote profile")
                verify(resolved.avatarId == expectedAvatar, "Pairing profile lost the sender avatar (${resolved.avatarId} != $expectedAvatar)")
                val trusted = LobbyIdentity.findTrustedPeer(appContext, ownIdentity.deviceId)
                    ?: throw IOException("Pairing did not persist the trusted peer")
                verify(trusted.publicKey == ownIdentity.publicKey, "Trusted peer public key mismatch")
                verify(trusted.avatarId == expectedAvatar, "Trusted peer avatar was not persisted (${trusted.avatarId} != $expectedAvatar)")
                log("✓ Pairing code ${pairingCode.get()} verified; avatar '${trusted.avatarId}' persisted")

                log("3/8 Creating payloads and a synthetic JPEG preview…")
                val binBytes = ByteArray((1.5 * 1024 * 1024).toInt()) { ((it * 37 + 13) and 0xff).toByte() }
                val binFile = File(sourceDir, binName).apply { writeBytes(binBytes) }
                val imageFile = File(sourceDir, imageName)
                writeGradientJpeg(imageFile)
                val imageBytes = imageFile.readBytes()
                if (imageBytes.isEmpty()) throw IOException("Synthetic JPEG is empty")
                val expectedTotal = binBytes.size.toLong() + imageBytes.size.toLong()
                log("✓ Payloads ready (${binBytes.size} B binary + ${imageBytes.size} B JPEG)")

                val binItem = SharedItem(Uri.fromFile(binFile), binName, "application/octet-stream", binFile.length())
                val imageItem = SharedItem(Uri.fromFile(imageFile), imageName, "image/jpeg", imageFile.length())
                val session = TransferSessionController(
                    context = appContext,
                    store = LobbyPreferencesStore(appContext),
                    initialSelectedFiles = listOf(binItem, imageItem),
                    initialTransferId = null
                ).apply {
                    performanceTuning = loopbackTuning()
                    selectedDevice = device
                }
                controller = session
                val phases = java.util.concurrent.ConcurrentHashMap.newKeySet<SendPhase>()

                log("4/8 Happy path: request, preview popup, approval, encrypted transfer…")
                session.startTransfer(device) { it() }
                val incoming = waitForIncoming(localServer, imageName, onPoll = { recordPhase(session, phases) })
                verify(incoming.files.size == 2, "Incoming request should list 2 files, found ${incoming.files.size}")
                verify(incoming.totalBytes == expectedTotal, "Incoming request total ${incoming.totalBytes} != expected $expectedTotal")
                val imageSpec = incoming.files.firstOrNull { it.name == imageName }
                    ?: throw IOException("Incoming request is missing the JPEG entry")
                val preview = imageSpec.preview
                    ?: throw IOException("Image preview was not embedded in the request")
                verify(preview.length >= 32, "Image preview is unexpectedly small (${preview.length} chars)")
                verify(preview.length <= 400_000, "Preview payload is larger than the receiver cap (${preview.length})")
                val previewBitmap = LobbyNotifications.decodeTransferPreview(preview)
                    ?: throw IOException("Receiver could not decode the embedded preview")
                verify(previewBitmap.width > 0 && previewBitmap.height > 0, "Decoded preview has no pixels")
                log("✓ Request carries a ${preview.length}-char preview that decodes to ${previewBitmap.width}×${previewBitmap.height}")

                val canNotify = notificationManager.areNotificationsEnabled() &&
                    (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                        ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
                if (canNotify) {
                    LobbyNotifications.show(
                        context = appContext,
                        id = notificationId,
                        title = "Incoming LoBBY self-test",
                        text = "${incoming.senderName.removePrefix("LoBBY-")}: ${incoming.files.size} file(s)",
                        transferId = incoming.id,
                        openInbox = false,
                        previewCandidates = incoming.files.map {
                            LobbyNotifications.PreviewCandidate("", it.name, it.mimeType, it.size, it.preview)
                        }
                    )
                    val posted = awaitActiveNotification(notificationManager, notificationId, 2_000L)
                    verify(posted, "Incoming image notification was not posted (id=$notificationId)")
                    log("✓ Heads-up notification posted with the embedded image preview")
                    Thread.sleep(1_500L)
                    notificationManager.cancel(notificationId)
                } else {
                    log("• Popup skipped: app notifications are disabled or not permitted")
                }

                val acceptance = localServer.decideTransferLocally(incoming.id, true)
                verify(acceptance == "accepted", "Receiver did not accept the transfer: $acceptance")
                awaitFinished(session, phases, 45_000L, "Happy-path transfer")
                waitUntil(5_000L, "Completion state did not settle") {
                    session.selectedFiles.isEmpty() && session.transferStatus.startsWith("Sent 2 files to")
                }
                val outcome = session.transferProgress ?: throw IOException("Completed transfer left no progress state")
                verify(outcome.resolvedPhase() == SendPhase.COMPLETED, "Happy path ended in ${outcome.resolvedPhase()}: ${outcome.error}")
                verify(outcome.error == null, "Completed transfer reported an error: ${outcome.error}")
                verify(outcome.totalBytes == expectedTotal && outcome.transferredBytes == expectedTotal, "Progress totals do not match the payloads")
                verify(outcome.fileCount == 2 && outcome.completedFiles == 2, "Progress did not report both files complete")
                verify(phases.contains(SendPhase.SENDING), "The test never observed the SENDING phase (phases=$phases)")
                verify(session.selectedFiles.isEmpty(), "Success did not auto-clear the queued files")
                verify(session.transferStatus.startsWith("Sent 2 files to"), "Unexpected completion status: ${session.transferStatus}")
                verifyReceived(receiveDir, binName, binBytes)
                verifyReceived(receiveDir, imageName, imageBytes)
                waitUntil(5_000L, "Completed transfer did not reach transfer history") {
                    val history = TransferHistoryStore.load(appContext).filter { it.name in testNames }
                    history.count { it.status == "completed" && (it.name == binName || it.name == imageName) } >= 2
                }
                val completedHistory = TransferHistoryStore.load(appContext).filter {
                    it.status == "completed" && (it.name == binName || it.name == imageName)
                }
                verify(completedHistory.any { it.direction == "out" }, "Sender history rows are missing")
                log("✓ Completion state: queue cleared, status '${session.transferStatus}', files and history verified")
                log("  (Loopback dedupes history by transfer+name, so sender rows replace receiver rows)")
                session.dismissTransferResult()
                verify(session.transferProgress == null, "The Done action did not clear the terminal transfer state")
                log("✓ Done action cleared the completed transfer card")

                log("5/8 Failure path: receiver declines and files stay queued…")
                val declinedBytes = ByteArray(64 * 1024) { ((it * 11 + 5) and 0xff).toByte() }
                val declinedFile = File(sourceDir, declinedName).apply { writeBytes(declinedBytes) }
                session.selectedFiles = listOf(
                    SharedItem(Uri.fromFile(declinedFile), declinedName, "application/octet-stream", declinedFile.length())
                )
                session.startTransfer(device) { it() }
                val declined = waitForIncoming(localServer, declinedName, onPoll = { recordPhase(session, phases) })
                verify(localServer.decideTransferLocally(declined.id, false) == "declined", "Receiver did not record the decline")
                awaitFinished(session, phases, 20_000L, "Declined transfer")
                val failure = session.transferProgress ?: throw IOException("Declined transfer left no progress state")
                verify(failure.error?.contains("declin", ignoreCase = true) == true, "Decline was not reported to the sender: ${failure.error}")
                verify(session.selectedFiles.any { it.name == declinedName }, "Decline removed the queued file instead of keeping it for retry")
                verify(!File(receiveDir, declinedName).exists(), "Declined transfer still wrote a destination file")
                log("✓ Decline reported '${failure.error}' and kept the file queued")
                session.dismissTransferResult()
                verify(session.transferProgress == null, "Dismiss did not clear the declined transfer")

                log("6/8 Cancellation path: sender cancels and the receiver cleans up…")
                val cancelledBytes = ByteArray(512 * 1024) { ((it * 23 + 3) and 0xff).toByte() }
                val cancelledFile = File(sourceDir, cancelledName).apply { writeBytes(cancelledBytes) }
                session.selectedFiles = listOf(
                    SharedItem(Uri.fromFile(cancelledFile), cancelledName, "application/octet-stream", cancelledFile.length())
                )
                session.startTransfer(device) { it() }
                val cancelled = waitForIncoming(localServer, cancelledName, onPoll = { recordPhase(session, phases) })
                session.transferOperation?.cancel()
                awaitFinished(session, phases, 20_000L, "Cancelled transfer")
                val cancellation = session.transferProgress ?: throw IOException("Cancelled transfer left no progress state")
                verify(cancellation.resolvedPhase() == SendPhase.CANCELLED, "Cancel ended in ${cancellation.resolvedPhase()}: ${cancellation.error}")
                verify(cancellation.error?.contains("cancel", ignoreCase = true) == true, "Cancel reason is missing: ${cancellation.error}")
                verify(session.selectedFiles.any { it.name == cancelledName }, "Cancel removed the queued file instead of keeping it")
                verify(!File(receiveDir, cancelledName).exists(), "Cancelled transfer wrote a destination file")
                waitUntil(5_000L, "Receiver kept the cancelled transfer in its pending list") {
                    localServer.pendingTransfers().none { it.id == cancelled.id }
                }
                log("✓ Cancel reported '${cancellation.error}' and receiver cleaned up the session")
                session.dismissTransferResult()
                verify(session.transferProgress == null, "Dismiss did not clear the cancelled transfer")

                log("7/8 PUT/DELETE benchmark probe…")
                client.probeBenchmarkChunk(device)
                log("✓ Benchmark probe passed")

                log("8/8 Cleaning up temporary files, history, and trust…")
                removeTestHistory(appContext, testNames)
                if (previousTrusted != null) {
                    LobbyIdentity.trustPeer(appContext, previousTrusted)
                } else {
                    LobbyIdentity.removeTrustedPeer(appContext, ownIdentity.deviceId)
                }
                log(
                    "✓ Full send/receive lifecycle passed: pairing, preview, notification, approval, transfer, completion, history, decline, cancel, benchmark",
                    runningNow = false,
                    passed = true
                )
            } catch (error: Exception) {
                val detail = buildString {
                    append("✗ Full lifecycle failed: ")
                    append(error::class.java.simpleName)
                    append(": ")
                    append(error.message ?: "Unknown error")
                    val trace = error.stackTraceToString().lineSequence().take(10).joinToString("\n")
                    if (trace.isNotBlank()) {
                        append('\n')
                        append(trace)
                    }
                }
                log(detail, runningNow = false, passed = false)
            } finally {
                runCatching { notificationManager.cancel(notificationId) }
                runCatching { controller?.transferOperation?.cancel() }
                runCatching { removeTestHistory(appContext, testNames) }
                runCatching {
                    if (previousTrusted != null) {
                        LobbyIdentity.trustPeer(appContext, previousTrusted)
                    } else {
                        LobbyIdentity.removeTrustedPeer(appContext, ownIdentity.deviceId)
                    }
                }
                runCatching { server?.stop() }
                rootDir.deleteRecursively()
                running = false
            }
        }.apply {
            name = "LoBBY-FullLifecycle"
            start()
        }
    }

    private fun recordPhase(session: TransferSessionController, phases: MutableSet<SendPhase>) {
        session.transferProgress?.let { phases += it.resolvedPhase() }
    }

    private fun awaitFinished(
        session: TransferSessionController,
        phases: MutableSet<SendPhase>,
        timeoutMs: Long,
        label: String
    ) {
        waitUntil(timeoutMs, "$label did not finish", onPoll = { recordPhase(session, phases) }) {
            !session.sending && session.transferProgress?.finished == true
        }
    }

    private fun waitForIncoming(
        server: LocalBridgeServer,
        fileName: String,
        timeoutMs: Long = 15_000L,
        onPoll: () -> Unit = {}
    ): IncomingTransferInfo {
        var found: IncomingTransferInfo? = null
        waitUntil(timeoutMs, "Receiver never received the request for $fileName", onPoll) {
            found = server.pendingTransfers().firstOrNull { info -> info.files.any { it.name == fileName } }
            found != null
        }
        return found ?: throw IOException("Transfer request for $fileName disappeared")
    }

    private fun waitUntil(
        timeoutMs: Long,
        message: String,
        onPoll: () -> Unit = {},
        condition: () -> Boolean
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            onPoll()
            if (condition()) return
            Thread.sleep(25L)
        }
        onPoll()
        if (!condition()) throw IOException("$message (timed out after ${timeoutMs}ms)")
    }

    private fun verify(condition: Boolean, message: String) {
        if (!condition) throw IOException(message)
    }

    private fun verifyReceived(directory: File, name: String, expected: ByteArray) {
        val received = File(directory, name)
        if (!received.isFile) throw IOException("Received file is missing: ${received.absolutePath}")
        if (received.length() != expected.size.toLong()) {
            throw IOException("Received size mismatch for $name: expected=${expected.size}, actual=${received.length()}")
        }
        if (!received.readBytes().contentEquals(expected)) {
            throw IOException("Received bytes do not match for $name")
        }
    }

    private fun awaitActiveNotification(manager: NotificationManager, id: Int, timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (runCatching { manager.activeNotifications.any { it.id == id } }.getOrDefault(false)) return true
            Thread.sleep(50L)
        }
        return false
    }

    private fun removeTestHistory(context: Context, names: Set<String>) {
        TransferHistoryStore.load(context)
            .filter { it.name in names }
            .forEach { TransferHistoryStore.remove(context, it.id, it.name) }
    }

    private fun loopbackTuning(): TransferTuning = TransferTuning(
        maxParallelFiles = 2,
        connectionsPerFile = 2,
        maxConnections = 4,
        chunkSizeMiB = 1,
        bufferKiB = 256,
        adaptive = false,
        automaticBenchmark = false
    )

    private fun writeGradientJpeg(file: File, width: Int = 1024, height: Int = 640) {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(0xFF1E1B4B.toInt(), 0xFF38BDF8.toInt(), 0xFF34D399.toInt()),
                null,
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            paint.shader = null
            paint.color = 0x66FFFFFF
            canvas.drawCircle(width * 0.74f, height * 0.34f, height * 0.22f, paint)
            paint.color = 0xFFFBBF24.toInt()
            canvas.drawCircle(width * 0.28f, height * 0.68f, height * 0.14f, paint)
            val encoded = file.outputStream().use { output -> bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output) }
            if (!encoded) throw IOException("Could not encode the synthetic JPEG")
        } finally {
            bitmap.recycle()
        }
    }
}
