package app.localbridge.desktop.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import app.localbridge.shared.RemoteP2pHomePanel
import app.localbridge.shared.formatFileSize as formatP2pBytes
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import javax.swing.JFileChooser
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragData
import androidx.compose.ui.draganddrop.dragData
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.desktop.DesktopController
import app.localbridge.desktop.core.DesktopPlatform
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.ExpressiveBeacon
import app.localbridge.shared.ExpressiveProgressBar
import app.localbridge.shared.IncomingTransferInfo
import app.localbridge.shared.StatusPill
import app.localbridge.shared.formatFileSize
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.components.DeviceAvatarV2
import app.localbridge.shared.components.LobbyOutlinedButton
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.screens.PairingRequestUi
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Check
import com.adamglin.phosphoricons.bold.Devices
import com.adamglin.phosphoricons.bold.File as FileIcon
import com.adamglin.phosphoricons.bold.FolderOpen
import com.adamglin.phosphoricons.bold.PaperPlaneTilt
import com.adamglin.phosphoricons.bold.ShieldCheck

@Composable
internal fun DevicesScreen(controller: DesktopController) {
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
        if (controller.remoteP2pHome.available) {
            item {
                DesktopRemoteP2pSection(controller)
            }
        }
    }
}

@Composable
private fun DesktopRemoteP2pSection(controller: DesktopController) {
    val p2p = controller.remoteP2pHome
    val state = p2p.state
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader("Direct P2P (experimental · relay-free)") {
            LobbyPrimaryButton(
                text = if (state.running) "Stop node" else "Start node",
                compact = true,
                enabled = !state.startingOrStopping,
                onClick = { scope.launch { p2p.toggleNode() } }
            )
        }
        state.incomingOffers.forEach { offer ->
            Surface(
                shape = CardShape,
                color = colors.secondaryContainer.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, colors.secondary.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(offer.fileName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${formatP2pBytes(offer.fileSize)} from ${offer.senderPeerId.take(8)}…",
                            fontSize = 11.sp,
                            color = colors.onSecondaryContainer.copy(alpha = 0.8f)
                        )
                    }
                    LobbyPrimaryButton(
                        text = "Accept",
                        compact = true,
                        onClick = { scope.launch { p2p.acceptIncomingOffer(offer) } }
                    )
                    LobbyOutlinedButton(onClick = { p2p.declineIncomingOffer(offer) }) {
                        Text("Decline", fontSize = 12.sp)
                    }
                }
            }
        }
        state.trustedPeers.forEach { peer ->
            Surface(
                shape = CardShape,
                color = colors.surface.copy(alpha = 0.66f),
                border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DeviceAvatarV2(
                        name = peer.effectiveName,
                        trusted = true,
                        platform = peer.platform,
                        size = 40.dp,
                        avatarId = peer.avatarId,
                        avatarColorId = peer.avatarColorId
                    )
                    Column(Modifier.weight(1f)) {
                        Text(peer.effectiveName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            peer.lastStatus.ifBlank { "Direct P2P · paired" },
                            fontSize = 11.sp,
                            color = colors.onSurfaceVariant
                        )
                    }
                    LobbyPrimaryButton(
                        text = "Send",
                        compact = true,
                        enabled = state.running,
                        onClick = {
                            val chooser = JFileChooser().apply { isMultiSelectionEnabled = true }
                            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                                val picked = chooser.selectedFiles.toList()
                                scope.launch { p2p.sendFilesToPeer(picked, peer.peerId) }
                            }
                        }
                    )
                    LobbyOutlinedButton(
                        enabled = state.running,
                        onClick = { scope.launch { p2p.pingPeer(peer.peerId) } }
                    ) { Text("Ping", fontSize = 11.sp) }
                    LobbyOutlinedButton(
                        enabled = state.running,
                        onClick = { scope.launch { p2p.diagnosePeer(peer.peerId) } }
                    ) { Text("Route", fontSize = 11.sp) }
                    LobbyOutlinedButton(
                        destructive = true,
                        enabled = state.running,
                        onClick = { scope.launch { p2p.revokePeer(peer.peerId) } }
                    ) { Text("Remove", fontSize = 11.sp) }
                }
            }
        }
        RemoteP2pHomePanel(
            controller = p2p,
            onCopyText = { label, value -> controller.copyText(value, "$label copied") },
            onPasteClipboard = {
                runCatching {
                    Toolkit.getDefaultToolkit().systemClipboard
                        .getData(DataFlavor.stringFlavor) as? String
                }.getOrNull()
            },
            onShareText = { title, value -> controller.copyText(value, "$title copied") },
            onShowQrToken = { title, _, _, shareText -> controller.copyText(shareText, "$title copied") },
            showActiveTransferCard = true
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
            LobbyOutlinedButton(onClick = controller::openDownloadFolder) {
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
                LobbyOutlinedButton(
                    onClick = { controller.pairDevice(device) },
                    enabled = !busy && controller.busyDeviceKey == null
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
            LobbyPrimaryButton(
                text = "Send",
                icon = PhosphorIcons.Bold.PaperPlaneTilt,
                onClick = {
                    val files = chooseFiles()
                    if (files.isNotEmpty()) controller.sendFiles(device, files)
                },
                enabled = !controller.sending && controller.busyDeviceKey == null,
                compact = true
            )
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
private fun IncomingOfferCard(controller: DesktopController, offer: IncomingTransferInfo) {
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
                    text = "${offer.files.size} file(s) · ${formatFileSize(offer.totalBytes)}",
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
                    Text(formatFileSize(file.size), fontSize = 10.sp, color = colors.onSecondaryContainer.copy(alpha = 0.65f))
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
                    LobbyPrimaryButton(
                        text = "Accept",
                        icon = PhosphorIcons.Bold.Check,
                        onClick = { controller.decideTransfer(offer.id, true) },
                        compact = true
                    )
                    LobbyOutlinedButton(
                        onClick = { controller.decideTransfer(offer.id, false) }
                    ) {
                        Text("Decline", fontSize = 12.sp)
                    }
                }
            } else {
                Spacer(Modifier.height(12.dp))
                ExpressiveProgressBar(progress = offer.progress, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${formatFileSize(offer.receivedBytes)} of ${formatFileSize(offer.totalBytes)} · ${offer.status.replaceFirstChar { it.uppercase() }}",
                        fontSize = 11.sp,
                        color = colors.onSecondaryContainer.copy(alpha = 0.8f),
                        modifier = Modifier.weight(1f)
                    )
                    if (offer.status in setOf("accepted", "receiving", "paused")) {
                        val isPaused = offer.status == "paused"
                        Spacer(Modifier.width(8.dp))
                        LobbyOutlinedButton(
                            onClick = { controller.setTransferPaused(offer.id, !isPaused) }
                        ) {
                            Text(if (isPaused) "Resume" else "Pause", fontSize = 12.sp)
                        }
                    }
                }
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
                name = request.name,
                trusted = false,
                size = 42.dp,
                avatarId = request.avatarId,
                avatarColorId = request.avatarColorId
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "${request.name.removePrefix("LoBBY-")} wants to pair",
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
            LobbyPrimaryButton(
                text = "Accept",
                onClick = { controller.decidePairing(request.nonce, true) },
                compact = true
            )
            Spacer(Modifier.width(6.dp))
            LobbyOutlinedButton(onClick = { controller.decidePairing(request.nonce, false) }) {
                Text("Decline", fontSize = 12.sp)
            }
        }
    }
}
