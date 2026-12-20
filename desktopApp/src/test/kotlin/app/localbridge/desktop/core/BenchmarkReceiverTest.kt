package app.localbridge.desktop.core

import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.core.LobbyApi
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Path
import java.util.UUID

class BenchmarkReceiverTest {
    @TempDir
    lateinit var temp: Path

    private val payloadSize = 64 * 1024

    private fun header(identityStore: IdentityStore, canonical: String, signatureOverride: String? = null): String {
        val identity = identityStore.identity()
        val nonce = UUID.randomUUID().toString().replace("-", "")
        val timestamp = System.currentTimeMillis()
        val signed = canonical.replace("{ts}", timestamp.toString()).replace("{nonce}", nonce)
        val signature = signatureOverride ?: identityStore.sign(signed.toByteArray(Charsets.UTF_8))
        return "${identity.deviceId}:$timestamp:$nonce:$signature"
    }

    private fun rejectedBenchmarkStatus(port: Int, testId: String, header: String): Int {
        java.net.Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 5_000
            val path = LobbyApi.benchmarkChunk(testId, 1, 1, 0, 0)
            val request = buildString {
                append("PUT $path HTTP/1.1\r\n")
                append("Host: 127.0.0.1:$port\r\n")
                append("Content-Type: application/octet-stream\r\n")
                append("Content-Length: $payloadSize\r\n")
                append("X-LoBBY-Benchmark: $header\r\n")
                append("Connection: close\r\n\r\n")
            }
            val output = socket.getOutputStream()
            output.write(request.toByteArray(Charsets.UTF_8))
            output.flush()
            val statusLine = socket.getInputStream().bufferedReader().readLine().orEmpty()
            return statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: -1
        }
    }

    private fun benchmarkRequest(
        port: Int,
        testId: String,
        header: String
    ): Int {
        val connection = (URL(
            "http://127.0.0.1:$port" + LobbyApi.benchmarkChunk(testId, 1, 1, 0, 0)
        ).openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            doOutput = true
            connectTimeout = 5_000
            readTimeout = 5_000
            setFixedLengthStreamingMode(payloadSize)
            setRequestProperty("Content-Type", "application/octet-stream")
            setRequestProperty("Connection", "close")
            setRequestProperty("X-LoBBY-Benchmark", header)
        }
        return try {
            connection.outputStream.use { output -> output.write(ByteArray(payloadSize) { 7 }) }
            val code = connection.responseCode
            (if (code in 200..299) connection.inputStream else connection.errorStream)?.close()
            code
        } finally {
            connection.disconnect()
        }
    }

    private fun cleanupRequest(
        port: Int,
        testId: String,
        header: String
    ): Int {
        val connection = (URL("http://127.0.0.1:$port" + LobbyApi.benchmark(testId)).openConnection() as HttpURLConnection).apply {
            requestMethod = "DELETE"
            connectTimeout = 5_000
            readTimeout = 5_000
            setRequestProperty("Connection", "close")
            setRequestProperty("X-LoBBY-Benchmark", header)
        }
        return try {
            val code = connection.responseCode
            (if (code in 200..299) connection.inputStream else connection.errorStream)?.close()
            code
        } finally {
            connection.disconnect()
        }
    }

    @Test
    @Timeout(120)
    fun `benchmark receiver rejects untrusted callers and invalid signatures`() {
        val receiverStore = IdentityStore(temp.resolve("receiver-identity").toFile())
        val senderStore = IdentityStore(temp.resolve("sender-identity").toFile())
        val benchmarkRoot = temp.resolve("bench-root").toFile()
        val server = TransferServer(
            identityStore = receiverStore,
            downloadDir = temp.resolve("downloads").toFile(),
            deviceName = "LOBBY-Receiver",
            historyStore = HistoryStore(temp.resolve("receiver-data").toFile()),
            port = 0,
            benchmarkRoot = benchmarkRoot
        )
        val port = server.start(0)
        val testId = UUID.randomUUID().toString().replace("-", "")
        val senderId = senderStore.identity().deviceId
        val chunkCanonical = "BENCH|$senderId|{ts}|{nonce}|$testId|1|1|0|0|$payloadSize"
        try {
            assertEquals(
                403,
                rejectedBenchmarkStatus(
                    port,
                    testId,
                    header(senderStore, chunkCanonical)
                )
            )
            assertFalse(File(benchmarkRoot, "lobby-bench-$testId").exists())

            receiverStore.trust(
                TrustedPeerInfo(
                    deviceId = senderId,
                    name = "LOBBY-Sender",
                    publicKey = senderStore.identity().publicKey,
                    addedAt = System.currentTimeMillis()
                )
            )
            assertEquals(
                403,
                rejectedBenchmarkStatus(
                    port,
                    testId,
                    header(senderStore, chunkCanonical, signatureOverride = "00")
                )
            )
            assertFalse(File(benchmarkRoot, "lobby-bench-$testId").exists())
        } finally {
            server.stop()
        }
    }

    @Test
    @Timeout(120)
    fun `benchmark receiver accepts trusted chunks and cleans staging`() {
        val receiverStore = IdentityStore(temp.resolve("trusted-receiver-identity").toFile())
        val senderStore = IdentityStore(temp.resolve("trusted-sender-identity").toFile())
        val benchmarkRoot = temp.resolve("trusted-bench-root").toFile()
        val server = TransferServer(
            identityStore = receiverStore,
            downloadDir = temp.resolve("trusted-downloads").toFile(),
            deviceName = "LOBBY-Receiver",
            historyStore = HistoryStore(temp.resolve("trusted-receiver-data").toFile()),
            port = 0,
            benchmarkRoot = benchmarkRoot
        )
        val port = server.start(0)
        val testId = UUID.randomUUID().toString().replace("-", "")
        val senderId = senderStore.identity().deviceId
        receiverStore.trust(
            TrustedPeerInfo(
                deviceId = senderId,
                name = "LOBBY-Sender",
                publicKey = senderStore.identity().publicKey,
                addedAt = System.currentTimeMillis()
            )
        )
        try {
            val chunkCanonical = "BENCH|$senderId|{ts}|{nonce}|$testId|1|1|0|0|$payloadSize"
            assertEquals(
                200,
                benchmarkRequest(port, testId, header(senderStore, chunkCanonical))
            )
            val staging = File(benchmarkRoot, "lobby-bench-$testId")
            assertTrue(File(staging, "file-0.part").isFile)
            assertEquals(payloadSize.toLong(), File(staging, "file-0.part").length())

            val cleanupCanonical = "BENCH-CLEAN|$senderId|{ts}|{nonce}|$testId"
            assertEquals(
                200,
                cleanupRequest(port, testId, header(senderStore, cleanupCanonical))
            )
            assertFalse(staging.exists())
        } finally {
            server.stop()
        }
    }
}
