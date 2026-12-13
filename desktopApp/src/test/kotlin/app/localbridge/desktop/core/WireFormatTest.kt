package app.localbridge.desktop.core

import app.localbridge.shared.TransferFileInfo
import app.localbridge.shared.core.LobbyWire
import org.json.JSONArray
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class WireFormatTest {
    @Test
    fun `android json quoting matches JSONStringer`() {
        assertEquals("\"plain.txt\"", androidJsonQuote("plain.txt"))
        assertEquals("\"a\\/b\"", androidJsonQuote("a/b"))
        assertEquals("\"a\\\\b\"", androidJsonQuote("a\\b"))
        assertEquals("\"say \\\"hi\\\"\"", androidJsonQuote("say \"hi\""))
        assertEquals("\"line\\nfeed\"", androidJsonQuote("line\nfeed"))
        assertEquals("\"\\u0001\"", androidJsonQuote("\u0001"))
        assertEquals("\"caf\u00e9\"", androidJsonQuote("caf\u00e9"))
    }

    @Test
    fun `files array uses Android key order and escaping`() {
        val files = listOf(
            TransferFileInfo("a/b\\c\"d\n.txt", 123L, "text/plain"),
            TransferFileInfo("photo.jpg", 4_096L, "image/jpeg")
        )

        val text = filesArrayJson(files)

        assertEquals(
            "[{\"name\":\"a\\/b\\\\c\\\"d\\n.txt\",\"size\":123,\"mime\":\"text\\/plain\"}," +
                "{\"name\":\"photo.jpg\",\"size\":4096,\"mime\":\"image\\/jpeg\"}]",
            text
        )
    }

    @Test
    fun `shared quoting matches org json`() {
        val values = listOf(
            "plain.txt",
            "a/b",
            "a\\b",
            "say \"hi\"",
            "line\nfeed",
            "\u0001",
            "caf\u00e9",
            "emoji \uD83D\uDE00 and separator \u2028"
        )
        values.forEach { value ->
            val quoted = JSONArray().put(value).toString().removePrefix("[").removeSuffix("]")
            assertEquals(quoted, LobbyWire.jsonQuote(value))
        }
    }

    @Test
    fun `file names are sanitized for Windows`() {
        assertEquals("report.txt", sanitizeFileName("C:\\Users\\me\\report.txt"))
        assertEquals("photo_1.jpg", sanitizeFileName("photo:1.jpg"))
        assertEquals("_CON.txt", sanitizeFileName("CON.txt"))
        assertEquals("lobby-file", sanitizeFileName(".."))
        assertEquals("trailing", sanitizeFileName("trailing... "))
    }

    @Test
    fun `byte formatting stays readable`() {
        assertEquals("512 B", formatBytes(512))
        assertEquals("1.5 KB", formatBytes(1_536))
        assertEquals("2.0 MB", formatBytes(2L * 1024L * 1024L))
    }
}
