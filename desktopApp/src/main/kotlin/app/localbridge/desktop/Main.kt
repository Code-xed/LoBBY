package app.localbridge.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.localbridge.desktop.ui.LobbyDesktopApp
import java.awt.Dimension
import javax.swing.SwingUtilities

fun main() = application {
    val windowState = rememberWindowState(size = DpSize(1180.dp, 780.dp))
    val controller = remember { DesktopController() }
    var windowVisible by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        DesktopNotifier.installTray(
            onShow = {
                SwingUtilities.invokeLater {
                    windowState.isMinimized = false
                    windowVisible = true
                }
            },
            onStartReceiver = { controller.startReceiver() },
            onStopReceiver = { controller.stopReceiver() },
            onQuit = {
                SwingUtilities.invokeLater {
                    controller.shutdown()
                    exitApplication()
                }
            }
        )
    }

    Window(
        onCloseRequest = {
            if (DesktopNotifier.trayInstalled()) {
                windowVisible = false
            } else {
                controller.shutdown()
                exitApplication()
            }
        },
        visible = windowVisible,
        title = "LoBBY",
        state = windowState
    ) {
        window.minimumSize = Dimension(960, 640)
        LobbyDesktopApp(controller)
    }
}
