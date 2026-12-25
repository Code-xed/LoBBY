package app.localbridge.shared.core

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/** Shared bounds for inbound and outbound LAN HTTP traffic. */
object LobbyHttpLimits {
    const val MAX_JSON_BODY_BYTES: Long = 512L * 1024L
    const val MAX_BROWSER_UPLOAD_BYTES: Long = 4L * 1024L * 1024L * 1024L
    const val MAX_JSON_RESPONSE_BYTES: Long = 4L * 1024L * 1024L
    const val MAX_ERROR_RESPONSE_BYTES: Long = 16L * 1024L

    fun readBoundedUtf8(stream: InputStream?, maxBytes: Long): String {
        if (stream == null) return ""
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0L
        stream.use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read.toLong()
                if (total > maxBytes) throw IOException("Response body is too large")
                output.write(buffer, 0, read)
            }
        }
        return output.toString(Charsets.UTF_8.name())
    }

    fun readTruncatedUtf8(stream: InputStream?, maxBytes: Long): String {
        if (stream == null) return ""
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0L
        stream.use { input ->
            while (total < maxBytes) {
                val remaining = (maxBytes - total).coerceAtMost(buffer.size.toLong()).toInt()
                val read = input.read(buffer, 0, remaining)
                if (read < 0) break
                output.write(buffer, 0, read)
                total += read.toLong()
            }
        }
        return output.toString(Charsets.UTF_8.name())
    }
}
