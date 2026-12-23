package app.localbridge.p2p

import app.localbridge.plugins.remote.RemoteP2pConfig
import app.localbridge.plugins.remote.RemoteP2pErrorKind
import app.localbridge.plugins.remote.RemoteP2pException
import app.localbridge.plugins.remote.RemoteP2pPluginRegistry
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class DesktopRemoteP2pPluginTest {
    @Test
    fun pluginLifecyclePairsTransfersAndRevokesOverLoopback() = runBlocking {
        val registry = RemoteP2pPluginRegistry()
        val plugin = DesktopRemoteP2pPlugin()
        registry.register(plugin)
        val selected = requireNotNull(registry.selectDefault()) {
            "Expected DesktopRemoteP2pPlugin to be available in opt-in native tests"
        }

        val tempDir = Files.createTempDirectory("lobby-p2p-plugin-test").toFile()
        val sourceFile = File(tempDir, "sample.bin").apply {
            writeBytes(ByteArray(48 * 1024 + 17) { idx -> (idx * 31 % 251).toByte() })
        }
        val receivedFile = File(tempDir, "received.bin")
        val cfg = RemoteP2pConfig(bindAddrs = listOf("127.0.0.1:0"))

        try {
            selected.createTransport(cfg).use { sender ->
                selected.createTransport(cfg).use { receiver ->
                    sender.initialize()
                    receiver.initialize()

                    val senderAddr = sender.localAddress()
                    val invitation = sender.createInvitation()
                    val paired = receiver.acceptInvitation(invitation)
                    assertEquals(senderAddr.peerId, paired.peerId)

                    val manifest = sender.share(sourceFile)
                    receiver.connect(senderAddr.peerId, senderAddr.socketAddrs).use { conn ->
                        assertTrue(conn.isDirect)
                        val pong = conn.ping("plugin-ping".encodeToByteArray())
                        assertContentEquals("plugin-ping".encodeToByteArray(), pong.payload)

                        val transfer = receiver.download(
                            manifest = manifest,
                            outputPath = receivedFile,
                            sources = listOf(conn),
                            seedAfterDownload = true
                        )
                        assertTrue(transfer.seeded)
                        assertEquals(sourceFile.length(), transfer.fileSize)
                        assertContentEquals(sourceFile.readBytes(), receivedFile.readBytes())

                        val bitfield = conn.fetchBitfield(transfer.rootHashHex)
                        assertTrue(bitfield.all { it })

                        sender.revoke(receiver.localAddress().peerId)
                        receiver.revoke(senderAddr.peerId)
                        val err = assertFailsWith<RemoteP2pException> {
                            conn.ping("after-revoke".encodeToByteArray())
                        }
                        assertEquals(RemoteP2pErrorKind.UNTRUSTED_PEER, err.kind)
                    }
                }
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
