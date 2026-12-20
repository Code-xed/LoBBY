package app.localbridge.desktop.core

import app.localbridge.shared.core.LobbyProtocolJson
import app.localbridge.shared.core.LobbyWire
import org.json.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Path

class SharedProtocolJsonTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun `accepted receiver response verifies session transcript`() {
        val receiver = IdentityStore(temp.resolve("receiver").toFile())
        val identity = receiver.identity()
        val transferId = "transfer-123"
        val senderId = "sender-device"
        val ephemeralKey = "receiver-ephemeral-key"
        val transcript = LobbyWire.sessionTranscript(
            transferId = transferId,
            senderId = senderId,
            receiverId = identity.deviceId,
            receiverEphemeralPublicKey = ephemeralKey
        ).toByteArray(Charsets.UTF_8)
        val response = JSONObject()
            .put("receiverDeviceId", identity.deviceId)
            .put("receiverEphemeralPublicKey", ephemeralKey)
            .put("receiverEphemeralSignature", receiver.sign(transcript))

        val accepted = LobbyProtocolJson.requireAcceptedReceiver(
            response = response,
            transferId = transferId,
            expectedReceiverId = identity.deviceId,
            senderId = senderId,
            trustedReceiverKey = identity.publicKey
        )
        assertSame(response, accepted)

        val incomplete = assertThrows(IOException::class.java) {
            LobbyProtocolJson.requireAcceptedReceiver(
                response = JSONObject(response.toString()).put("receiverDeviceId", "other"),
                transferId = transferId,
                expectedReceiverId = identity.deviceId,
                senderId = senderId,
                trustedReceiverKey = identity.publicKey
            )
        }
        assertEquals("Receiver session identity is incomplete", incomplete.message)

        val blankSignature = assertThrows(IOException::class.java) {
            LobbyProtocolJson.requireAcceptedReceiver(
                response = JSONObject(response.toString()).put("receiverEphemeralSignature", ""),
                transferId = transferId,
                expectedReceiverId = identity.deviceId,
                senderId = senderId,
                trustedReceiverKey = identity.publicKey
            )
        }
        assertEquals("Receiver session identity is incomplete", blankSignature.message)

        val badSignature = assertThrows(IOException::class.java) {
            LobbyProtocolJson.requireAcceptedReceiver(
                response = JSONObject(response.toString())
                    .put("receiverEphemeralSignature", receiver.sign("wrong transcript".toByteArray())),
                transferId = transferId,
                expectedReceiverId = identity.deviceId,
                senderId = senderId,
                trustedReceiverKey = identity.publicKey
            )
        }
        assertEquals("Receiver session authentication failed", badSignature.message)
    }

    @Test
    fun `chunk progress json matches receiver payload`() {
        val json = LobbyProtocolJson.chunkProgressJson(12, 100)
        assertEquals("receiving", json.getString("status"))
        assertEquals(12L, json.getLong("receivedBytes"))
        assertEquals(100L, json.getLong("totalBytes"))
    }
}
