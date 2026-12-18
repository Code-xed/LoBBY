package app.localbridge.desktop.core

import app.localbridge.shared.TransferFileInfo
import app.localbridge.shared.formatFileSize
import app.localbridge.shared.core.LobbyWire
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class WireFormatTest {
    @Test
    fun `android json quoting matches JSONStringer`() {
        // JVM org.json is not an oracle here: it only escapes '/' after '<',
        // while Android's JSONStringer always escapes '/'. Signatures depend on
        // the Android behavior, so these expectations are the source of truth.
        assertEquals("\"plain.txt\"", LobbyWire.jsonQuote("plain.txt"))
        assertEquals("\"a\\/b\"", LobbyWire.jsonQuote("a/b"))
        assertEquals("\"a\\\\b\"", LobbyWire.jsonQuote("a\\b"))
        assertEquals("\"say \\\"hi\\\"\"", LobbyWire.jsonQuote("say \"hi\""))
        assertEquals("\"line\\nfeed\"", LobbyWire.jsonQuote("line\nfeed"))
        assertEquals("\"\\u0001\"", LobbyWire.jsonQuote("\u0001"))
        assertEquals("\"caf\u00e9\"", LobbyWire.jsonQuote("caf\u00e9"))
    }

    @Test
    fun `files array uses Android key order and escaping`() {
        val files = listOf(
            TransferFileInfo("a/b\\c\"d\n.txt", 123L, "text/plain"),
            TransferFileInfo("photo.jpg", 4_096L, "image/jpeg")
        )

        val text = LobbyWire.filesArray(files)

        assertEquals(
            "[{\"name\":\"a\\/b\\\\c\\\"d\\n.txt\",\"size\":123,\"mime\":\"text\\/plain\"}," +
                "{\"name\":\"photo.jpg\",\"size\":4096,\"mime\":\"image\\/jpeg\"}]",
            text
        )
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
        assertEquals("512 B", formatFileSize(512))
        assertEquals("1.5 KB", formatFileSize(1_536))
        assertEquals("2.0 MB", formatFileSize(2L * 1024L * 1024L))
    }
}
