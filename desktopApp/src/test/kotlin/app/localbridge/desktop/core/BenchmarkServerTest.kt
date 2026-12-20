package app.localbridge.desktop.core

import app.localbridge.shared.core.LobbyApi
import app.localbridge.shared.core.LobbyBenchmarkProtocol
import app.localbridge.shared.core.LobbyBenchmarkStore
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

class BenchmarkServerTest {
    @TempDir
    lateinit var temp: Path

    private val testId = "0123456789abcdef0123456789abcdef"
    private val payloadSize = 64 * 1024

    @Test
    fun `authorized chunk stores data once and cleanup enforces ownership`() {
        val sender = IdentityStore(temp.resolve("sender").toFile())
        val senderIdentity = sender.identity()
        val root = temp.resolve("bench-root").toFile()
        val store = LobbyBenchmarkStore(root)
        val timestamp = 1_700_000_000_000L
        val nonce = "benchmarknonce123456"
        val canonical = "BENCH|${senderIdentity.deviceId}|$timestamp|$nonce|$testId|1|2|0|0|$payloadSize"
        val header = "${senderIdentity.deviceId}:$timestamp:$nonce:" +
            sender.sign(canonical.toByteArray(Charsets.UTF_8))
        val auth = LobbyBenchmarkProtocol.authorizeChunk(
            path = LobbyApi.benchmarkChunk(testId, 1, 2, 0, 0),
            contentLength = payloadSize.toLong(),
            benchmarkHeader = header,
            trustedPublicKey = { senderIdentity.publicKey },
            usedNonces = ConcurrentHashMap<String, Long>(),
            now = timestamp
        ) as LobbyBenchmarkProtocol.ChunkAuth.Authorized
        assertEquals(testId, auth.id)
        assertEquals(senderIdentity.deviceId, auth.senderId)
        assertEquals(2, auth.chunksPerFile)

        val payload = temp.resolve("payload.bin").toFile().apply {
            writeBytes(ByteArray(payloadSize) { 7 })
        }
        assertNull(store.prepare(auth))
        val stored = store.storeChunk(auth, payload) as LobbyBenchmarkStore.ChunkResult.Stored
        assertEquals(payloadSize, stored.receivedBytes)
        val staged = File(root, "lobby-bench-$testId/file-0.part")
        assertEquals(payloadSize.toLong() * 2, staged.length())
        assertEquals(payloadSize, staged.inputStream().use { it.readNBytes(payloadSize) }.size)
        assertEquals(LobbyBenchmarkStore.ChunkResult.Duplicate, store.storeChunk(auth, payload))

        val changed = store.prepare(auth.copy(senderId = "different"))!!
        assertEquals(409, changed.statusCode)
        assertEquals("Benchmark session configuration changed", changed.message)

        val ownerError = store.cleanup(
            LobbyBenchmarkProtocol.CleanupAuth.Authorized(testId, "different")
        ) as LobbyBenchmarkStore.CleanupResult.Rejected
        assertEquals(403, ownerError.statusCode)
        assertEquals("Benchmark owner mismatch", ownerError.message)

        assertEquals(
            LobbyBenchmarkStore.CleanupResult.Cleared,
            store.cleanup(LobbyBenchmarkProtocol.CleanupAuth.Authorized(testId, senderIdentity.deviceId))
        )
        assertFalse(File(root, "lobby-bench-$testId").exists())
    }

    @Test
    fun `rejects invalid benchmark routes headers and payload sizes`() {
        val sender = IdentityStore(temp.resolve("errors-sender").toFile())
        val senderIdentity = sender.identity()
        val now = 1_700_000_000_000L
        val validPath = LobbyApi.benchmarkChunk(testId, 1, 1, 0, 0)
        fun chunk(
            path: String = validPath,
            contentLength: Long? = payloadSize.toLong(),
            header: String? = null
        ) = LobbyBenchmarkProtocol.authorizeChunk(
            path = path,
            contentLength = contentLength,
            benchmarkHeader = header,
            trustedPublicKey = { senderIdentity.publicKey },
            usedNonces = ConcurrentHashMap<String, Long>(),
            now = now
        ) as LobbyBenchmarkProtocol.ChunkAuth.Rejected

        assertEquals("Invalid benchmark route", chunk(path = "/api/lobby/v1/benchmark/nope").message)
        assertEquals(
            411,
            chunk(contentLength = null).statusCode
        )
        assertEquals("Benchmark payload size is out of range", chunk(contentLength = 1024L).message)
        assertEquals(
            "Benchmark configuration is out of range",
            chunk(path = LobbyApi.benchmarkChunk(testId, 1, 1, 1, 0)).message
        )
        assertEquals("Benchmark identity is required", chunk().message)
        assertEquals("Invalid benchmark identity", chunk(header = "bad").message)
        assertEquals(
            "Invalid benchmark timestamp",
            chunk(header = "${senderIdentity.deviceId}:not-a-timestamp:benchmarknonce123456:00").message
        )
        assertEquals(
            "Benchmark identity or signature is invalid",
            chunk(header = "${senderIdentity.deviceId}:$now:benchmarknonce123456:00").message
        )

        val cleanupMissing = LobbyBenchmarkProtocol.authorizeCleanup(
            path = LobbyApi.benchmark(testId),
            benchmarkHeader = null,
            trustedPublicKey = { senderIdentity.publicKey },
            usedNonces = ConcurrentHashMap<String, Long>(),
            now = now
        ) as LobbyBenchmarkProtocol.CleanupAuth.Rejected
        assertEquals(403, cleanupMissing.statusCode)
        assertEquals("Benchmark identity is required", cleanupMissing.message)
    }
}
