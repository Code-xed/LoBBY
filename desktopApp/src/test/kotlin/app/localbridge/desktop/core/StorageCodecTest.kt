package app.localbridge.desktop.core

import app.localbridge.shared.PairBenchmark
import app.localbridge.shared.TransferHistoryEntry
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.core.HistorySnapshot
import app.localbridge.shared.core.LobbyBenchmarkCodec
import app.localbridge.shared.core.LobbyHistoryCodec
import app.localbridge.shared.core.LobbyTrustedPeersCodec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

    @Test
    fun `history list mutations and unseen checks match platform rules`() {
        val completed = TransferHistoryEntry("t1", "a.bin", "Peer", 10L, "application/octet-stream", 200L, "completed", "", "in")
        val failed = TransferHistoryEntry("t2", "b.bin", "Peer", 10L, "application/octet-stream", 300L, "failed", "", "in")
        val replacement = completed.copy(timestamp = 400L)

        val added = LobbyHistoryCodec.addEntry(listOf(failed, completed), replacement)
        assertEquals(listOf(replacement, failed), added)
        assertEquals(listOf(failed), LobbyHistoryCodec.removeEntry(added, "t1", "a.bin"))
        assertTrue(LobbyHistoryCodec.hasUnseen(listOf(failed), lastSeenAt = 250L, completedOnly = false))
        assertFalse(LobbyHistoryCodec.hasUnseen(listOf(failed), lastSeenAt = 250L, completedOnly = true))
        assertTrue(LobbyHistoryCodec.hasUnseen(listOf(completed), lastSeenAt = 100L, completedOnly = true))
    }

    @Test
    fun `trusted peer helpers upsert remove and rename with platform length caps`() {
        val peer = TrustedPeerInfo("id1", "Old", "pk1", 10L)
        val upserted = LobbyTrustedPeersCodec.upsert(listOf(peer), peer.copy(name = "New"))
        assertEquals(1, upserted.size)
        assertEquals("New", upserted.single().name)

        val longName = "  " + "x".repeat(60) + "  "
        val androidRenamed = LobbyTrustedPeersCodec.rename(upserted, "id1", longName, maxLength = 48)
        val desktopRenamed = LobbyTrustedPeersCodec.rename(upserted, "id1", longName, maxLength = 80)
        assertEquals(48, androidRenamed.single().name.length)
        assertEquals(60, desktopRenamed.single().name.length)
        assertEquals("LoBBY device", LobbyTrustedPeersCodec.cleanPeerName("   ", maxLength = 48))
        assertTrue(LobbyTrustedPeersCodec.remove(upserted, "id1").isEmpty())
    }
}
