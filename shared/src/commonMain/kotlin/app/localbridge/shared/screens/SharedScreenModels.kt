package app.localbridge.shared.screens

import app.localbridge.shared.TransferFileInfo

/** Platform-neutral UI state for a pending local pairing request. */
data class PairingRequestUi(
    val nonce: String,
    val name: String,
    val code: String
)

/** Platform-neutral UI state for an active or pending incoming transfer. */
data class IncomingTransferUi(
    val id: String,
    val senderName: String,
    val files: List<TransferFileInfo>,
    val totalBytes: Long,
    val receivedBytes: Long,
    val speedBytesPerSecond: Double,
    val etaSeconds: Long?,
    val status: String,
    val fileReceivedBytes: List<Long>
)

/** Platform-neutral UI item representing a queued outgoing file. */
data class QueuedSendFileUi(
    val name: String,
    val size: Long,
    val mimeType: String
)

/** Platform-neutral summary for a saved or latest benchmark measurement. */
data class BenchmarkSummaryUi(
    val headline: String
)
