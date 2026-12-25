package app.localbridge.desktop.core

import com.sun.net.httpserver.HttpServer
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.nio.file.Files
import java.util.Base64
import org.junit.jupiter.api.Timeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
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
    fun `webdav auth fails closed when credentials are missing`() {
        val dataDir = Files.createTempDirectory("lobby-webdav-auth-data").toFile()
        val shareDir = Files.createTempDirectory("lobby-webdav-auth-share").toFile()
        val handler = DesktopWebdavHandler(
            rootProvider = { shareDir },
            historyStore = HistoryStore(dataDir),
            auth = DesktopWebdavHandler.Auth("", "")
        )
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange -> handler.handle(exchange) }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val blank = URL("$base/api/files?path=").openConnection() as HttpURLConnection
            assertEquals(401, blank.responseCode)
            blank.disconnect()

            val protectedHandler = DesktopWebdavHandler(
                rootProvider = { shareDir },
                historyStore = HistoryStore(dataDir),
                auth = DesktopWebdavHandler.Auth("lobby", "secret")
            )
            val protectedServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            protectedServer.createContext("/") { exchange -> protectedHandler.handle(exchange) }
            protectedServer.start()
            try {
                val baseProtected = "http://127.0.0.1:${protectedServer.address.port}"
                val missing = URL("$baseProtected/api/files?path=").openConnection() as HttpURLConnection
                assertEquals(401, missing.responseCode)
                missing.disconnect()

                val wrong = (URL("$baseProtected/api/files?path=").openConnection() as HttpURLConnection).apply {
                    setRequestProperty("Authorization", "Basic " + Base64.getEncoder().encodeToString("lobby:wrong".toByteArray()))
                }
                assertEquals(401, wrong.responseCode)
                wrong.disconnect()

                val token = Base64.getEncoder().encodeToString("lobby:secret".toByteArray())
                val listing = URL("$baseProtected/api/files?path=").openConnection() as HttpURLConnection
                listing.setRequestProperty("Authorization", "Basic $token")
                assertEquals(200, listing.responseCode)
                assertEquals("[]", listing.inputStream.bufferedReader().use { it.readText() })
                listing.disconnect()
            } finally {
                protectedServer.stop(0)
            }
        } finally {
            server.stop(0)
        }
    }

    @Test
    @Timeout(120)
    fun `downloads sandbox shared files and force active types to download`() {
        val dataDir = Files.createTempDirectory("lobby-webdav-headers-data").toFile()
        val shareDir = Files.createTempDirectory("lobby-webdav-headers-share").toFile()
        File(shareDir, "note.txt").writeText("hello")
        File(shareDir, "evil.html").writeText("<script>alert(1)</script>")
        val handler = DesktopWebdavHandler(
            rootProvider = { shareDir },
            historyStore = HistoryStore(dataDir)
        )
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange -> handler.handle(exchange) }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val note = URL("$base/files/note.txt").openConnection() as HttpURLConnection
            assertEquals(200, note.responseCode)
            assertEquals("sandbox", note.getHeaderField("Content-Security-Policy"))
            assertNull(note.getHeaderField("Content-Disposition"))
            assertEquals("nosniff", note.getHeaderField("X-Content-Type-Options"))
            assertEquals("same-origin", note.getHeaderField("Cross-Origin-Resource-Policy"))
            assertEquals("hello", note.inputStream.bufferedReader().use { it.readText() })
            note.disconnect()

            val html = URL("$base/files/evil.html").openConnection() as HttpURLConnection
            assertEquals(200, html.responseCode)
            assertEquals("sandbox", html.getHeaderField("Content-Security-Policy"))
            assertEquals("attachment", html.getHeaderField("Content-Disposition"))
            assertTrue(html.inputStream.bufferedReader().use { it.readText() }.contains("alert(1)"))
            html.disconnect()

            val head = (URL("$base/files/evil.html").openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
            }
            assertEquals(200, head.responseCode)
            assertEquals("attachment", head.getHeaderField("Content-Disposition"))
            head.disconnect()
        } finally {
            server.stop(0)
        }
    }

    @Test
    @Timeout(120)
    fun `rejects invalid host headers and share root deletion`() {
        val dataDir = Files.createTempDirectory("lobby-webdav-host-data").toFile()
        val shareDir = Files.createTempDirectory("lobby-webdav-host-share").toFile()
        File(shareDir, "keep.txt").writeText("keep")
        val handler = DesktopWebdavHandler(
            rootProvider = { shareDir },
            historyStore = HistoryStore(dataDir)
        )
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange -> handler.handle(exchange) }
        server.start()
        try {
            val port = server.address.port
            val statusLine = Socket("127.0.0.1", port).use { socket ->
                socket.getOutputStream().write(
                    "GET /api/files?path= HTTP/1.1\r\nHost: evil.example\r\nConnection: close\r\n\r\n"
                        .toByteArray(Charsets.US_ASCII)
                )
                socket.getOutputStream().flush()
                socket.getInputStream().bufferedReader().readLine().orEmpty()
            }
            assertTrue(statusLine.contains(" 400 "), statusLine)

            val base = "http://127.0.0.1:$port"
            val deleteRoot = (URL("$base/files/").openConnection() as HttpURLConnection).apply {
                requestMethod = "DELETE"
            }
            assertEquals(400, deleteRoot.responseCode)
            deleteRoot.disconnect()
            assertTrue(shareDir.exists())
            assertTrue(File(shareDir, "keep.txt").exists())

            val uploadRoot = (URL("$base/files/").openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                doOutput = true
                setFixedLengthStreamingMode(0)
            }
            uploadRoot.outputStream.use { }
            assertEquals(400, uploadRoot.responseCode)
            uploadRoot.disconnect()
        } finally {
            server.stop(0)
        }
    }

    @Test
    @Timeout(120)
    fun `native api rejects non-local host headers`() {
        val dataDir = Files.createTempDirectory("lobby-native-host-data").toFile()
        val server = TransferServer(
            identityStore = IdentityStore(dataDir),
            downloadDir = Files.createTempDirectory("lobby-native-host-downloads").toFile(),
            deviceName = "LoBBY-Test",
            historyStore = HistoryStore(dataDir),
            port = 0
        )
        val port = server.start(0)
        try {
            val statusLine = Socket("127.0.0.1", port).use { socket ->
                socket.getOutputStream().write(
                    "GET /api/lobby/v1/identity HTTP/1.1\r\nHost: evil.example\r\nConnection: close\r\n\r\n"
                        .toByteArray(Charsets.US_ASCII)
                )
                socket.getOutputStream().flush()
                socket.getInputStream().bufferedReader().readLine().orEmpty()
            }
            assertTrue(statusLine.contains(" 400 "), statusLine)
            assertFalse(statusLine.contains("deviceId"))
        } finally {
            server.stop()
        }
    }

    @Test
    @Timeout(120)
    fun `rejects oversized and malformed request bodies`() {
        val dataDir = Files.createTempDirectory("lobby-body-limits-data").toFile()
        val shareDir = Files.createTempDirectory("lobby-body-limits-share").toFile()
        val server = TransferServer(
            identityStore = IdentityStore(dataDir),
            downloadDir = Files.createTempDirectory("lobby-body-limits-downloads").toFile(),
            deviceName = "LoBBY-Test",
            historyStore = HistoryStore(dataDir),
            port = 0,
            webdavEnabled = true,
            webdavDir = shareDir
        )
        val port = server.start(0)
        try {
            fun rawStatus(request: String): String = Socket("127.0.0.1", port).use { socket ->
                socket.getOutputStream().write(request.toByteArray(Charsets.US_ASCII))
                socket.getOutputStream().flush()
                socket.getInputStream().bufferedReader().readLine().orEmpty()
            }

            val hugeJson = rawStatus(
                "POST /api/lobby/v1/pair/request HTTP/1.1\r\n" +
                    "Host: 127.0.0.1:$port\r\n" +
                    "Content-Type: application/json\r\n" +
                    "Content-Length: 524289\r\n" +
                    "Connection: close\r\n\r\n"
            )
            assertTrue(hugeJson.contains(" 413 "), hugeJson)

            val malformedJsonLength = rawStatus(
                "POST /api/lobby/v1/pair/request HTTP/1.1\r\n" +
                    "Host: 127.0.0.1:$port\r\n" +
                    "Content-Type: application/json\r\n" +
                    "Content-Length: nope\r\n" +
                    "Connection: close\r\n\r\n"
            )
            assertTrue(malformedJsonLength.contains(" 400 "), malformedJsonLength)

            val hugeUpload = rawStatus(
                "PUT /files/too-big.bin HTTP/1.1\r\n" +
                    "Host: 127.0.0.1:$port\r\n" +
                    "Content-Length: 4294967297\r\n" +
                    "Connection: close\r\n\r\n"
            )
            assertTrue(hugeUpload.contains(" 400 "), hugeUpload)
            assertFalse(File(shareDir, "too-big.bin").exists())
        } finally {
            server.stop()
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
