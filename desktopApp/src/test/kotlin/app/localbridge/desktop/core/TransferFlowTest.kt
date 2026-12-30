package app.localbridge.desktop.core

import app.localbridge.shared.PairBenchmark
import app.localbridge.shared.TransferTuning
import app.localbridge.shared.core.LobbyCrypto
import app.localbridge.shared.core.LobbyTransferFlow
import app.localbridge.shared.core.LobbyWire
import com.sun.net.httpserver.HttpServer
import org.json.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.nio.file.Path
import javax.crypto.spec.SecretKeySpec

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

    @Test
    fun `send schedule shares tuning and benchmark caps across clients`() {
        val tuning = TransferTuning(
            maxParallelFiles = 4,
            connectionsPerFile = 4,
            maxConnections = 8,
            adaptive = true
        )
        val plain = LobbyTransferFlow.sendSchedule(tuning, null)
        assertEquals(8, plain.maxWorkers)
        assertEquals(4, plain.parallelFiles)
        assertEquals(4, plain.connectionsPerFile)
        assertNull(plain.benchmarkConnections)

        val benchmark = PairBenchmark(
            peerId = "peer",
            direction = "send",
            bestMedianMBps = 120.0,
            optimalConnections = 5,
            optimalParallelFiles = 2,
            chunkSizeMiB = 8,
            testedAt = 123L
        )
        val adapted = LobbyTransferFlow.sendSchedule(tuning, benchmark)
        assertEquals(2, adapted.parallelFiles)
        assertEquals(3, adapted.connectionsPerFile)
        assertEquals(5, adapted.benchmarkConnections)

        val fixed = LobbyTransferFlow.sendSchedule(tuning.copy(adaptive = false), benchmark)
        assertEquals(2, fixed.parallelFiles)
        assertEquals(4, fixed.connectionsPerFile)
        assertNull(fixed.benchmarkConnections)

        val clamped = LobbyTransferFlow.sendSchedule(
            tuning.copy(maxConnections = 24),
            benchmark.copy(optimalConnections = 100)
        )
        assertEquals(24, clamped.benchmarkConnections)
    }

    @Test
    fun `uploadChunk retries transient failure, rolls back bytes delta, and uploads decryptable chunk`() {
        val transferId = "0123456789abcdef0123456789abcdef"
        val sourceFile = temp.resolve("chunk-src.bin").toFile().apply {
            writeBytes("abcdefHelloWorld123456".toByteArray(Charsets.UTF_8))
        }
        val expectedPlain = "HelloWorld".toByteArray(Charsets.UTF_8)
        val offset = 6L
        val length = expectedPlain.size.toLong()
        val key = SecretKeySpec(ByteArray(32) { (it + 3).toByte() }, "AES")

        var attempts = 0
        var uploadedBytes = ByteArray(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            attempts++
            uploadedBytes = exchange.requestBody.readBytes()
            val body = if (attempts == 1) "{\"error\":\"retry me\"}" else "{\"ok\":true}"
            val status = if (attempts == 1) 500 else 200
            val bytes = body.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.set("Connection", "close")
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            var deltaSum = 0L
            LobbyTransferFlow.uploadChunk(
                baseUrl = "http://127.0.0.1:${server.address.port}",
                transferId = transferId,
                fileIndex = 0,
                chunkIndex = 0,
                offset = offset,
                length = length,
                sessionKey = key,
                bufferSize = 64 * 1024,
                maxAttempts = 3,
                connectionHeader = "close",
                isCancelled = { false },
                openInputStream = { block -> FileInputStream(sourceFile).use(block) },
                onBytesDelta = { deltaSum += it },
                sleep = {}
            )
            assertEquals(2, attempts)
            assertEquals(length, deltaSum)

            val decryptedOut = File(temp.toFile(), "chunk-out.bin").apply {
                writeText("abcdef", Charsets.UTF_8)
            }
            LobbyCrypto.decryptStreamToFile(
                input = ByteArrayInputStream(uploadedBytes),
                targetFile = decryptedOut,
                expectedPlainLength = length,
                key = key,
                transferId = transferId,
                fileIndex = 0,
                chunkIndex = 0,
                offset = offset
            )
            assertEquals("abcdefHelloWorld", decryptedOut.readText(Charsets.UTF_8))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `uploadChunk honors custom retry delay and untruncated error detail`() {
        val transferId = "0123456789abcdef0123456789abcdef"
        val sourceFile = temp.resolve("retry-src.bin").toFile().apply {
            writeBytes("payload".toByteArray(Charsets.UTF_8))
        }
        val key = SecretKeySpec(ByteArray(32) { (it + 5).toByte() }, "AES")
        val detail = "x".repeat(500)
        var attempts = 0
        val delays = mutableListOf<Long>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            attempts++
            exchange.requestBody.readBytes()
            val bytes = detail.toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.set("Connection", "close")
            exchange.sendResponseHeaders(500, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val error = assertThrows(IOException::class.java) {
                LobbyTransferFlow.uploadChunk(
                    baseUrl = "http://127.0.0.1:${server.address.port}",
                    transferId = transferId,
                    fileIndex = 0,
                    chunkIndex = 0,
                    offset = 0,
                    length = 7,
                    sessionKey = key,
                    bufferSize = 64 * 1024,
                    maxAttempts = 3,
                    connectionHeader = "close",
                    isCancelled = { false },
                    openInputStream = { block -> FileInputStream(sourceFile).use(block) },
                    retryDelayMs = { attempt -> attempt * 10L },
                    errorDetailMaxChars = null,
                    sleep = { delays += it }
                )
            }
            assertEquals(3, attempts)
            assertEquals(listOf(10L, 20L), delays)
            assertEquals("Chunk upload HTTP 500: $detail", error.message)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `chunk uploads reuse keep-alive connections`() {
        val transferId = "0123456789abcdef0123456789abcdef"
        val sourceFile = temp.resolve("reuse-src.bin").toFile().apply {
            writeBytes(ByteArray(64 * 1024) { (it % 251).toByte() })
        }
        val key = SecretKeySpec(ByteArray(32) { (it + 9).toByte() }, "AES")
        val remotePorts = java.util.Collections.synchronizedList(mutableListOf<Int>())
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            exchange.requestBody.readBytes()
            remotePorts += exchange.remoteAddress.port
            val body = "{\"status\":\"receiving\"}".toByteArray(Charsets.UTF_8)
            exchange.responseHeaders.set("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            repeat(3) { chunkIndex ->
                LobbyTransferFlow.uploadChunk(
                    baseUrl = "http://127.0.0.1:${server.address.port}",
                    transferId = transferId,
                    fileIndex = 0,
                    chunkIndex = chunkIndex,
                    offset = 0,
                    length = 1024,
                    sessionKey = key,
                    bufferSize = 64 * 1024,
                    connectionHeader = "keep-alive",
                    isCancelled = { false },
                    openInputStream = { block -> FileInputStream(sourceFile).use(block) }
                )
            }
            assertEquals(3, remotePorts.size)
            assertEquals(1, remotePorts.toSet().size)
        } finally {
            server.stop(0)
        }
    }
}
