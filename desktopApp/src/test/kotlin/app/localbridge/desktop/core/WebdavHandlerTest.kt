package app.localbridge.desktop.core

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import org.junit.jupiter.api.Timeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WebdavHandlerTest {
    @Test
    @Timeout(120)
    fun `browser routes upload list download and delete`() {
        val dataDir = Files.createTempDirectory("lobby-webdav-data").toFile()
        val shareDir = Files.createTempDirectory("lobby-webdav-share").toFile()
        val server = TransferServer(
            identityStore = IdentityStore(dataDir),
            downloadDir = Files.createTempDirectory("lobby-webdav-downloads").toFile(),
            deviceName = "LoBBY-Test",
            historyStore = HistoryStore(dataDir),
            port = 0,
            webdavEnabled = true,
            webdavDir = shareDir
        )
        val port = server.start(0)
        try {
            val base = "http://127.0.0.1:$port"

            val upload = (URL("$base/files/hello.txt").openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                doOutput = true
                setFixedLengthStreamingMode(5)
            }
            upload.outputStream.use { it.write("hello".toByteArray()) }
            assertEquals(201, upload.responseCode)
            upload.disconnect()
            assertEquals("hello", File(shareDir, "hello.txt").readText())

            val listing = URL("$base/api/files?path=").openStream().bufferedReader().use { it.readText() }
            assertTrue(listing.contains("hello.txt"))

            val download = URL("$base/files/hello.txt").openStream().bufferedReader().use { it.readText() }
            assertEquals("hello", download)

            val delete = (URL("$base/files/hello.txt").openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
            }
            assertEquals(204, delete.responseCode)
            delete.disconnect()
            assertTrue(!File(shareDir, "hello.txt").exists())
        } finally {
            server.stop()
        }
    }
}
