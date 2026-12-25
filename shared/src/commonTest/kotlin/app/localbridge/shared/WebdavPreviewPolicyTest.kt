package app.localbridge.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebdavPreviewPolicyTest {
    private val livePreview = "https://127.0.0.1:8766/"
    private val offlinePreview = "file:///android_asset/webdav/default/index.html"

    @Test
    fun offlineAssetUrlsAcceptOnlySafeInterfaceIds() {
        assertEquals(offlinePreview, WebdavPreviewPolicy.offlineAssetUrl("default"))
        assertEquals(
            "file:///android_asset/webdav/modern-dark_2/index.html",
            WebdavPreviewPolicy.offlineAssetUrl("modern-dark_2")
        )
        assertNull(WebdavPreviewPolicy.offlineAssetUrl("../default"))
        assertNull(WebdavPreviewPolicy.offlineAssetUrl("default/extra"))
        assertNull(WebdavPreviewPolicy.offlineAssetUrl(""))
        assertNull(WebdavPreviewPolicy.offlineAssetUrl("a".repeat(65)))
    }

    @Test
    fun serverOriginsRequireLoopbackHostAndExplicitPort() {
        assertEquals(
            WebdavPreviewOrigin("https", "127.0.0.1", 8766),
            WebdavPreviewPolicy.parseServerOrigin(livePreview)
        )
        assertEquals(
            WebdavPreviewOrigin("http", "localhost", 8765),
            WebdavPreviewPolicy.parseServerOrigin("http://LOCALHOST:8765/files/")
        )
        assertEquals(
            WebdavPreviewOrigin("https", "[::1]", 8766),
            WebdavPreviewPolicy.parseServerOrigin("https://[::1]:8766/")
        )
        assertNull(WebdavPreviewPolicy.parseServerOrigin("https://example.com:8766/"))
        assertNull(WebdavPreviewPolicy.parseServerOrigin("https://127.0.0.1.evil:8766/"))
        assertNull(WebdavPreviewPolicy.parseServerOrigin("https://127.0.0.1:8766@evil.example/"))
        assertNull(WebdavPreviewPolicy.parseServerOrigin("https://user:pass@127.0.0.1:8766/"))
        assertNull(WebdavPreviewPolicy.parseServerOrigin("https://127.0.0.1/"))
        assertNull(WebdavPreviewPolicy.parseServerOrigin("https://127.0.0.1:70000/"))
        assertNull(WebdavPreviewPolicy.parseServerOrigin("file:///android_asset/webdav/default/index.html"))
    }

    @Test
    fun livePreviewAllowsOnlyItsOwnOrigin() {
        assertTrue(WebdavPreviewPolicy.isAllowedNavigation(livePreview, "https://127.0.0.1:8766/"))
        assertTrue(
            WebdavPreviewPolicy.isAllowedNavigation(
                livePreview,
                "https://127.0.0.1:8766/files/movie.mp4?download=1#t=10"
            )
        )
        assertTrue(
            WebdavPreviewPolicy.isAllowedNavigation(
                livePreview,
                "blob:https://127.0.0.1:8766/4b1d0e8a-2a6f-4d5a-9c42-4c8c8e2c1f11"
            )
        )

        assertFalse(WebdavPreviewPolicy.isAllowedNavigation(livePreview, "http://127.0.0.1:8766/"))
        assertFalse(WebdavPreviewPolicy.isAllowedNavigation(livePreview, "https://127.0.0.1:9999/"))
        assertFalse(WebdavPreviewPolicy.isAllowedNavigation(livePreview, "https://localhost:8766/"))
        assertFalse(WebdavPreviewPolicy.isAllowedNavigation(livePreview, "https://127.0.0.1.evil:8766/"))
        assertFalse(WebdavPreviewPolicy.isAllowedNavigation(livePreview, "https://example.com/"))
        assertFalse(WebdavPreviewPolicy.isAllowedNavigation(livePreview, "https://127.0.0.1:8766@evil.example/"))
        assertFalse(WebdavPreviewPolicy.isAllowedNavigation(livePreview, "https://127.0.0.1:8766\\@evil.example/"))
        assertFalse(WebdavPreviewPolicy.isAllowedNavigation(livePreview, "javascript:alert(1)"))
        assertFalse(WebdavPreviewPolicy.isAllowedNavigation(livePreview, "data:text/html,<h1>x</h1>"))
        assertFalse(WebdavPreviewPolicy.isAllowedNavigation(livePreview, "file:///android_asset/webdav/default/index.html"))
        assertFalse(
            WebdavPreviewPolicy.isAllowedNavigation(
                livePreview,
                "blob:https://example.com/4b1d0e8a-2a6f-4d5a-9c42-4c8c8e2c1f11"
            )
        )
    }

    @Test
    fun offlinePreviewStaysInsideBundledAssets() {
        assertTrue(WebdavPreviewPolicy.isAllowedNavigation(offlinePreview, offlinePreview))
        assertTrue(
            WebdavPreviewPolicy.isAllowedNavigation(
                offlinePreview,
                "file:///android_asset/webdav/default/#/folder?x=1"
            )
        )
        assertTrue(
            WebdavPreviewPolicy.isAllowedNavigation(
                offlinePreview,
                "file:///android_asset/webdav/modern/assets/index-abc123.js"
            )
        )

        assertFalse(
            WebdavPreviewPolicy.isAllowedNavigation(
                offlinePreview,
                "file:///android_asset/webdav/default/../../etc/passwd"
            )
        )
        assertFalse(
            WebdavPreviewPolicy.isAllowedNavigation(
                offlinePreview,
                "file:///android_asset/webdav/default/%2e%2e/%2e%2e/secret"
            )
        )
        assertFalse(
            WebdavPreviewPolicy.isAllowedNavigation(
                offlinePreview,
                "file:///android_asset/webdav/other/index.html"
            )
        )
        assertFalse(WebdavPreviewPolicy.isAllowedNavigation(offlinePreview, "file:///data/data/app/shared_prefs/lobby_security.xml"))
        assertFalse(WebdavPreviewPolicy.isAllowedNavigation(offlinePreview, "https://127.0.0.1:8766/"))
        assertFalse(WebdavPreviewPolicy.isAllowedNavigation(offlinePreview, "https://example.com/"))
    }
}
