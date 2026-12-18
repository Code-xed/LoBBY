package app.localbridge.desktop.core

import app.localbridge.shared.PairBenchmark
import app.localbridge.shared.TransferHistoryEntry
import app.localbridge.shared.core.HistorySnapshot
import app.localbridge.shared.core.LobbyBenchmarkCodec
import app.localbridge.shared.core.LobbyHistoryCodec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StorageCodecTest {
    @Test
    fun `history codecs round trip entries and snapshots`() {
        val entry = TransferHistoryEntry(
            id = "t1",
            name = "photo.jpg",
            sender = "LoBBY-Phone",
            size = 4096L,
            mimeType = "image/jpeg",
            timestamp = 1234L,
            status = "completed",
            uri = "content://lobby/photo.jpg",
            direction = "out"
        )

        assertEquals(listOf(entry), LobbyHistoryCodec.decodeEntries(LobbyHistoryCodec.encodeEntries(listOf(entry))))
        assertEquals(
            HistorySnapshot(listOf(entry), 9999L),
            LobbyHistoryCodec.decodeSnapshot(LobbyHistoryCodec.encodeSnapshot(listOf(entry), 9999L))
        )
        assertEquals(emptyList<TransferHistoryEntry>(), LobbyHistoryCodec.decodeEntries("not json"))
    }

    @Test
    fun `benchmark codec round trips and skips invalid peers`() {
        val benchmark = PairBenchmark(
            peerId = "peer-1",
            direction = "receive",
            bestMedianMBps = 42.5,
            optimalConnections = 99,
            optimalParallelFiles = 2,
            chunkSizeMiB = 4,
            testedAt = 10L
        )
        val encoded = LobbyBenchmarkCodec.encode(listOf(benchmark))
        val decoded = LobbyBenchmarkCodec.decode(encoded)

        assertEquals(1, decoded.size)
        assertEquals(24, decoded.single().optimalConnections)
        assertEquals(42.5, decoded.single().bestMedianMBps)
        assertTrue(LobbyBenchmarkCodec.decode("[{\"peer\":\"\"}]").isEmpty())
    }
}
