package app.localbridge.shared.updater

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UpdatePreferencesTest {
    @Test
    fun betaDefaultSurvivesPromotionToStable() {
        val platform = FakeUpdaterPlatform(currentVersionName = "1.1.0-beta.1")
        val first = UpdatePreferences("1.1.0-beta.1", platform)

        assertEquals(UpdateChannel.BETA, first.channel.value)
        assertEquals("beta", platform.storedChannel)

        val afterPromotion = UpdatePreferences("1.1.0", platform)
        assertEquals(UpdateChannel.BETA, afterPromotion.channel.value)
    }

    @Test
    fun stableChoiceSurvivesInstallingABetaBuild() {
        val platform = FakeUpdaterPlatform(currentVersionName = "1.1.0")
        val preferences = UpdatePreferences("1.1.0", platform)
        assertEquals(UpdateChannel.STABLE, preferences.channel.value)

        preferences.setChannel(UpdateChannel.STABLE)
        platform.currentVersionName = "1.1.0-beta.1"

        assertEquals(UpdateChannel.STABLE, UpdatePreferences("1.1.0-beta.1", platform).channel.value)
        assertEquals("stable", platform.storedChannel)
    }

    @Test
    fun changingChannelClearsIgnoredRelease() {
        val platform = FakeUpdaterPlatform(currentVersionName = "1.1.0")
        platform.ignoredTagValue = "1.2.0"
        val preferences = UpdatePreferences("1.1.0", platform)

        preferences.setChannel(UpdateChannel.BETA)

        assertNull(platform.ignoredTagValue)
        assertEquals(UpdateChannel.BETA, preferences.channel.value)
        assertEquals("beta", platform.storedChannel)
        assertEquals(UpdateChannel.BETA, UpdatePreferences("1.1.0", platform).channel.value)
    }

    @Test
    fun initializationAndReselectingSameChannelPreserveIgnoredRelease() {
        val platform = FakeUpdaterPlatform(currentVersionName = "1.1.0")
        platform.ignoredTagValue = "1.2.0"
        val preferences = UpdatePreferences("1.1.0", platform)

        preferences.setChannel(UpdateChannel.STABLE)

        assertEquals("1.2.0", platform.ignoredTagValue)
        assertEquals(UpdateChannel.STABLE, preferences.channel.value)
        assertEquals("stable", platform.storedChannel)
    }

    @Test
    fun invalidStoredChannelIsReplacedByBuildDefault() {
        val platform = FakeUpdaterPlatform(currentVersionName = "1.1.0-beta.1")
        platform.storedChannel = "unknown"

        val preferences = UpdatePreferences("1.1.0-beta.1", platform)

        assertEquals(UpdateChannel.BETA, preferences.channel.value)
        assertEquals("beta", platform.storedChannel)
    }

    @Test
    fun singleChannelPlatformForcesAllReleases() {
        val platform = FakeUpdaterPlatform(
            hasSingleUpdateChannel = true,
            currentVersionName = "1.1.0"
        )
        val preferences = UpdatePreferences("1.1.0", platform)

        assertEquals(UpdateChannel.ALL_RELEASES, preferences.channel.value)
        assertEquals("all", platform.storedChannel)

        platform.ignoredTagValue = "2.0.0"
        preferences.setChannel(UpdateChannel.STABLE)

        assertEquals(UpdateChannel.ALL_RELEASES, preferences.channel.value)
        assertEquals("all", platform.storedChannel)
        assertEquals("2.0.0", platform.ignoredTagValue)
    }

    @Test
    fun unsupportedPlatformDoesNotPersistDefaultChannel() {
        val platform = FakeUpdaterPlatform(
            isSupported = false,
            currentVersionName = "1.1.0"
        )

        val preferences = UpdatePreferences("1.1.0", platform)

        assertEquals(UpdateChannel.STABLE, preferences.channel.value)
        assertNull(platform.storedChannel)
    }
}
