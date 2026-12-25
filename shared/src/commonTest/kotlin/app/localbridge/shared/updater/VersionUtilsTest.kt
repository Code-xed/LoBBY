package app.localbridge.shared.updater

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VersionUtilsTest {
    @Test
    fun semanticPrecedenceFollowsPrereleaseRules() {
        assertTrue(VersionUtils.parse("1.0.0")!! > VersionUtils.parse("1.0.0-rc.1")!!)
        assertTrue(VersionUtils.parse("1.0.0-beta.2")!! > VersionUtils.parse("1.0.0-beta.1")!!)
        assertTrue(VersionUtils.parse("1.0.0-alpha.2")!! < VersionUtils.parse("1.0.0-alpha.10")!!)
        assertTrue(VersionUtils.parse("1.0.0-alpha.1")!! < VersionUtils.parse("1.0.0-alpha.beta")!!)
        assertTrue(VersionUtils.parse("1.0.0-beta")!! < VersionUtils.parse("1.0.0-beta.1")!!)
    }

    @Test
    fun buildMetadataAndPrefixAreIgnored() {
        val withMetadata = VersionUtils.parse("v1.2.3+build.9")
        val plain = VersionUtils.parse("1.2.3")
        assertNotNull(withMetadata)
        assertNotNull(plain)
        assertEquals(0, withMetadata.compareTo(plain))
        assertEquals("1.2.3+build.9", VersionUtils.normalize(" V1.2.3+build.9 "))
        assertEquals("", VersionUtils.normalize("   "))
    }

    @Test
    fun parseRejectsNonSemverAndDetectsPrerelease() {
        assertNull(VersionUtils.parse("1.2"))
        assertNull(VersionUtils.parse("nightly"))
        assertNull(VersionUtils.parse("1.2.3.4"))
        assertTrue(VersionUtils.isPrerelease("1.0.0-beta.1"))
        assertFalse(VersionUtils.isPrerelease("1.0.0"))
        assertFalse(VersionUtils.isPrerelease("1.0"))
    }

    @Test
    fun remoteNewerUsesSemverComparison() {
        assertTrue(VersionUtils.isRemoteNewer("v1.1.0", "1.0.0"))
        assertTrue(VersionUtils.isRemoteNewer("1.0.0", "1.0.0-beta.2"))
        assertFalse(VersionUtils.isRemoteNewer("1.0.0", "1.0.0"))
        assertFalse(VersionUtils.isRemoteNewer("0.9.0", "1.0.0"))
        assertFalse(VersionUtils.isRemoteNewer("nightly", "1.0.0"))
        assertFalse(VersionUtils.isRemoteNewer("1.2.0", "not-semver"))
        assertFalse(VersionUtils.isRemoteNewer(null, "1.0.0"))
    }

    @Test
    fun legacyComparisonUsesNumericPartsThenChangedLabels() {
        assertTrue(VersionUtils.isRemoteNewerLegacy("1.10.0", "1.9.0"))
        assertFalse(VersionUtils.isRemoteNewerLegacy("1.2.0", "1.10.0"))
        assertFalse(VersionUtils.isRemoteNewerLegacy("1.2.0", "1.2.0"))
        assertTrue(VersionUtils.isRemoteNewerLegacy("nightly-2026-01", "nightly-2025-12"))
        assertFalse(VersionUtils.isRemoteNewerLegacy("1.0.0-beta.1", "1.0.0-alpha.1"))
        assertTrue(VersionUtils.isRemoteNewerLegacy("1.0.1-beta.1", "1.0.0-alpha.9"))
        assertTrue(VersionUtils.isRemoteNewerLegacy("nightly", "stable"))
        assertFalse(VersionUtils.isRemoteNewerLegacy("nightly", "nightly"))
        assertFalse(VersionUtils.isRemoteNewerLegacy("", "1.0.0"))
        assertFalse(VersionUtils.isRemoteNewerLegacy("1.0.0", null))
    }
}
