package app.localbridge.shared.core

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.crypto.spec.SecretKeySpec

/**
 * Shared JSON-over-HTTP transport used by the Android and desktop clients.
 *
 * Every exchange uses `Connection: close` because NanoHTTPD can misparse a
 * subsequent JSON POST when a keep-alive socket is reused. Session-authenticated
 * calls carry the shared `X-LoBBY-Session` header derived from the transfer key.
 */
object LobbyHttp {
    fun requestJson(
        url: String,
        method: String,
        body: String? = null,
        sessionKey: SecretKeySpec? = null,
        readTimeoutMs: Int = 15_000
    ): JSONObject {
        val parsed = URL(url)
        val connection = parsed.openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Connection", "close")
            connection.useCaches = false
            connection.connectTimeout = 10_000
            connection.readTimeout = readTimeoutMs
            if (sessionKey != null) {
                connection.setRequestProperty(
                    LobbyWire.SESSION_HEADER,
                    LobbyCrypto.createSessionAuthHeader(sessionKey, method, parsed.path)
                )
            }
            if (body != null) {
                val bytes = body.toByteArray(Charsets.UTF_8)
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val code = connection.responseCode
            val text = if (code in 200..299) {
                LobbyHttpLimits.readBoundedUtf8(
                    connection.inputStream,
                    LobbyHttpLimits.MAX_JSON_RESPONSE_BYTES
                )
            } else {
                LobbyHttpLimits.readTruncatedUtf8(
                    connection.errorStream,
                    LobbyHttpLimits.MAX_ERROR_RESPONSE_BYTES
                )
            }
            if (code !in 200..299) {
                val message = runCatching {
                    JSONObject(text).optString("error").takeIf { it.isNotBlank() }
                }.getOrNull() ?: text.takeIf { it.isNotBlank() } ?: "HTTP $code"
                throw IOException("HTTP $code: ${message.take(500)}")
            }
            return if (text.isBlank()) JSONObject() else JSONObject(text)
        } finally {
            connection.disconnect()
        }
    }
}
