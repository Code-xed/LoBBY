package app.localbridge.shared

import app.localbridge.shared.nav.LobbyNavigator
import app.localbridge.shared.nav.LobbyRoute
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LobbyNavigatorTest {
    @Test
    fun pushPopAndTabSwitchingMaintainBackStack() {
        val nav = LobbyNavigator(LobbyRoute.Home)
        assertEquals(LobbyRoute.Home, nav.currentRoute)
        assertFalse(nav.canGoBack)

        nav.navigate(LobbyRoute.History)
        assertEquals(LobbyRoute.History, nav.currentRoute)
        assertTrue(nav.canGoBack)

        assertTrue(nav.pop())
        assertEquals(LobbyRoute.Home, nav.currentRoute)
        assertFalse(nav.canGoBack)

        nav.switchTab(LobbyRoute.Send)
        assertTrue(nav.canGoBack)
        nav.navigate(LobbyRoute.SettingsCategory("about"))
        assertTrue(nav.canGoBack)
        nav.switchTab(LobbyRoute.Settings)
        assertEquals(LobbyRoute.Settings, nav.currentRoute)
        assertTrue(nav.canGoBack)
        nav.navigate(LobbyRoute.SettingsCategory("appearance"))
        assertEquals(LobbyRoute.SettingsCategory("appearance"), nav.currentRoute)
        assertTrue(nav.pop())
        assertEquals(LobbyRoute.Settings, nav.currentRoute)
        assertTrue(nav.pop())
        assertEquals(LobbyRoute.Home, nav.currentRoute)
        assertFalse(nav.canGoBack)
    }

    @Test
    fun legacyPageIdsMapBidirectionally() {
        assertEquals(LobbyRoute.Home, LobbyRoute.fromLegacyPageId("home"))
        assertEquals(LobbyRoute.Send, LobbyRoute.fromLegacyPageId("send"))
        assertEquals(LobbyRoute.History, LobbyRoute.fromLegacyPageId("inbox"))
        assertEquals(LobbyRoute.Settings, LobbyRoute.fromLegacyPageId("settings"))
        assertEquals(LobbyRoute.SettingsCategory("about"), LobbyRoute.fromLegacyPageId("about"))
        assertEquals(LobbyRoute.SettingsCategory("about_help"), LobbyRoute.fromLegacyPageId("help"))

        assertEquals("home", LobbyRoute.Home.toLegacyPageId())
        assertEquals("send", LobbyRoute.Send.toLegacyPageId())
        assertEquals("inbox", LobbyRoute.History.toLegacyPageId())
        assertEquals("settings", LobbyRoute.Settings.toLegacyPageId())
        assertEquals("settings", LobbyRoute.SettingsCategory("about").toLegacyPageId())
        assertEquals("settings", LobbyRoute.SettingsCategory("about_help").toLegacyPageId())
    }
}
