package app.localbridge.desktop.ui

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DroppedFilesTest {
    @Test
    fun `resolves local file URIs and drops missing entries`() {
        val file = Files.createTempFile("lobby-drop-", ".txt").toFile().apply {
            writeText("dragged")
        }
        try {
            assertEquals(listOf(file), resolveDroppedFiles(listOf(file.toURI().toString())))
            assertEquals(listOf(file), resolveDroppedFiles(listOf(file.absolutePath)))
            assertTrue(
                resolveDroppedFiles(
                    listOf("", "file:///definitely-not-a-lobby-file", "/missing/lobby/file")
                ).isEmpty()
            )
        } finally {
            file.delete()
        }
    }
}
