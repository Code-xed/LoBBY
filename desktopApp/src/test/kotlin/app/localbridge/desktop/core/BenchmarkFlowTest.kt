package app.localbridge.desktop.core

import app.localbridge.shared.TransferTuning
import app.localbridge.shared.core.LobbyBenchmarkFlow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream

class BenchmarkFlowTest {
    @Test
    fun `prepares bounded payloads and sample bytes`() {
        val sample = LobbyBenchmarkFlow.readSampleBytes(ByteArrayInputStream(byteArrayOf(1, 2, 3)), maxBytes = 2)
        assertTrue(sample!!.contentEquals(byteArrayOf(1, 2)))
        assertNull(LobbyBenchmarkFlow.readSampleBytes(null, maxBytes = 2))

        val mixed = LobbyBenchmarkFlow.payload(byteArrayOf(7, 8, 9), requestedSizeBytes = 100)
        assertEquals(64 * 1024, mixed.sizeBytes)
        assertEquals(7, mixed.fixedBytes!![0])
        assertEquals(8, mixed.fixedBytes[1])
        assertEquals(9, mixed.fixedBytes[2])
        assertEquals(7, mixed.fixedBytes[3])

        val requested = LobbyBenchmarkFlow.payload(null, requestedSizeBytes = 128 * 1024)
        assertEquals(128 * 1024, requested.sizeBytes)
        assertNull(requested.fixedBytes)
    }

    @Test
    fun `filters benchmark matrix by tuning limits`() {
        val battery = LobbyBenchmarkFlow.candidateConfigs(TransferTuning.preset(app.localbridge.shared.TransferProfile.BATTERY_SAVER))
        assertEquals(listOf(1 to 1), battery)

        val balanced = LobbyBenchmarkFlow.candidateConfigs(TransferTuning.preset(app.localbridge.shared.TransferProfile.BALANCED))
        assertTrue(balanced.contains(1 to 1))
        assertTrue(balanced.contains(2 to 2))
        assertTrue(balanced.all { it.first <= 2 && it.second <= 2 && it.first * it.second <= 4 })
    }

    @Test
    fun `runs benchmark rounds and cleans every test id`() {
        val progress = mutableListOf<String>()
        val cleaned = mutableListOf<String>()
        val sent = mutableListOf<String>()
        val tuning = TransferTuning(maxParallelFiles = 1, connectionsPerFile = 1, maxConnections = 1)
        val payload = LobbyBenchmarkFlow.payload(null, requestedSizeBytes = 64 * 1024)

        val result = LobbyBenchmarkFlow.run(
            tuning = tuning,
            payload = payload,
            isCancelled = { false },
            sendChunk = { testId, fileCount, chunksPerFile, fileIndex, chunkIndex, customBytes ->
                assertEquals(1, fileCount)
                assertEquals(1, chunksPerFile)
                assertEquals(0, fileIndex)
                assertEquals(0, chunkIndex)
                assertNull(customBytes)
                sent += testId
            },
            cleanup = { cleaned += it },
            onProgress = { progress += it }
        )

        assertEquals(1, result.optimalParallelFiles)
        assertEquals(1, result.optimalConnections)
        assertEquals(1, result.chunkSizeMiB)
        assertTrue(result.bestMedianMBps > 0.0)
        assertEquals(3, sent.size)
        assertEquals(sent.sorted(), cleaned.sorted())
        assertEquals(3, sent.distinct().size)
        assertEquals(4, progress.size)
        assertTrue(progress[0].contains("Testing 1 file(s) × 1 chunk connection(s)"))
        assertTrue(progress.last().contains("1 connections (1 files × 1 chunks/file): median"))
    }

    @Test
    fun `cancelled benchmark stops before sending`() {
        var sends = 0
        assertThrows(InterruptedException::class.java) {
            LobbyBenchmarkFlow.run(
                tuning = TransferTuning(maxParallelFiles = 1, connectionsPerFile = 1, maxConnections = 1),
                payload = LobbyBenchmarkFlow.payload(null, requestedSizeBytes = 64 * 1024),
                isCancelled = { true },
                sendChunk = { _, _, _, _, _, _ -> sends++ },
                cleanup = {},
                onProgress = {}
            )
        }
        assertEquals(0, sends)
    }
}
