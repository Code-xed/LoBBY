package app.localbridge.desktop.core

import app.localbridge.shared.core.LobbyApi
import app.localbridge.shared.core.LobbyChunkProtocol
import app.localbridge.shared.core.LobbyCrypto
import app.localbridge.shared.core.LobbyIdentityCrypto
import app.localbridge.shared.core.LobbyPairingProtocol
import app.localbridge.shared.core.LobbyTransferProtocol
import app.localbridge.shared.core.LobbyWire
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class ReceiverProtocolTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun `parses chunk routes and validates encrypted chunk lengths`() {
        val transferId = "0123456789abcdef0123456789abcdef"
        val routeCheck = LobbyChunkProtocol.parseRoute(LobbyApi.transferChunk(transferId, 1, 2))
            as LobbyChunkProtocol.RouteCheck.Valid
        val route = routeCheck.route
        assertEquals(transferId, route.transferId)
        assertEquals(1, route.fileIndex)
        assertEquals(2, route.chunkIndex)

        val missing = LobbyChunkProtocol.parseRoute("/api/lobby/v1/transfers/$transferId/files/1") as
            LobbyChunkProtocol.RouteCheck.Rejected
        assertEquals(400, missing.statusCode)
        assertEquals("Invalid chunk route", missing.message)

        val encryptedLength = LobbyCrypto.encryptedLength(200)
        val window = LobbyChunkProtocol.validateWindow(
            route = route,
            fileSize = 1000,
            chunkSize = 400,
            contentLengthHeader = encryptedLength.toString()
        ) as LobbyChunkProtocol.WindowCheck.Valid
        assertEquals(800L, window.window.offset)
        assertEquals(200L, window.window.length)
        assertEquals(encryptedLength, window.window.encryptedLength)
        assertEquals(encryptedLength, window.window.contentLength)

        val outOfRange = LobbyChunkProtocol.validateWindow(
            route = route.copy(chunkIndex = 3),
            fileSize = 1000,
            chunkSize = 400,
            contentLengthHeader = encryptedLength.toString()
        ) as LobbyChunkProtocol.WindowCheck.Rejected
        assertEquals(400, outOfRange.statusCode)
        assertEquals("Chunk index is out of range", outOfRange.message)

        val missingLength = LobbyChunkProtocol.validateWindow(
            route = route,
            fileSize = 1000,
            chunkSize = 400,
            contentLengthHeader = null
        ) as LobbyChunkProtocol.WindowCheck.Rejected
        assertEquals(411, missingLength.statusCode)
        assertEquals("Chunk content length is required", missingLength.message)

        val mismatch = LobbyChunkProtocol.validateWindow(
            route = route,
            fileSize = 1000,
            chunkSize = 400,
            contentLengthHeader = "12"
        ) as LobbyChunkProtocol.WindowCheck.Rejected
        assertEquals(400, mismatch.statusCode)
        assertEquals("Chunk content length mismatch", mismatch.message)
    }

    @Test
    fun `establishes a receiver session matching sender key derivation`() {
        val receiver = IdentityStore(temp.resolve("receiver").toFile())
        val receiverIdentity = receiver.identity()
        val transferId = "fedcba9876543210fedcba9876543210"
        val senderId = "0123456789abcdef0123456789abcdef"
        val senderEphemeral = LobbyCrypto.createEphemeralKeyPair()
        val senderEphemeralPublicKey = LobbyCrypto.encodePublicKey(senderEphemeral)

        val setup = LobbyTransferProtocol.establishReceiverSession(
            transferId = transferId,
            senderId = senderId,
            senderEphemeralPublicKey = senderEphemeralPublicKey,
            receiverId = receiverIdentity.deviceId,
            sign = receiver::sign
        ) as LobbyTransferProtocol.SessionSetup.Valid
        val session = setup.session
        val senderKey = LobbyCrypto.deriveSessionKey(
            localPrivateKey = senderEphemeral.private,
            remotePublicKeyBase64 = session.receiverEphemeralPublicKey,
            transferId = transferId,
            senderId = senderId,
            receiverId = receiverIdentity.deviceId
        )
        assertTrue(senderKey.encoded.contentEquals(session.sessionKey.encoded))

        val transcript = LobbyWire.sessionTranscript(
            transferId = transferId,
            senderId = senderId,
            receiverId = receiverIdentity.deviceId,
            receiverEphemeralPublicKey = session.receiverEphemeralPublicKey
        )
        assertTrue(
            LobbyIdentityCrypto.verify(
                receiverIdentity.publicKey,
                transcript.toByteArray(Charsets.UTF_8),
                session.receiverEphemeralSignature
            )
        )

        val rejected = LobbyTransferProtocol.establishReceiverSession(
            transferId = transferId,
            senderId = senderId,
            senderEphemeralPublicKey = "not-a-public-key",
            receiverId = receiverIdentity.deviceId,
            sign = receiver::sign
        ) as LobbyTransferProtocol.SessionSetup.Rejected
        assertEquals(400, rejected.statusCode)
        assertEquals("Invalid ephemeral session key", rejected.message)
    }

    @Test
    fun `verifies pairing requests with platform status mapping`() {
        val local = IdentityStore(temp.resolve("local").toFile())
        val remote = IdentityStore(temp.resolve("remote").toFile())
        val localIdentity = local.identity()
        val remoteIdentity = remote.identity()
        val nonce = "0123456789abcdef0123456789abcdef"
        val signature = remote.sign(
            LobbyWire.pairingPayload(remoteIdentity.deviceId, nonce, remoteIdentity.publicKey)
                .toByteArray(Charsets.UTF_8)
        )

        fun verify(
            peerId: String = remoteIdentity.deviceId,
            publicKey: String = remoteIdentity.publicKey,
            requestNonce: String = nonce,
            requestSignature: String = signature,
            invalidIdentityStatus: Int = 400,
            invalidNonceStatus: Int = invalidIdentityStatus,
            rejectBlankIdentity: Boolean = true
        ) = LobbyPairingProtocol.verifyRequest(
            peerId = peerId,
            publicKey = publicKey,
            nonce = requestNonce,
            signature = requestSignature,
            name = "LOBBY-Remote",
            rawAvatarId = "CAT",
            rawAvatarColorId = "OCEAN",
            invalidIdentityStatus = invalidIdentityStatus,
            invalidNonceStatus = invalidNonceStatus,
            rejectBlankIdentity = rejectBlankIdentity,
            localIdentity = local::identity
        )

        val valid = verify() as LobbyPairingProtocol.RequestCheck.Valid
        assertEquals(remoteIdentity.deviceId, valid.request.peerId)
        assertEquals("cat", valid.request.avatarId)
        assertEquals("ocean", valid.request.avatarColorId)
        assertEquals(localIdentity, valid.localIdentity)
        assertEquals(
            LobbyIdentityCrypto.pairingCode(remoteIdentity.publicKey, localIdentity.publicKey, nonce),
            valid.request.code
        )

        val desktopBlank = verify(peerId = "") as LobbyPairingProtocol.RequestCheck.Rejected
        assertEquals(400, desktopBlank.statusCode)
        assertEquals("Invalid device identity", desktopBlank.message)

        val androidBlank = verify(
            peerId = "",
            invalidIdentityStatus = 403,
            rejectBlankIdentity = false
        ) as LobbyPairingProtocol.RequestCheck.Rejected
        assertEquals(403, androidBlank.statusCode)
        assertEquals("Invalid device identity", androidBlank.message)

        val desktopShortNonce = verify(requestNonce = "short") as LobbyPairingProtocol.RequestCheck.Rejected
        assertEquals(400, desktopShortNonce.statusCode)
        assertEquals("Invalid device identity", desktopShortNonce.message)

        val androidShortNonce = verify(
            requestNonce = "short",
            invalidIdentityStatus = 403,
            rejectBlankIdentity = false
        ) as LobbyPairingProtocol.RequestCheck.Rejected
        assertEquals(403, androidShortNonce.statusCode)

        val mismatch = verify(peerId = localIdentity.deviceId) as LobbyPairingProtocol.RequestCheck.Rejected
        assertEquals(403, mismatch.statusCode)
        assertEquals("Invalid device identity", mismatch.message)

        val badSignature = verify(requestSignature = "00") as LobbyPairingProtocol.RequestCheck.Rejected
        assertEquals(403, badSignature.statusCode)
        assertEquals("Identity signature failed", badSignature.message)
        assertFalse(remote.peers().any { it.deviceId == localIdentity.deviceId })
    }

    @Test
    fun `awaits in-flight chunks until cleared or deadline expires`() {
        var now = 1_000L
        var remainingPolls = 2
        val cleared = LobbyChunkProtocol.awaitInFlightChunks(
            timeoutMs = 500L,
            pollIntervalMs = 40L,
            nowMs = { now },
            sleep = { dt -> now += dt; remainingPolls-- },
            hasInFlight = { remainingPolls > 0 }
        )
        assertTrue(cleared)
        assertEquals(1_080L, now)

        var stuckNow = 1_000L
        val timedOut = LobbyChunkProtocol.awaitInFlightChunks(
            timeoutMs = 100L,
            pollIntervalMs = 40L,
            nowMs = { stuckNow },
            sleep = { dt -> stuckNow += dt },
            hasInFlight = { true }
        )
        assertFalse(timedOut)

        val remainingStream = java.io.ByteArrayInputStream(byteArrayOf(1, 2, 3, 4, 5))
        LobbyChunkProtocol.drainStream(remainingStream, 3L)
        assertEquals(2, remainingStream.available())
    }

    @Test
    fun `checks pairing TTL expiry and active status boundaries`() {
        val created = 10_000L
        assertFalse(LobbyPairingProtocol.isExpired(created, nowMs = created + LobbyPairingProtocol.PAIR_TTL_MS))
        assertTrue(LobbyPairingProtocol.isExpired(created, nowMs = created + LobbyPairingProtocol.PAIR_TTL_MS + 1L))

        assertTrue(LobbyPairingProtocol.isActive("pending", created, nowMs = created + LobbyPairingProtocol.PAIR_TTL_MS - 1L))
        assertFalse(LobbyPairingProtocol.isActive("pending", created, nowMs = created + LobbyPairingProtocol.PAIR_TTL_MS))
        assertFalse(LobbyPairingProtocol.isActive("accepted", created, nowMs = created + 1_000L))
    }

    @Test
    fun `validates completion states and chunk completeness`() {
        assertEquals(LobbyChunkProtocol.CompletionCheck.AlreadyCompleted, LobbyChunkProtocol.checkCompletionStart("completed"))
        assertEquals(LobbyChunkProtocol.CompletionCheck.Ready, LobbyChunkProtocol.checkCompletionStart("accepted"))
        assertEquals(LobbyChunkProtocol.CompletionCheck.Ready, LobbyChunkProtocol.checkCompletionStart("receiving"))

        listOf("pending", "declined", "cancelled", "failed").forEach { state ->
            val rejected = LobbyChunkProtocol.checkCompletionStart(state) as LobbyChunkProtocol.CompletionCheck.Rejected
            assertEquals(409, rejected.statusCode)
            assertEquals("Transfer is not active", rejected.message)
        }

        val chunkSize = 400L
        val complete = listOf(
            LobbyChunkProtocol.FileChunkState(fileSize = 1_000L, completedChunks = 3),
            LobbyChunkProtocol.FileChunkState(fileSize = 0L, completedChunks = 0)
        )
        assertTrue(LobbyChunkProtocol.hasAllChunks(complete, chunkSize))

        val missing = listOf(
            LobbyChunkProtocol.FileChunkState(fileSize = 1_000L, completedChunks = 2),
            LobbyChunkProtocol.FileChunkState(fileSize = 0L, completedChunks = 0)
        )
        assertFalse(LobbyChunkProtocol.hasAllChunks(missing, chunkSize))
    }
}
