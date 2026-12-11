package app.localbridge.shared.nav

/**
 * Strongly typed navigation routes for LoBBY across all Compose Multiplatform targets.
 */
sealed interface LobbyRoute {
    data object Home : LobbyRoute
    data object Send : LobbyRoute
    data object History : LobbyRoute
    data object Settings : LobbyRoute
    data class SettingsCategory(val id: String) : LobbyRoute

    fun toLegacyPageId(): String = when (this) {
        Home -> "home"
        Send -> "send"
        History -> "inbox"
        Settings, is SettingsCategory -> "settings"
    }

    companion object {
        fun fromLegacyPageId(pageId: String): LobbyRoute = when (pageId) {
            "send" -> Send
            "inbox" -> History
            "settings" -> Settings
            "about" -> SettingsCategory("about")
            "help" -> SettingsCategory("about_help")
            else -> Home
        }
    }
}
