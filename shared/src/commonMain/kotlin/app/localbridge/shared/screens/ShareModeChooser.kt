package app.localbridge.shared.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.DiscoveryTransportMode
import app.localbridge.shared.components.LobbyOutlinedButton
import app.localbridge.shared.components.LobbySheet
import app.localbridge.shared.components.SettingsSelectable
import app.localbridge.shared.components.SheetHeader
import app.localbridge.shared.nav.LobbyRoute
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.PaperPlaneTilt

/** Modes offered by the Android share-sheet handoff chooser, in display order. */
fun availableShareSheetModes(directP2pAvailable: Boolean): List<DiscoveryTransportMode> = buildList {
    if (directP2pAvailable) add(DiscoveryTransportMode.REMOTE_P2P)
    add(DiscoveryTransportMode.WIFI_DIRECT)
    add(DiscoveryTransportMode.LAN_MDNS)
}

/**
 * Destination after the user picks a share-sheet transport. Direct P2P opens Home
 * when no peer is paired yet so pairing comes before device discovery.
 */
fun shareSheetDestination(
    mode: DiscoveryTransportMode,
    hasPairedDirectP2pPeers: Boolean
): LobbyRoute = if (mode == DiscoveryTransportMode.REMOTE_P2P && !hasPairedDirectP2pPeers) {
    LobbyRoute.Home
} else {
    LobbyRoute.Send
}

@Composable
fun ShareModeChooserSheet(
    fileCount: Int,
    firstFileName: String?,
    currentMode: DiscoveryTransportMode,
    directP2pAvailable: Boolean,
    hasPairedDirectP2pPeers: Boolean,
    onSelectMode: (DiscoveryTransportMode) -> Unit,
    onDismiss: () -> Unit
) {
    LobbySheet(onDismissRequest = onDismiss) {
        SheetHeader(
            title = "Share with LoBBY",
            subtitle = when {
                fileCount == 1 && !firstFileName.isNullOrBlank() -> "1 file · $firstFileName"
                fileCount == 1 -> "1 file · Choose how to send"
                else -> "$fileCount files · Choose how to send"
            },
            icon = PhosphorIcons.Bold.PaperPlaneTilt
        )
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            availableShareSheetModes(directP2pAvailable).forEach { mode ->
                val subtitle = when {
                    mode == DiscoveryTransportMode.REMOTE_P2P && !hasPairedDirectP2pPeers ->
                        "No paired devices yet · opens Home to pair"
                    else -> mode.subtitle
                }
                SettingsSelectable(
                    title = mode.title,
                    subtitle = subtitle,
                    selected = currentMode == mode,
                    onClick = { onSelectMode(mode) }
                )
            }
        }
        Text(
            text = if (directP2pAvailable) {
                "Direct P2P is relay-free and uses paired devices. Wi-Fi Direct joins a 5 GHz peer link; LAN discovers devices on your local network."
            } else {
                "Wi-Fi Direct joins a 5 GHz peer link; LAN discovers devices on your local network."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp
        )
        LobbyOutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
            Text("Cancel")
        }
    }
}
