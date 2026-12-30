package app.localbridge.shared.core

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * HTTP transport for benchmark chunk uploads and cleanup requests shared by
 * the Android and desktop senders. Signing and platform-specific connection
 * options are passed by the caller.
 */
object LobbyBenchmarkTransport {
    fun sendChunk(
        baseUrl: String,
        deviceId: String,
        testId: String,
        fileCount: Int,
        chunksPerFile: Int,
        fileIndex: Int,
        chunkIndex: Int,
        payloadSize: Int,
        sign: (ByteArray) -> String,
        cancelled: () -> Boolean,
        activeConnections: MutableSet<HttpURLConnection>,
        customBytes: ByteArray? = null,
        cacheResponse: Boolean = true,
        closeConnection: Boolean = false,
        errorDetailLimit: Int? = null
    ) {
        if (cancelled()) throw InterruptedException("Benchmark cancelled")
        val timestamp = System.currentTimeMillis()
        val nonce = UUID.randomUUID().toString().replace("-", "")
        val canonical = LobbyWire.benchmarkCanonical(
            deviceId = deviceId,
            timestamp = timestamp,
            nonce = nonce,
            testId = testId,
            fileCount = fileCount,
            chunksPerFile = chunksPerFile,
            fileIndex = fileIndex,
            chunkIndex = chunkIndex,
            payloadSize = payloadSize
        )
        val signature = sign(canonical.toByteArray(Charsets.UTF_8))
        val path = LobbyApi.benchmarkChunk(testId, fileCount, chunksPerFile, fileIndex, chunkIndex)
        val connection = (URL(baseUrl + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            instanceFollowRedirects = false
            doOutput = true
            useCaches = cacheResponse
            connectTimeout = 15_000
            readTimeout = 60_000
            setFixedLengthStreamingMode(payloadSize)
            setRequestProperty("Content-Type", "application/octet-stream")
            setRequestProperty("Connection", if (closeConnection) "close" else "keep-alive")
            setRequestProperty(
                LobbyWire.BENCHMARK_HEADER,
                LobbyWire.benchmarkHeaderValue(deviceId, timestamp, nonce, signature)
            )
        }
        val data = customBytes ?: LobbyWire.benchmarkPatternBuffer(fileIndex, chunkIndex)
        activeConnections.add(connection)
        var reusable = false
        try {
            connection.outputStream.use { output ->
                if (customBytes != null) {
                    output.write(customBytes, 0, payloadSize)
                } else {
                    var remaining = payloadSize.toLong()
                    while (remaining > 0L) {
                        if (cancelled()) throw InterruptedException("Benchmark cancelled")
                        val count = minOf(data.size.toLong(), remaining).toInt()
                        output.write(data, 0, count)
                        remaining -= count
                    }
                }
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                val detail = runCatching {
                    LobbyHttpLimits.readTruncatedUtf8(
                        connection.errorStream,
                        LobbyHttpLimits.MAX_ERROR_RESPONSE_BYTES
                    )
                }.getOrNull()
                val message = detail
                    ?.takeIf { it.isNotBlank() }
                    ?.let { if (errorDetailLimit != null) it.take(errorDetailLimit) else it }
                throw IOException(
                    "Benchmark request failed: HTTP $code" +
                        (message?.let { ": $it" } ?: "")
                )
            }
            reusable = drainReusableResponse(connection) && !closeConnection
        } finally {
            activeConnections.remove(connection)
            if (!reusable) connection.disconnect()
        }
    }

    fun cleanup(
        baseUrl: String,
        deviceId: String,
        testId: String,
        sign: (ByteArray) -> String,
        cacheResponse: Boolean = true,
        closeConnection: Boolean = false
    ) {
        val timestamp = System.currentTimeMillis()
        val nonce = UUID.randomUUID().toString().replace("-", "")
        val canonical = LobbyWire.benchmarkCleanupCanonical(deviceId, timestamp, nonce, testId)
        val signature = sign(canonical.toByteArray(Charsets.UTF_8))
        val connection = (URL(baseUrl + LobbyApi.benchmark(testId)).openConnection() as HttpURLConnection).apply {
            requestMethod = "DELETE"
            instanceFollowRedirects = false
            useCaches = cacheResponse
            connectTimeout = 5_000
            readTimeout = 5_000
            if (closeConnection) setRequestProperty("Connection", "close")
            setRequestProperty(
                LobbyWire.BENCHMARK_HEADER,
                LobbyWire.benchmarkHeaderValue(deviceId, timestamp, nonce, signature)
            )
        }
        try {
            val code = connection.responseCode
            if (code in 200..299) connection.inputStream.close() else connection.errorStream?.close()
        } catch (_: Exception) {
        } finally {
            connection.disconnect()
        }
    }
}
