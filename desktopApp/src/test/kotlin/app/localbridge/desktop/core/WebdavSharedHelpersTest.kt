package app.localbridge.desktop.core

import app.localbridge.shared.core.LobbyWebdav
import org.json.JSONArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebdavSharedHelpersTest {
    @Test
    fun `parses byte ranges like both servers`() {
        assertNull(LobbyWebdav.parseRange(null, 100))
        assertEquals(LobbyWebdav.ByteRange(0, 99), LobbyWebdav.parseRange("bytes=0-", 100))
        assertEquals(LobbyWebdav.ByteRange(10, 20), LobbyWebdav.parseRange("bytes=10-20", 100))
        assertEquals(LobbyWebdav.ByteRange(90, 99), LobbyWebdav.parseRange("bytes=-10", 100))
        assertEquals(LobbyWebdav.ByteRange(0, 99), LobbyWebdav.parseRange("bytes=-500", 100))
        assertFailsWith<IllegalArgumentException> { LobbyWebdav.parseRange("bytes=0-1,3-4", 100) }
        assertFailsWith<IllegalArgumentException> { LobbyWebdav.parseRange("bytes=100-", 100) }
        assertFailsWith<IllegalArgumentException> { LobbyWebdav.parseRange("bytes=9-2", 100) }
    }

    @Test
    fun `decodes path segments and rejects traversal or encoded separators`() {
        assertEquals(listOf("a b", "c+d"), LobbyWebdav.decodeSegments("/a%20b/c%2Bd/"))
        assertFailsWith<IllegalArgumentException> { LobbyWebdav.decodeSegments("a/../b") }
        assertFailsWith<IllegalArgumentException> { LobbyWebdav.decodeSegments("a%2Fb") }
        assertFailsWith<IllegalArgumentException> { LobbyWebdav.decodeSegments("a%5Cb") }
    }

    @Test
    fun `resolves share paths inside the canonical root and rejects escapes`() {
        val root = java.nio.file.Files.createTempDirectory("lobby-webdav-resolve").toFile()
        try {
            val nested = java.io.File(root, "folder/file.txt").apply {
                parentFile.mkdirs()
                writeText("ok")
            }
            assertEquals(root.canonicalFile, LobbyWebdav.resolveUnderRoot(root, ""))
            assertEquals(nested.canonicalFile, LobbyWebdav.resolveUnderRoot(root, "folder/file.txt"))
            assertEquals(null, LobbyWebdav.resolveUnderRoot(root, listOf("..", "escape.txt")))
            assertEquals(null, LobbyWebdav.resolveUnderRoot(root, listOf("folder", "bad/name")))
            assertFailsWith<IllegalArgumentException> {
                LobbyWebdav.decodeRelative("folder/../escape.txt")
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `only accepts loopback and LAN host headers`() {
        listOf(
            "127.0.0.1",
            "127.0.0.1:8765",
            "localhost:8765",
            "LOCALHOST",
            "192.168.1.20:8765",
            "[::1]:8765",
            "lobby.local:8765",
            "lobby.lan:8765",
            "my-pc:8765",
            "lobby.local.:8765"
        ).forEach { host ->
            assertTrue(LobbyWebdav.allowsLocalHostHeader(host), "Expected local host: $host")
        }
        listOf(
            null,
            "",
            "evil.example",
            "evil.example:8765",
            "127.0.0.1.evil.example:8765",
            "user@localhost",
            "localhost:bad",
            "localhost:70000",
            "[::1",
            "[::1]junk",
            "[::1]:0",
            "lobby.local./../evil"
        ).forEach { host ->
            assertFalse(LobbyWebdav.allowsLocalHostHeader(host), "Expected rejected host: $host")
        }
    }

    @Test
    fun `safe delete removes symlinks without deleting their targets`() {
        val root = java.nio.file.Files.createTempDirectory("lobby-safe-delete").toFile()
        val outside = java.nio.file.Files.createTempDirectory("lobby-safe-delete-outside").toFile()
        try {
            val folder = java.io.File(root, "folder").apply { mkdirs() }
            java.io.File(folder, "inside.txt").writeText("inside")
            val secret = java.io.File(outside, "secret.txt").apply { writeText("secret") }
            val link = java.io.File(folder, "linked-outside")
            runCatching { java.nio.file.Files.createSymbolicLink(link.toPath(), outside.toPath()) }
            assertTrue(LobbyWebdav.deleteTreeSafely(folder))
            assertFalse(folder.exists())
            assertFalse(link.exists())
            assertTrue(secret.exists())
            assertEquals("secret", secret.readText())
        } finally {
            root.deleteRecursively()
            outside.deleteRecursively()
        }
    }

    @Test
    fun `forces active shared file types to download`() {
        listOf("page.HTML", "icon.svg", "doc.xhtml", "feed.xml", "app.js", "manual.pdf").forEach { name ->
            assertTrue(LobbyWebdav.requiresAttachmentDownload(name), "Expected attachment: $name")
        }
        listOf("photo.jpg", "clip.mp4", "song.mp3", "notes.txt", "README").forEach { name ->
            assertFalse(LobbyWebdav.requiresAttachmentDownload(name), "Expected inline: $name")
        }
    }

    @Test
    fun `sorts and serializes browser listing entries`() {
        val json = LobbyWebdav.listingJson(
            listOf(
                LobbyWebdav.ListingEntry("beta.txt", 10, false, 5, "text/plain"),
                LobbyWebdav.ListingEntry("Zeta", -1, true, 6, "vnd.android.document/directory"),
                LobbyWebdav.ListingEntry("alpha.txt", 20, false, 7, "text/plain")
            )
        )
        val array = JSONArray(json)
        assertEquals(listOf("Zeta", "alpha.txt", "beta.txt"), (0 until array.length()).map { array.getJSONObject(it).getString("name") })
        val folder = array.getJSONObject(0)
        assertTrue(folder.getBoolean("directory"))
        assertEquals(-1L, folder.getLong("size"))
        assertEquals(6L, folder.getLong("modified"))
        assertEquals("vnd.android.document/directory", folder.getString("type"))
    }

    @Test
    fun `shared mime table covers common web assets and leaves platform fallbacks`() {
        assertEquals("text/html; charset=utf-8", LobbyWebdav.commonMimeType("index.HTML"))
        assertEquals("image/jpeg", LobbyWebdav.commonMimeType("photo.jpeg"))
        assertEquals("font/woff2", LobbyWebdav.commonMimeType("font.woff2"))
        assertNull(LobbyWebdav.commonMimeType("archive.zip"))
        assertNull(LobbyWebdav.commonMimeType("README"))
    }

    @Test
    fun `lists directory entries formats weak etag and renders html website template`() {
        val dir = java.nio.file.Files.createTempDirectory("lobby-webdav-list").toFile()
        try {
            java.io.File(dir, "doc.txt").writeText("abc")
            java.io.File(dir, "sub").mkdirs()
            val listed = LobbyWebdav.listDirectoryEntries(dir) { "text/plain" }.sortedBy { it.name }
            assertEquals(listOf("doc.txt", "sub"), listed.map { it.name })
            assertEquals(3L, listed[0].size)
            assertEquals(-1L, listed[1].size)
            assertEquals("vnd.android.document/directory", listed[1].type)
            assertEquals("W/\"123-456\"", LobbyWebdav.weakEtag(123L, 456L))
            assertEquals("index.html", LobbyWebdav.cleanWebsitePath("/"))
            assertEquals("assets/app.js", LobbyWebdav.cleanWebsitePath("/assets/app.js"))
            assertFailsWith<IllegalArgumentException> { LobbyWebdav.cleanWebsitePath("/../secret") }
            assertEquals("root=/shared", LobbyWebdav.renderHtmlTemplate("root=__SHARE_PATH__", "/shared"))
        } finally {
            dir.deleteRecursively()
        }
    }
}
