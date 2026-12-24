package app.localbridge.shared.updater

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppUpdaterRepositoryTest {
    private val selector = AppUpdateAssetSelector(
        fileExtensions = listOf(".apk"),
        contentTypes = listOf("application/vnd.android.package-archive"),
        preferredNameFragments = listOf("x86_64"),
        fallbackNameFragments = listOf("universal", "all")
    )

    private val stableJson = """
        {
          "tag_name": "v1.2.0",
          "name": "LoBBY 1.2.0",
          "body": "Bug fixes",
          "draft": false,
          "prerelease": false,
          "html_url": "https://github.com/Code-xed/LoBBY/releases/tag/v1.2.0",
          "assets": [
            {"name": "LOBBY-1.2.0-arm64.apk", "browser_download_url": "https://example.invalid/arm64.apk", "size": 123, "content_type": "application/vnd.android.package-archive"},
            {"name": "LOBBY-1.2.0-x86_64.apk", "browser_download_url": "https://example.invalid/x86.apk", "size": 456, "content_type": "application/vnd.android.package-archive"},
            {"name": "notes.txt", "browser_download_url": "https://example.invalid/notes.txt", "size": 1, "content_type": "text/plain"}
          ]
        }
    """.trimIndent()

    @Test
    fun releasePathMatchesChannelEndpoints() {
        assertEquals("releases/latest", AppUpdaterRepository.releasePath(UpdateChannel.STABLE))
        assertEquals("releases?per_page=100", AppUpdaterRepository.releasePath(UpdateChannel.BETA))
        assertEquals("releases?per_page=20", AppUpdaterRepository.releasePath(UpdateChannel.ALL_RELEASES))
    }

    @Test
    fun stableResponseParsesReleaseAndSelectsPreferredAsset() {
        val update = AppUpdaterRepository.selectUpdate(
            responseBody = stableJson,
            channel = UpdateChannel.STABLE,
            supportedAbis = listOf("x86_64"),
            selector = selector
        )

        assertNotNull(update)
        assertEquals("v1.2.0", update.tag)
        assertEquals("LoBBY 1.2.0", update.title)
        assertEquals("Bug fixes", update.notes)
        assertEquals("https://github.com/Code-xed/LoBBY/releases/tag/v1.2.0", update.releaseUrl)
        assertEquals("LOBBY-1.2.0-x86_64.apk", update.assetName)
        assertEquals("https://example.invalid/x86.apk", update.assetUrl)
        assertEquals(456L, update.assetSizeBytes)
    }

    @Test
    fun stableResponseFallsBackToUniversalAsset() {
        val json = """
            {
              "tag_name": "v1.3.0",
              "name": "",
              "body": null,
              "draft": false,
              "prerelease": false,
              "assets": [
                {"name": "LOBBY-1.3.0-arm64.apk", "browser_download_url": "https://example.invalid/arm64.apk"},
                {"name": "LOBBY-1.3.0-universal.apk", "browser_download_url": "https://example.invalid/universal.apk"}
              ]
            }
        """.trimIndent()

        val update = AppUpdaterRepository.selectUpdate(
            responseBody = json,
            channel = UpdateChannel.STABLE,
            supportedAbis = listOf("x86_64"),
            selector = selector
        )

        assertNotNull(update)
        assertEquals("LOBBY-1.3.0-universal.apk", update.assetName)
        assertEquals("v1.3.0", update.title)
        assertEquals("", update.notes)
        assertNull(update.assetSizeBytes)
    }

    @Test
    fun contentTypesCanSatisfyAssetSelection() {
        val json = """
            {
              "tag_name": "1.4.0",
              "name": "LoBBY 1.4.0",
              "draft": false,
              "prerelease": false,
              "assets": [
                {"name": "LOBBY-package.bin", "browser_download_url": "https://example.invalid/package.bin", "content_type": "application/vnd.android.package-archive"}
              ]
            }
        """.trimIndent()

        val update = AppUpdaterRepository.selectUpdate(
            responseBody = json,
            channel = UpdateChannel.STABLE,
            supportedAbis = emptyList(),
            selector = selector
        )

        assertNotNull(update)
        assertEquals("LOBBY-package.bin", update.assetName)
    }

    @Test
    fun stableReleaseWithoutTagFallsBackToReleaseName() {
        val json = """
            {
              "name": "1.5.0",
              "draft": false,
              "prerelease": false,
              "assets": [
                {"name": "LOBBY-1.5.0.apk", "browser_download_url": "https://example.invalid/lobby.apk"}
              ]
            }
        """.trimIndent()

        val update = AppUpdaterRepository.selectUpdate(
            responseBody = json,
            channel = UpdateChannel.STABLE,
            supportedAbis = listOf("x86_64"),
            selector = selector
        )

        assertNotNull(update)
        assertEquals("1.5.0", update.tag)
        assertEquals("1.5.0", update.title)
    }

    @Test
    fun betaChannelSkipsNewestReleaseWithoutCompatibleAsset() {
        val json = """
            [
              {
                "tag_name": "2.0.0-beta.1",
                "name": "LoBBY 2.0.0 Beta 1",
                "draft": false,
                "prerelease": true,
                "assets": [
                  {"name": "checksums.txt", "browser_download_url": "https://example.invalid/checksums.txt"}
                ]
              },
              {
                "tag_name": "2.0.0-beta.0",
                "name": "LoBBY 2.0.0 Beta 0",
                "draft": false,
                "prerelease": true,
                "assets": [
                  {"name": "LOBBY-2.0.0-beta.0.apk", "browser_download_url": "https://example.invalid/beta0.apk"}
                ]
              }
            ]
        """.trimIndent()

        val update = AppUpdaterRepository.selectUpdate(
            responseBody = json,
            channel = UpdateChannel.BETA,
            supportedAbis = listOf("x86_64"),
            selector = selector
        )

        assertNotNull(update)
        assertEquals("2.0.0-beta.0", update.tag)
        assertEquals("https://example.invalid/beta0.apk", update.assetUrl)
    }

    @Test
    fun allReleasesChecksOnlyFirstNonDraftEntryAndFallsBackToName() {
        val firstHasNoAsset = """
            [
              {
                "tag_name": "nightly-3",
                "draft": false,
                "assets": [
                  {"name": "notes.txt", "browser_download_url": "https://example.invalid/notes.txt"}
                ]
              },
              {
                "tag_name": "nightly-2",
                "draft": false,
                "assets": [
                  {"name": "LOBBY-universal.apk", "browser_download_url": "https://example.invalid/universal.apk"}
                ]
              }
            ]
        """.trimIndent()
        assertNull(
            AppUpdaterRepository.selectUpdate(
                responseBody = firstHasNoAsset,
                channel = UpdateChannel.ALL_RELEASES,
                supportedAbis = listOf("x86_64"),
                selector = selector
            )
        )

        val draftThenNamed = """
            [
              {
                "tag_name": "v2.0.0",
                "draft": true,
                "assets": [
                  {"name": "LOBBY-2.0.0.apk", "browser_download_url": "https://example.invalid/draft.apk"}
                ]
              },
              {
                "tag_name": "",
                "name": "nightly-build",
                "draft": false,
                "assets": [
                  {"name": "LOBBY-nightly.apk", "browser_download_url": "https://example.invalid/nightly.apk"}
                ]
              }
            ]
        """.trimIndent()
        val update = AppUpdaterRepository.selectUpdate(
            responseBody = draftThenNamed,
            channel = UpdateChannel.ALL_RELEASES,
            supportedAbis = listOf("x86_64"),
            selector = selector
        )
        assertNotNull(update)
        assertEquals("nightly-build", update.tag)
        assertEquals("LOBBY-nightly.apk", update.assetName)
    }

    @Test
    fun repositoryRequestsExpectedEndpointAndHeaders() {
        val platform = FakeUpdaterPlatform()
        platform.httpHandler = { _, _ -> UpdaterHttpResponse(status = 200, body = stableJson) }

        val result = runSuspendBlock { AppUpdaterRepository.getLatestChannelUpdate(UpdateChannel.STABLE, platform) }

        assertTrue(result.isSuccess)
        assertEquals("v1.2.0", result.getOrThrow().tag)
        val (url, headers) = platform.httpRequests.single()
        assertEquals("https://api.github.com/repos/Code-xed/LoBBY/releases/latest", url)
        assertEquals("application/vnd.github+json", headers["Accept"])
        assertEquals("LOBBY-Test", headers["User-Agent"])
    }

    @Test
    fun repositoryUsesListEndpointForBetaChannel() {
        val platform = FakeUpdaterPlatform()
        platform.httpHandler = { _, _ ->
            UpdaterHttpResponse(status = 200, body = "[]")
        }

        val result = runSuspendBlock { AppUpdaterRepository.getLatestChannelUpdate(UpdateChannel.BETA, platform) }

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is NoChannelReleaseException)
        assertEquals(
            "https://api.github.com/repos/Code-xed/LoBBY/releases?per_page=100",
            platform.httpRequests.single().first
        )
    }

    @Test
    fun notFoundAndEmptyResponsesBecomeNoChannelRelease() {
        val platform = FakeUpdaterPlatform()
        platform.httpHandler = { _, _ -> UpdaterHttpResponse(status = 404, body = "{}") }
        val notFound = runSuspendBlock { AppUpdaterRepository.getLatestChannelUpdate(UpdateChannel.STABLE, platform) }
        assertTrue(notFound.isFailure)
        assertTrue(notFound.exceptionOrNull() is NoChannelReleaseException)

        platform.httpHandler = { _, _ -> UpdaterHttpResponse(status = 200, body = """{"tag_name":"v1.0.0","assets":[]}""") }
        val noAsset = runSuspendBlock { AppUpdaterRepository.getLatestChannelUpdate(UpdateChannel.STABLE, platform) }
        assertTrue(noAsset.isFailure)
        assertTrue(noAsset.exceptionOrNull() is NoChannelReleaseException)
    }

    @Test
    fun serverErrorsAndMalformedJsonBecomeFailures() {
        val platform = FakeUpdaterPlatform()
        platform.httpHandler = { _, _ -> UpdaterHttpResponse(status = 503, body = "") }
        val serverError = runSuspendBlock { AppUpdaterRepository.getLatestChannelUpdate(UpdateChannel.STABLE, platform) }
        assertTrue(serverError.isFailure)
        assertEquals("GitHub releases API error: 503", serverError.exceptionOrNull()?.message)

        platform.httpHandler = { _, _ -> UpdaterHttpResponse(status = 200, body = "not json") }
        val malformed = runSuspendBlock { AppUpdaterRepository.getLatestChannelUpdate(UpdateChannel.STABLE, platform) }
        assertTrue(malformed.isFailure)
        assertTrue(malformed.exceptionOrNull() !is NoChannelReleaseException)
    }
}
