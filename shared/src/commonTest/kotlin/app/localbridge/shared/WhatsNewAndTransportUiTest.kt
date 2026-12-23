package app.localbridge.shared

import app.localbridge.shared.nav.LobbyRoute
import app.localbridge.shared.screens.WhatsNewCatalog
import app.localbridge.shared.screens.WhatsNewFeature
import app.localbridge.shared.screens.availableShareSheetModes
import app.localbridge.shared.screens.shareSheetDestination
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WhatsNewAndTransportUiTest {
    @Test
    fun transportUiClassifiesDirectP2pWifiDirectAndLanHosts() {
        val direct = DiscoveredDevice(
            name = "LOBBY-Pixel 9",
            host = "remotep2p://peer123",
            port = 0,
            deviceId = "peer123"
        )
        assertEquals(DeviceTransportUi.DIRECT_P2P, direct.transportUi())
        assertEquals("P2P", direct.transportUi().badge)
        assertEquals("peer123", direct.detailAddress())
        assertEquals("Pixel 9", direct.cleanDisplayName())

        val wifiDirect = DiscoveredDevice(
            name = "LoBBY-Tablet",
            host = "p2p://192.168.49.1",
            port = 8080
        )
        assertEquals(DeviceTransportUi.WIFI_DIRECT, wifiDirect.transportUi())
        assertEquals("Wi-Fi Direct", wifiDirect.transportUi().badge)
        assertEquals("192.168.49.1", wifiDirect.detailAddress())
        assertEquals("Tablet", wifiDirect.cleanDisplayName())

        val lan = DiscoveredDevice(
            name = " Laptop ",
            host = "192.168.1.42",
            port = 8080
        )
        assertEquals(DeviceTransportUi.LAN, lan.transportUi())
        assertEquals("LAN", lan.transportUi().badge)
        assertEquals("192.168.1.42:8080", lan.detailAddress())
        assertEquals("Laptop", lan.cleanDisplayName())
    }

    @Test
    fun whatsNewCatalogIsDataDrivenAndFeatureGated() {
        val release = WhatsNewCatalog.directP2pRelease
        assertTrue(release.slides.size >= 4)
        assertTrue(WhatsNewFeature.DIRECT_P2P in release.requiredFeatures)
        assertTrue(release.slides.map { it.id }.distinct().size == release.slides.size)
        assertTrue(release.slides.all { it.title.isNotBlank() && it.body.isNotBlank() })

        assertEquals(
            release,
            WhatsNewCatalog.latestRelease(setOf(WhatsNewFeature.DIRECT_P2P))
        )
        assertNull(WhatsNewCatalog.latestRelease())
        assertNull(WhatsNewCatalog.latestRelease(emptySet()))
        assertNull(WhatsNewCatalog.release(release.id))
        assertEquals(
            release,
            WhatsNewCatalog.release(release.id, setOf(WhatsNewFeature.DIRECT_P2P))
        )
        assertNull(WhatsNewCatalog.release("unknown-release", setOf(WhatsNewFeature.DIRECT_P2P)))
    }

    @Test
    fun shareSheetModesExcludeDirectP2pWhenUnavailable() {
        assertEquals(
            listOf(
                DiscoveryTransportMode.REMOTE_P2P,
                DiscoveryTransportMode.WIFI_DIRECT,
                DiscoveryTransportMode.LAN_MDNS
            ),
            availableShareSheetModes(directP2pAvailable = true)
        )
        assertEquals(
            listOf(
                DiscoveryTransportMode.WIFI_DIRECT,
                DiscoveryTransportMode.LAN_MDNS
            ),
            availableShareSheetModes(directP2pAvailable = false)
        )
    }

    @Test
    fun shareSheetRoutesDirectP2pWithoutPeersToHome() {
        assertEquals(
            LobbyRoute.Home,
            shareSheetDestination(DiscoveryTransportMode.REMOTE_P2P, hasPairedDirectP2pPeers = false)
        )
        assertEquals(
            LobbyRoute.Send,
            shareSheetDestination(DiscoveryTransportMode.REMOTE_P2P, hasPairedDirectP2pPeers = true)
        )
        assertEquals(
            LobbyRoute.Send,
            shareSheetDestination(DiscoveryTransportMode.WIFI_DIRECT, hasPairedDirectP2pPeers = false)
        )
        assertEquals(
            LobbyRoute.Send,
            shareSheetDestination(DiscoveryTransportMode.LAN_MDNS, hasPairedDirectP2pPeers = false)
        )
    }
}
