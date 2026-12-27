package app.localbridge.desktop.core

import app.localbridge.shared.core.LobbyHttp
import app.localbridge.shared.core.LobbyHttpLimits
import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class LobbyHttpBoundaryTest {
    @Test
    fun `bounded readers enforce and truncate response limits`() {
        val payload = ByteArray(128) { 'a'.code.toByte() }
        assertEquals(
            "a".repeat(128),
            LobbyHttpLimits.readBoundedUtf8(ByteArrayInputStream(payload), 128)
        )
        assertFailsWith<IOException> {
            LobbyHttpLimits.readBoundedUtf8(ByteArrayInputStream(payload), 127)
        }
        assertEquals(
            "a".repeat(10),
            LobbyHttpLimits.readTruncatedUtf8(ByteArrayInputStream(payload), 10)
        )
        assertEquals("", LobbyHttpLimits.readTruncatedUtf8(null, 10))
    }

    @Test
    fun `json client rejects redirects and oversized responses`() {
        val redirectTargetHits = AtomicInteger()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/redirect") { exchange ->
            exchange.responseHeaders.set("Location", "/target")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.createContext("/target") { exchange ->
            redirectTargetHits.incrementAndGet()
            val body = """{"ok":true}""".toByteArray()
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
            exchange.close()
        }
        server.createContext("/large") { exchange ->
            val body = ByteArray((LobbyHttpLimits.MAX_JSON_RESPONSE_BYTES + 1).toInt()) { 'x'.code.toByte() }
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
            exchange.close()
        }
        server.createContext("/large-error") { exchange ->
            val body = ("prefix-" + "e".repeat(LobbyHttpLimits.MAX_ERROR_RESPONSE_BYTES.toInt()) + "-tail")
                .toByteArray()
            exchange.sendResponseHeaders(500, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
            exchange.close()
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"

            val redirectError = assertFailsWith<IOException> {
                LobbyHttp.requestJson("$base/redirect", "GET")
            }
            assertTrue(redirectError.message.orEmpty().contains("HTTP 302"), redirectError.message)
            assertEquals(0, redirectTargetHits.get())

            val oversizedError = assertFailsWith<IOException> {
                LobbyHttp.requestJson("$base/large", "GET")
            }
            assertTrue(
                oversizedError.message.orEmpty().contains("too large"),
                oversizedError.message
            )

            val errorDetail = assertFailsWith<IOException> {
                LobbyHttp.requestJson("$base/large-error", "GET")
            }
            assertTrue(errorDetail.message.orEmpty().contains("HTTP 500"))
            assertTrue(!errorDetail.message.orEmpty().contains("-tail"))
        } finally {
            server.stop(0)
        }
    }
}
