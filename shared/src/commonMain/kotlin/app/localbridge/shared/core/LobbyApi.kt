package app.localbridge.shared.core

/**
 * Canonical LoBBY native HTTP routes.
 *
 * Android, desktop, and future clients share this table so route changes are a
 * compile-time edit instead of a silent wire break between platforms.
 */
object LobbyApi {
    const val ROOT = "/api/lobby/v1"

    const val IDENTITY = "$ROOT/identity"
    const val PAIR_REQUEST = "$ROOT/pair/request"
    const val PAIR_REQUESTS = "$ROOT/pair/requests"
    const val PAIR_STATUS = "$ROOT/pair/status"
    const val TRANSFER_REQUEST = "$ROOT/transfers/request"
    const val TRANSFER_PENDING = "$ROOT/transfers/pending"
    const val BENCHMARK = "$ROOT/benchmark"

    fun pairStatus(nonce: String): String = "$PAIR_STATUS?nonce=$nonce"

    fun transfer(transferId: String): String = "$ROOT/transfers/$transferId"

    fun transferComplete(transferId: String): String = "${transfer(transferId)}/complete"

    fun transferCancel(transferId: String): String = "${transfer(transferId)}/cancel"

    fun transferPause(transferId: String): String = "${transfer(transferId)}/pause"

    fun transferResume(transferId: String): String = "${transfer(transferId)}/resume"

    fun transferChunk(transferId: String, fileIndex: Int, chunkIndex: Int): String =
        "${transfer(transferId)}/files/$fileIndex/chunks/$chunkIndex"

    fun benchmark(testId: String): String = "$BENCHMARK/$testId"

    fun benchmarkChunk(
        testId: String,
        fileCount: Int,
        chunksPerFile: Int,
        fileIndex: Int,
        chunkIndex: Int
    ): String = "$BENCHMARK/$testId/$fileCount/$chunksPerFile/$fileIndex/$chunkIndex"
}
