package app.localbridge.desktop.core

import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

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
            TrustedPeer(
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
}
