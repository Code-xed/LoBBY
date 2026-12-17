package app.localbridge.desktop.core

import com.sun.net.httpserver.HttpServer
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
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

    @Test
    @Timeout(120)
    fun `bundled webdav assets serve index placeholders and static files`() {
        val dataDir = Files.createTempDirectory("lobby-webdav-assets-data").toFile()
        val shareDir = Files.createTempDirectory("lobby-webdav-assets-share").toFile()
        val assets = mapOf(
            "webdav/interfaces.json" to """[{"id":"default","name":"Default"}]""",
            "webdav/default/index.html" to
                """<!doctype html><title>LoBBY rich</title><script defer src="./assets/app.js"></script>""" +
                """<script>const SHARE='__SHARE_PATH__';</script>""",
            "webdav/default/assets/app.js" to "console.log('rich-ui')"
        )
        val loader = object : ClassLoader(null) {
            override fun getResourceAsStream(name: String): InputStream? =
                assets[name]?.byteInputStream(Charsets.UTF_8)
        }
        val handler = DesktopWebdavHandler(
            rootProvider = { shareDir },
            historyStore = HistoryStore(dataDir),
            assetLoader = loader
        )
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange -> handler.handle(exchange) }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val index = URL("$base/").openStream().bufferedReader().use { it.readText() }
            assertTrue(index.contains("LoBBY rich"))
            assertTrue(index.contains("./assets/app.js"))
            assertTrue(index.contains("const SHARE='/files';"))
            assertTrue(!index.contains("__SHARE_PATH__"))

            val nested = URL("$base/some/route").openStream().bufferedReader().use { it.readText() }
            assertTrue(nested.contains("LoBBY rich"))

            val script = URL("$base/assets/app.js").openStream().bufferedReader().use { it.readText() }
            assertEquals("console.log('rich-ui')", script)

            val missing = URL("$base/assets/missing.js").openConnection() as HttpURLConnection
            assertEquals(404, missing.responseCode)
            missing.disconnect()
        } finally {
            server.stop(0)
        }
    }

    @Test
    @Timeout(120)
    fun `webdav handler falls back to built-in browser when assets are missing`() {
        val dataDir = Files.createTempDirectory("lobby-webdav-fallback-data").toFile()
        val shareDir = Files.createTempDirectory("lobby-webdav-fallback-share").toFile()
        val handler = DesktopWebdavHandler(
            rootProvider = { shareDir },
            historyStore = HistoryStore(dataDir),
            sharePath = "/files",
            assetLoader = null
        )
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange -> handler.handle(exchange) }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val html = URL("$base/").openStream().bufferedReader().use { it.readText() }
            assertTrue(html.contains("LoBBY · Local files"))
            assertTrue(html.contains("const SHARE = '/files';"))

            val missing = URL("$base/missing.js").openConnection() as HttpURLConnection
            assertEquals(404, missing.responseCode)
            missing.disconnect()
        } finally {
            server.stop(0)
        }
    }
}
