package app.localbridge.shared.core

import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.WifiBandCapability
import app.localbridge.shared.WifiCapabilityInfo
import app.localbridge.shared.WifiStandardCapability
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LobbyDiscoveryCodecTest {
    private val wifi = WifiCapabilityInfo(
        maxBand = WifiBandCapability.BAND_5_GHZ,
        maxStandard = WifiStandardCapability.WIFI_6,
        activeFreqMhz = 5180,
        linkSpeedMbps = 866
    )

    private fun advertisement() = LobbyDiscoveryCodec.Advertisement(
        deviceName = "LoBBY-Pixel",
        sharePath = "/files",
        deviceId = "abcdef0123456789",
        platform = DevicePlatform.ANDROID,
        avatarId = ProfileAvatarPreset.ROBOT.id,
        avatarColorId = ProfileAvatarColorPreset.MINT.id,
        wifiCapability = wifi
    )

    @Test
    fun attributesUseCanonicalKeysAndNormalizedValues() {
        val attributes = LobbyDiscoveryCodec.attributes(advertisement())
        assertEquals("/files", attributes["path"])
        assertEquals("Pixel", attributes["name"])
        assertEquals("android", attributes["plat"])
        assertEquals("robot", attributes["av"])
        assertEquals("mint", attributes["ac"])
        assertEquals("abcdef0123456789", attributes["id"])
        assertEquals("2:6:5180:866", attributes["wcap"])
    }

    @Test
    fun parseRoundTripsAnAdvertisement() {
        val parsed = assertNotNull(
            LobbyDiscoveryCodec.parse(
                serviceName = "LOBBY-Pixel",
                host = "192.168.1.5",
                port = 8765,
                attributes = LobbyDiscoveryCodec.attributes(advertisement())
            )
        )
        assertEquals("LoBBY-Pixel", parsed.name)
        assertEquals("192.168.1.5", parsed.host)
        assertEquals(8765, parsed.port)
        assertEquals("/files", parsed.sharePath)
        assertEquals("abcdef0123456789", parsed.deviceId)
        assertEquals(DevicePlatform.ANDROID, parsed.platform)
        assertEquals(wifi, parsed.wifiCapability)
        assertEquals("robot", parsed.avatarId)
        assertEquals("mint", parsed.avatarColorId)
        assertEquals("http://192.168.1.5:8765", parsed.baseUrl)
    }

    @Test
    fun parseNormalizesDesktopPlatformsAndRejectsInvalidEndpoints() {
        val attributes = mapOf(
            "path" to "//not-a-valid-path",
            "name" to "Laptop",
            "plat" to "windows",
            "av" to "unknown",
            "ac" to "unknown",
            "id" to "not-hex"
        )
        val parsed = assertNotNull(
            LobbyDiscoveryCodec.parse(
                serviceName = "LoBBY-Laptop",
                host = " 10.0.0.7 ",
                port = 8080,
                attributes = attributes
            )
        )
        assertEquals("LoBBY-Laptop", parsed.name)
        assertEquals("/files", parsed.sharePath)
        assertEquals(DevicePlatform.WINDOWS, parsed.platform)
        assertNull(parsed.deviceId)
        assertEquals(ProfileAvatarPreset.SIGIL.id, parsed.avatarId)
        assertEquals(ProfileAvatarColorPreset.ACCENT.id, parsed.avatarColorId)
        assertNull(parsed.wifiCapability)

        assertNull(LobbyDiscoveryCodec.parse("Svc", null, 8080, attributes))
        assertNull(LobbyDiscoveryCodec.parse("Svc", "   ", 8080, attributes))
        assertNull(LobbyDiscoveryCodec.parse("Svc", "10.0.0.7", 0, attributes))
        assertNull(LobbyDiscoveryCodec.parse("Svc", "10.0.0.7", 70000, attributes))
    }

    @Test
    fun parseDropsInvalidDeviceIdsAndFallsBackToServiceName() {
        val parsed = assertNotNull(
            LobbyDiscoveryCodec.parse(
                serviceName = "Fallback Service",
                host = "fd00::42",
                port = 8765,
                attributes = mapOf(
                    "name" to "  ",
                    "plat" to "macos",
                    "av" to "planet",
                    "ac" to "rose",
                    "id" to "abc"
                )
            )
        )
        assertEquals("Fallback Service", parsed.name)
        assertNull(parsed.deviceId)
        assertEquals(DevicePlatform.MACOS, parsed.platform)
        assertEquals("planet", parsed.avatarId)
        assertEquals("rose", parsed.avatarColorId)
        assertEquals("http://[fd00::42]:8765", parsed.baseUrl)
    }

    @Test
    fun serviceInstanceNamesIncludeShortDeviceIdAndFitDnsLimits() {
        val first = LobbyDiscoveryCodec.serviceInstanceName("LoBBY-Pixel", "abcdef0123456789")
        val second = LobbyDiscoveryCodec.serviceInstanceName("LoBBY-Pixel", "fedcba9876543210")
        assertEquals("LoBBY-Pixel-abcdef01", first)
        assertEquals("LoBBY-Pixel-fedcba98", second)
        assertTrue(first != second)

        val noId = LobbyDiscoveryCodec.serviceInstanceName("Pixel", null)
        assertEquals("LoBBY-Pixel", noId)
        assertTrue(LobbyDiscoveryCodec.serviceInstanceName("LoBBY-", "abc").startsWith("LoBBY-"))

        val longUnicode = LobbyDiscoveryCodec.serviceInstanceName("LoBBY-" + "é".repeat(80), "abcdef0123456789")
        assertTrue(longUnicode.encodeToByteArray().size <= 63)
        assertTrue(longUnicode.endsWith("-abcdef01"))
    }

    @Test
    fun parseSkipsTheLocalAdvertisementWhenDeviceIdMatches() {
        val attributes = LobbyDiscoveryCodec.attributes(advertisement())
        assertNull(
            LobbyDiscoveryCodec.parse(
                serviceName = "LOBBY-Pixel",
                host = "192.168.1.5",
                port = 8765,
                attributes = attributes,
                ownDeviceId = "abcdef0123456789"
            )
        )
        assertTrue(
            LobbyDiscoveryCodec.parse(
                serviceName = "LOBBY-Pixel",
                host = "192.168.1.5",
                port = 8765,
                attributes = attributes,
                ownDeviceId = "9999999999999999"
            ) != null
        )
    }
}
