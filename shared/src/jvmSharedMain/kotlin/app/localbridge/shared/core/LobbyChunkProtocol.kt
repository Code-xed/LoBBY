package app.localbridge.shared.core

/**
 * Chunk route and encrypted-length validation shared by the native receivers.
 * Handlers keep their transfer lookup, session authentication, in-flight
 * tracking, persistence and platform HTTP error mapping.
 */
object LobbyChunkProtocol {
    data class ChunkRoute(
        val transferId: String,
        val fileIndex: Int,
        val chunkIndex: Int
    )

    sealed class RouteCheck {
        data class Valid(val route: ChunkRoute) : RouteCheck()
        data class Rejected(val statusCode: Int, val message: String) : RouteCheck()
    }

    data class ChunkWindow(
        val offset: Long,
        val length: Long,
        val encryptedLength: Long,
        val contentLength: Long
    )

    sealed class WindowCheck {
        data class Valid(val window: ChunkWindow) : WindowCheck()
        data class Rejected(val statusCode: Int, val message: String) : WindowCheck()
    }

    fun parseRoute(path: String): RouteCheck {
        val match = LobbyRoutes.TRANSFER_CHUNK.matchEntire(path)
            ?: return RouteCheck.Rejected(400, "Invalid chunk route")
        val transferId = match.groupValues[1]
        if (!LobbyRoutes.TRANSFER_ID.matches(transferId)) {
            return RouteCheck.Rejected(400, "Invalid chunk route")
        }
        val fileIndex = match.groupValues[2].toIntOrNull()
        val chunkIndex = match.groupValues[3].toIntOrNull()
        if (fileIndex == null || fileIndex < 0 || chunkIndex == null || chunkIndex < 0) {
            return RouteCheck.Rejected(400, "Invalid chunk route")
        }
        return RouteCheck.Valid(
            ChunkRoute(
                transferId = transferId,
                fileIndex = fileIndex,
                chunkIndex = chunkIndex
            )
        )
    }

    fun validateWindow(
        route: ChunkRoute,
        fileSize: Long,
        chunkSize: Long,
        contentLengthHeader: String?
    ): WindowCheck {
        val range = LobbyWire.chunkRange(fileSize, chunkSize, route.chunkIndex)
            ?: return WindowCheck.Rejected(400, "Chunk index is out of range")
        val expectedLength = range.length
        val expectedEncryptedLength = LobbyCrypto.encryptedLength(expectedLength)
        val contentLength = contentLengthHeader?.toLongOrNull()
            ?: return WindowCheck.Rejected(411, "Chunk content length is required")
        if (contentLength != expectedEncryptedLength) {
            return WindowCheck.Rejected(400, "Chunk content length mismatch")
        }
        return WindowCheck.Valid(
            ChunkWindow(
                offset = range.offset,
                length = expectedLength,
                encryptedLength = expectedEncryptedLength,
                contentLength = contentLength
            )
        )
    }

    fun awaitInFlightChunks(
        timeoutMs: Long = 10_000L,
        pollIntervalMs: Long = 40L,
        nowMs: () -> Long = { System.currentTimeMillis() },
        sleep: (Long) -> Unit = { Thread.sleep(it) },
        hasInFlight: () -> Boolean
    ): Boolean {
        val deadline = nowMs() + timeoutMs
        while (hasInFlight() && nowMs() < deadline) {
            sleep(pollIntervalMs)
        }
        return !hasInFlight()
    }

    fun drainStream(input: java.io.InputStream, byteCount: Long) {
        if (byteCount <= 0L) return
        val buffer = ByteArray(64 * 1024)
        var remaining = byteCount
        while (remaining > 0L) {
            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (read < 0) break
            remaining -= read
        }
    }

    sealed class CompletionCheck {
        data object Ready : CompletionCheck()
        data object AlreadyCompleted : CompletionCheck()
        data class Rejected(val statusCode: Int, val message: String) : CompletionCheck()
    }

    data class FileChunkState(
        val fileSize: Long,
        val completedChunks: Int
    )

    fun checkCompletionStart(state: String): CompletionCheck = when (state) {
        "completed" -> CompletionCheck.AlreadyCompleted
        "accepted", "receiving", "finalizing" -> CompletionCheck.Ready
        "paused" -> CompletionCheck.Rejected(409, "Transfer is paused")
        else -> CompletionCheck.Rejected(409, "Transfer is not active")
    }

    fun hasAllChunks(files: List<FileChunkState>, chunkSize: Long): Boolean =
        files.all { it.completedChunks >= LobbyWire.chunkCount(it.fileSize, chunkSize) }
}
