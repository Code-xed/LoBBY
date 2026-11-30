package app.localbridge.shared.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember

/**
 * Simple Compose Multiplatform back-stack navigator for [LobbyRoute].
 */
@Stable
class LobbyNavigator(initialRoute: LobbyRoute = LobbyRoute.Home) {
    private val backStack = mutableStateListOf(initialRoute)

    val currentRoute: LobbyRoute
        get() = backStack.lastOrNull() ?: LobbyRoute.Home

    val canGoBack: Boolean
        get() = backStack.size > 1

    fun navigate(route: LobbyRoute) {
        if (currentRoute == route) return
        backStack.add(route)
    }

    fun switchTab(route: LobbyRoute) {
        backStack.clear()
        backStack.add(LobbyRoute.Home)
        if (route != LobbyRoute.Home) {
            backStack.add(route)
        }
    }

    fun navigateLegacy(pageId: String) {
        val target = LobbyRoute.fromLegacyPageId(pageId)
        when (target) {
            LobbyRoute.Home, LobbyRoute.Send, LobbyRoute.Settings -> switchTab(target)
            else -> navigate(target)
        }
    }

    fun pop(): Boolean {
        if (backStack.size <= 1) return false
        backStack.removeAt(backStack.lastIndex)
        return true
    }

    fun popTo(route: LobbyRoute) {
        val index = backStack.indexOfLast { it == route }
        if (index >= 0) {
            while (backStack.size > index + 1) {
                backStack.removeAt(backStack.lastIndex)
            }
        } else {
            switchTab(route)
        }
    }
}

@Composable
fun rememberLobbyNavigator(initialRoute: LobbyRoute = LobbyRoute.Home): LobbyNavigator =
    remember { LobbyNavigator(initialRoute) }
