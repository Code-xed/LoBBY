package app.localbridge.desktop.core

import app.localbridge.shared.TransferFileInfo
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.core.LobbyTransferProtocol
import app.localbridge.shared.core.LobbyWire
import org.json.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

class TransferProtocolTest {
    @TempDir
    lateinit var temp: Path

    private fun peer() = IdentityStore(temp.resolve("sender").toFile())

    private fun requestJson(
        store: IdentityStore,
        transferId: String,
        timestamp: Long,
        files: List<TransferFileInfo>
    ): LobbyTransferProtocol.OutgoingRequest = LobbyTransferProtocol.createRequest(
        transferId = transferId,
        timestamp = timestamp,
        senderId = store.identity().deviceId,
        senderPublicKey = store.identity().publicKey,
        senderName = "LOBBY-Sender",
        chunkSize = 8L * 1024L * 1024L,
        files = files,
        sign = store::sign
    )

    private fun verify(
        store: IdentityStore,
        transferId: String,
        timestamp: Long,
        files: List<TransferFileInfo>,
        rawFilesJson: String = LobbyWire.filesArray(files),
        used: MutableSet<String> = ConcurrentHashMap.newKeySet(),
        trusted: TrustedPeerInfo? = null,
        now: Long = timestamp
    ): LobbyTransferProtocol.RequestCheck {
        val identity = store.identity()
        val request = requestJson(store, transferId, timestamp, files)
        val body = JSONObject(request.requestJson)
        return LobbyTransferProtocol.verifyRequest(
            transferId = transferId,
            timestamp = timestamp,
            senderId = identity.deviceId,
            senderPublicKey = identity.publicKey,
            chunkSize = body.getLong("chunkSize"),
            senderEphemeralPublicKey = request.ephemeralPublicKey,
            senderName = "LOBBY-Sender",
            signature = body.getString("signature"),
            filesJson = body.getJSONArray("files"),
            rawFilesJson = rawFilesJson,
            trustedPeer = trusted,
            usedTransferIds = used,
            now = now,
            sanitizeName = { it },
            normalizePreview = { it.takeIf(String::isNotBlank) }
        )
    }

    @Test
    fun `created transfer request verifies and preserves preview normalization`() {
        val store = peer()
        val transferId = "0123456789abcdef0123456789abcdef"
        val timestamp = 1_700_000_000_000L
        val files = listOf(
            TransferFileInfo("photo.jpg", 2048, "image/jpeg", "preview-data-preview-data-preview-data"),
            TransferFileInfo("notes.txt", 12, "text/plain")
        )
        val identity = store.identity()
        val request = requestJson(store, transferId, timestamp, files)
        val body = JSONObject(request.requestJson)
        assertEquals(identity.deviceId, body.getString("senderId"))
        assertEquals(identity.publicKey, body.getString("senderPublicKey"))
        assertEquals("LOBBY-Sender", body.getString("senderName"))
        assertEquals(request.ephemeralPublicKey, body.getString("senderEphemeralPublicKey"))
        assertEquals(8L * 1024L * 1024L, body.getLong("chunkSize"))
        assertEquals(2, body.getJSONArray("files").length())

        val used = ConcurrentHashMap.newKeySet<String>()
        val valid = verify(store, transferId, timestamp, files, used = used)
            as LobbyTransferProtocol.RequestCheck.Valid
        assertEquals(files, valid.files)
        assertEquals(2060L, valid.totalBytes)
        assertEquals(true, transferId in used)
    }

    @Test
    fun `short previews are dropped and invalid transfer ids do not consume replay slots`() {
        val store = peer()
        val timestamp = 1_700_000_000_000L
        val files = listOf(TransferFileInfo("photo.jpg", 10, "image/jpeg", "preview-data"))
        val valid = verify(store, "0123456789abcdef0123456789abcdef", timestamp, files)
            as LobbyTransferProtocol.RequestCheck.Valid
        assertEquals(
            listOf(TransferFileInfo("photo.jpg", 10, "image/jpeg", null)),
            valid.files
        )

        val used = ConcurrentHashMap.newKeySet<String>()
        val rejected = verify(store, "../not-a-transfer-id", timestamp, files, used = used)
            as LobbyTransferProtocol.RequestCheck.Rejected
        assertEquals(400, rejected.statusCode)
        assertEquals(0, used.size)
    }

    @Test
    fun `verification rejects invalid signatures, timestamps, sizes and replays`() {
        val store = peer()
        val identity = store.identity()
        val transferId = "0123456789abcdef0123456789abcdef"
        val timestamp = 1_700_000_000_000L
        val files = listOf(TransferFileInfo("file.bin", 10, "application/octet-stream"))
        val request = requestJson(store, transferId, timestamp, files)
        val body = JSONObject(request.requestJson)

        fun check(
            signature: String = body.getString("signature"),
            rawFilesJson: String = LobbyWire.filesArray(files),
            trusted: TrustedPeerInfo? = null,
            used: MutableSet<String> = ConcurrentHashMap.newKeySet(),
            now: Long = timestamp,
            chunkSize: Long = 8L * 1024L * 1024L
        ) = LobbyTransferProtocol.verifyRequest(
            transferId = transferId,
            timestamp = timestamp,
            senderId = identity.deviceId,
            senderPublicKey = identity.publicKey,
            chunkSize = chunkSize,
            senderEphemeralPublicKey = request.ephemeralPublicKey,
            senderName = "LOBBY-Sender",
            signature = signature,
            filesJson = body.getJSONArray("files"),
            rawFilesJson = rawFilesJson,
            trustedPeer = trusted,
            usedTransferIds = used,
            now = now,
            sanitizeName = { it },
            normalizePreview = { it.takeIf(String::isNotBlank) }
        )

        val badSignature = check(signature = store.sign("wrong".toByteArray()))
            as LobbyTransferProtocol.RequestCheck.Rejected
        assertEquals(403, badSignature.statusCode)
        assertEquals("Transfer request signature failed", badSignature.message)

        val stale = check(now = timestamp + 300_001L) as LobbyTransferProtocol.RequestCheck.Rejected
        assertEquals(400, stale.statusCode)
        assertEquals("Invalid transfer request", stale.message)

        val badChunk = check(chunkSize = 123L) as LobbyTransferProtocol.RequestCheck.Rejected
        assertEquals(400, badChunk.statusCode)
        assertEquals("Invalid chunk size", badChunk.message)

        val trustedMismatch = check(
            trusted = TrustedPeerInfo(identity.deviceId, "Remote", "other-key", 0L)
        ) as LobbyTransferProtocol.RequestCheck.Rejected
        assertEquals(403, trustedMismatch.statusCode)
        assertEquals("Trusted identity mismatch", trustedMismatch.message)

        val used = ConcurrentHashMap.newKeySet<String>()
        assertEquals(LobbyTransferProtocol.RequestCheck.Valid(files, 10L), check(used = used))
        val replay = check(used = used) as LobbyTransferProtocol.RequestCheck.Rejected
        assertEquals(409, replay.statusCode)
        assertEquals("Transfer request was already used", replay.message)

        val badFiles = listOf(TransferFileInfo("bad.bin", -1, "application/octet-stream"))
        val badId = "abcdef0123456789abcdef0123456789"
        val invalidSize = verify(
            store,
            badId,
            timestamp,
            badFiles,
            rawFilesJson = LobbyWire.filesArray(badFiles)
        ) as LobbyTransferProtocol.RequestCheck.Rejected
        assertEquals(400, invalidSize.statusCode)
        assertEquals("File size is invalid or total size overflows", invalidSize.message)
    }

    @Test
    fun `cancellation request verifies and rejects stale or wrong sender`() {
        val store = peer()
        val identity = store.identity()
        val transferId = "0123456789abcdef0123456789abcdef"
        val timestamp = 1_700_000_000_000L
        val body = LobbyTransferProtocol.cancellationRequestJson(
            transferId = transferId,
            senderId = identity.deviceId,
            timestamp = timestamp,
            sign = store::sign
        )
        val parsed = JSONObject(body)
        assertEquals(identity.deviceId, parsed.getString("senderId"))
        assertEquals(timestamp, parsed.getLong("timestamp"))
        assertEquals(
            LobbyTransferProtocol.CancellationCheck.Valid,
            LobbyTransferProtocol.verifyCancellation(
                transferId = transferId,
                senderId = identity.deviceId,
                timestamp = timestamp,
                signature = parsed.getString("signature"),
                expectedSenderId = identity.deviceId,
                senderPublicKey = identity.publicKey,
                now = timestamp
            )
        )
        val wrongSender = LobbyTransferProtocol.verifyCancellation(
            transferId = transferId,
            senderId = "other",
            timestamp = timestamp,
            signature = parsed.getString("signature"),
            expectedSenderId = identity.deviceId,
            senderPublicKey = identity.publicKey,
            now = timestamp
        ) as LobbyTransferProtocol.CancellationCheck.Rejected
        assertEquals(403, wrongSender.statusCode)
        assertEquals("Transfer cancellation identity is invalid", wrongSender.message)

        val stale = LobbyTransferProtocol.verifyCancellation(
            transferId = transferId,
            senderId = identity.deviceId,
            timestamp = timestamp,
            signature = parsed.getString("signature"),
            expectedSenderId = identity.deviceId,
            senderPublicKey = identity.publicKey,
            now = timestamp + 120_001L
        ) as LobbyTransferProtocol.CancellationCheck.Rejected
        assertEquals("Transfer cancellation identity is invalid", stale.message)

        val badSignature = LobbyTransferProtocol.verifyCancellation(
            transferId = transferId,
            senderId = identity.deviceId,
            timestamp = timestamp,
            signature = store.sign("wrong".toByteArray()),
            expectedSenderId = identity.deviceId,
            senderPublicKey = identity.publicKey,
            now = timestamp
        ) as LobbyTransferProtocol.CancellationCheck.Rejected
        assertEquals("Transfer cancellation signature failed", badSignature.message)
    }
}
