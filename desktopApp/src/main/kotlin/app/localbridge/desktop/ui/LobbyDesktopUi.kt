package app.localbridge.desktop.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.desktop.DesktopController
import app.localbridge.desktop.DesktopSection
import app.localbridge.desktop.core.DesktopPlatform
import app.localbridge.desktop.core.IncomingOfferUi
import app.localbridge.desktop.core.PairCodeUi
import app.localbridge.desktop.core.PairingRequestUi
import app.localbridge.desktop.core.SendUiState
import app.localbridge.desktop.core.TrustedPeer
import app.localbridge.desktop.core.decodeTransferPreview
import app.localbridge.desktop.core.formatBytes
import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.ExpressiveBeacon
import app.localbridge.shared.ExpressiveProgressBar
import app.localbridge.shared.LobbyExpressiveTheme
import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.StatusPill
import app.localbridge.shared.TransferHistoryEntry
import app.localbridge.shared.components.DeviceAvatarV2
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.AndroidLogo
import com.adamglin.phosphoricons.bold.AppleLogo
import com.adamglin.phosphoricons.bold.CaretRight
import com.adamglin.phosphoricons.bold.Check
import com.adamglin.phosphoricons.bold.DeviceTablet
import com.adamglin.phosphoricons.bold.Devices
import com.adamglin.phosphoricons.bold.File
import com.adamglin.phosphoricons.bold.FolderOpen
import com.adamglin.phosphoricons.bold.Gear
import com.adamglin.phosphoricons.bold.Laptop
import com.adamglin.phosphoricons.bold.Lightning
import com.adamglin.phosphoricons.bold.LinuxLogo
import com.adamglin.phosphoricons.bold.PaperPlaneTilt
import com.adamglin.phosphoricons.bold.ShieldCheck
import com.adamglin.phosphoricons.bold.Trash
import com.adamglin.phosphoricons.bold.Tray
import com.adamglin.phosphoricons.bold.WindowsLogo
import com.adamglin.phosphoricons.bold.X
import kotlinx.coroutines.delay
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.swing.JFileChooser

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
                        DesktopSection.SETTINGS -> SettingsScreen(controller)
                    }
                }
            }
            NoticeBar(controller, Modifier.align(Alignment.BottomCenter))
            OutgoingPairDialog(controller)
            IncomingPairDialog(controller)
            IncomingTransferDialog(controller)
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

/* ------------------------------------------------------------------ */
/* Shell                                                               */
/* ------------------------------------------------------------------ */

@Composable
private fun DesktopSidebar(controller: DesktopController) {
    val spec = androidx.compose.material3.MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.width(238.dp).fillMaxHeight(),
        shape = RoundedCornerShape(28.dp),
        color = spec.surface.copy(alpha = 0.68f),
        border = BorderStroke(1.dp, spec.outlineVariant.copy(alpha = 0.55f))
    ) {
        Column(Modifier.fillMaxSize().padding(18.dp)) {
            Text(
                text = "LoBBY",
                fontSize = 40.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-1.2).sp,
                color = spec.onSurface
            )
            Text(
                text = "Local file bridge",
                fontSize = 12.sp,
                color = spec.onSurfaceVariant,
                letterSpacing = 0.4.sp
            )
            Spacer(Modifier.height(18.dp))
            StatusPill(
                active = controller.serverPort != null,
                activeText = "VISIBLE :${controller.serverPort}",
                idleText = "RECEIVER OFFLINE"
            )
            Spacer(Modifier.height(22.dp))
            NavItem(
                label = "Devices",
                icon = PhosphorIcons.Bold.Devices,
                selected = controller.section == DesktopSection.DEVICES,
                badge = controller.incomingOffers.count { it.status == "pending" } +
                    controller.pairingRequests.size,
                onClick = { controller.navigate(DesktopSection.DEVICES) }
            )
            NavItem(
                label = "Transfers",
                icon = PhosphorIcons.Bold.Tray,
                selected = controller.section == DesktopSection.TRANSFERS,
                badge = if (controller.hasUnseenTransfers) 1 else 0,
                onClick = { controller.navigate(DesktopSection.TRANSFERS) }
            )
            NavItem(
                label = "Settings",
                icon = PhosphorIcons.Bold.Gear,
                selected = controller.section == DesktopSection.SETTINGS,
                badge = 0,
                onClick = { controller.navigate(DesktopSection.SETTINGS) }
            )
            Spacer(Modifier.weight(1f))
            SmallIdentityCard(controller)
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = controller::openDownloadFolder,
                modifier = Modifier.fillMaxWidth(),
                shape = CircleShape
            ) {
                Icon(PhosphorIcons.Bold.FolderOpen, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(8.dp))
                Text("Downloads", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "${DesktopPlatform.displayName} · protocol v1",
                fontSize = 10.sp,
                color = spec.onSurfaceVariant.copy(alpha = 0.75f),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun SmallIdentityCard(controller: DesktopController) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainerLow.copy(alpha = 0.8f)
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.primaryContainer,
                modifier = Modifier.size(36.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        platformIcon(DesktopPlatform.current),
                        contentDescription = null,
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = controller.settings.deviceName.removePrefix("LoBBY-"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = controller.identity().deviceId.take(12) + "…",
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun NavItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    badge: Int,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .pointerHoverIcon(PointerIcon.Hand),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) colors.secondaryContainer else Color.Transparent
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) colors.onSecondaryContainer else colors.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (badge > 0) {
                Surface(shape = CircleShape, color = colors.primary) {
                    Text(
                        text = badge.coerceAtMost(9).toString(),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onPrimary,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ScreenHeader(
    title: String,
    subtitle: String,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.6).sp
            )
            Text(
                text = subtitle,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = trailing
        )
    }
}

@Composable
private fun SectionHeader(title: String, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        trailing()
    }
}

/* ------------------------------------------------------------------ */
/* Devices                                                             */
/* ------------------------------------------------------------------ */

@Composable
private fun DevicesScreen(controller: DesktopController) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        item {
            ScreenHeader(
                title = "Devices",
                subtitle = "Same Wi-Fi · no cloud · authenticated, encrypted chunks"
            ) {
                if (controller.serverError != null) {
                    Text(
                        text = "Receiver error",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                StatusPill(
                    active = controller.serverPort != null,
                    activeText = "DISCOVERABLE",
                    idleText = "NOT DISCOVERABLE"
                )
            }
        }
        if (controller.serverError != null) {
            item { ErrorCard(controller.serverError!!) }
        }
        if (controller.incomingOffers.isNotEmpty()) {
            item { SectionHeader("Incoming") }
            items(controller.incomingOffers, key = { "offer-${it.id}" }) { offer ->
                IncomingOfferCard(controller, offer)
            }
        }
        if (controller.pairingRequests.isNotEmpty()) {
            item { SectionHeader("Pairing requests") }
            items(controller.pairingRequests, key = { "pair-${it.nonce}" }) { request ->
                PairingRequestCard(controller, request)
            }
        }
        item {
            ThisPcCard(controller)
        }
        item {
            SectionHeader("Nearby devices") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ExpressiveBeacon(active = controller.serverPort != null)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (controller.discovered.isEmpty()) "SCANNING" else "${controller.discovered.size} FOUND",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        if (controller.discovered.isEmpty()) {
            item {
                EmptyState(
                    icon = PhosphorIcons.Bold.Devices,
                    title = "Looking for nearby LoBBY devices",
                    text = "Open LoBBY on another device and keep both devices on the same Wi-Fi network. If your firewall asks, allow LoBBY on private or local networks."
                )
            }
        } else {
            items(
                controller.discovered,
                key = { device -> device.deviceId ?: "${device.host}:${device.port}:${device.name}" }
            ) { device ->
                DeviceCard(controller, device)
            }
        }
        if (controller.trustedPeers.isNotEmpty()) {
            item { SectionHeader("Paired with this device") }
            items(controller.trustedPeers, key = { "trusted-${it.deviceId}" }) { peer ->
                TrustedPeerRow(peer)
            }
        }
    }
}

@Composable
private fun ErrorCard(message: String) {
    Surface(
        shape = CardShape,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer
    ) {
        Text(
            text = message,
            fontSize = 13.sp,
            modifier = Modifier.fillMaxWidth().padding(16.dp)
        )
    }
}

@Composable
private fun ThisPcCard(controller: DesktopController) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = CardShape,
        color = colors.surface.copy(alpha = 0.66f),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f))
    ) {
        Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = colors.primaryContainer,
                modifier = Modifier.size(54.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        platformIcon(DesktopPlatform.current),
                        contentDescription = null,
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = controller.settings.deviceName,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "THIS DEVICE",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = colors.primary
                    )
                }
                Text(
                    text = "Receiver port ${controller.serverPort ?: "offline"} · Downloads: ${controller.settings.downloadDir}",
                    fontSize = 12.sp,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Fingerprint ${controller.identity().deviceId}",
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    color = colors.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(onClick = controller::openDownloadFolder, shape = CircleShape) {
                Icon(PhosphorIcons.Bold.FolderOpen, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(7.dp))
                Text("Downloads", fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun DeviceCard(controller: DesktopController, device: DiscoveredDevice) {
    val colors = MaterialTheme.colorScheme
    val trusted = controller.isTrusted(device)
    val key = DesktopController.deviceKey(device)
    val busy = controller.busyDeviceKey == key
    Surface(
        shape = CardShape,
        color = colors.surface.copy(alpha = 0.66f),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.45f))
    ) {
        Row(
            Modifier.fillMaxWidth().padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DeviceAvatarV2(
                name = device.name,
                trusted = trusted,
                platform = device.platform,
                avatarId = device.avatarId,
                avatarColorId = device.avatarColorId
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = device.name.removePrefix("LoBBY-"),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = platformIcon(device.platform),
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "${device.platform.label} · ${device.host}",
                        fontSize = 11.sp,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (trusted) {
                        Icon(
                            PhosphorIcons.Bold.ShieldCheck,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text("Paired", fontSize = 11.sp, color = colors.primary, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            if (!trusted) {
                OutlinedButton(
                    onClick = { controller.pairDevice(device) },
                    enabled = !busy && controller.busyDeviceKey == null,
                    shape = CircleShape
                ) {
                    if (busy) {
                        CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(PhosphorIcons.Bold.ShieldCheck, contentDescription = null, modifier = Modifier.size(14.dp))
                    }
                    Spacer(Modifier.width(7.dp))
                    Text(if (busy) "Pairing" else "Pair", fontSize = 12.sp)
                }
                Spacer(Modifier.width(8.dp))
            }
            Button(
                onClick = {
                    val files = chooseFiles()
                    if (files.isNotEmpty()) controller.sendFiles(device, files)
                },
                enabled = !controller.sending && controller.busyDeviceKey == null,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary)
            ) {
                Icon(PhosphorIcons.Bold.PaperPlaneTilt, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(7.dp))
                Text("Send", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun TrustedPeerRow(peer: TrustedPeer) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = CardShape,
        color = colors.surface.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f))
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            DeviceAvatarV2(
                name = peer.name,
                trusted = true,
                size = 38.dp,
                avatarId = peer.avatarId,
                avatarColorId = peer.avatarColorId
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(peer.name.removePrefix("LoBBY-"), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text(
                    peer.deviceId.take(24) + "…",
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun IncomingOfferCard(controller: DesktopController, offer: IncomingOfferUi) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = CardShape,
        color = colors.secondaryContainer.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, colors.secondary.copy(alpha = 0.35f))
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    PhosphorIcons.Bold.PaperPlaneTilt,
                    contentDescription = null,
                    tint = colors.onSecondaryContainer,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(9.dp))
                Text(
                    text = "${offer.senderName.removePrefix("LoBBY-")} wants to send",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSecondaryContainer,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${offer.files.size} file(s) · ${formatBytes(offer.totalBytes)}",
                    fontSize = 11.sp,
                    color = colors.onSecondaryContainer.copy(alpha = 0.8f)
                )
            }
            val preview = remember(offer.id, offer.files.firstOrNull()?.preview) {
                offer.files.firstNotNullOfOrNull { it.preview }?.let { previewBitmap(it) }
            }
            if (preview != null) {
                Spacer(Modifier.height(10.dp))
                Image(
                    bitmap = preview,
                    contentDescription = "Incoming image preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
            }
            Spacer(Modifier.height(8.dp))
            offer.files.take(4).forEach { file ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        PhosphorIcons.Bold.File,
                        contentDescription = null,
                        tint = colors.onSecondaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = file.name,
                        fontSize = 12.sp,
                        color = colors.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(formatBytes(file.size), fontSize = 10.sp, color = colors.onSecondaryContainer.copy(alpha = 0.65f))
                }
            }
            if (offer.files.size > 4) {
                Text(
                    text = "+${offer.files.size - 4} more",
                    fontSize = 11.sp,
                    color = colors.onSecondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.padding(start = 20.dp, top = 2.dp)
                )
            }
            if (offer.status == "pending") {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { controller.decideTransfer(offer.id, true) },
                        shape = CircleShape
                    ) {
                        Icon(PhosphorIcons.Bold.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Accept", fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = { controller.decideTransfer(offer.id, false) },
                        shape = CircleShape
                    ) {
                        Text("Decline", fontSize = 12.sp)
                    }
                }
            } else {
                Spacer(Modifier.height(12.dp))
                ExpressiveProgressBar(progress = offer.progress, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${formatBytes(offer.receivedBytes)} of ${formatBytes(offer.totalBytes)} · ${offer.status.replaceFirstChar { it.uppercase() }}",
                    fontSize = 11.sp,
                    color = colors.onSecondaryContainer.copy(alpha = 0.8f)
                )
            }
        }
    }
}

@Composable
private fun PairingRequestCard(controller: DesktopController, request: PairingRequestUi) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = CardShape,
        color = colors.tertiaryContainer.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, colors.tertiary.copy(alpha = 0.35f))
    ) {
        Row(Modifier.fillMaxWidth().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            DeviceAvatarV2(
                name = request.peerName,
                trusted = false,
                size = 42.dp,
                avatarId = request.avatarId,
                avatarColorId = request.avatarColorId
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "${request.peerName.removePrefix("LoBBY-")} wants to pair",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onTertiaryContainer
                )
                Text(
                    text = "Confirm that the other device shows code ${spacedCode(request.code)}",
                    fontSize = 11.sp,
                    color = colors.onTertiaryContainer.copy(alpha = 0.8f)
                )
            }
            Text(
                text = spacedCode(request.code),
                fontFamily = FontFamily.Monospace,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp,
                color = colors.onTertiaryContainer
            )
            Spacer(Modifier.width(14.dp))
            Button(onClick = { controller.decidePairing(request.nonce, true) }, shape = CircleShape) {
                Text("Accept", fontSize = 12.sp)
            }
            Spacer(Modifier.width(6.dp))
            OutlinedButton(onClick = { controller.decidePairing(request.nonce, false) }, shape = CircleShape) {
                Text("Decline", fontSize = 12.sp)
            }
        }
    }
}

/* ------------------------------------------------------------------ */
/* Transfers                                                           */
/* ------------------------------------------------------------------ */

@Composable
private fun TransfersScreen(controller: DesktopController) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        item {
            ScreenHeader(
                title = "Transfers",
                subtitle = "Outgoing sends and files received from your devices"
            ) {
                TextButton(
                    onClick = controller::clearHistory,
                    enabled = controller.history.isNotEmpty()
                ) {
                    Icon(PhosphorIcons.Bold.Trash, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear history", fontSize = 12.sp)
                }
            }
        }
        val sendState = controller.sendState
        if (sendState != null) {
            item { ActiveSendCard(controller, sendState) }
        }
        if (controller.history.isEmpty()) {
            item {
                EmptyState(
                    icon = PhosphorIcons.Bold.Tray,
                    title = "No transfers yet",
                    text = "Send files from a nearby device, or choose a device on the Devices screen to start a transfer."
                )
            }
        } else {
            item { SectionHeader("History") }
            itemsIndexed(controller.history) { _, entry ->
                HistoryRow(controller, entry)
            }
        }
    }
}

@Composable
private fun ActiveSendCard(controller: DesktopController, state: SendUiState) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = CardShape,
        color = colors.primaryContainer.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.4f))
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    PhosphorIcons.Bold.PaperPlaneTilt,
                    contentDescription = null,
                    tint = colors.onPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Sending to ${state.deviceName.removePrefix("LoBBY-")}",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onPrimaryContainer
                    )
                    Text(
                        text = state.currentFile.ifBlank { state.status },
                        fontSize = 11.sp,
                        color = colors.onPrimaryContainer.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (state.paused) {
                    OutlinedButton(onClick = controller::resumeSend, shape = CircleShape) {
                        Icon(PhosphorIcons.Bold.Lightning, contentDescription = null, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Resume", fontSize = 12.sp)
                    }
                } else if (!state.finished) {
                    OutlinedButton(onClick = controller::pauseSend, shape = CircleShape) {
                        Text("Pause", fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.width(6.dp))
                if (!state.finished) {
                    TextButton(onClick = controller::cancelSend) {
                        Icon(PhosphorIcons.Bold.X, contentDescription = null, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Cancel", fontSize = 12.sp)
                    }
                } else {
                    TextButton(onClick = controller::clearSendStatus) {
                        Text("Dismiss", fontSize = 12.sp)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            ExpressiveProgressBar(progress = state.progress, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${formatBytes(state.transferredBytes)} / ${formatBytes(state.totalBytes)}",
                    fontSize = 11.sp,
                    color = colors.onPrimaryContainer.copy(alpha = 0.8f)
                )
                Spacer(Modifier.weight(1f))
                if (state.speedBytesPerSecond > 0.0 && !state.paused && !state.finished) {
                    Text(
                        text = "${formatBytes(state.speedBytesPerSecond.toLong())}/s" +
                            (state.etaSeconds?.let { " · ${formatEta(it)} left" } ?: ""),
                        fontSize = 11.sp,
                        color = colors.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                } else {
                    Text(
                        text = state.error ?: state.status,
                        fontSize = 11.sp,
                        color = if (state.error != null) colors.error else colors.onPrimaryContainer.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(controller: DesktopController, entry: TransferHistoryEntry) {
    val colors = MaterialTheme.colorScheme
    val incoming = entry.direction != "out"
    Surface(
        shape = CardShape,
        color = colors.surface.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f))
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (incoming) colors.secondaryContainer else colors.primaryContainer,
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (incoming) PhosphorIcons.Bold.Tray else PhosphorIcons.Bold.PaperPlaneTilt,
                        contentDescription = null,
                        tint = if (incoming) colors.onSecondaryContainer else colors.onPrimaryContainer,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${if (incoming) "From" else "To"} ${entry.sender} · ${formatBytes(entry.size)} · ${formatTime(entry.timestamp)}",
                    fontSize = 11.sp,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (entry.status != "completed") {
                Text(
                    text = entry.status.replaceFirstChar { it.uppercase() },
                    fontSize = 11.sp,
                    color = colors.error,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.width(6.dp))
            }
            if (incoming && entry.uri.isNotBlank()) {
                IconButton(onClick = { controller.openFile(entry) }) {
                    Icon(
                        PhosphorIcons.Bold.CaretRight,
                        contentDescription = "Open",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

/* ------------------------------------------------------------------ */
/* Settings                                                            */
/* ------------------------------------------------------------------ */

@Composable
private fun SettingsScreen(controller: DesktopController) {
    var name by remember(controller.settings.deviceName) { mutableStateOf(controller.settings.deviceName) }
    var folder by remember(controller.settings.downloadDir) { mutableStateOf(controller.settings.downloadDir) }
    var trusted by remember(controller.settings.autoAcceptTrusted) { mutableStateOf(controller.settings.autoAcceptTrusted) }
    var acceptAll by remember(controller.settings.autoAcceptAll) { mutableStateOf(controller.settings.autoAcceptAll) }
    var avatarId by remember(controller.settings.avatarId) { mutableStateOf(controller.settings.avatarId) }
    var avatarColorId by remember(controller.settings.avatarColorId) { mutableStateOf(controller.settings.avatarColorId) }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ScreenHeader(
            title = "Settings",
            subtitle = "Receiver identity, destination folder and trust policy"
        )
        SettingsCard("My profile") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DeviceAvatarV2(
                    name = name,
                    trusted = false,
                    size = 64.dp,
                    avatarId = avatarId,
                    avatarColorId = avatarColorId
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = name.removePrefix("LoBBY-"),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Name and avatar are advertised over mDNS and carried through pairing.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 15.sp
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(80) },
                label = { Text("Device name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(14.dp))
            Text("Avatar", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            ProfileAvatarPreset.values().toList().chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { preset ->
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { avatarId = preset.id }
                                .padding(vertical = 3.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .border(
                                        width = 2.dp,
                                        color = if (avatarId == preset.id) MaterialTheme.colorScheme.primary
                                        else Color.Transparent,
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .padding(3.dp)
                            ) {
                                DeviceAvatarV2(
                                    name = name,
                                    trusted = false,
                                    size = 44.dp,
                                    avatarId = preset.id,
                                    avatarColorId = avatarColorId
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = preset.label,
                                fontSize = 10.sp,
                                color = if (avatarId == preset.id) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("Avatar colour", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            ProfileAvatarColorPreset.values().toList().chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { preset ->
                        val selected = avatarColorId == preset.id
                        if (selected) {
                            Button(
                                onClick = { avatarColorId = preset.id },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(preset.label, fontSize = 10.sp, maxLines = 1)
                            }
                        } else {
                            OutlinedButton(
                                onClick = { avatarColorId = preset.id },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(preset.label, fontSize = 10.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
        SettingsCard("This device") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Receiver port",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = controller.serverPort?.toString() ?: "offline",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = "Fingerprint ${controller.identity().deviceId}",
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        SettingsCard("Download folder") {
            Text(
                text = folder,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = {
                    val chooser = JFileChooser(File(folder).takeIf { it.isDirectory }).apply {
                        dialogTitle = "Choose the LoBBY download folder"
                        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                        isAcceptAllFileFilterUsed = false
                    }
                    if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                        folder = chooser.selectedFile.absolutePath
                    }
                },
                shape = CircleShape
            ) {
                Icon(PhosphorIcons.Bold.FolderOpen, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(7.dp))
                Text("Choose folder", fontSize = 12.sp)
            }
        }
        SettingsCard("Approval") {
            SwitchRow(
                label = "Auto-accept paired devices",
                description = "Skip the confirmation prompt for devices you explicitly paired.",
                checked = trusted,
                onCheckedChange = { trusted = it }
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            SwitchRow(
                label = "Auto-accept everyone",
                description = "Receive any signed transfer without asking. Useful for a trusted home network only.",
                checked = acceptAll,
                onCheckedChange = { acceptAll = it }
            )
        }
        Button(
            onClick = {
                val applied = controller.applySettings(name, folder, trusted, acceptAll, avatarId, avatarColorId)
                if (applied) {
                    name = controller.settings.deviceName
                    folder = controller.settings.downloadDir
                    avatarId = controller.settings.avatarId
                    avatarColorId = controller.settings.avatarColorId
                }
            },
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().height(44.dp)
        ) {
            Icon(PhosphorIcons.Bold.Check, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text("Apply changes", fontWeight = FontWeight.SemiBold)
        }
        SettingsCard("Paired devices") {
            if (controller.trustedPeers.isEmpty()) {
                Text(
                    text = "No paired devices yet. Pair from the Devices screen to verify both identities.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                controller.trustedPeers.forEachIndexed { index, peer ->
                    if (index > 0) {
                        HorizontalDivider(
                            Modifier.padding(vertical = 8.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            PhosphorIcons.Bold.ShieldCheck,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(peer.name.removePrefix("LoBBY-"), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(
                                peer.deviceId,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { controller.forgetPeer(peer) }) {
                            Text("Forget", fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        SettingsCard("About") {
            Text(
                text = "LoBBY for ${DesktopPlatform.displayName} speaks the same native protocol as the Android app: " +
                    "ECDSA P-256 identities, ephemeral ECDH session keys, HKDF-SHA256 derivation and " +
                    "AES-256-GCM authenticated chunks. Transfers stay on the local network.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = CardShape,
        color = colors.surface.copy(alpha = 0.62f),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.42f))
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Text(
                text = title.uppercase(),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = colors.primary
            )
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SwitchRow(
    label: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(
                text = description,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 15.sp
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/* ------------------------------------------------------------------ */
/* Dialogs and small pieces                                            */
/* ------------------------------------------------------------------ */

@Composable
private fun OutgoingPairDialog(controller: DesktopController) {
    val code = controller.pairCode ?: return
    AlertDialog(
        onDismissRequest = controller::cancelPairing,
        title = { Text("Pair with ${code.peerName}") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Confirm that the other device shows this code:",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))
                if (code.code.isBlank()) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                    Spacer(Modifier.height(10.dp))
                    Text("Requesting a pairing code…", fontSize = 12.sp)
                } else {
                    Text(
                        text = spacedCode(code.code),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 7.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Both devices derive this code from the signed public keys and nonce.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        },
        confirmButton = {
            TextButton(onClick = controller::cancelPairing) { Text("Cancel") }
        }
    )
}

@Composable
private fun IncomingPairDialog(controller: DesktopController) {
    if (controller.pairCode != null) return
    val request = controller.pairingRequests.firstOrNull() ?: return
    AlertDialog(
        onDismissRequest = { controller.decidePairing(request.nonce, false) },
        title = { Text("Pairing request") },
        text = {
            Column {
                Text(
                    text = "${request.peerName.removePrefix("LoBBY-")} wants to pair with this device.",
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = spacedCode(request.code),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 6.sp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "The same code must appear on the other device.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(onClick = { controller.decidePairing(request.nonce, true) }, shape = CircleShape) {
                Text("Accept")
            }
        },
        dismissButton = {
            TextButton(onClick = { controller.decidePairing(request.nonce, false) }) {
                Text("Decline")
            }
        }
    )
}

@Composable
private fun IncomingTransferDialog(controller: DesktopController) {
    if (controller.pairCode != null || controller.pairingRequests.isNotEmpty()) return
    val offer = controller.incomingOffers.firstOrNull { it.status == "pending" } ?: return
    AlertDialog(
        onDismissRequest = { controller.decideTransfer(offer.id, false) },
        title = { Text("Incoming files") },
        text = {
            Column {
                Text(
                    text = "${offer.senderName.removePrefix("LoBBY-")} wants to send ${offer.files.size} file(s) " +
                        "(${formatBytes(offer.totalBytes)}).",
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(8.dp))
                offer.files.take(5).forEach { file ->
                    Text(
                        text = "· ${file.name} (${formatBytes(file.size)})",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (offer.files.size > 5) {
                    Text("· +${offer.files.size - 5} more", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            Button(onClick = { controller.decideTransfer(offer.id, true) }, shape = CircleShape) {
                Icon(PhosphorIcons.Bold.Check, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text("Accept")
            }
        },
        dismissButton = {
            TextButton(onClick = { controller.decideTransfer(offer.id, false) }) {
                Text("Decline")
            }
        }
    )
}

@Composable
private fun NoticeBar(controller: DesktopController, modifier: Modifier = Modifier) {
    val notice = controller.notice ?: return
    Surface(
        modifier = modifier.padding(24.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shadowElevation = 8.dp
    ) {
        Row(
            Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = notice, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(10.dp))
            IconButton(onClick = controller::dismissNotice, modifier = Modifier.size(22.dp)) {
                Icon(PhosphorIcons.Bold.X, contentDescription = "Dismiss", modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun EmptyState(icon: ImageVector, title: String, text: String) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = CardShape,
        color = colors.surface.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f))
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(32.dp))
            Spacer(Modifier.height(10.dp))
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                text = text,
                fontSize = 12.sp,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 17.sp,
                modifier = Modifier.width(460.dp)
            )
        }
    }
}

private fun platformIcon(platform: DevicePlatform): ImageVector = when (platform) {
    DevicePlatform.ANDROID -> PhosphorIcons.Bold.AndroidLogo
    DevicePlatform.IOS -> PhosphorIcons.Bold.AppleLogo
    DevicePlatform.TABLET -> PhosphorIcons.Bold.DeviceTablet
    DevicePlatform.WINDOWS -> PhosphorIcons.Bold.WindowsLogo
    DevicePlatform.LINUX -> PhosphorIcons.Bold.LinuxLogo
    DevicePlatform.MACOS -> PhosphorIcons.Bold.Laptop
    DevicePlatform.UNKNOWN -> PhosphorIcons.Bold.Devices
}

private fun previewBitmap(encoded: String?): ImageBitmap? =
    decodeTransferPreview(encoded)?.toComposeImageBitmap()

private fun spacedCode(code: String): String =
    if (code.length == 6) "${code.take(3)} ${code.drop(3)}" else code

private fun formatEta(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    return when {
        safe < 60 -> "${safe}s"
        safe < 3_600 -> "${safe / 60}m ${safe % 60}s"
        else -> "${safe / 3_600}h ${(safe % 3_600) / 60}m"
    }
}

private fun formatTime(timestamp: Long): String =
    SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(timestamp))

private fun chooseFiles(): List<File> {
    val dialog = FileDialog(null as Frame?, "Choose files to send with LoBBY", FileDialog.LOAD).apply {
        isMultipleMode = true
        isVisible = true
    }
    return dialog.files?.toList().orEmpty()
}
