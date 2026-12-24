package app.localbridge.shared.updater

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReleaseSelectorTest {
    private fun release(
        tag: String,
        name: String? = null,
        draft: Boolean = false,
        prerelease: Boolean = false
    ) = GitHubReleaseDto(
        tagName = tag,
        name = name,
        draft = draft,
        prerelease = prerelease
    )

    @Test
    fun stableChannelDropsDraftsPrereleasesAndUnparseableTags() {
        val releases = listOf(
            release("v1.4.0"),
            release("v2.0.0-beta.1"),
            release("v2.1.0", prerelease = true),
            release("v2.2.0", name = "LoBBY 2.2.0 Preview"),
            release("nightly"),
            release("v1.9.0", draft = true),
            release("v1.2.0")
        )

        val eligible = ReleaseSelector.eligibleReleases(releases, UpdateChannel.STABLE)

        assertEquals(listOf("v1.4.0", "v1.2.0"), eligible.map { it.tagName })
    }

    @Test
    fun betaChannelIncludesPrereleasesSortedByVersionDescending() {
        val releases = listOf(
            release("v1.2.0"),
            release("v1.10.0-beta.1"),
            release("v1.9.0"),
            release("v1.10.0-alpha.2"),
            release("v2.0.0", draft = true)
        )

        val eligible = ReleaseSelector.eligibleReleases(releases, UpdateChannel.BETA)

        assertEquals(
            listOf("v1.10.0-beta.1", "v1.10.0-alpha.2", "v1.9.0", "v1.2.0"),
            eligible.map { it.tagName }
        )
    }

    @Test
    fun versionCanComeFromNameWhenTagIsNotSemver() {
        val releases = listOf(
            release("build-2026-01", name = "1.5.0-beta.1"),
            release("release-two", name = "1.4.0")
        )

        val beta = ReleaseSelector.eligibleReleases(releases, UpdateChannel.BETA)
        val stable = ReleaseSelector.eligibleReleases(releases, UpdateChannel.STABLE)

        assertEquals(listOf("1.5.0-beta.1", "1.4.0"), beta.map { it.name })
        assertEquals(listOf("1.4.0"), stable.map { it.name })
    }

    @Test
    fun allReleasesPreservesApiOrderAndOnlySkipsDrafts() {
        val releases = listOf(
            release("v1.0.0"),
            release("draft-build", draft = true),
            release("nightly"),
            release("v0.9.0", prerelease = true)
        )

        val eligible = ReleaseSelector.eligibleReleases(releases, UpdateChannel.ALL_RELEASES)

        assertEquals(listOf("v1.0.0", "nightly", "v0.9.0"), eligible.map { it.tagName })
    }

    @Test
    fun assetSelectionPrefersMatchingExtensionThenArchitectureThenFallback() {
        val selector = AppUpdateAssetSelector(
            fileExtensions = listOf(".apk"),
            contentTypes = listOf("application/vnd.android.package-archive"),
            preferredNameFragments = listOf("x86_64", "arm64"),
            fallbackNameFragments = listOf("universal", "all")
        )
        val assets = listOf(
            AppUpdateAssetCandidate("LOBBY-arm64.apk", "https://example.invalid/arm64.apk"),
            AppUpdateAssetCandidate("LOBBY-universal.apk", "https://example.invalid/universal.apk"),
            AppUpdateAssetCandidate("LOBBY-x86_64.apk", "https://example.invalid/x86.apk"),
            AppUpdateAssetCandidate("notes.txt", "https://example.invalid/notes.txt")
        )

        assertEquals("LOBBY-x86_64.apk", selectBestUpdateAsset(assets, selector)?.name)

        val withoutX64 = assets.filterNot { it.name.contains("x86_64") }
        assertEquals("LOBBY-arm64.apk", selectBestUpdateAsset(withoutX64, selector)?.name)

        val fallbackOnly = listOf(
            AppUpdateAssetCandidate("LOBBY-arm64.apk", "a"),
            AppUpdateAssetCandidate("LOBBY-universal.apk", "b")
        )
        assertEquals(
            "LOBBY-universal.apk",
            selectBestUpdateAsset(
                fallbackOnly,
                selector.copy(preferredNameFragments = listOf("riscv"))
            )?.name
        )
    }

    @Test
    fun assetSelectionMatchesContentTypeAndReturnsNullWithoutCompatibleAsset() {
        val selector = AppUpdateAssetSelector(
            fileExtensions = listOf(".apk"),
            contentTypes = listOf("application/vnd.android.package-archive")
        )
        val contentTypeAsset = AppUpdateAssetCandidate(
            name = "LOBBY-package.bin",
            downloadUrl = "https://example.invalid/package.bin",
            contentType = "application/vnd.android.package-archive"
        )

        assertEquals(contentTypeAsset, selectBestUpdateAsset(listOf(contentTypeAsset), selector))
        assertNull(
            selectBestUpdateAsset(
                listOf(AppUpdateAssetCandidate("LOBBY.zip", "https://example.invalid/lobby.zip")),
                selector
            )
        )
        assertTrue(selectBestUpdateAsset(emptyList(), selector) == null)
    }
}
