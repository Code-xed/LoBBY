package app.localbridge.plugins.remote

import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class RemoteP2pPluginRegistryTest {
    @Test
    fun rejectsIncompatibleApiVersionAndDuplicateIds() {
        val registry = RemoteP2pPluginRegistry()
        val incompatible = FakePlugin(
            metadata = RemoteP2pPluginMetadata(
                id = "old",
                displayName = "Old",
                version = "0.1.0",
                apiVersion = RemoteP2pApi.VERSION + 1
            ),
            isAvailable = true
        )
        val err = assertFailsWith<RemoteP2pException> { registry.register(incompatible) }
        assertEquals(RemoteP2pErrorKind.INVALID_INPUT, err.kind)

        val valid = FakePlugin(
            metadata = RemoteP2pPluginMetadata(id = "fake", displayName = "Fake", version = "1.0.0"),
            isAvailable = true
        )
        registry.register(valid)
        val dup = assertFailsWith<RemoteP2pException> { registry.register(valid) }
        assertEquals(RemoteP2pErrorKind.INVALID_INPUT, dup.kind)
        assertEquals(valid, registry.find("fake"))
        assertTrue(registry.unregister("fake"))
        assertFalse(registry.unregister("fake"))
        assertNull(registry.find("fake"))
    }

    @Test
    fun selectDefaultSkipsUnavailablePluginsAndReturnsNullWhenEmpty() {
        val registry = RemoteP2pPluginRegistry()
        assertNull(registry.selectDefault())

        registry.register(
            FakePlugin(
                metadata = RemoteP2pPluginMetadata(id = "a-unavail", displayName = "A", version = "1.0"),
                isAvailable = false
            )
        )
        assertNull(registry.selectDefault())

        val available = FakePlugin(
            metadata = RemoteP2pPluginMetadata(id = "b-avail", displayName = "B", version = "1.0"),
            isAvailable = true
        )
        registry.register(available)
        assertEquals(available, registry.selectDefault())
        assertEquals(listOf(available), registry.availablePlugins())
    }

    @Test
    fun unavailableTransportFailsClosed() = runBlocking {
        val peer = PeerId("0123456789abcdef")
        assertEquals(
            RemoteP2pErrorKind.UNAVAILABLE,
            assertFailsWith<RemoteP2pException> { UnavailableRemoteP2P.initialize() }.kind
        )
        assertEquals(
            RemoteP2pErrorKind.UNAVAILABLE,
            assertFailsWith<RemoteP2pException> { UnavailableRemoteP2P.createInvitation() }.kind
        )
        assertEquals(
            RemoteP2pErrorKind.UNAVAILABLE,
            assertFailsWith<RemoteP2pException> {
                UnavailableRemoteP2P.acceptInvitation(Invitation("lobby-pair-v1:00"))
            }.kind
        )
        assertEquals(
            RemoteP2pErrorKind.UNAVAILABLE,
            assertFailsWith<RemoteP2pException> {
                UnavailableRemoteP2P.connect(peer, listOf("127.0.0.1:1234"))
            }.kind
        )
        assertEquals(
            RemoteP2pErrorKind.UNAVAILABLE,
            assertFailsWith<RemoteP2pException> {
                UnavailableRemoteP2P.share(listOf(File("sample.bin")))
            }.kind
        )
        assertEquals(
            RemoteP2pErrorKind.UNAVAILABLE,
            assertFailsWith<RemoteP2pException> {
                UnavailableRemoteP2P.download(ShareManifest("lobby-file-v1:00"), File("out.bin"))
            }.kind
        )
        assertEquals(
            RemoteP2pErrorKind.UNAVAILABLE,
            assertFailsWith<RemoteP2pException> { UnavailableRemoteP2P.revoke(peer) }.kind
        )
        assertEquals(
            RemoteP2pErrorKind.UNAVAILABLE,
            assertFailsWith<RemoteP2pException> { UnavailableRemoteP2P.trustedPeers() }.kind
        )
        UnavailableRemoteP2P.close()
    }

    @Test
    fun contractLifecycleAndValueEquality() = runBlocking {
        val a = PingResult(byteArrayOf(1, 2, 3), 42L)
        val b = PingResult(byteArrayOf(1, 2, 3), 42L)
        val c = PingResult(byteArrayOf(1, 2, 4), 42L)
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertNotEquals(a, c)

        val cfg1 = RemoteP2pConfig(secretKey = byteArrayOf(7, 8), bindAddrs = listOf("127.0.0.1:0"))
        val cfg2 = RemoteP2pConfig(secretKey = byteArrayOf(7, 8), bindAddrs = listOf("127.0.0.1:0"))
        assertEquals(cfg1, cfg2)
        assertEquals(cfg1.hashCode(), cfg2.hashCode())

        val transport = FakePlugin(
            metadata = RemoteP2pPluginMetadata(id = "fake", displayName = "Fake", version = "1.0"),
            isAvailable = true
        ).createTransport(cfg1)
        transport.use { p2p ->
            p2p.initialize()
            val inv = p2p.createInvitation()
            val trusted = p2p.acceptInvitation(inv)
            assertEquals(listOf(trusted.peerId), p2p.trustedPeers())
            p2p.connect(trusted.peerId, listOf("127.0.0.1:9000")).use { conn ->
                assertTrue(conn.isDirect)
                val pong = conn.ping(byteArrayOf(9, 8, 7))
                assertContentEquals(byteArrayOf(9, 8, 7), pong.payload)
                assertEquals(listOf(true), conn.fetchBitfield("a".repeat(64)))
            }
            val manifest = p2p.share(File("hello.bin"))
            val transfer = p2p.download(manifest, File("out.bin"))
            assertEquals("a".repeat(64), transfer.rootHashHex)
            p2p.revoke(trusted.peerId)
            assertTrue(p2p.trustedPeers().isEmpty())
        }
    }

    private class FakePlugin(
        override val metadata: RemoteP2pPluginMetadata,
        override val isAvailable: Boolean
    ) : RemoteP2pPlugin {
        override fun createTransport(config: RemoteP2pConfig): RemoteP2P = FakeRemoteP2P()
    }

    private class FakeRemoteP2P : RemoteP2P {
        private val selfId = PeerId("self-peer")
        private val trusted = mutableSetOf<PeerId>()

        override suspend fun initialize() = Unit

        override suspend fun localAddress() = DirectEndpointAddress(selfId, listOf("127.0.0.1:9000"))

        override suspend fun createInvitation() = Invitation("lobby-pair-v1:fake")

        override suspend fun acceptInvitation(invitation: Invitation): TrustedPeer {
            val remote = PeerId("remote-peer")
            trusted += remote
            return TrustedPeer(remote, 1_700_000_000L)
        }

        override suspend fun connect(peerId: PeerId, directAddrs: List<String>): RemotePeerConnection {
            if (peerId !in trusted) {
                throw RemoteP2pException(RemoteP2pErrorKind.UNTRUSTED_PEER, "untrusted")
            }
            return object : RemotePeerConnection {
                override val remotePeerId = peerId
                override val isDirect = true
                override suspend fun ping(payload: ByteArray) = PingResult(payload.copyOf(), 10L)
                override suspend fun fetchBitfield(rootHashHex: String) = listOf(true)
                override suspend fun downloadFile(manifest: ShareManifest, outputPath: File) =
                    Transfer(outputPath.path, "a".repeat(64), 3L, 1L, 0L, 1L)
                override fun close() = Unit
            }
        }

        override suspend fun share(files: List<File>) = files.map {
            ShareManifest("lobby-file-v1:${it.name}", fileName = it.name)
        }

        override suspend fun download(
            manifest: ShareManifest,
            outputPath: File,
            sources: List<RemotePeerConnection>,
            seedAfterDownload: Boolean
        ) = Transfer(outputPath.path, "a".repeat(64), 3L, 1L, 0L, 1L, seeded = seedAfterDownload)

        override suspend fun revoke(peerId: PeerId) {
            trusted.remove(peerId)
        }

        override suspend fun trustedPeers(): List<PeerId> = trusted.toList()

        override fun close() = Unit
    }
}
