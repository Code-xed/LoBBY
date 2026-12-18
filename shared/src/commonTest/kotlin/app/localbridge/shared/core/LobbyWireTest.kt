package app.localbridge.shared.core

import app.localbridge.shared.TransferFileInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LobbyWireTest {
    @Test
    fun quotesLikeAndroidJsonStringer() {
        assertEquals("\"plain\"", LobbyWire.jsonQuote("plain"))
        assertEquals("\"a\\/b\"", LobbyWire.jsonQuote("a/b"))
        assertEquals("\"line\\nnext\"", LobbyWire.jsonQuote("line\nnext"))
        assertEquals("\"tab\\tend\"", LobbyWire.jsonQuote("tab\tend"))
        assertEquals("\"\\u0001\"", LobbyWire.jsonQuote("\u0001"))
        assertEquals("\"café\"", LobbyWire.jsonQuote("café"))
    }

    @Test
    fun serializesFileListInAndroidFieldOrder() {
        val files = listOf(
            TransferFileInfo("a b.txt", 12, "text/plain"),
            TransferFileInfo("slash/name.bin", 0, "application/octet-stream")
        )

        assertEquals(
            "[{\"name\":\"a b.txt\",\"size\":12,\"mime\":\"text\\/plain\"}," +
                "{\"name\":\"slash\\/name.bin\",\"size\":0,\"mime\":\"application\\/octet-stream\"}]",
            LobbyWire.filesArray(files)
        )
    }

    @Test
    fun buildsSignedCanonicalStrings() {
        val files = listOf(TransferFileInfo("x", 1, "text/plain"))

        assertEquals("PAIR|dev|nonce|key", LobbyWire.pairingPayload("dev", "nonce", "key"))
        assertEquals(
            "id|123|sender|pub|[{\"name\":\"x\",\"size\":1,\"mime\":\"text\\/plain\"}]|8|eph|Name",
            LobbyWire.transferCanonical("id", 123, "sender", "pub", files, 8, "eph", "Name")
        )
        assertEquals("CANCEL|id|sender|123", LobbyWire.cancellationCanonical("id", "sender", 123))
        assertEquals(
            "SESSION|id|sender|receiver|eph",
            LobbyWire.sessionTranscript("id", "sender", "receiver", "eph")
        )
        assertEquals(
            "{\"senderId\":\"s\",\"timestamp\":7,\"signature\":\"sig\"}",
            LobbyWire.cancellationRequestJson("s", 7, "sig")
        )
    }

    @Test
    fun serializesTransferRequestInAndroidFieldOrder() {
        val files = listOf(TransferFileInfo("a/b.txt", 7, "text/plain"))

        assertEquals(
            "{\"transferId\":\"t\",\"timestamp\":9,\"senderId\":\"s\",\"senderPublicKey\":\"pk\"," +
                "\"senderName\":\"LoBBY-x\",\"senderEphemeralPublicKey\":\"eph\",\"chunkSize\":8," +
                "\"files\":[{\"name\":\"a\\/b.txt\",\"size\":7,\"mime\":\"text\\/plain\"}]," +
                "\"signature\":\"sig\"}",
            LobbyWire.transferRequestJson(
                transferId = "t",
                timestamp = 9,
                senderId = "s",
                senderPublicKey = "pk",
                senderName = "LoBBY-x",
                senderEphemeralPublicKey = "eph",
                chunkSize = 8,
                files = files,
                signature = "sig"
            )
        )
    }

    @Test
    fun countsChunksLikeBothPlatforms() {
        assertEquals(0, LobbyWire.chunkCount(0, 10))
        assertEquals(1, LobbyWire.chunkCount(1, 10))
        assertEquals(1, LobbyWire.chunkCount(10, 10))
        assertEquals(2, LobbyWire.chunkCount(11, 10))
    }

    @Test
    fun computesChunkRangesAndEta() {
        assertNull(LobbyWire.chunkRange(0, 10, 0))
        assertNull(LobbyWire.chunkRange(10, 0, 0))
        assertNull(LobbyWire.chunkRange(10, 10, -1))
        assertNull(LobbyWire.chunkRange(10, 10, 1))
        assertEquals(LobbyWire.ChunkRange(0, 10), LobbyWire.chunkRange(10, 10, 0))
        assertEquals(LobbyWire.ChunkRange(10, 1), LobbyWire.chunkRange(11, 10, 1))
        assertNull(LobbyWire.chunkRange(11, 10, 2))

        assertEquals(8L, LobbyWire.transferEtaSeconds(1000, 200, 100.0))
        assertEquals(0L, LobbyWire.transferEtaSeconds(1000, 1200, 100.0))
        assertNull(LobbyWire.transferEtaSeconds(1000, 200, 0.0))
    }

    @Test
    fun smoothsSpeedSamplesAtIntervalBoundaries() {
        assertNull(
            LobbyWire.nextSpeedSample(
                previousSpeed = 0.0,
                lastSpeedBytes = 0,
                lastSpeedAtNanos = 1_000_000_000L,
                completedBytes = 500,
                nowNanos = 1_249_999_999L
            )
        )
        val first = LobbyWire.nextSpeedSample(
            previousSpeed = 0.0,
            lastSpeedBytes = 0,
            lastSpeedAtNanos = 1_000_000_000L,
            completedBytes = 1000,
            nowNanos = 2_000_000_000L
        )
        assertNotNull(first)
        assertEquals(1000.0, first.bytesPerSecond)
        assertEquals(1000L, first.lastSpeedBytes)
        assertEquals(2_000_000_000L, first.lastSpeedAtNanos)

        val smoothed = LobbyWire.nextSpeedSample(
            previousSpeed = 100.0,
            lastSpeedBytes = 500,
            lastSpeedAtNanos = 0L,
            completedBytes = 1500,
            nowNanos = 1_000_000_000L
        )
        assertNotNull(smoothed)
        assertEquals(100.0 * 0.65 + 1000.0 * 0.35, smoothed.bytesPerSecond)
        assertEquals(1500L, smoothed.lastSpeedBytes)
    }

    @Test
    fun buildsBenchmarkCanonicalStringsAndValidatesConfig() {
        assertEquals(
            "BENCH|dev|123|nonce|test|2|3|1|2|4096",
            LobbyWire.benchmarkCanonical("dev", 123, "nonce", "test", 2, 3, 1, 2, 4096)
        )
        assertEquals("BENCH-CLEAN|dev|123|nonce|test", LobbyWire.benchmarkCleanupCanonical("dev", 123, "nonce", "test"))
        assertEquals("dev:123:nonce:sig", LobbyWire.benchmarkHeaderValue("dev", 123, "nonce", "sig"))
        assertEquals(true, LobbyWire.validBenchmarkPayloadSize(64L * 1024L))
        assertEquals(false, LobbyWire.validBenchmarkPayloadSize(16L * 1024L * 1024L + 1L))
        assertEquals(true, LobbyWire.validBenchmarkChunkConfig(2, 3, 1, 2))
        assertEquals(false, LobbyWire.validBenchmarkChunkConfig(8, 8, 0, 0))
        assertEquals(false, LobbyWire.validBenchmarkChunkConfig(2, 3, 2, 0))
        assertEquals(false, LobbyWire.validBenchmarkChunkConfig(2, 3, 0, 3))
        assertEquals(0, LobbyWire.benchmarkPatternBuffer(0, 0)[0].toInt())
        assertEquals((31 + 7) and 0xff, LobbyWire.benchmarkPatternBuffer(1, 0)[1].toInt() and 0xff)
    }

    @Test
    fun receiverCanonicalUsesWireFileArrayVerbatim() {
        val filesJson = "[{\"name\":\"a\\/b\",\"size\":0,\"mime\":\"text\\/plain\"}]"

        assertEquals(
            "id|123|sender|pub|$filesJson|8|eph|Name",
            LobbyWire.transferCanonicalWithFilesJson("id", 123, "sender", "pub", filesJson, 8, "eph", "Name")
        )
    }
}

class LobbyApiTest {
    @Test
    fun matchesReceiverRoutesAndTransferIds() {
        val chunk = LobbyRoutes.TRANSFER_CHUNK.matchEntire("/api/lobby/v1/transfers/t_1/files/12/chunks/3")
        assertNotNull(chunk)
        assertEquals("t_1", chunk.groupValues[1])
        assertEquals("12", chunk.groupValues[2])
        assertEquals("3", chunk.groupValues[3])
        assertNull(LobbyRoutes.TRANSFER_CHUNK.matchEntire("/api/lobby/v1/transfers/t.1/files/12/chunks/3"))

        val benchmark = LobbyRoutes.BENCHMARK_CHUNK.matchEntire(
            "/api/lobby/v1/benchmark/0123456789abcdefABCDEF0123456789/2/3/4/5"
        )
        assertNotNull(benchmark)
        assertEquals(listOf("0123456789abcdefABCDEF0123456789", "2", "3", "4", "5"), benchmark.groupValues.drop(1))
        assertNull(LobbyRoutes.BENCHMARK_CHUNK.matchEntire("/api/lobby/v1/benchmark/xyz/2/3/4/5"))

        assertTrue(LobbyRoutes.BENCHMARK_CLEANUP.matches("/api/lobby/v1/benchmark/0123456789abcdefABCDEF0123456789"))
        assertTrue(LobbyRoutes.TRANSFER_ID.matches("0123456789abcdef"))
        assertTrue(LobbyRoutes.TRANSFER_ID.matches("a".repeat(80)))
        assertTrue(!LobbyRoutes.TRANSFER_ID.matches("short"))
        assertTrue(!LobbyRoutes.TRANSFER_ID.matches("a".repeat(81)))
        assertTrue(!LobbyRoutes.TRANSFER_ID.matches("has.dot.in.it"))
    }

    @Test
    fun buildsCanonicalRoutes() {
        assertEquals("/api/lobby/v1/identity", LobbyApi.IDENTITY)
        assertEquals("/api/lobby/v1/pair/request", LobbyApi.PAIR_REQUEST)
        assertEquals("/api/lobby/v1/pair/status?nonce=abc", LobbyApi.pairStatus("abc"))
        assertEquals("/api/lobby/v1/transfers/request", LobbyApi.TRANSFER_REQUEST)
        assertEquals("/api/lobby/v1/transfers/t1", LobbyApi.transfer("t1"))
        assertEquals("/api/lobby/v1/transfers/t1/complete", LobbyApi.transferComplete("t1"))
        assertEquals("/api/lobby/v1/transfers/t1/cancel", LobbyApi.transferCancel("t1"))
        assertEquals("/api/lobby/v1/transfers/t1/files/2/chunks/3", LobbyApi.transferChunk("t1", 2, 3))
        assertEquals("/api/lobby/v1/benchmark/b1", LobbyApi.benchmark("b1"))
        assertEquals(
            "/api/lobby/v1/benchmark/b1/2/3/0/1",
            LobbyApi.benchmarkChunk("b1", 2, 3, 0, 1)
        )
    }
}
