package app.localbridge.desktop.core

import app.localbridge.shared.core.LobbyTransferFlow
import app.localbridge.shared.core.LobbyWire
import org.json.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Path

class TransferFlowTest {
    @TempDir
    lateinit var temp: Path

    private data class Receiver(val id: String, val key: String, val ephemeral: String, val signature: String)

    private fun receiver(transferId: String, senderId: String): Receiver {
        val store = IdentityStore(temp.resolve("receiver").toFile())
        val identity = store.identity()
        val ephemeral = "receiver-ephemeral-key"
        val transcript = LobbyWire.sessionTranscript(
            transferId = transferId,
            senderId = senderId,
            receiverId = identity.deviceId,
            receiverEphemeralPublicKey = ephemeral
        )
        return Receiver(
            id = identity.deviceId,
            key = identity.publicKey,
            ephemeral = ephemeral,
            signature = store.sign(transcript.toByteArray(Charsets.UTF_8))
        )
    }

    private fun acceptedResponse(receiver: Receiver): JSONObject = JSONObject()
        .put("status", "accepted")
        .put("receiverDeviceId", receiver.id)
        .put("receiverEphemeralPublicKey", receiver.ephemeral)
        .put("receiverEphemeralSignature", receiver.signature)

    @Test
    fun `accepted initial state validates receiver without sleeping`() {
        val transferId = "0123456789abcdef0123456789abcdef"
        val senderId = "sender"
        val receiver = receiver(transferId, senderId)
        var waits = 0
        val result = LobbyTransferFlow.awaitAcceptance(
            transferId = transferId,
            initialState = "accepted",
            expectedReceiverId = receiver.id,
            senderId = senderId,
            trustedReceiverKey = receiver.key,
            fetchTransferStatus = { acceptedResponse(receiver) },
            isCancelled = { false },
            onWaiting = { waits++ },
            sleep = { error("should not sleep when already accepted") }
        )
        assertEquals(receiver.id, result.getString("receiverDeviceId"))
        assertEquals(0, waits)
    }

    @Test
    fun `pending state waits then fetches accepted receiver`() {
        val transferId = "0123456789abcdef0123456789abcdef"
        val senderId = "sender"
        val receiver = receiver(transferId, senderId)
        var waits = 0
        val responses = ArrayDeque(
            listOf(
                JSONObject().put("status", "pending"),
                JSONObject().put("status", "accepted"),
                acceptedResponse(receiver)
            )
        )
        val result = LobbyTransferFlow.awaitAcceptance(
            transferId = transferId,
            initialState = "pending",
            expectedReceiverId = receiver.id,
            senderId = senderId,
            trustedReceiverKey = receiver.key,
            fetchTransferStatus = { responses.removeFirst() },
            isCancelled = { false },
            onWaiting = { waits++ },
            sleep = {}
        )
        assertEquals(receiver.id, result.getString("receiverDeviceId"))
        assertEquals(1, waits)
    }

    @Test
    fun `declined failed and cancelled states fail without status fetch`() {
        listOf(
            "declined" to "The receiving device declined the transfer",
            "failed" to "Receiver could not prepare the transfer",
            "cancelled" to "Receiver could not prepare the transfer"
        ).forEach { (state, expected) ->
            val error = assertThrows(IOException::class.java) {
                LobbyTransferFlow.awaitAcceptance(
                    transferId = "id",
                    initialState = state,
                    expectedReceiverId = "receiver",
                    senderId = "sender",
                    trustedReceiverKey = "key",
                    fetchTransferStatus = { error("must not fetch") },
                    isCancelled = { false },
                    sleep = { error("must not sleep") }
                )
            }
            assertEquals(expected, error.message)
        }
        assertThrows(InterruptedException::class.java) {
            LobbyTransferFlow.awaitAcceptance(
                transferId = "id",
                initialState = "pending",
                expectedReceiverId = "receiver",
                senderId = "sender",
                trustedReceiverKey = "key",
                fetchTransferStatus = { error("must not fetch") },
                isCancelled = { true },
                sleep = { error("must not sleep") }
            )
        }
    }

    @Test
    fun `pending forever times out after 300 polls`() {
        var polls = 0
        val error = assertThrows(IOException::class.java) {
            LobbyTransferFlow.awaitAcceptance(
                transferId = "id",
                initialState = "pending",
                expectedReceiverId = "receiver",
                senderId = "sender",
                trustedReceiverKey = "key",
                fetchTransferStatus = {
                    polls++
                    JSONObject().put("status", "pending")
                },
                isCancelled = { false },
                sleep = {}
            )
        }
        assertEquals("Receiver did not respond to the transfer request", error.message)
        assertEquals(300, polls)
    }

    @Test
    fun `accepted response requires signed receiver transcript`() {
        val transferId = "0123456789abcdef0123456789abcdef"
        val receiver = receiver(transferId, "sender")
        val bad = acceptedResponse(receiver).put("receiverEphemeralSignature", "bad")
        val error = assertThrows(IOException::class.java) {
            LobbyTransferFlow.awaitAcceptance(
                transferId = transferId,
                initialState = "accepted",
                expectedReceiverId = receiver.id,
                senderId = "sender",
                trustedReceiverKey = receiver.key,
                fetchTransferStatus = { bad },
                isCancelled = { false },
                sleep = {}
            )
        }
        assertEquals("Receiver session authentication failed", error.message)
    }
}
