package app.localbridge.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SharedFormattingTest {
    @Test
    fun formatsSpeedAndDuration() {
        assertEquals("Starting…", formatSpeed(0.0))
        assertEquals("512 KB/s", formatSpeed(512 * 1024.0))
        assertEquals("52.5 MB/s", formatSpeed(52_500_000.0))
        assertEquals("45s", formatDuration(45))
        assertEquals("2m 5s", formatDuration(125))
        assertEquals("1h 1m", formatDuration(3665))
    }

    @Test
    fun formatsFileSizes() {
        assertEquals("Size unavailable", formatFileSize(-1))
        assertEquals("512 B", formatFileSize(512))
        assertEquals("1.5 KB", formatFileSize(1536))
        assertEquals("2.0 MB", formatFileSize(2L * 1024 * 1024))
        assertEquals("1.50 GB", formatFileSize((1.5 * 1024 * 1024 * 1024).toLong()))
    }

    @Test
    fun validatesSharePathAndFilenames() {
        assertEquals("/files", normalizeSharePath(""))
        assertEquals("/shared/docs", normalizeSharePath("shared/docs/"))
        assertFailsWith<IllegalArgumentException> { normalizeSharePath("/api") }
        assertFailsWith<IllegalArgumentException> { normalizeSharePath("/files/../secret") }
        assertEquals("a_b.txt", sanitizeIncomingFileName("a/b.txt"))
        assertFailsWith<IllegalArgumentException> { sanitizeIncomingFileName("..") }
    }

    @Test
    fun clampsTransferTuning() {
        val clamped = TransferTuning(maxParallelFiles = 99, connectionsPerFile = 0, maxConnections = 50, chunkSizeMiB = 64, bufferKiB = 8).normalized()
        assertEquals(8, clamped.maxParallelFiles)
        assertEquals(1, clamped.connectionsPerFile)
        assertEquals(24, clamped.maxConnections)
        assertEquals(32, clamped.chunkSizeMiB)
        assertEquals(64, clamped.bufferKiB)
    }
}
