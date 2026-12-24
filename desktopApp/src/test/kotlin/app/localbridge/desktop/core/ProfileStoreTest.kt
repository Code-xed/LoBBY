package app.localbridge.desktop.core

import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.design.LobbyPaletteCollections
import app.localbridge.shared.design.LobbyThemePack
import app.localbridge.shared.design.presets.LobbyBuiltInThemes
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ProfileStoreTest {
    @Test
    fun `settings persist profile avatar and colour`() {
        val dir = Files.createTempDirectory("lobby-profile").toFile()
        val store = SettingsStore(dir)
        store.save(
            DesktopSettings(
                deviceName = "LoBBY-Test",
                avatarId = ProfileAvatarPreset.CAT.id,
                avatarColorId = ProfileAvatarColorPreset.ROSE.id
            )
        )

        val loaded = store.load()
        assertEquals(ProfileAvatarPreset.CAT.id, loaded.avatarId)
        assertEquals(ProfileAvatarColorPreset.ROSE.id, loaded.avatarColorId)
    }

    @Test
    fun `trusted peer avatar and colour round trip`() {
        val dir = Files.createTempDirectory("lobby-peers").toFile()
        val store = IdentityStore(dir)
        store.trust(
            TrustedPeerInfo(
                deviceId = "abc123",
                name = "LoBBY-Phone",
                publicKey = "unused",
                addedAt = 1L,
                avatarId = ProfileAvatarPreset.ROBOT.id,
                avatarColorId = ProfileAvatarColorPreset.MINT.id
            )
        )

        val peer = store.peers().single()
        assertEquals(ProfileAvatarPreset.ROBOT.id, peer.avatarId)
        assertEquals(ProfileAvatarColorPreset.MINT.id, peer.avatarColorId)
    }

    @Test
    fun `settings persist automatic benchmark preference`() {
        val dir = Files.createTempDirectory("lobby-benchmark-settings").toFile()
        val store = SettingsStore(dir)
        store.save(DesktopSettings(automaticBenchmark = false))

        val loaded = store.load()
        assertFalse(loaded.automaticBenchmark)
        assertFalse(loaded.transferTuning().automaticBenchmark)
    }

    @Test
    fun `settings persist selected built in theme and migrate legacy pack`() {
        val dir = Files.createTempDirectory("lobby-theme").toFile()
        val store = SettingsStore(dir)
        store.save(
            DesktopSettings(
                themeId = LobbyBuiltInThemes.ID_IOS_GLASSMORPHISM,
                themePack = LobbyThemePack.IOS_GLASS
            )
        )
        assertEquals(LobbyBuiltInThemes.ID_IOS_GLASSMORPHISM, store.load().themeId)

        File(dir, "settings.json").writeText("""{"themePack":"IOS_GLASS"}""")
        val migrated = store.load()
        assertEquals(LobbyBuiltInThemes.ID_APPLE_GLASS, migrated.themeId)
        assertEquals(LobbyThemePack.IOS_GLASS, migrated.themePack)
    }

    @Test
    fun `settings persist palette collection and normalize unknown ids`() {
        val dir = Files.createTempDirectory("lobby-palette").toFile()
        val store = SettingsStore(dir)
        store.save(DesktopSettings(paletteId = LobbyPaletteCollections.Orchid.id))
        assertEquals(LobbyPaletteCollections.Orchid.id, store.load().paletteId)

        File(dir, "settings.json").writeText("""{"paletteId":"does_not_exist"}""")
        assertEquals(LobbyPaletteCollections.ID_THEME_DEFAULT, store.load().paletteId)
    }

    @Test
    fun `benchmark store round trips latest result per peer and direction`() {
        val dir = Files.createTempDirectory("lobby-benchmark-store").toFile()
        val store = BenchmarkStore(dir)
        val first = app.localbridge.shared.PairBenchmark(
            peerId = "abc",
            direction = "send",
            bestMedianMBps = 42.5,
            optimalConnections = 6,
            optimalParallelFiles = 2,
            chunkSizeMiB = 4,
            testedAt = 10L
        )
        val second = first.copy(bestMedianMBps = 55.0, optimalConnections = 8, testedAt = 20L)
        val loopback = first.copy(peerId = "local", direction = "loopback", bestMedianMBps = 90.0)

        store.save(first)
        store.save(loopback)
        store.save(second)

        assertEquals(2, store.load().size)
        assertEquals(second.optimalConnections, store.find("abc", "send")?.optimalConnections)
        assertEquals(90.0, store.find("local", "loopback")?.bestMedianMBps)
    }
}
