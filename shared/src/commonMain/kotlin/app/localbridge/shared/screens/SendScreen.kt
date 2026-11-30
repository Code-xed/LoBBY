package app.localbridge.shared.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.BouncyCard
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.ExpressiveProgressBar
import app.localbridge.shared.JetBrainsMonoFamily
import app.localbridge.shared.ManropeFamily
import app.localbridge.shared.ProgressBarStyle
import app.localbridge.shared.SectionLabel
import app.localbridge.shared.SendPhase
import app.localbridge.shared.SettingsAccordion
import app.localbridge.shared.TransferHistoryEntry
import app.localbridge.shared.TransferProgress
import app.localbridge.shared.components.AvatarState
import app.localbridge.shared.components.DeviceAvatarV2
import app.localbridge.shared.components.FilePreviewStack
import app.localbridge.shared.design.LocalAnimationMode
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
import app.localbridge.shared.feedback.SoundEvent
import app.localbridge.shared.formatDuration
import app.localbridge.shared.formatFileSize
import app.localbridge.shared.formatSpeed
import app.localbridge.shared.send.LocalDropletController
import app.localbridge.shared.send.lobbyAnchor
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.File
import com.adamglin.phosphoricons.bold.Image
import com.adamglin.phosphoricons.bold.MusicNote
import com.adamglin.phosphoricons.bold.Trash
import com.adamglin.phosphoricons.bold.VideoCamera

/**
 * Shared Send & Transfer screen (S3 / S5) with [FilePreviewStack], [DeviceAvatarV2],
 * [SendPhase] status header, and [LocalDropletController] launch on Send.
 */
@Composable
fun SendScreen(
    incomingTransfers: List<IncomingTransferUi>,
    selectedFiles: List<QueuedSendFileUi>,
    sending: Boolean,
    transferProgress: TransferProgress?,
    nearbyDevices: List<DiscoveredDevice>,
    selectedDevice: DiscoveredDevice?,
    isTrustedDevice: (DiscoveredDevice) -> Boolean,
    pairingInProgress: Boolean,
    transferStatus: String,
    progressBarStyle: ProgressBarStyle,
    historyExpandedInSend: Boolean,
    historyEntries: List<TransferHistoryEntry>,
    formatTimestamp: (Long) -> String,
    onBackHome: () -> Unit,
    onPickFiles: () -> Unit,
    onRemoveFile: (Int) -> Unit,
    onSelectDevice: (DiscoveredDevice) -> Unit,
    onPairDevice: (DiscoveredDevice) -> Unit,
    onStartTransfer: (DiscoveredDevice) -> Unit,
    onCancelTransfer: () -> Unit,
    onOpenDeviceInBrowser: (DiscoveredDevice) -> Unit,
    onToggleHistory: () -> Unit,
    onClearHistory: () -> Unit,
    onSelectHistoryEntry: (TransferHistoryEntry) -> Unit,
    onOpenHistoryEntry: (TransferHistoryEntry, share: Boolean) -> Unit,
    onDeleteHistoryEntry: (TransferHistoryEntry) -> Unit
) {
    val dropletController = LocalDropletController.current
    val animationMode = LocalAnimationMode.current
    val feedback = LocalFeedback.current

    val activePhase = transferProgress?.resolvedPhase()
    LaunchedEffect(activePhase) {
        when (activePhase) {
            SendPhase.FAILED, SendPhase.DECLINED -> dropletController?.fail()
            SendPhase.COMPLETED -> {
                feedback.playHaptic(HapticEvent.SUCCESS)
                feedback.playSound(SoundEvent.TRANSFER_COMPLETE)
            }
            else -> Unit
        }
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBackHome) { Text("← Home") }
        Spacer(Modifier.weight(1f))
        SectionLabel("TRANSFER")
    }
    Text("Send files", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
    Text("Choose files, pick a nearby LoBBY device, and monitor live throughput.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)

    AnimatedVisibility(
        visible = incomingTransfers.isNotEmpty(),
        enter = expandVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
        exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut()
    ) {
        BouncyCard(containerColor = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("INCOMING TRANSFERS")
                incomingTransfers.forEach { request ->
                    val receivedFraction =
                        if (request.totalBytes > 0L) (request.receivedBytes.toFloat() / request.totalBytes).coerceIn(0f, 1f) else 0f
                    Text(request.senderName, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                    Text(
                        request.files.joinToString(" · ") { it.name },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = ManropeFamily(),
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        maxLines = 2
                    )
                    if (request.status != "pending") {
                        ExpressiveProgressBar(progress = receivedFraction, style = progressBarStyle)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                formatSpeed(request.speedBytesPerSecond),
                                color = MaterialTheme.colorScheme.primary,
                                fontFamily = JetBrainsMonoFamily(),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                "${formatFileSize(request.receivedBytes)} / ${formatFileSize(request.totalBytes)}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = JetBrainsMonoFamily(),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    if (request != incomingTransfers.last()) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    }
                }
            }
        }
    }

    BouncyCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                SectionLabel("FILES (${selectedFiles.size})")
                OutlinedButton(
                    onClick = onPickFiles,
                    enabled = !sending,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) { Text("+ Add files", fontSize = 12.sp) }
            }
            if (selectedFiles.isEmpty()) {
                Text(
                    "No files selected. Add files here, or use Android's Share menu and choose LoBBY.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
            } else {
                FilePreviewStack(files = selectedFiles)
                selectedFiles.forEachIndexed { index, item ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(item.name, color = MaterialTheme.colorScheme.onSurface, fontFamily = ManropeFamily(), fontWeight = FontWeight.Medium, maxLines = 2)
                            Text(
                                "${formatFileSize(item.size)} · ${item.mimeType}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = JetBrainsMonoFamily(),
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp
                            )
                        }
                        TextButton(enabled = !sending, onClick = { onRemoveFile(index) }) { Text("Remove") }
                    }
                    if (index != selectedFiles.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    }
                }
            }
        }
    }

    AnimatedVisibility(
        visible = transferProgress != null,
        enter = expandVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
        exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut()
    ) {
        transferProgress?.let { progress ->
            val phase = progress.resolvedPhase()
            val fraction = if (progress.error != null) {
                if (progress.totalBytes > 0L) (progress.transferredBytes.toFloat() / progress.totalBytes).coerceIn(0f, 1f) else 0f
            } else if (progress.finished) 1f else if (progress.totalBytes > 0L) (progress.transferredBytes.toFloat() / progress.totalBytes).coerceIn(0f, 1f) else 0f

            val headerAvatarState = when (phase) {
                SendPhase.PREPARING, SendPhase.CONNECTING, SendPhase.PAIRING -> AvatarState.Connecting
                SendPhase.AWAITING_ACCEPTANCE -> AvatarState.Waiting
                SendPhase.SENDING, SendPhase.FINALIZING -> AvatarState.Transferring(fraction)
                SendPhase.COMPLETED -> AvatarState.Done
                SendPhase.DECLINED, SendPhase.FAILED, SendPhase.CANCELLED -> AvatarState.Error
            }

            BouncyCard(containerColor = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        selectedDevice?.let { peer ->
                            DeviceAvatarV2(
                                name = peer.name,
                                trusted = isTrustedDevice(peer),
                                platform = peer.platform,
                                size = 56.dp,
                                state = headerAvatarState
                            )
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            SectionLabel("LIVE TRANSFER")
                            Text(phase.label, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                        }
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)) {
                            Text(
                                "${(fraction * 100).toInt()}%",
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontFamily = JetBrainsMonoFamily(),
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp
                            )
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                formatSpeed(progress.speedBytesPerSecond),
                                color = MaterialTheme.colorScheme.primary,
                                fontFamily = JetBrainsMonoFamily(),
                                fontWeight = FontWeight.Medium,
                                fontSize = 20.sp
                            )
                            Text(
                                "${formatFileSize(progress.transferredBytes)} / ${formatFileSize(progress.totalBytes)}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = JetBrainsMonoFamily(),
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp
                            )
                        }
                        val etaSeconds = progress.etaSeconds
                        val progressError = progress.error
                        val etaLabel = when {
                            progressError != null -> phase.label
                            progress.finished -> "Complete"
                            etaSeconds != null -> "${formatDuration(etaSeconds)} left"
                            progress.transferredBytes <= 0L -> "Starting…"
                            else -> "Estimating…"
                        }
                        Text(
                            etaLabel,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontFamily = JetBrainsMonoFamily(),
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp
                        )
                    }
                    ExpressiveProgressBar(progress = fraction, style = progressBarStyle)
                    val transferError = progress.error
                    if (transferError != null) {
                        Text(transferError, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        val retryTarget = selectedDevice
                        if (!sending && retryTarget != null && selectedFiles.isNotEmpty() && (phase == SendPhase.FAILED || phase == SendPhase.DECLINED)) {
                            OutlinedButton(
                                onClick = {
                                    dropletController?.launch(
                                        sourceKey = "sendButton",
                                        targetKey = "device:${retryTarget.baseUrl}",
                                        seedKey = retryTarget.deviceId ?: retryTarget.name,
                                        mode = animationMode
                                    )
                                    onStartTransfer(retryTarget)
                                },
                                shape = CircleShape,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Retry transfer") }
                        }
                    } else if (progress.currentFile.isNotBlank() && !progress.finished) {
                        Text(
                            "Current file: ${progress.currentFile}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontFamily = ManropeFamily(),
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }
                    progress.fileBytes.forEachIndexed { index, transferred ->
                        val item = selectedFiles.getOrNull(index) ?: return@forEachIndexed
                        val fileTotal = progress.fileTotalBytes.getOrNull(index) ?: item.size
                        val itemFraction = if (fileTotal > 0L) (transferred.toFloat() / fileTotal).coerceIn(0f, 1f) else 1f
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    item.name,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = ManropeFamily(),
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "${(itemFraction * 100).toInt()}% · ${formatFileSize(transferred)} / ${formatFileSize(fileTotal)}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = JetBrainsMonoFamily(),
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 11.sp
                                )
                            }
                            ExpressiveProgressBar(progress = itemFraction, style = progressBarStyle)
                        }
                    }
                }
            }
        }
    }

    BouncyCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionLabel("SEND TO")
            if (nearbyDevices.isEmpty()) {
                Text("Searching for LoBBY devices… Turn on LoBBY on the receiving device.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            } else {
                nearbyDevices.forEach { device ->
                    val isSelected = selectedDevice?.baseUrl == device.baseUrl
                    val isTrusted = isTrustedDevice(device)
                    BouncyCard(
                        onClick = { onSelectDevice(device) },
                        enabled = !sending,
                        selected = isSelected,
                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surfaceContainer,
                        cornerRadius = 18.dp,
                        border = null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            DeviceAvatarV2(
                                name = device.name,
                                trusted = isTrusted,
                                platform = device.platform,
                                size = 44.dp,
                                state = if (isSelected) AvatarState.Selected else AvatarState.Idle,
                                modifier = Modifier.lobbyAnchor("device:${device.baseUrl}")
                            )
                            Column(Modifier.weight(1f)) {
                                Text(device.name.removePrefix("LoBBY-"), color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${device.host}:${device.port}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = JetBrainsMonoFamily(),
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 11.sp
                                )
                                Text(
                                    if (isTrusted) "Paired · Trusted" else "Not paired yet",
                                    color = if (isTrusted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 10.sp
                                )
                            }
                            Text(if (isSelected) "Selected ✓" else "Select", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
            val selectedPeer = selectedDevice
            val selectedPeerTrusted = selectedPeer?.let(isTrustedDevice) == true
            if (selectedPeer != null && !selectedPeerTrusted) {
                OutlinedButton(
                    enabled = !pairingInProgress && !sending,
                    onClick = { onPairDevice(selectedPeer) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = CircleShape
                ) { Text(if (pairingInProgress) "Pairing…" else "Pair this device (optional)") }
                Text(
                    "Pairing saves this device as trusted for future automatic acceptance. You can send without pairing.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp
                )
            }
            Button(
                enabled = !sending && selectedFiles.isNotEmpty() && selectedPeer != null,
                onClick = {
                    selectedPeer?.let { target ->
                        dropletController?.launch(
                            sourceKey = "sendButton",
                            targetKey = "device:${target.baseUrl}",
                            seedKey = target.deviceId ?: target.name,
                            mode = animationMode
                        )
                        onStartTransfer(target)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .lobbyAnchor("sendButton"),
                shape = CircleShape,
                contentPadding = PaddingValues(vertical = 14.dp)
            ) { Text(if (sending) "Sending…" else "Send ${selectedFiles.size} file(s)", fontWeight = FontWeight.SemiBold) }
            if (sending) {
                OutlinedButton(
                    onClick = {
                        dropletController?.cancel()
                        onCancelTransfer()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = CircleShape
                ) {
                    Text("Cancel transfer")
                }
            }
            if (transferStatus.isNotBlank()) {
                Text(transferStatus, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }
            selectedDevice?.let { target ->
                OutlinedButton(
                    enabled = !sending,
                    onClick = { onOpenDeviceInBrowser(target) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = CircleShape
                ) { Text("Open this device in browser instead") }
            }
            Text(
                "Both devices must be on the same local network. Native transfers use signed device identity, receiver approval and parallel HTTP chunk uploads. Browser sharing remains available separately.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp
            )
        }
    }

    SettingsAccordion(
        title = "Received & transfer history",
        subtitle = if (historyEntries.isEmpty()) "No received files yet" else "${historyEntries.size} transfer(s) · Tap to view, open, share or delete",
        expanded = historyExpandedInSend,
        onToggle = onToggleHistory
    ) {
        if (historyEntries.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Completed files are saved in your shared folder.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = onClearHistory) {
                    Icon(PhosphorIcons.Bold.Trash, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Clear all", fontSize = 12.sp)
                }
            }
            historyEntries.forEach { entry ->
                val thumbIcon = when {
                    entry.mimeType.startsWith("audio/") || entry.name.endsWith(".mp3", true) || entry.name.endsWith(".flac", true) || entry.name.endsWith(".wav", true) -> PhosphorIcons.Bold.MusicNote
                    entry.mimeType.startsWith("image/") -> PhosphorIcons.Bold.Image
                    entry.mimeType.startsWith("video/") -> PhosphorIcons.Bold.VideoCamera
                    else -> PhosphorIcons.Bold.File
                }
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth().clickable { onSelectHistoryEntry(entry) }
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                Modifier
                                    .size(38.dp)
                                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f), RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(thumbIcon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(entry.name, color = MaterialTheme.colorScheme.onSurface, fontFamily = ManropeFamily(), fontWeight = FontWeight.Medium, fontSize = 14.sp, maxLines = 2)
                                Text(
                                    "${entry.sender} · ${formatFileSize(entry.size)}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = JetBrainsMonoFamily(),
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${entry.status.uppercase()} · ${formatTimestamp(entry.timestamp)}",
                                color = if (entry.status == "completed") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 10.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (entry.status == "completed" && entry.uri.isNotBlank()) {
                                    Button(
                                        onClick = { onOpenHistoryEntry(entry, false) },
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) { Text("Open", fontSize = 11.sp) }
                                    OutlinedButton(
                                        onClick = { onOpenHistoryEntry(entry, true) },
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) { Text("Share", fontSize = 11.sp) }
                                }
                                OutlinedButton(
                                    onClick = { onDeleteHistoryEntry(entry) },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                ) { Text("Delete", fontSize = 11.sp) }
                            }
                        }
                    }
                }
            }
        } else {
            Text("No transfers yet. Accepted and completed transfers will appear here.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
    }
}
