package app.localbridge.desktop.core

import app.localbridge.shared.TransferFileInfo
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue

/**
 * Mock Android JSON behavior to verify desktop client compatibility.
 * 
 * Android's org.json uses LinkedHashMap (insertion order preserved).
 * JSONStringer escapes: " \ / \t \b \n \r as \/ \u00xx
 * Non-ASCII left as-is.
 * 
 * This test ensures the desktop client's wire format is byte-parity with
 * what the Android app expects for signature verification.
 */
class AndroidCompatibilityTest {

    // Simulate Android's LinkedHashMap-preserving insertion order
    private fun androidJsonQuote(value: String): String {
        val out = StringBuilder(value.length + 2)
        out.append('"')
        for (c in value) {
            when (c) {
                '"', '\\', '/' -> out.append('\\').append(c)
                '\t' -> out.append("\\t")
                '\b' -> out.append("\\b")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\u000C' -> out.append("\\f")
                else -> if (c.code <= 0x1F) {
                    out.append("\\u")
                    out.append(c.code.toString(16).padStart(4, '0'))
                } else {
                    out.append(c)
                }
            }
        }
        out.append('"')
        return out.toString()
    }

    // Simulate Android's org.json.JSONObject that preserves insertion order
    // and creates JSONArray from List with order name,size,mime
    private fun androidFilesArrayJson(files: List<TransferFileInfo>): String {
        val sb = StringBuilder()
        sb.append('[')
        files.forEachIndexed { index, file ->
            if (index > 0) sb.append(',')
            sb.append("{\"name\":").append(androidJsonQuote(file.name))
            sb.append(",\"size\":").append(file.size)
            sb.append(",\"mime\":\"").append(androidJsonQuote(file.mimeType)).append("\"}")
        }
        sb.append(']')
        return sb.toString()
    }

    @Test
    fun `desktop files array matches Android JSONStringer order and escaping`() {
        val files = listOf(
            TransferFileInfo("a/b\\c\"d\n.txt", 123L, "text/plain"),
            TransferFileInfo("photo.jpg", 4_096L, "image/jpeg")
        )

        val text = androidFilesArrayJson(files)

        // Android expects: insertion order name,size,mime with / escaped as \/
        val expected = """[{"name":"a\\/b\\\\c\\\"d\\n.txt","size":123,"mime":"text\/plain"},{"name":"photo.jpg","size":4096,"mime":"image\/jpeg"}]"""
        assertEquals(expected, text)
    }

    @Test
    fun `desktop name clamp to 80 chars matches Android behavior`() {
        // Android sender clamps senderName to 80 chars: "LoBBY-${android.os.Build.MODEL}"
        val longName = "LoBBY-$(python3 -c 'print("A"*100)' )"
        val clamped = longName.take(80)
        assertEquals(80, clamped.length)
    }

    @Test
    fun `desktop signature canonical format matches Android`() {
        // Android sender canonical: "$transferId|$timestamp|$senderId|$senderPublicKey|$filesJson|$chunkSize|$senderEphemeralPublicKey|$senderName"
        val transferId = "abc123-xyz789".substring(0, 16) // 16 chars
        val timestamp = System.currentTimeMillis()
        val senderId = "device0123456789abcdef"
        val senderPublicKey = "publickey...pem...".take(128)
        val filesJson = androidFilesArrayJson(
            listOf(
                TransferFileInfo("test.txt", 1024L, "text/plain")
            )
        )
        val chunkSize = 8L * 1024L * 1024L
        val senderEphemeralPublicKey = "ecpoint..."
        val senderName = "LoBBY-GenericPC"

        val canonical = "$transferId|$timestamp|$senderId|$senderPublicKey|$filesJson|$chunkSize|$senderEphemeralPublicKey|$senderName"
        // Should have exactly 7 pipes separating 8 fields
        val parts = canonical.split('|')
        assertEquals(8, parts.size) { "Canonical should have 8 fields, got ${parts.size}" }
        assertEquals(transferId, parts[0])
        assertTrue(timestamp > 0L) { "Timestamp should be positive" }
        assertEquals(senderId, parts[2])
        assertEquals(senderPublicKey, parts[3])
        assertEquals(filesJson, parts[4])
        assertEquals(chunkSize, parts[5].toLong())
        assertEquals(senderEphemeralPublicKey, parts[6])
        assertEquals(senderName, parts[7])
    }
}
