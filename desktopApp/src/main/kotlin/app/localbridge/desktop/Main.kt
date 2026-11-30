package app.localbridge.desktop

import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import app.localbridge.shared.LobbySharedScaffold

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "LoBBY"
    ) {
        LobbySharedScaffold(platformName = "Desktop")
    }
}
