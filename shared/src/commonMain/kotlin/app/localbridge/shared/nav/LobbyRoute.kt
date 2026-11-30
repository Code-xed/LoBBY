package app.localbridge.shared.nav

/**
 * Strongly typed navigation routes for LoBBY across all Compose Multiplatform targets.
 */
sealed interface LobbyRoute {
    data object Home : LobbyRoute
    data object Send : LobbyRoute
    data class Transfer(val id: String? = null) : LobbyRoute
    data object History : LobbyRoute
    data object Settings : LobbyRoute
    data class SettingsCategory(val id: String) : LobbyRoute
    data object About : LobbyRoute
    data object Help : LobbyRoute

    fun toLegacyPageId(): String = when (this) {
        Home -> "home"
        Send, is Transfer -> "send"
        History -> "inbox"
        Settings, is SettingsCategory -> "settings"
        About -> "about"
        Help -> "help"
    }

    companion object {
        fun fromLegacyPageId(pageId: String): LobbyRoute = when (pageId) {
            "send" -> Send
            "inbox" -> History
            "settings" -> Settings
            "about" -> About
            "help" -> Help
            else -> Home
        }
    }
}
