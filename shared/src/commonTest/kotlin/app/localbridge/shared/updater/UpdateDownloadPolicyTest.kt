package app.localbridge.shared.updater

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdateDownloadPolicyTest {
    private val owner = "Code-xed"
    private val repo = "LoBBY"
    private val selector = AppUpdateAssetSelector(
        fileExtensions = listOf(".apk"),
        contentTypes = listOf("application/vnd.android.package-archive")
    )

    @Test
    fun `accepts only https github release download urls for the configured repository`() {
        listOf(
            "https://github.com/Code-xed/LoBBY/releases/download/v1.2.0/LOBBY-1.2.0.apk",
            "HTTPS://github.com/Code-xed/LoBBY/releases/download/v1.2.0/LOBBY%201.2.0.apk",
            "https://github.com:443/Code-xed/LoBBY/releases/download/v1.2.0/LOBBY.apk"
        ).forEach { url ->
            assertTrue(
                UpdateDownloadPolicy.isAllowedReleaseAssetUrl(url, owner, repo),
                "Expected allowed asset url: $url"
            )
        }
        listOf(
            null,
            "",
            "http://github.com/Code-xed/LoBBY/releases/download/v1/LOBBY.apk",
            "https://example.invalid/Code-xed/LoBBY/releases/download/v1/LOBBY.apk",
            "https://github.com/Other/LoBBY/releases/download/v1/LOBBY.apk",
            "https://github.com/Code-xed/Other/releases/download/v1/LOBBY.apk",
            "https://github.com/Code-xed/LoBBY/releases/download/v1",
            "https://github.com/Code-xed/LoBBY/releases/download/../LOBBY.apk",
            "https://github.com/Code-xed/LoBBY/releases/download/v1//LOBBY.apk",
            "https://user@github.com/Code-xed/LoBBY/releases/download/v1/LOBBY.apk",
            "https://github.com:8443/Code-xed/LoBBY/releases/download/v1/LOBBY.apk",
            "https://github.com/Code-xed/LoBBY/releases/download/v1/LOBBY.apk?token=1",
            "https://github.com/Code-xed/LoBBY/releases/download/v1/LOBBY.apk#fragment"
        ).forEach { url ->
            assertFalse(
                url?.let { UpdateDownloadPolicy.isAllowedReleaseAssetUrl(it, owner, repo) } ?: false,
                "Expected rejected asset url: $url"
            )
        }
    }

    @Test
    fun `accepts only github managed redirect destinations`() {
        listOf(
            "https://objects.githubusercontent.com/github-production-release-asset/123/asset.apk",
            "https://release-assets.githubusercontent.com/github-production-release-asset/123/asset.apk",
            "https://github.com/Code-xed/LoBBY/releases/download/v1.2.0/LOBBY.apk"
        ).forEach { url ->
            assertTrue(
                UpdateDownloadPolicy.isAllowedRedirectUrl(url, owner, repo),
                "Expected allowed redirect: $url"
            )
        }
        listOf(
            "http://objects.githubusercontent.com/asset.apk",
            "https://objects.githubusercontent.com.evil.example/asset.apk",
            "https://sub.objects.githubusercontent.com/asset.apk",
            "https://githubusercontent.com/asset.apk",
            "https://evil.example/asset.apk",
            "https://github.com/Code-xed/Other/releases/download/v1/LOBBY.apk",
            "https://objects.githubusercontent.com:8443/asset.apk",
            "https://user@objects.githubusercontent.com/asset.apk"
        ).forEach { url ->
            assertFalse(
                UpdateDownloadPolicy.isAllowedRedirectUrl(url, owner, repo),
                "Expected rejected redirect: $url"
            )
        }
    }

    @Test
    fun `validates installer file names and expected sizes`() {
        listOf("LOBBY-1.2.0.apk", "APP.APK").forEach { name ->
            assertTrue(UpdateDownloadPolicy.isAllowedAssetName(name, selector), "Expected allowed: $name")
        }
        listOf(
            "",
            "notes.txt",
            "apk",
            ".apk",
            "app.apk/",
            "../app.apk",
            "app.apk\\evil",
            "app.apk\u0000"
        ).forEach { name ->
            assertFalse(UpdateDownloadPolicy.isAllowedAssetName(name, selector), "Expected rejected: $name")
        }
        assertFalse(
            UpdateDownloadPolicy.isAllowedAssetName(
                "LOBBY.apk",
                AppUpdateAssetSelector(fileExtensions = emptyList())
            )
        )

        assertTrue(UpdateDownloadPolicy.isAllowedExpectedSize(null))
        assertTrue(UpdateDownloadPolicy.isAllowedExpectedSize(1L))
        assertTrue(UpdateDownloadPolicy.isAllowedExpectedSize(UpdateDownloadPolicy.MAX_UPDATE_BYTES))
        assertFalse(UpdateDownloadPolicy.isAllowedExpectedSize(0L))
        assertFalse(UpdateDownloadPolicy.isAllowedExpectedSize(-1L))
        assertFalse(
            UpdateDownloadPolicy.isAllowedExpectedSize(UpdateDownloadPolicy.MAX_UPDATE_BYTES + 1L)
        )
    }
}
