package app.localbridge.desktop.ui

import app.localbridge.shared.*
import app.localbridge.shared.core.LobbyCrypto
import app.localbridge.shared.core.LobbyWire
import androidx.compose.animation.AnimatedContentTransitionPolicy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberantremember
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private val CardShape = RoundedCornerShape(22.dp)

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
internal fun LobbyDesktopContent(controller: DesktopController) {
    LobbyExpressiveTheme {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Fill,
            horizontalAlignment = Alignment.Start,
            content = {
                // Shared screen host renders Android Compose screens
                LobbyScreenHost(
                    navigator = rememberLobbyNavigator(
                        initialRoute = Page.Home
                    ),
                    state = DesktopLobbyScreenAdapter.toSharedState(controller),
                    actions = object : LobbyScreenActions {
                        override val onOpenUrl = { uri ->
                            DesktopLobbyScreenAdapter.openUri(uri)
                        }
                        override val onSelectDevice = { device ->
                            // Handle device selection
                        }
                        override val onOpenHistory = {
                            // Navigate to history
                        }
                        override val onSelectTransportMode = { mode ->
                            // Handle transport mode change
                        }
                    },
                    android = false // Desktop flag
                )

                // Desktop-specific sidebar and notices
                if (controller.section == DesktopSection.Settings) {
                    SettingsScreen(
                        performance = false,
                        storage = false,
                        webdav = false,
                        appearance = false,
                        feedback = false,
                        profiles = false,
                        themes = false,
                        brandAssets = false,
                        notifications = false,
                        loopbackDiagnostics = false,
                        developerOptions = false,
                        onOpenUrl = {},
                        onShowQr = {},
                        onToggleWebdav = {},
                        onUseWebdavFallback = {},
                        onOpenHotspotSettings = {},
                        transportMode = DiscoveryTransportMode.LAN_MDNS,
                        onSelectTransportMode = {},
                        webdavEnabled = false,
                        onToggleWebdav = {},
                        brandConfig = LobbyBrandConfig(),
                        customLogoBitmap = null,
                        onOpenHistory = {},
                        onSelectTransportMode = {},
                        showHelp = false,
                        developerOptions = false,
                        onToggleTheme = {},
                        onChangePerformanceProfile = {},
                        onChangeAppearance = {},
                        onChangeBrand = {},
                        onChangeNotificationSettings = {},
                        onResetSettings = {},
                        onShowQr = {},
                    )
                }

                NoticeBar(controller, Modifier.align(Alignment.BottomCenter))
                OutgoingPairDialog(controller)
                IncomingPairDialog(controller)
                IncomingTransferDialog(controller)
            }
        )
    }
    val notice = controller.notice
    LaunchedEffect(notice) {
        if (notice != null) {
            delay(4_500L)
            controller.dismissNotice()
        }
    }
}
