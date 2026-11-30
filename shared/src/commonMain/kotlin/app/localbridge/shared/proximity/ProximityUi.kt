package app.localbridge.shared.proximity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.ProximityCapability
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.LobbySheet
import app.localbridge.shared.components.LocalSheetClose
import app.localbridge.shared.components.SheetHeader
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Broadcast

/**
 * Capability-gated chip shown on Home only when [capability] is [ProximityCapability.Ready].
 * Renders nothing when [ProximityCapability.Off] or [ProximityCapability.Unsupported].
 */
@Composable
fun ProximityReadyChip(
    capability: ProximityCapability,
    modifier: Modifier = Modifier
) {
    if (capability != ProximityCapability.Ready) return
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Text(
            text = "Hold devices together to share",
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer
        )
    }
}

/**
 * Scaffold confirmation card when a proximity hint matches a discovered device.
 */
@Composable
fun ProximityConfirmationCard(
    device: DiscoveredDevice,
    fileCount: Int,
    onConfirmSend: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    LobbySection(title = "Proximity match", accent = MaterialTheme.colorScheme.tertiary, modifier = modifier) {
        LobbyGroupItem(index = 0, count = 1) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Send $fileCount file(s) to ${device.name.removePrefix("LoBBY-")}?",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f), shape = CircleShape) {
                        Text("Cancel")
                    }
                    Button(onClick = onConfirmSend, modifier = Modifier.weight(1f), shape = CircleShape) {
                        Text("Send")
                    }
                }
            }
        }
    }
}

/**
 * Scaffold fallback sheet when a proximity hint arrives for a peer not yet visible on mDNS.
 */
@Composable
fun ProximityFallbackSheet(
    onOpenDeviceList: () -> Unit,
    onShareViaBrowser: () -> Unit,
    onOpenHelp: () -> Unit,
    onDismiss: () -> Unit
) {
    LobbySheet(onDismissRequest = onDismiss) {
        val closeSheet = LocalSheetClose.current
        SheetHeader(
            title = "Can't see this device on your network yet",
            subtitle = "Choose how to continue",
            icon = PhosphorIcons.Bold.Broadcast
        )
        LobbySection {
            LobbyGroupItem(index = 0, count = 3, onClick = { closeSheet(); onOpenDeviceList() }) {
                Text("Open device list", modifier = Modifier.padding(16.dp), fontWeight = FontWeight.Medium)
            }
            LobbyGroupItem(index = 1, count = 3, onClick = { closeSheet(); onShareViaBrowser() }) {
                Text("Share via browser link", modifier = Modifier.padding(16.dp), fontWeight = FontWeight.Medium)
            }
            LobbyGroupItem(index = 2, count = 3, onClick = { closeSheet(); onOpenHelp() }) {
                Text("Help & troubleshooting", modifier = Modifier.padding(16.dp), fontWeight = FontWeight.Medium)
            }
        }
    }
}
