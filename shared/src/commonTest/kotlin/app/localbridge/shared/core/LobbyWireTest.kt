package app.localbridge.shared.core

import app.localbridge.shared.TransferFileInfo
import kotlin.test.Test
import kotlin.test.assertEquals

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
