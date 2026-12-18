package app.localbridge.shared.core

import org.json.JSONObject

/**
 * Sender-side transfer approval polling shared by the Android and desktop
 * clients. Callers provide the HTTP status fetch and platform UI/cancellation
 * callbacks while the state machine and verification stay identical.
 */
object LobbyTransferFlow {
    fun awaitAcceptance(
        transferId: String,
        initialState: String,
        expectedReceiverId: String,
        senderId: String,
        trustedReceiverKey: String,
        fetchTransferStatus: () -> JSONObject,
        isCancelled: () -> Boolean,
        onWaiting: () -> Unit = {},
        sleep: (Long) -> Unit = { Thread.sleep(it) }
    ): JSONObject {
        var state = initialState
        repeat(300) {
            if (isCancelled()) throw InterruptedException("Transfer cancelled")
            when (state) {
                "declined" -> throw java.io.IOException("The receiving device declined the transfer")
                "failed", "cancelled" ->
                    throw java.io.IOException("Receiver could not prepare the transfer")
                "accepted", "receiving" -> {
                    val response = fetchTransferStatus()
                    return LobbyProtocolJson.requireAcceptedReceiver(
                        response = response,
                        transferId = transferId,
                        expectedReceiverId = expectedReceiverId,
                        senderId = senderId,
                        trustedReceiverKey = trustedReceiverKey
                    )
                }
            }
            onWaiting()
            sleep(1_000L)
            state = fetchTransferStatus().optString("status", "pending")
        }
        throw java.io.IOException("Receiver did not respond to the transfer request")
    }
}
