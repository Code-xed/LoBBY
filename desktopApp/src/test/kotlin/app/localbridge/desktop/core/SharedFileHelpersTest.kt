package app.localbridge.desktop.core

import app.localbridge.shared.core.LobbyFileNames
import app.localbridge.shared.core.LobbyWire
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.nio.file.Files

class SharedFileHelpersTest {
    @Test
    fun `unique name keeps free names and inserts suffixes before the extension`() {
        assertEquals("photo.jpg", LobbyFileNames.uniqueName("photo.jpg") { false })

        val existing = setOf("photo.jpg", "photo (1).jpg", "photo (3).jpg")
        assertEquals("photo (2).jpg", LobbyFileNames.uniqueName("photo.jpg") { it in existing })
        assertEquals(
            "README (2)",
            LobbyFileNames.uniqueName("README") { it == "README" || it == "README (1)" }
        )
    }

    @Test
    fun `unique name reports exhaustion through the caller fallback`() {
        val error = assertThrows(IllegalStateException::class.java) {
            LobbyFileNames.uniqueName("a.txt", exists = { true }, maxAttempts = 3)
        }
        assertEquals("Too many files with the same name", error.message)

        val fallback = LobbyFileNames.uniqueName(
            original = "a.txt",
            exists = { true },
            maxAttempts = 2,
            onExhausted = { "fallback.txt" }
        )
        assertEquals("fallback.txt", fallback)
    }

    @Test
    fun `desktop unique file sanitizes and avoids collisions`() {
        val dir = Files.createTempDirectory("lobby-unique-file").toFile()
        try {
            val first = uniqueFile(dir, "report.txt").also { it.writeText("1") }
            val second = uniqueFile(dir, "report.txt").also { it.writeText("2") }
            val third = uniqueFile(dir, "report.txt").also { it.writeText("3") }
            assertEquals("report.txt", first.name)
            assertEquals("report (1).txt", second.name)
            assertEquals("report (2).txt", third.name)
            assertEquals("_CON.txt", uniqueFile(dir, "CON.txt").name)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `received bytes sums completed chunks capped at file size`() {
        assertEquals(0L, LobbyWire.receivedBytesForChunks(emptyList(), 100L, 250L))
        assertEquals(250L, LobbyWire.receivedBytesForChunks(listOf(0, 1, 2), 100L, 250L))
        assertEquals(180L, LobbyWire.receivedBytesForChunks(listOf(0, 1, 9), 100L, 180L))
        assertEquals(100L, LobbyWire.receivedBytesForChunks(listOf(0, 2, -1), 100L, 180L))
        assertEquals(0L, LobbyWire.receivedBytesForChunks(listOf(0), 100L, 0L))
    }
}
