package app.localbridge.desktop.core

import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.DiscoveredDevice
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path

class LoopbackTransferTest {
    @TempDir
    lateinit var temp: Path

    @Test
    @Timeout(120)
    fun `sender and receiver complete an encrypted transfer`() {
        val senderIdentity = IdentityStore(temp.resolve("sender").toFile())
        val receiverIdentity = IdentityStore(temp.resolve("receiver").toFile())
        val downloadDir = temp.resolve("downloads").toFile().apply { mkdirs() }
        val receiver = TransferServer(
            identityStore = receiverIdentity,
            downloadDir = downloadDir,
            deviceName = "LoBBY-Receiver",
            historyStore = HistoryStore(temp.resolve("receiver").toFile()),
            port = 0,
            autoAcceptTrusted = true,
            autoAcceptPairs = true
        )
        val port = receiver.start(0)
        try {
            val remoteIdentity = receiverIdentity.identity()
            val device = DiscoveredDevice(
                name = "LoBBY-Receiver",
                host = "127.0.0.1",
                port = port,
                sharePath = "/",
                deviceId = remoteIdentity.deviceId,
                platform = DevicePlatform.ANDROID
            )
            val client = TransferClient(senderIdentity, "LoBBY-Test PC")

            var pairingCode: PairCodeUi? = null
            val peer = client.pair(device, onCode = { pairingCode = it }, cancelled = { false })
            assertEquals(remoteIdentity.deviceId, peer.deviceId)
            assertNotNull(pairingCode)
            assertTrue(pairingCode!!.code.matches(Regex("\\d{6}")))

            val bigBytes = ByteArray(8 * 1024 * 1024 + 12_345) { (it % 251).toByte() }
            val big = File(temp.toFile(), "big.bin").apply { writeBytes(bigBytes) }
            val empty = File(temp.toFile(), "empty.txt").apply { writeText("") }
            val notes = File(temp.toFile(), "notes-caf\u00e9.txt").apply { writeText("hello / world") }

            var finalState: SendUiState? = null
            val outcome = client.send(
                device = device,
                files = listOf(big, empty, notes),
                onProgress = { state -> if (state.finished) finalState = state },
                isPaused = { false },
                isCancelled = { false }
            )

            assertEquals(3, outcome.files.size)
            assertEquals(bigBytes.size.toLong() + notes.length(), outcome.totalBytes)
            assertNotNull(finalState)
            assertEquals("Transfer complete", finalState!!.status)

            assertTrue(File(downloadDir, "big.bin").readBytes().contentEquals(bigBytes))
            assertEquals(0L, File(downloadDir, "empty.txt").length())
            assertEquals("hello / world", File(downloadDir, "notes-caf\u00e9.txt").readText())

            val history = HistoryStore(temp.resolve("receiver").toFile()).load()
            assertEquals(3, history.size)
            assertTrue(history.all { it.direction == "in" && it.status == "completed" })
        } finally {
            receiver.stop()
        }
    }
}
