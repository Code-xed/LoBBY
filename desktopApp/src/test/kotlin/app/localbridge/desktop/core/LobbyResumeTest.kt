package app.localbridge.desktop.core

import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.TransferFileInfo
import app.localbridge.shared.TransferProfile
import app.localbridge.shared.TransferTuning
import app.localbridge.shared.core.LobbyApi
import app.localbridge.shared.core.LobbyCrypto
import app.localbridge.shared.core.LobbyHttp
import app.localbridge.shared.core.LobbyOutgoingStore
import app.localbridge.shared.core.LobbyProtocolJson
import app.localbridge.shared.core.LobbySessionCheckpoint
import app.localbridge.shared.core.LobbyTransferFlow
import app.localbridge.shared.core.LobbyTransferProtocol
import app.localbridge.shared.core.LobbyWire
import app.localbridge.shared.core.OutgoingCheckpoint
import app.localbridge.shared.core.OutgoingFileCheckpoint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.io.FileInputStream
import java.nio.file.Path
import java.util.UUID

class LobbyResumeTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun `missing chunk indices skips completed and ignores out-of-range`() {
        assertEquals(
            emptyList<Int>(),
            LobbySessionCheckpoint.missingChunkIndices(0L, 1024L, emptySet())
        )
        assertEquals(
            listOf(1, 3),
            LobbySessionCheckpoint.missingChunkIndices(4000L, 1024L, setOf(0, 2, 99))
        )
        assertEquals(
            emptyList<Int>(),
            LobbySessionCheckpoint.missingChunkIndices(2048L, 1024L, setOf(0, 1))
        )
    }

    @Test
    fun `transfer status json round-trips optional completedChunks`() {
        val withoutChunks = LobbyProtocolJson.transferStatusJson(
            status = "receiving",
            receivedBytes = 100L,
            totalBytes = 200L,
            fileCount = 2,
            receiverDeviceId = "rx-1",
            receiverEphemeralPublicKey = "eph",
            receiverEphemeralSignature = "sig"
        )
        assertFalse(withoutChunks.has("completedChunks"))
        assertEquals(emptyMap<Int, Set<Int>>(), LobbySessionCheckpoint.parseCompletedChunks(withoutChunks))

        val withChunks = LobbyProtocolJson.transferStatusJson(
            status = "paused",
            receivedBytes = 100L,
            totalBytes = 200L,
            fileCount = 2,
            receiverDeviceId = "rx-1",
            receiverEphemeralPublicKey = "eph",
            receiverEphemeralSignature = "sig",
            completedChunks = listOf(listOf(2, 0, -1), listOf(1))
        )
        assertEquals(
            mapOf(0 to setOf(0, 2), 1 to setOf(1)),
            LobbySessionCheckpoint.parseCompletedChunks(withChunks)
        )
    }

    @Test
    fun `cleanup removes orphaned corrupt terminal and expired sessions`() {
        val root = temp.resolve("incoming").toFile().apply { mkdirs() }
        val now = 10_000_000L
        val ttl = 1_000L

        val validId = "0123456789abcdef0123456789abcdef"
        val expiredId = "1123456789abcdef0123456789abcdef"
        val terminalId = "2123456789abcdef0123456789abcdef"
        val corruptId = "3123456789abcdef0123456789abcdef"
        val missingManifestId = "4123456789abcdef0123456789abcdef"

        File(root, "$validId/session.json").also {
            LobbySessionCheckpoint.writeAtomic(
                it,
                """{"id":"$validId","state":"paused","createdAt":${now - 100},"updatedAt":${now - 50}}"""
            )
        }
        File(root, "$expiredId/session.json").also {
            LobbySessionCheckpoint.writeAtomic(
                it,
                """{"id":"$expiredId","state":"receiving","createdAt":${now - 5000},"updatedAt":${now - 2000}}"""
            )
        }
        File(root, "$terminalId/session.json").also {
            LobbySessionCheckpoint.writeAtomic(
                it,
                """{"id":"$terminalId","state":"completed","createdAt":${now - 100}}"""
            )
        }
        File(root, corruptId).mkdirs()
        File(root, "$corruptId/session.json").writeText("{not-json")
        File(root, missingManifestId).mkdirs()
        File(root, "$missingManifestId/file-0.part").writeBytes(ByteArray(16))

        val removed = LobbySessionCheckpoint.cleanupOrphanedSessions(
            rootDir = root,
            manifestFileName = LobbySessionCheckpoint.INCOMING_MANIFEST_FILE,
            nowMs = now,
            ttlMs = ttl
        )
        assertEquals(4, removed)
        assertTrue(File(root, validId).isDirectory)
        assertFalse(File(root, expiredId).exists())
        assertFalse(File(root, terminalId).exists())
        assertFalse(File(root, corruptId).exists())
        assertFalse(File(root, missingManifestId).exists())
    }

    @Test
    fun `outgoing store saves loads expires and removes checkpoints`() {
        val root = temp.resolve("outgoing").toFile()
        val store = LobbyOutgoingStore(root)
        val id = "abcdef0123456789abcdef0123456789"
        val now = 50_000L
        val checkpoint = OutgoingCheckpoint(
            transferId = id,
            baseUrl = "http://127.0.0.1:42424",
            receiverDeviceId = "peer-1",
            receiverName = "Laptop",
            receiverPublicKey = "pub-key",
            chunkSize = 4L * 1024L * 1024L,
            sessionKeyBase64 = "c2VjcmV0",
            totalBytes = 12345L,
            files = listOf(OutgoingFileCheckpoint("photo.jpg", 12345L, "image/jpeg", "/tmp/photo.jpg")),
            createdAt = now,
            updatedAt = now,
            paused = true
        )

        assertTrue(store.save(checkpoint))
        val loaded = store.load(id, nowMs = now + 100L, ttlMs = 1_000L)
        assertNotNull(loaded)
        assertEquals(checkpoint, loaded)
        assertEquals(1, store.loadAll(nowMs = now + 100L, ttlMs = 1_000L).size)

        // Expired entry is pruned cleanly
        assertNull(store.load(id, nowMs = now + 2_000L, ttlMs = 1_000L))
        assertTrue(store.loadAll(nowMs = now + 2_000L, ttlMs = 1_000L).isEmpty())

        // Explicit remove deletes folder and empty root
        assertTrue(store.save(checkpoint))
        store.remove(id)
        assertFalse(root.exists())
    }

    @Test
    @Timeout(120)
    fun `receiver persists paused session across restart and sender resumes missing chunks`() {
        val senderDir = temp.resolve("sender").toFile()
        val receiverDir = temp.resolve("receiver").toFile()
        val downloadDir = temp.resolve("downloads").toFile().apply { mkdirs() }
        val outgoingDir = temp.resolve("outgoing").toFile()

        val senderIdentity = IdentityStore(senderDir)
        val receiverIdentity = IdentityStore(receiverDir)
        val historyStore = HistoryStore(receiverDir)
        val outgoingStore = LobbyOutgoingStore(outgoingDir)

        val receiver1 = TransferServer(
            identityStore = receiverIdentity,
            downloadDir = downloadDir,
            deviceName = "LoBBY-Rx",
            historyStore = historyStore,
            port = 0,
            autoAcceptTrusted = true,
            autoAcceptPairs = true
        )
        val port1 = receiver1.start(0)
        val rxId = receiverIdentity.identity().deviceId
        val rxPubKey = receiverIdentity.identity().publicKey
        val device1 = DiscoveredDevice(
            name = "LoBBY-Rx",
            host = "127.0.0.1",
            port = port1,
            sharePath = "/",
            deviceId = rxId,
            platform = DevicePlatform.ANDROID
        )
        val tuning = TransferTuning.preset(TransferProfile.BALANCED).copy(chunkSizeMiB = 1)
        val client1 = TransferClient(senderIdentity, "LoBBY-Tx", transferTuning = tuning, outgoingStore = outgoingStore)
        client1.pair(device1, onCode = {}, cancelled = { false })

        val payload = ByteArray(2 * 1024 * 1024 + 54_321) { (it * 13 % 251).toByte() }
        val sourceFile = File(temp.toFile(), "resumable.bin").apply { writeBytes(payload) }
        val chunkSize = 1L * 1024L * 1024L
        val transferId = UUID.randomUUID().toString().replace("-", "")
        val now = System.currentTimeMillis()
        val meta = TransferFileInfo(sourceFile.name, sourceFile.length(), "application/octet-stream")

        val outgoingReq = LobbyTransferProtocol.createRequest(
            transferId = transferId,
            timestamp = now,
            senderId = senderIdentity.identity().deviceId,
            senderPublicKey = senderIdentity.identity().publicKey,
            senderName = "LoBBY-Tx",
            chunkSize = chunkSize,
            files = listOf(meta),
            sign = senderIdentity::sign
        )
        LobbyHttp.requestJson(device1.baseUrl + LobbyApi.TRANSFER_REQUEST, "POST", outgoingReq.requestJson)
        val accepted = LobbyHttp.requestJson(device1.baseUrl + LobbyApi.transfer(transferId), "GET")
        val sessionKey = LobbyCrypto.deriveSessionKey(
            outgoingReq.ephemeralKey.private,
            accepted.getString("receiverEphemeralPublicKey"),
            transferId,
            senderIdentity.identity().deviceId,
            rxId
        )

        // Upload only chunk 0 before pausing and restarting the receiver
        val chunk0 = LobbyWire.chunkRange(sourceFile.length(), chunkSize, 0)!!
        LobbyTransferFlow.uploadChunk(
            baseUrl = device1.baseUrl,
            transferId = transferId,
            fileIndex = 0,
            chunkIndex = 0,
            offset = chunk0.offset,
            length = chunk0.length,
            sessionKey = sessionKey,
            bufferSize = 64 * 1024,
            isCancelled = { false },
            openInputStream = { block -> FileInputStream(sourceFile).use(block) }
        )

        assertEquals("paused", receiver1.setTransferPaused(transferId, true))
        val pausedStatus = LobbyHttp.requestJson(device1.baseUrl + LobbyApi.transfer(transferId), "GET")
        assertEquals("paused", pausedStatus.getString("status"))
        assertEquals(mapOf(0 to setOf(0)), LobbySessionCheckpoint.parseCompletedChunks(pausedStatus))
        receiver1.stop()

        // Restart receiver on the same download directory (simulating crash/restart)
        val receiver2 = TransferServer(
            identityStore = receiverIdentity,
            downloadDir = downloadDir,
            deviceName = "LoBBY-Rx",
            historyStore = historyStore,
            port = 0,
            autoAcceptTrusted = true,
            autoAcceptPairs = true
        )
        val port2 = receiver2.start(0)
        try {
            val restored = receiver2.pendingOffers().single { it.id == transferId }
            assertEquals("paused", restored.status)
            assertEquals("receiving", receiver2.setTransferPaused(transferId, false))

            val checkpoint = OutgoingCheckpoint(
                transferId = transferId,
                baseUrl = "http://127.0.0.1:$port2",
                receiverDeviceId = rxId,
                receiverName = "LoBBY-Rx",
                receiverPublicKey = rxPubKey,
                chunkSize = chunkSize,
                sessionKeyBase64 = LobbyCrypto.encodeKey(sessionKey),
                totalBytes = sourceFile.length(),
                files = listOf(OutgoingFileCheckpoint(meta.name, meta.size, meta.mimeType, sourceFile.absolutePath)),
                createdAt = now,
                updatedAt = now
            )
            assertTrue(outgoingStore.save(checkpoint))

            val client2 = TransferClient(senderIdentity, "LoBBY-Tx", transferTuning = tuning, outgoingStore = outgoingStore)
            val outcome = client2.resume(
                checkpoint = checkpoint,
                onProgress = {},
                isPaused = { false },
                isCancelled = { false }
            )
            assertEquals(transferId, outcome.transferId)
            assertTrue(File(downloadDir, "resumable.bin").readBytes().contentEquals(payload))
            assertNull(outgoingStore.load(transferId))
            assertFalse(File(downloadDir, ".lobby-incoming").exists())
        } finally {
            receiver2.stop()
        }
    }
}
