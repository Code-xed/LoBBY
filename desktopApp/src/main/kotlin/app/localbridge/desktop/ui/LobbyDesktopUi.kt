package app.localbridge.desktop.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.localbridge.desktop.DesktopController
import app.localbridge.desktop.DesktopSection
import app.localbridge.shared.LobbyExpressiveTheme
import app.localbridge.shared.design.AnimationMode
import app.localbridge.shared.design.LobbyThemeRegistry
import app.localbridge.shared.updater.AppUpdaterHost
import app.localbridge.shared.updater.rememberAppUpdaterController
import kotlinx.coroutines.delay

internal val CardShape = RoundedCornerShape(22.dp)

@Composable
fun LobbyDesktopApp(controller: DesktopController) {
    LaunchedEffect(Unit) {
        while (true) {
            controller.refresh()
            delay(200)
        }
    }
    LobbyDesktopContent(controller)
}

@Composable
internal fun LobbyDesktopContent(
    controller: DesktopController,
    animationMode: AnimationMode = AnimationMode.FULL,
    appActive: Boolean = true
) {
    LobbyExpressiveTheme(
        themeMode = controller.settings.themeMode,
        themePack = controller.settings.themePack,
        themeDefinition = LobbyThemeRegistry.resolveDefinition(controller.settings.themeId),
        paletteId = controller.settings.paletteId,
        animationMode = animationMode,
        appActive = appActive
    ) {
        val updaterController = rememberAppUpdaterController(
            onFeedback = controller::showNotice
        )
        AppUpdaterHost(
            controller = updaterController,
            modifier = Modifier.fillMaxSize(),
            autoCheck = appActive
        ) {
            Box(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(18.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    DesktopSidebar(controller)
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        when (controller.section) {
                            DesktopSection.DEVICES -> DevicesScreen(controller)
                            DesktopSection.TRANSFERS -> TransfersScreen(controller)
                            DesktopSection.SETTINGS -> SettingsScreen(controller, updaterController)
                        }
                    }
                }
                NoticeBar(controller, Modifier.align(Alignment.BottomCenter))
                OutgoingPairDialog(controller)
                IncomingPairDialog(controller)
                IncomingTransferDialog(controller)
            }
        }
    }
    val notice = controller.notice
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(4_500L)
            controller.dismissNotice()
        }
    }
}
