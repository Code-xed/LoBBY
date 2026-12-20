package app.localbridge.shared.core

import app.localbridge.shared.TransferFileInfo

/**
 * Byte-exact wire formatting shared by every LoBBY client.
 *
 * Signatures cover these strings, so escaping and field order are protocol
 * details, not presentation details. Android's `JSONStringer` is the reference
 * for quoting; keep this object dependency-free so it runs on every target.
 */
object LobbyWire {
    const val SESSION_HEADER = "X-LoBBY-Session"

    data class ChunkRange(val offset: Long, val length: Long)

    data class SpeedSample(
        val bytesPerSecond: Double,
        val lastSpeedBytes: Long,
        val lastSpeedAtNanos: Long
    )

    /**
     * Quotes a string exactly like Android's `org.json.JSONStringer`, including
     * the `\/` escape. Transfer request signatures cover the serialized file
     * list, and Android re-serializes that list while verifying, so byte parity
     * matters.
     */
    fun jsonQuote(value: String): String {
        val out = StringBuilder(value.length + 2)
        out.append('"')
        for (c in value) {
            when (c) {
                '"', '\\', '/' -> out.append('\\').append(c)
                '\t' -> out.append("\\t")
                '\b' -> out.append("\\b")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\u000C' -> out.append("\\f")
                else -> if (c.code <= 0x1F) {
                    out.append("\\u")
                    out.append(c.code.toString(16).padStart(4, '0'))
                } else {
                    out.append(c)
                }
            }
        }
        return out.append('"').toString()
    }

    /** Serializes the transfer file list exactly as Android signs it. */
    fun filesArray(files: List<TransferFileInfo>): String = buildString {
        append('[')
        files.forEachIndexed { index, file ->
            if (index > 0) append(',')
            append("{\"name\":").append(jsonQuote(file.name))
            append(",\"size\":").append(file.size)
            append(",\"mime\":").append(jsonQuote(file.mimeType))
            file.preview?.takeIf { it.isNotBlank() }?.let {
                append(",\"preview\":").append(jsonQuote(it))
            }
            append('}')
        }
        append(']')
    }

    /**
     * Serializes a transfer request using the exact Android field order so the
     * embedded `files` array survives as the signed byte sequence on every target.
     */
    fun transferRequestJson(
        transferId: String,
        timestamp: Long,
        senderId: String,
        senderPublicKey: String,
        senderName: String,
        senderEphemeralPublicKey: String,
        chunkSize: Long,
        files: List<TransferFileInfo>,
        signature: String
    ): String = buildString {
        append("{\"transferId\":").append(jsonQuote(transferId))
        append(",\"timestamp\":").append(timestamp)
        append(",\"senderId\":").append(jsonQuote(senderId))
        append(",\"senderPublicKey\":").append(jsonQuote(senderPublicKey))
        append(",\"senderName\":").append(jsonQuote(senderName))
        append(",\"senderEphemeralPublicKey\":").append(jsonQuote(senderEphemeralPublicKey))
        append(",\"chunkSize\":").append(chunkSize)
        append(",\"files\":").append(filesArray(files))
        append(",\"signature\":").append(jsonQuote(signature))
        append('}')
    }

    fun pairingPayload(deviceId: String, nonce: String, publicKey: String): String =
        "PAIR|$deviceId|$nonce|$publicKey"

    fun sessionTranscript(
        transferId: String,
        senderId: String,
        receiverId: String,
        receiverEphemeralPublicKey: String
    ): String = "SESSION|$transferId|$senderId|$receiverId|$receiverEphemeralPublicKey"

    fun transferCanonical(
        transferId: String,
        timestamp: Long,
        senderId: String,
        senderPublicKey: String,
        files: List<TransferFileInfo>,
        chunkSize: Long,
        senderEphemeralPublicKey: String,
        senderName: String
    ): String = transferCanonicalWithFilesJson(
        transferId = transferId,
        timestamp = timestamp,
        senderId = senderId,
        senderPublicKey = senderPublicKey,
        filesJson = filesArray(files),
        chunkSize = chunkSize,
        senderEphemeralPublicKey = senderEphemeralPublicKey,
        senderName = senderName
    )

    /**
     * Variant for receivers that verify against the file array as it arrived on
     * the wire. The receiver re-serializes its parsed `JSONArray`, so passing
     * that exact string keeps both sides on the same bytes.
     */
    fun transferCanonicalWithFilesJson(
        transferId: String,
        timestamp: Long,
        senderId: String,
        senderPublicKey: String,
        filesJson: String,
        chunkSize: Long,
        senderEphemeralPublicKey: String,
        senderName: String
    ): String = buildString {
        append(transferId).append('|')
        append(timestamp).append('|')
        append(senderId).append('|')
        append(senderPublicKey).append('|')
        append(filesJson).append('|')
        append(chunkSize).append('|')
        append(senderEphemeralPublicKey).append('|')
        append(senderName)
    }

    fun cancellationCanonical(transferId: String, senderId: String, timestamp: Long): String =
        "CANCEL|$transferId|$senderId|$timestamp"

    const val BENCHMARK_HEADER = "X-LoBBY-Benchmark"

    fun benchmarkCanonical(
        deviceId: String,
        timestamp: Long,
        nonce: String,
        testId: String,
        fileCount: Int,
        chunksPerFile: Int,
        fileIndex: Int,
        chunkIndex: Int,
        payloadSize: Int
    ): String = "BENCH|$deviceId|$timestamp|$nonce|$testId|$fileCount|$chunksPerFile|$fileIndex|$chunkIndex|$payloadSize"

    fun benchmarkCleanupCanonical(
        deviceId: String,
        timestamp: Long,
        nonce: String,
        testId: String
    ): String = "BENCH-CLEAN|$deviceId|$timestamp|$nonce|$testId"

    fun benchmarkHeaderValue(
        deviceId: String,
        timestamp: Long,
        nonce: String,
        signature: String
    ): String = "$deviceId:$timestamp:$nonce:$signature"

    fun validBenchmarkPayloadSize(size: Long): Boolean = size in (64L * 1024L)..(16L * 1024L * 1024L)

    fun validBenchmarkChunkConfig(
        fileCount: Int,
        chunksPerFile: Int,
        fileIndex: Int,
        chunkIndex: Int
    ): Boolean = fileCount in 1..8 &&
        chunksPerFile in 1..8 &&
        fileCount * chunksPerFile in 1..24 &&
        fileIndex in 0 until fileCount &&
        chunkIndex in 0 until chunksPerFile

    /** Deterministic benchmark payload pattern shared by both clients. */
    fun benchmarkPatternBuffer(fileIndex: Int, chunkIndex: Int): ByteArray =
        ByteArray(256 * 1024) { ((it * 31 + fileIndex * 7 + chunkIndex) and 0xff).toByte() }

    fun cancellationRequestJson(senderId: String, timestamp: Long, signature: String): String =
        "{\"senderId\":${jsonQuote(senderId)},\"timestamp\":$timestamp,\"signature\":${jsonQuote(signature)}}"

    /** Number of encrypted chunks for one file; empty files need no chunks. */
    fun chunkCount(size: Long, chunkSize: Long): Int =
        if (size <= 0L) 0 else (((size - 1L) / chunkSize) + 1L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

    /** Byte range of one chunk, or null when the index is out of range. */
    fun chunkRange(fileSize: Long, chunkSize: Long, chunkIndex: Int): ChunkRange? {
        if (fileSize <= 0L || chunkSize <= 0L || chunkIndex < 0) return null
        val offset = chunkIndex.toLong() * chunkSize
        if (offset < 0L || offset >= fileSize) return null
        return ChunkRange(offset, minOf(chunkSize, fileSize - offset))
    }

    fun transferEtaSeconds(totalBytes: Long, receivedBytes: Long, bytesPerSecond: Double): Long? =
        if (bytesPerSecond > 0.0) {
            ((totalBytes - receivedBytes).coerceAtLeast(0L) / bytesPerSecond).toLong()
        } else null

    /** Total bytes represented by completed chunk indices for one file. */
    fun receivedBytesForChunks(completedChunks: Collection<Int>, chunkSize: Long, fileSize: Long): Long {
        if (fileSize <= 0L || chunkSize <= 0L) return 0L
        return completedChunks.sumOf { chunkIndex ->
            if (chunkIndex < 0) return@sumOf 0L
            val offset = chunkIndex.toLong() * chunkSize
            if (offset >= fileSize) 0L else minOf(chunkSize, fileSize - offset)
        }
    }

    /** Exponentially smoothed transfer speed used by both native receivers. */
    fun nextSpeedSample(
        previousSpeed: Double,
        lastSpeedBytes: Long,
        lastSpeedAtNanos: Long,
        completedBytes: Long,
        nowNanos: Long,
        minIntervalNanos: Long = 250_000_000L
    ): SpeedSample? {
        val elapsed = nowNanos - lastSpeedAtNanos
        if (elapsed < minIntervalNanos) return null
        val delta = (completedBytes - lastSpeedBytes).coerceAtLeast(0L)
        val sample = delta * 1_000_000_000.0 / elapsed.toDouble()
        val speed = if (previousSpeed <= 0.0) sample else previousSpeed * 0.65 + sample * 0.35
        return SpeedSample(speed, completedBytes, nowNanos)
    }
}
