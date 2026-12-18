package app.localbridge.desktop.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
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
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragData
import androidx.compose.ui.draganddrop.dragData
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
import app.localbridge.shared.TransferProfile
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.components.DeviceAvatarV2
import app.localbridge.shared.design.AnimationMode
import app.localbridge.shared.design.LobbyThemePack
import app.localbridge.shared.design.ThemeMode
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.AndroidLogo
import com.adamglin.phosphoricons.bold.AppleLogo
import com.adamglin.phosphoricons.bold.CaretRight
import com.adamglin.phosphoricons.bold.Check
import com.adamglin.phosphoricons.bold.DeviceTablet
import com.adamglin.phosphoricons.bold.Devices
import com.adamglin.phosphoricons.bold.File as FileIcon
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
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.delay
import java.awt.FileDialog
import java.awt.Frame
import java.awt.image.BufferedImage
import java.io.File
import java.net.URI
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
internal fun LobbyDesktopContent(
    controller: DesktopController,
    animationMode: AnimationMode = AnimationMode.FULL,
    appActive: Boolean = true
) {
    LobbyExpressiveTheme(
        themeMode = controller.settings.themeMode,
        themePack = controller.settings.themePack,
        animationMode = animationMode,
        appActive = appActive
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
                active = controller.receiverRunning,
                activeText = "VISIBLE :${controller.serverPort}",
                idleText = if (controller.settings.autoOffMinutes > 0) "AUTO-OFF ${controller.settings.autoOffMinutes}M" else "RECEIVER OFFLINE"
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
            DeviceAvatarV2(
                name = controller.settings.deviceName,
                trusted = false,
                size = 38.dp,
                avatarId = controller.settings.avatarId,
                avatarColorId = controller.settings.avatarColorId
            )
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

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
private fun DeviceCard(controller: DesktopController, device: DiscoveredDevice) {
    val colors = MaterialTheme.colorScheme
    val trusted = controller.isTrusted(device)
    val key = DesktopController.deviceKey(device)
    val busy = controller.busyDeviceKey == key
    var dragHovered by remember(device) { mutableStateOf(false) }
    val dropTarget = remember(device, controller) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) {
                dragHovered = true
            }

            override fun onExited(event: DragAndDropEvent) {
                dragHovered = false
            }

            override fun onEnded(event: DragAndDropEvent) {
                dragHovered = false
            }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                dragHovered = false
                val files = droppedFiles(event)
                if (files.isEmpty()) return false
                controller.sendFiles(device, files)
                return true
            }
        }
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .dragAndDropTarget(
                shouldStartDragAndDrop = { event ->
                    runCatching { event.dragData() is DragData.FilesList }.getOrDefault(false)
                },
                target = dropTarget
            ),
        shape = CardShape,
        color = if (dragHovered) colors.primaryContainer.copy(alpha = 0.45f)
        else colors.surface.copy(alpha = 0.66f),
        border = BorderStroke(
            if (dragHovered) 2.dp else 1.dp,
            if (dragHovered) colors.primary else colors.outlineVariant.copy(alpha = 0.45f)
        )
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
                if (dragHovered) {
                    Text(
                        text = "Drop files to send",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary
                    )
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
private fun TrustedPeerRow(peer: TrustedPeerInfo) {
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
                        PhosphorIcons.Bold.FileIcon,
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
                if (offer.files.size > 1 && offer.fileReceivedBytes.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    offer.files.forEachIndexed { index, file ->
                        val received = offer.fileReceivedBytes.getOrElse(index) { 0L }
                        val fileProgress = if (file.size <= 0L) 1f
                        else (received.toFloat() / file.size).coerceIn(0f, 1f)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = file.name,
                                fontSize = 10.sp,
                                color = colors.onSecondaryContainer.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${(fileProgress * 100).toInt()}%",
                                fontSize = 10.sp,
                                color = colors.onSecondaryContainer.copy(alpha = 0.65f)
                            )
                        }
                        Spacer(Modifier.height(3.dp))
                        ExpressiveProgressBar(
                            progress = fileProgress,
                            modifier = Modifier.fillMaxWidth().height(3.dp)
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                }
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
    var historyFilter by remember { mutableStateOf("all") }
    val filteredHistory = when (historyFilter) {
        "in" -> controller.history.filter { it.direction != "out" }
        "out" -> controller.history.filter { it.direction == "out" }
        else -> controller.history
    }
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
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("all" to "All", "in" to "Received", "out" to "Sent").forEach { (key, label) ->
                        val selected = historyFilter == key
                        if (selected) {
                            Button(onClick = { historyFilter = key }, shape = CircleShape) {
                                Text(label, fontSize = 11.sp)
                            }
                        } else {
                            OutlinedButton(onClick = { historyFilter = key }, shape = CircleShape) {
                                Text(label, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
            item { SectionHeader("History") }
            if (filteredHistory.isEmpty()) {
                item {
                    EmptyState(
                        icon = PhosphorIcons.Bold.Tray,
                        title = "Nothing in this filter",
                        text = "Transfers in the other direction are still listed under their own filter."
                    )
                }
            } else {
                itemsIndexed(filteredHistory) { _, entry ->
                    HistoryRow(controller, entry)
                }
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
                    if (state.error != null && !state.error.contains("cancel", ignoreCase = true)) {
                        Button(onClick = controller::retrySend, shape = CircleShape) {
                            Text("Retry", fontSize = 12.sp)
                        }
                        Spacer(Modifier.width(6.dp))
                    }
                    TextButton(onClick = controller::clearSendStatus) {
                        Text("Done", fontSize = 12.sp)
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
            if (state.files.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                state.files.take(6).forEach { file ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (file.done) PhosphorIcons.Bold.Check else PhosphorIcons.Bold.FileIcon,
                            contentDescription = null,
                            tint = colors.onPrimaryContainer.copy(alpha = 0.75f),
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            text = file.name,
                            fontSize = 11.sp,
                            color = colors.onPrimaryContainer.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${formatBytes(file.transferredBytes)} / ${formatBytes(file.size)}",
                            fontSize = 10.sp,
                            color = colors.onPrimaryContainer.copy(alpha = 0.65f)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    ExpressiveProgressBar(
                        progress = file.progress,
                        modifier = Modifier.fillMaxWidth().height(4.dp)
                    )
                    Spacer(Modifier.height(7.dp))
                }
                if (state.files.size > 6) {
                    Text(
                        text = "+${state.files.size - 6} more file(s)",
                        fontSize = 10.sp,
                        color = colors.onPrimaryContainer.copy(alpha = 0.7f)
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
            if (entry.uri.isNotBlank()) {
                IconButton(onClick = { controller.openFile(entry) }) {
                    Icon(
                        imageVector = if (incoming) PhosphorIcons.Bold.CaretRight else PhosphorIcons.Bold.FolderOpen,
                        contentDescription = if (incoming) "Open" else "Show in folder",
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
    var autoOff by remember(controller.settings.autoOffMinutes) { mutableStateOf(controller.settings.autoOffMinutes) }
    var transferProfile by remember(controller.settings.transferProfile) { mutableStateOf(controller.settings.transferProfile) }
    var customFiles by remember(controller.settings.customMaxParallelFiles) { mutableStateOf(controller.settings.customMaxParallelFiles.toString()) }
    var customPerFile by remember(controller.settings.customConnectionsPerFile) { mutableStateOf(controller.settings.customConnectionsPerFile.toString()) }
    var customConnections by remember(controller.settings.customMaxConnections) { mutableStateOf(controller.settings.customMaxConnections.toString()) }
    var customChunk by remember(controller.settings.customChunkSizeMiB) { mutableStateOf(controller.settings.customChunkSizeMiB.toString()) }
    var customBuffer by remember(controller.settings.customBufferKiB) { mutableStateOf(controller.settings.customBufferKiB.toString()) }
    var automaticBenchmark by remember(controller.settings.automaticBenchmark) { mutableStateOf(controller.settings.automaticBenchmark) }
    var webdavEnabled by remember(controller.settings.webdavEnabled) { mutableStateOf(controller.settings.webdavEnabled) }
    var webdavDir by remember(controller.settings.webdavDir) { mutableStateOf(controller.settings.webdavDir) }
    var webdavAuth by remember(controller.settings.webdavRequireAuth) { mutableStateOf(controller.settings.webdavRequireAuth) }
    var webdavUser by remember(controller.settings.webdavUser) { mutableStateOf(controller.settings.webdavUser) }
    var webdavPassword by remember(controller.settings.webdavPassword) { mutableStateOf(controller.settings.webdavPassword) }
    var webdavHttps by remember(controller.settings.webdavHttps) { mutableStateOf(controller.settings.webdavHttps) }
    var keystorePath by remember(controller.settings.webdavKeystorePath) { mutableStateOf(controller.settings.webdavKeystorePath) }
    var keystorePassword by remember(controller.settings.webdavKeystorePassword) { mutableStateOf(controller.settings.webdavKeystorePassword) }
    var themeMode by remember(controller.settings.themeMode) { mutableStateOf(controller.settings.themeMode) }
    var themePack by remember(controller.settings.themePack) { mutableStateOf(controller.settings.themePack) }
    var renamingPeer by remember { mutableStateOf<TrustedPeerInfo?>(null) }
    var renameValue by remember { mutableStateOf("") }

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
                    text = "Receiver",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (controller.receiverRunning) "on :${controller.serverPort}" else "offline",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (controller.receiverRunning) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (controller.receiverRunning) {
                    OutlinedButton(onClick = controller::stopReceiver, shape = CircleShape) {
                        Text("Stop receiving", fontSize = 12.sp)
                    }
                } else {
                    Button(onClick = controller::startReceiver, shape = CircleShape) {
                        Text("Start receiving", fontSize = 12.sp)
                    }
                }
            }
            if (controller.serverUrl != null && controller.settings.webdavEnabled) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = controller.serverUrl.orEmpty(),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = "Fingerprint ${controller.identity().deviceId}",
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp)
            )
            Spacer(Modifier.height(14.dp))
            Text("Turn off after inactivity", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0, 5, 15, 30, 60).forEach { minutes ->
                    val label = if (minutes == 0) "Off" else "${minutes}m"
                    val selected = autoOff == minutes
                    if (selected) {
                        Button(
                            onClick = { autoOff = minutes },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        ) { Text(label, fontSize = 11.sp, maxLines = 1) }
                    } else {
                        OutlinedButton(
                            onClick = { autoOff = minutes },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.weight(1f)
                        ) { Text(label, fontSize = 11.sp, maxLines = 1) }
                    }
                }
            }
            Text(
                text = "Any native, browser or WebDAV request resets the timer. Active transfers postpone shutdown.",
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 14.sp,
                modifier = Modifier.padding(top = 6.dp)
            )
            if (controller.autoOffDeferred) {
                Text(
                    text = "Auto-off paused: a transfer or upload is still active.",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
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
        SettingsCard("Browser & WebDAV") {
            SwitchRow(
                label = "Enable browser access",
                description = "Browse, download, upload and delete files from any browser or WebDAV client on this network.",
                checked = webdavEnabled,
                onCheckedChange = { webdavEnabled = it }
            )
            if (webdavEnabled) {
                Spacer(Modifier.height(12.dp))
                Text("Shared folder", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = webdavDir,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = {
                        val chooser = JFileChooser(File(webdavDir).takeIf { it.isDirectory }).apply {
                            dialogTitle = "Choose the folder shared over WebDAV"
                            fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
                            isAcceptAllFileFilterUsed = false
                        }
                        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                            webdavDir = chooser.selectedFile.absolutePath
                        }
                    },
                    shape = CircleShape
                ) {
                    Icon(PhosphorIcons.Bold.FolderOpen, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(7.dp))
                    Text("Choose folder", fontSize = 12.sp)
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                SwitchRow(
                    label = "Require a username and password",
                    description = "Basic authentication for browser and WebDAV clients.",
                    checked = webdavAuth,
                    onCheckedChange = { webdavAuth = it }
                )
                if (webdavAuth) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = webdavUser,
                        onValueChange = { webdavUser = it.take(64) },
                        label = { Text("Username") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = webdavPassword,
                        onValueChange = { webdavPassword = it.take(128) },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Stored locally in the LoBBY settings file.",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                SwitchRow(
                    label = "Use HTTPS",
                    description = "Serve the browser and WebDAV endpoints over TLS using a PKCS#12 keystore.",
                    checked = webdavHttps,
                    onCheckedChange = { webdavHttps = it }
                )
                if (webdavHttps) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (keystorePath.isBlank()) "No keystore selected" else keystorePath,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = {
                            val chooser = JFileChooser(File(keystorePath).takeIf { it.isFile }?.parentFile).apply {
                                dialogTitle = "Choose a PKCS#12 keystore"
                                fileSelectionMode = JFileChooser.FILES_ONLY
                            }
                            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                                keystorePath = chooser.selectedFile.absolutePath
                            }
                        },
                        shape = CircleShape
                    ) {
                        Icon(PhosphorIcons.Bold.FileIcon, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("Choose keystore", fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = keystorePassword,
                        onValueChange = { keystorePassword = it.take(128) },
                        label = { Text("Keystore password") },
                        singleLine = true,
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "The browser will warn about a self-signed certificate unless the certificate is trusted.",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                controller.webdavTlsError?.let { error ->
                    Text(
                        text = "HTTPS listener: ${error.take(180)}",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                val shareUrl = controller.serverUrl
                if (shareUrl != null && controller.settings.webdavEnabled) {
                    Spacer(Modifier.height(14.dp))
                    Text("Open from another device", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = shareUrl,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { controller.copyText(shareUrl, "WebDAV URL copied") }) {
                            Text("Copy", fontSize = 11.sp)
                        }
                        TextButton(
                            onClick = {
                                runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(shareUrl)) }
                            }
                        ) {
                            Text("Open", fontSize = 11.sp)
                        }
                    }
                    val qr = remember(shareUrl) { qrBitmap(shareUrl) }
                    if (qr != null) {
                        Spacer(Modifier.height(8.dp))
                        Image(
                            bitmap = qr,
                            contentDescription = "WebDAV URL QR code",
                            modifier = Modifier.size(150.dp).clip(RoundedCornerShape(12.dp))
                        )
                    }
                } else {
                    Text(
                        text = "Apply changes to start the browser listener.",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }
        SettingsCard("Transfer performance") {
            Text(
                text = "Choose a profile or tune workers and chunks manually. Higher values can saturate Wi-Fi and disk queues.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 16.sp
            )
            Spacer(Modifier.height(10.dp))
            TransferProfile.values().forEach { profile ->
                val selected = transferProfile == profile
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { transferProfile = profile }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .border(
                                width = 2.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant,
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Box(
                                Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .then(Modifier)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.fillMaxSize()
                                ) {}
                            }
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(profile.title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        val tuning = app.localbridge.shared.TransferTuning.preset(profile)
                        Text(
                            text = if (profile == TransferProfile.CUSTOM) "Manual ceilings"
                            else "${tuning.maxParallelFiles} files · ${tuning.connectionsPerFile} connections each · ${tuning.chunkSizeMiB} MiB chunks",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (transferProfile == TransferProfile.CUSTOM) {
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransferNumberField("Parallel files", customFiles, Modifier.weight(1f)) {
                        customFiles = it.filter { ch -> ch.isDigit() }.take(2)
                    }
                    TransferNumberField("Connections/file", customPerFile, Modifier.weight(1f)) {
                        customPerFile = it.filter { ch -> ch.isDigit() }.take(2)
                    }
                    TransferNumberField("Total connections", customConnections, Modifier.weight(1f)) {
                        customConnections = it.filter { ch -> ch.isDigit() }.take(2)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TransferNumberField("Chunk MiB", customChunk, Modifier.weight(1f)) {
                        customChunk = it.filter { ch -> ch.isDigit() }.take(2)
                    }
                    TransferNumberField("Buffer KiB", customBuffer, Modifier.weight(1f)) {
                        customBuffer = it.filter { ch -> ch.isDigit() }.take(4)
                    }
                }
            }
            HorizontalDivider(
                Modifier.padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            )
            SwitchRow(
                label = "Use saved benchmark profiles",
                description = "Reuse measured settings per paired device when sending.",
                checked = automaticBenchmark,
                onCheckedChange = { automaticBenchmark = it }
            )
            Spacer(Modifier.height(12.dp))
            Text("Benchmark target", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(4.dp))
            SelectableRow(
                title = "This device (Loopback throughput)",
                subtitle = "127.0.0.1 · Local speed benchmark",
                selected = controller.benchmarkLoopback,
                enabled = !controller.benchmarkRunning,
                onClick = controller::selectBenchmarkLoopback
            )
            val selectedBenchmarkDevice = controller.benchmarkDevice
            if (!controller.benchmarkLoopback && selectedBenchmarkDevice != null &&
                controller.discovered.none { it.baseUrl == selectedBenchmarkDevice.baseUrl }
            ) {
                SelectableRow(
                    title = selectedBenchmarkDevice.name.removePrefix("LOBBY-"),
                    subtitle = "${selectedBenchmarkDevice.host}:${selectedBenchmarkDevice.port} · " +
                        if (controller.isTrusted(selectedBenchmarkDevice)) "Paired" else "Pair in Send first",
                    selected = true,
                    enabled = !controller.benchmarkRunning,
                    onClick = { controller.selectBenchmarkDevice(selectedBenchmarkDevice) }
                )
            }
            controller.discovered.forEach { peer ->
                val trustedPeer = controller.isTrusted(peer)
                SelectableRow(
                    title = peer.name.removePrefix("LOBBY-"),
                    subtitle = "${peer.host}:${peer.port} · " +
                        if (trustedPeer) "Paired" else "Pair in Send first",
                    selected = !controller.benchmarkLoopback &&
                        selectedBenchmarkDevice?.baseUrl == peer.baseUrl,
                    enabled = !controller.benchmarkRunning,
                    onClick = { controller.selectBenchmarkDevice(peer) }
                )
            }
            Spacer(Modifier.height(10.dp))
            Text("Benchmark payload", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 4, 8, 16).forEach { sizeMiB ->
                    val selected = controller.benchmarkFile == null &&
                        controller.benchmarkPayloadMiB == sizeMiB
                    val label: @Composable () -> Unit = { Text("$sizeMiB MiB", fontSize = 11.sp) }
                    if (selected) {
                        Button(
                            onClick = { controller.selectBenchmarkSizeMiB(sizeMiB) },
                            enabled = !controller.benchmarkRunning,
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        ) { label() }
                    } else {
                        OutlinedButton(
                            onClick = { controller.selectBenchmarkSizeMiB(sizeMiB) },
                            enabled = !controller.benchmarkRunning,
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        ) { label() }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = controller.benchmarkFile?.name ?: "Use a custom file",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = controller.benchmarkFile?.let { file ->
                            val capped = minOf(file.length(), 16L * 1024L * 1024L)
                            "${formatBytes(capped)} · Capped at 16 MiB sample"
                        } ?: "Pick a real file to benchmark storage and transfer together",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(
                    onClick = { chooseBenchmarkFile()?.let(controller::selectBenchmarkFile) },
                    enabled = !controller.benchmarkRunning,
                    shape = CircleShape
                ) {
                    Text(if (controller.benchmarkFile == null) "Choose" else "Replace", fontSize = 11.sp)
                }
                if (controller.benchmarkFile != null) {
                    Spacer(Modifier.width(4.dp))
                    TextButton(
                        onClick = controller::clearBenchmarkFile,
                        enabled = !controller.benchmarkRunning
                    ) {
                        Text("Reset", fontSize = 11.sp)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text("Throughput test", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            val benchmarkTargetReady = controller.benchmarkLoopback ||
                (selectedBenchmarkDevice != null && controller.isTrusted(selectedBenchmarkDevice))
            Button(
                onClick = controller::runBenchmark,
                enabled = !controller.benchmarkRunning && benchmarkTargetReady,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth().height(40.dp)
            ) {
                if (controller.benchmarkRunning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(PhosphorIcons.Bold.Lightning, contentDescription = null, modifier = Modifier.size(14.dp))
                }
                Spacer(Modifier.width(7.dp))
                Text(
                    text = when {
                        controller.benchmarkRunning -> "Benchmarking…"
                        controller.benchmarkLoopback -> "Run loopback benchmark"
                        else -> "Run network + storage benchmark"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (controller.benchmarkRunning) {
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = controller::cancelBenchmark,
                    shape = CircleShape,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Cancel benchmark", fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = controller.benchmarkStatus,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            controller.benchmarkPeer?.let { result ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Best measured median: %.1f MB/s · %d connection(s) · %d parallel file(s)".format(
                        Locale.ROOT,
                        result.bestMedianMBps,
                        result.optimalConnections,
                        result.optimalParallelFiles
                    ),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            val recentBenchmarks = controller.recentBenchmarks.take(5)
            if (recentBenchmarks.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("Recent results", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                recentBenchmarks.forEach { result ->
                    Text(
                        text = "${result.peerId.take(12)} · ${result.direction} · %.1f MB/s · %d workers".format(
                            Locale.ROOT,
                            result.bestMedianMBps,
                            result.optimalConnections
                        ),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        SettingsCard("Appearance") {
            Text("Theme mode", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.values().forEach { mode ->
                    val selected = themeMode == mode
                    if (selected) {
                        Button(onClick = { themeMode = mode }, shape = CircleShape) {
                            Text(mode.title, fontSize = 11.sp)
                        }
                    } else {
                        OutlinedButton(onClick = { themeMode = mode }, shape = CircleShape) {
                            Text(mode.title, fontSize = 11.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Theme pack", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LobbyThemePack.values().forEach { pack ->
                    val selected = themePack == pack
                    if (selected) {
                        Button(onClick = { themePack = pack }, shape = CircleShape) {
                            Text(pack.title, fontSize = 11.sp)
                        }
                    } else {
                        OutlinedButton(onClick = { themePack = pack }, shape = CircleShape) {
                            Text(pack.title, fontSize = 11.sp)
                        }
                    }
                }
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
                val candidate = controller.settings.copy(
                    deviceName = name,
                    downloadDir = folder,
                    autoAcceptTrusted = trusted,
                    autoAcceptAll = acceptAll,
                    avatarId = avatarId,
                    avatarColorId = avatarColorId,
                    autoOffMinutes = autoOff,
                    transferProfile = transferProfile,
                    customMaxParallelFiles = customFiles.toIntOrNull() ?: 3,
                    customConnectionsPerFile = customPerFile.toIntOrNull() ?: 2,
                    customMaxConnections = customConnections.toIntOrNull() ?: 6,
                    customChunkSizeMiB = customChunk.toIntOrNull() ?: 8,
                    customBufferKiB = customBuffer.toIntOrNull() ?: 256,
                    automaticBenchmark = automaticBenchmark,
                    webdavEnabled = webdavEnabled,
                    webdavDir = webdavDir,
                    webdavRequireAuth = webdavAuth,
                    webdavUser = webdavUser,
                    webdavPassword = webdavPassword,
                    webdavHttps = webdavHttps,
                    webdavKeystorePath = keystorePath,
                    webdavKeystorePassword = keystorePassword,
                    themeMode = themeMode,
                    themePack = themePack
                )
                val applied = controller.applySettings(candidate)
                if (applied) {
                    name = controller.settings.deviceName
                    folder = controller.settings.downloadDir
                    avatarId = controller.settings.avatarId
                    avatarColorId = controller.settings.avatarColorId
                    autoOff = controller.settings.autoOffMinutes
                    transferProfile = controller.settings.transferProfile
                    customFiles = controller.settings.customMaxParallelFiles.toString()
                    customPerFile = controller.settings.customConnectionsPerFile.toString()
                    customConnections = controller.settings.customMaxConnections.toString()
                    customChunk = controller.settings.customChunkSizeMiB.toString()
                    customBuffer = controller.settings.customBufferKiB.toString()
                    automaticBenchmark = controller.settings.automaticBenchmark
                    webdavEnabled = controller.settings.webdavEnabled
                    webdavDir = controller.settings.webdavDir
                    webdavAuth = controller.settings.webdavRequireAuth
                    webdavUser = controller.settings.webdavUser
                    webdavPassword = controller.settings.webdavPassword
                    webdavHttps = controller.settings.webdavHttps
                    keystorePath = controller.settings.webdavKeystorePath
                    keystorePassword = controller.settings.webdavKeystorePassword
                    themeMode = controller.settings.themeMode
                    themePack = controller.settings.themePack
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
                        DeviceAvatarV2(
                            name = peer.name,
                            trusted = true,
                            size = 36.dp,
                            avatarId = peer.avatarId,
                            avatarColorId = peer.avatarColorId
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
                        TextButton(onClick = {
                            renamingPeer = peer
                            renameValue = peer.name
                        }) {
                            Text("Rename", fontSize = 12.sp)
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
    val editing = renamingPeer
    if (editing != null) {
        AlertDialog(
            onDismissRequest = { renamingPeer = null },
            title = { Text("Rename ${editing.name.removePrefix("LoBBY-")}") },
            text = {
                OutlinedTextField(
                    value = renameValue,
                    onValueChange = { renameValue = it.take(80) },
                    label = { Text("Display name on this desktop") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (controller.renamePeer(editing, renameValue)) renamingPeer = null
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renamingPeer = null }) { Text("Cancel") }
            }
        )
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

@Composable
private fun SelectableRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .border(
                    width = 2.dp,
                    color = if (selected) colors.primary else colors.outlineVariant,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Surface(
                    shape = CircleShape,
                    color = colors.primary,
                    modifier = Modifier.size(9.dp)
                ) {}
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.55f)
            )
            Text(
                text = subtitle,
                fontSize = 10.sp,
                color = colors.onSurfaceVariant
            )
        }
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

@Composable
private fun TransferNumberField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, fontSize = 10.sp) },
        singleLine = true,
        modifier = modifier
    )
}

private fun qrBitmap(text: String): ImageBitmap? = runCatching {
    val matrix = QRCodeWriter().encode(
        text,
        BarcodeFormat.QR_CODE,
        360,
        360,
        mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M
        )
    )
    val image = BufferedImage(matrix.width, matrix.height, BufferedImage.TYPE_INT_RGB)
    for (x in 0 until matrix.width) {
        for (y in 0 until matrix.height) {
            image.setRGB(x, y, if (matrix[x, y]) 0xFF0B1220.toInt() else 0xFFFFFFFF.toInt())
        }
    }
    image.toComposeImageBitmap()
}.getOrNull()

private fun chooseFiles(): List<File> {
    val dialog = FileDialog(null as Frame?, "Choose files to send with LoBBY", FileDialog.LOAD).apply {
        isMultipleMode = true
        isVisible = true
    }
    return dialog.files?.toList().orEmpty()
}

@OptIn(ExperimentalComposeUiApi::class)
private fun droppedFiles(event: DragAndDropEvent): List<File> {
    val data = runCatching { event.dragData() }.getOrNull() as? DragData.FilesList
        ?: return emptyList()
    val uris = runCatching { data.readFiles() }.getOrDefault(emptyList())
    return resolveDroppedFiles(uris)
}

internal fun resolveDroppedFiles(uris: List<String>): List<File> =
    uris.mapNotNull { raw ->
        val value = raw.trim()
        if (value.isEmpty()) return@mapNotNull null
        runCatching {
            if (value.startsWith("file:", ignoreCase = true)) File(URI(value)) else File(value)
        }.getOrNull()
    }.filter { it.isFile && it.canRead() }

private fun chooseBenchmarkFile(): File? {
    val dialog = FileDialog(null as Frame?, "Choose a file to benchmark with LoBBY", FileDialog.LOAD).apply {
        isMultipleMode = false
        isVisible = true
    }
    return dialog.files?.firstOrNull()
}
