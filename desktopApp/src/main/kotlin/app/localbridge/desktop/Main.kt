package app.localbridge.desktop

import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.localbridge.desktop.ui.LobbyDesktopApp
import java.awt.Dimension

fun main() = application {
    val windowState = rememberWindowState(size = DpSize(1180.dp, 780.dp))
    val controller = remember { DesktopController() }
    Window(
        onCloseRequest = {
            controller.shutdown()
            exitApplication()
        },
        title = "LoBBY",
        state = windowState
    ) {
        window.minimumSize = Dimension(960, 640)
        LobbyDesktopApp(controller)
    }
}
