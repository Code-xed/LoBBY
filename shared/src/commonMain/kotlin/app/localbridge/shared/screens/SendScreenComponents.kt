package app.localbridge.shared.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.DeviceTransportUi
import app.localbridge.shared.ExpressiveProgressBar
import app.localbridge.shared.JetBrainsMonoFamily
import app.localbridge.shared.ManropeFamily
import app.localbridge.shared.ProgressBarStyle
import app.localbridge.shared.SectionLabel
import app.localbridge.shared.SendPhase
import app.localbridge.shared.TransferProgress
import app.localbridge.shared.cleanDisplayName
import app.localbridge.shared.components.AvatarState
import app.localbridge.shared.components.DeviceAvatarV2
import app.localbridge.shared.components.FilePreviewStack
import app.localbridge.shared.components.LobbyDialog
import app.localbridge.shared.components.LobbyFluidSheet
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbyOutlinedButton
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.SettingsRow
import app.localbridge.shared.components.SheetHeader
import app.localbridge.shared.components.TonalIconChip
import app.localbridge.shared.detailAddress
import app.localbridge.shared.transportUi
import app.localbridge.shared.design.LocalAnimationMode
import app.localbridge.shared.design.lobbyPressable
import app.localbridge.shared.design.lobbyReveal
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
import com.adamglin.phosphoricons.bold.Broadcast
import com.adamglin.phosphoricons.bold.File
import com.adamglin.phosphoricons.bold.FolderOpen
import com.adamglin.phosphoricons.bold.Image
import com.adamglin.phosphoricons.bold.MusicNote
import com.adamglin.phosphoricons.bold.PaperPlaneTilt
import com.adamglin.phosphoricons.bold.Plus
import com.adamglin.phosphoricons.bold.QrCode
import com.adamglin.phosphoricons.bold.Trash
import com.adamglin.phosphoricons.bold.Tray
import com.adamglin.phosphoricons.bold.VideoCamera
import com.adamglin.phosphoricons.bold.X

@Composable
internal fun SendQueuedFilesSection(
    selectedFiles: List<QueuedSendFileUi>,
    sending: Boolean,
    onPickFiles: () -> Unit,
    onRemoveFile: (Int) -> Unit,
    onClearFiles: () -> Unit,
    onOpenQueuedFiles: (() -> Unit)?,
    thumbnailLoader: (suspend (QueuedSendFileUi) -> ImageBitmap?)?
) {
    val feedback = LocalFeedback.current
    val totalQueuedBytes = selectedFiles.sumOf { it.size.coerceAtLeast(0L) }
    Box(Modifier.lobbyReveal(1, key = "sendFiles")) {
        if (selectedFiles.isEmpty()) {
            LobbySection(title = "Files to send", accent = MaterialTheme.colorScheme.primary) {
                LobbyGroupItem(
                    index = 0,
                    count = 1,
                    onClick = if (!sending) {
                        { feedback.selection(); onPickFiles() }
                    } else null
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TonalIconChip(
                            icon = PhosphorIcons.Bold.FolderOpen,
                            accent = MaterialTheme.colorScheme.primary,
                            sizeDp = 50
                        )
                        Text(
                            "Tap to choose files or folders",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Mix files and folders, or share straight from another app",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            var showQueuedFilesSheet by remember { mutableStateOf(false) }
            val openManageSheet = {
                feedback.selection()
                if (onOpenQueuedFiles != null) {
                    onOpenQueuedFiles()
                } else {
                    showQueuedFilesSheet = true
                }
            }
            val hasOverflow = selectedFiles.size > 3
            val displayedFiles = if (hasOverflow) selectedFiles.take(3) else selectedFiles
            val fileRowsCount = 1 + displayedFiles.size + if (hasOverflow) 1 else 0
            LobbySection(title = "Files to send", accent = MaterialTheme.colorScheme.primary) {
                LobbyGroupItem(index = 0, count = fileRowsCount) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            FilePreviewStack(
                                files = selectedFiles,
                                thumbnailLoader = thumbnailLoader,
                                modifier = Modifier.lobbyPressable(
                                    shape = RoundedCornerShape(14.dp),
                                    onClick = openManageSheet
                                )
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    "${selectedFiles.size} ${if (selectedFiles.size == 1) "file" else "files"} ready",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "Total ${formatFileSize(totalQueuedBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = JetBrainsMonoFamily(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!sending && selectedFiles.size > 1) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .weight(1f)
                                        .lobbyPressable(shape = CircleShape) {
                                            feedback.playHaptic(HapticEvent.LIGHT)
                                            onClearFiles()
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(PhosphorIcons.Bold.Trash, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Clear all", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    }
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier
                                    .weight(1f)
                                    .lobbyPressable(shape = CircleShape, enabled = !sending) {
                                        feedback.selection()
                                        onPickFiles()
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(PhosphorIcons.Bold.Plus, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Add more", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1)
                                }
                            }
                        }
                    }
                }
                displayedFiles.forEachIndexed { index, item ->
                    LobbyGroupItem(index = index + 1, count = fileRowsCount) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            QueuedFileThumbnail(
                                item = item,
                                thumbnailLoader = thumbnailLoader,
                                sizeDp = 42,
                                cornerRadiusDp = 12
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    item.name,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontFamily = ManropeFamily(),
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    "${formatFileSize(item.size)} · ${friendlyFileKind(item.mimeType, item.name)}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = JetBrainsMonoFamily(),
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(32.dp)
                                    .lobbyPressable(shape = CircleShape, enabled = !sending) {
                                        feedback.playHaptic(HapticEvent.LIGHT)
                                        onRemoveFile(index)
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = PhosphorIcons.Bold.X,
                                        contentDescription = "Remove ${item.name}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                if (hasOverflow) {
                    LobbyGroupItem(
                        index = fileRowsCount - 1,
                        count = fileRowsCount,
                        onClick = openManageSheet
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Manage ${selectedFiles.size} queued files",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
            if (showQueuedFilesSheet) {
                QueuedFilesPreviewSheet(
                    selectedFiles = selectedFiles,
                    totalBytes = totalQueuedBytes,
                    sending = sending,
                    onRemoveFile = onRemoveFile,
                    onClearFiles = {
                        onClearFiles()
                        showQueuedFilesSheet = false
                    },
                    thumbnailLoader = thumbnailLoader,
                    onDismissRequest = { showQueuedFilesSheet = false }
                )
            }
        }
    }
}

@Composable
internal fun SendLiveTransferCard(
    progress: TransferProgress,
    selectedFiles: List<QueuedSendFileUi>,
    selectedDevice: DiscoveredDevice?,
    isTrustedDevice: (DiscoveredDevice) -> Boolean,
    sending: Boolean,
    transferPaused: Boolean,
    progressBarStyle: ProgressBarStyle,
    transferAccentColor: Color?,
    onStartTransfer: (DiscoveredDevice) -> Unit,
    onPauseTransfer: () -> Unit,
    onResumeTransfer: () -> Unit,
    onCancelTransfer: () -> Unit,
    onDismissTransfer: () -> Unit
) {
    val feedback = LocalFeedback.current
    val dropletController = LocalDropletController.current
    val animationMode = LocalAnimationMode.current
    val phase = progress.resolvedPhase()
    val isComplete = phase == SendPhase.COMPLETED
    val isTerminalFailure = phase == SendPhase.FAILED || phase == SendPhase.DECLINED || phase == SendPhase.CANCELLED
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

    LobbySection(
        title = when {
            isComplete -> "Transfer complete"
            isTerminalFailure -> "Transfer stopped"
            else -> "Live transfer"
        },
        accent = MaterialTheme.colorScheme.primary
    ) {
        LobbyGroupItem(index = 0, count = if (progress.fileBytes.isEmpty() || isComplete) 1 else 2) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    selectedDevice?.let { peer ->
                        DeviceAvatarV2(
                            name = peer.name,
                            trusted = isTrustedDevice(peer),
                            platform = peer.platform,
                            size = 56.dp,
                            avatarId = peer.avatarId,
                            avatarColorId = peer.avatarColorId,
                            state = headerAvatarState,
                            ringColorOverride = transferAccentColor
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(phase.label, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        Text(
                            selectedDevice?.name?.removePrefix("LoBBY-") ?: "Active transfer",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    if (!isTerminalFailure) {
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)) {
                            Text(
                                if (isComplete) "Delivered" else "${(fraction * 100).toInt()}%",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontFamily = JetBrainsMonoFamily(),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
                if (isComplete) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "All files delivered",
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp
                            )
                            Text(
                                "${progress.fileCount.coerceAtLeast(progress.completedFiles)} file(s) · ${formatFileSize(progress.totalBytes)}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = JetBrainsMonoFamily(),
                                fontSize = 12.sp
                            )
                        }
                        Text("Complete", color = MaterialTheme.colorScheme.primary, fontFamily = JetBrainsMonoFamily(), fontSize = 12.sp)
                    }
                } else if (isTerminalFailure) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "${formatFileSize(progress.transferredBytes)} of ${formatFileSize(progress.totalBytes)} sent",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = JetBrainsMonoFamily(),
                                fontSize = 13.sp
                            )
                        }
                        Text(phase.label, color = MaterialTheme.colorScheme.error, fontFamily = JetBrainsMonoFamily(), fontSize = 12.sp)
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                formatSpeed(progress.speedBytesPerSecond),
                                color = MaterialTheme.colorScheme.primary,
                                fontFamily = JetBrainsMonoFamily(),
                                fontWeight = FontWeight.Medium,
                                fontSize = 22.sp
                            )
                            Text(
                                "${formatFileSize(progress.transferredBytes)} / ${formatFileSize(progress.totalBytes)}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = JetBrainsMonoFamily(),
                                fontSize = 12.sp
                            )
                        }
                        val etaSeconds = progress.etaSeconds
                        val etaLabel = when {
                            progress.finished -> "Complete"
                            etaSeconds != null -> "${formatDuration(etaSeconds)} left"
                            progress.transferredBytes <= 0L -> "Starting…"
                            else -> "Estimating…"
                        }
                        Text(etaLabel, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = JetBrainsMonoFamily(), fontSize = 12.sp)
                    }
                }
                ExpressiveProgressBar(progress = fraction, style = progressBarStyle, colorOverride = transferAccentColor)
                val transferError = progress.error
                if (transferError != null) {
                    Text(transferError, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    val retryTarget = selectedDevice
                    val canRetry = !sending && retryTarget != null && selectedFiles.isNotEmpty() &&
                        (phase == SendPhase.FAILED || phase == SendPhase.DECLINED)
                    if (canRetry && retryTarget != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            LobbyOutlinedButton(
                                onClick = {
                                    feedback.selection()
                                    dropletController?.launch(
                                        sourceKey = "sendButton",
                                        targetKey = "device:${retryTarget.baseUrl}",
                                        seedKey = retryTarget.deviceId ?: retryTarget.name,
                                        mode = animationMode
                                    )
                                    onStartTransfer(retryTarget)
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Retry transfer") }
                            LobbyPrimaryButton(
                                text = "Dismiss",
                                onClick = onDismissTransfer,
                                compact = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    } else {
                        LobbyOutlinedButton(
                            onClick = onDismissTransfer,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Dismiss") }
                    }
                } else if (isComplete) {
                    LobbyPrimaryButton(
                        text = "Done",
                        onClick = onDismissTransfer,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (progress.currentFile.isNotBlank() && !progress.finished) {
                    Text(
                        if (transferPaused) "Transfer paused · ${progress.currentFile}" else "Current file: ${progress.currentFile}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = ManropeFamily(),
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
                if (sending && !progress.finished && transferError == null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        LobbyOutlinedButton(
                            onClick = {
                                feedback.selection()
                                if (transferPaused) onResumeTransfer() else onPauseTransfer()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (transferPaused) "Resume" else "Pause")
                        }
                        LobbyOutlinedButton(
                            onClick = {
                                feedback.playHaptic(HapticEvent.WARNING)
                                onCancelTransfer()
                            },
                            destructive = true,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Cancel")
                        }
                    }
                }
            }
        }
        if (progress.fileBytes.isNotEmpty() && !isComplete) {
            LobbyGroupItem(index = 1, count = 2) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel("PER-FILE PROGRESS")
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
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "${(itemFraction * 100).toInt()}% · ${formatFileSize(transferred)} / ${formatFileSize(fileTotal)}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = JetBrainsMonoFamily(),
                                    fontSize = 11.sp
                                )
                            }
                            ExpressiveProgressBar(progress = itemFraction, style = progressBarStyle, colorOverride = transferAccentColor)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SendTargetAndActionsSection(
    nearbyDevices: List<DiscoveredDevice>,
    selectedDevice: DiscoveredDevice?,
    selectedFilesCount: Int,
    running: Boolean,
    sending: Boolean,
    pairingInProgress: Boolean,
    transferStatus: String,
    isTrustedDevice: (DiscoveredDevice) -> Boolean,
    onSelectDevice: (DiscoveredDevice) -> Unit,
    onDeselectDevice: () -> Unit = {},
    onPairDevice: (DiscoveredDevice) -> Unit,
    onStartTransfer: (DiscoveredDevice) -> Unit,
    onCancelTransfer: () -> Unit,
    onUseWebdavFallback: () -> Unit,
    showWebdavFallback: Boolean = true,
    onOpenDeviceInBrowser: (DiscoveredDevice) -> Unit
) {
    val feedback = LocalFeedback.current
    val dropletController = LocalDropletController.current
    val animationMode = LocalAnimationMode.current
    var detailDevice by remember { mutableStateOf<DiscoveredDevice?>(null) }

    Box(Modifier.lobbyReveal(2, key = "sendTo")) {
        val selectedPeer = selectedDevice
        val selectedPeerTrusted = selectedPeer?.let(isTrustedDevice) == true
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LobbySection(title = "Send to", accent = MaterialTheme.colorScheme.primary) {
                if (nearbyDevices.isEmpty()) {
                    LobbyGroupItem(index = 0, count = 1) {
                        Text(
                            if (running) {
                                "Looking for nearby devices…"
                            } else {
                                "Turn on LoBBY to find nearby devices."
                            },
                            modifier = Modifier.padding(16.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    LobbyGroupItem(index = 0, count = 1) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Tap to select · Long-press for details",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                modifier = Modifier.padding(horizontal = 2.dp)
                            )
                            nearbyDevices.chunked(3).forEach { rowDevices ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    rowDevices.forEach { device ->
                                        val transport = device.transportUi()
                                        val isRemoteP2p = transport == DeviceTransportUi.DIRECT_P2P
                                        val isSelected = selectedDevice != null &&
                                            selectedDevice.host == device.host &&
                                            selectedDevice.port == device.port &&
                                            selectedDevice.deviceId == device.deviceId
                                        val isTrusted = isRemoteP2p || isTrustedDevice(device)
                                        SendDeviceGridCell(
                                            device = device,
                                            transport = transport,
                                            selected = isSelected,
                                            trusted = isTrusted,
                                            enabled = !sending,
                                            modifier = Modifier.weight(1f),
                                            onClick = {
                                                feedback.playSound(SoundEvent.DEVICE_SELECT)
                                                if (isSelected) onDeselectDevice() else onSelectDevice(device)
                                            },
                                            onLongClick = {
                                                feedback.playHaptic(HapticEvent.LIGHT)
                                                detailDevice = device
                                            }
                                        )
                                    }
                                    repeat(3 - rowDevices.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (selectedPeer != null && !selectedPeerTrusted) {
                LobbyOutlinedButton(
                    enabled = !pairingInProgress && !sending,
                    onClick = { feedback.selection(); onPairDevice(selectedPeer) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (pairingInProgress) "Pairing…" else "Pair this device (optional)") }
            }

            if (selectedFilesCount > 0) {
                LobbyPrimaryButton(
                    text = when {
                        sending -> "Sending…"
                        selectedPeer == null -> "Pick a device above"
                        else -> "Send $selectedFilesCount ${if (selectedFilesCount == 1) "file" else "files"}"
                    },
                    icon = PhosphorIcons.Bold.PaperPlaneTilt,
                    loading = sending,
                    enabled = !sending && selectedPeer != null,
                    onClick = {
                        selectedPeer?.let { target ->
                            feedback.playHaptic(HapticEvent.MEDIUM)
                            dropletController?.launch(
                                sourceKey = "sendButton",
                                targetKey = "device:${target.baseUrl}",
                                seedKey = target.deviceId ?: target.name,
                                mode = animationMode
                            )
                            onStartTransfer(target)
                        }
                    },
                    modifier = Modifier.lobbyAnchor("sendButton")
                )
            }

            if (sending) {
                LobbyOutlinedButton(
                    onClick = {
                        dropletController?.cancel()
                        onCancelTransfer()
                    },
                    destructive = true,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Cancel transfer") }
            }

            val showTransferStatus = transferStatus.isNotBlank() &&
                (selectedFilesCount > 0 || sending || !transferStatus.contains("ready", ignoreCase = true))
            if (showTransferStatus) {
                Text(transferStatus, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }

            val selectedIsHttpPeer = selectedDevice != null &&
                !selectedDevice.host.startsWith("remotep2p://") &&
                !selectedDevice.host.startsWith("p2p://")
            if (showWebdavFallback) {
                val browserRowCount = if (selectedIsHttpPeer) 2 else 1
                LobbySection(title = "Browser & WebDAV", accent = MaterialTheme.colorScheme.secondary) {
                    LobbyGroupItem(index = 0, count = browserRowCount) {
                        SettingsRow(
                            title = "WebDAV & QR fallback",
                            subtitle = "Share with any device via browser",
                            icon = PhosphorIcons.Bold.QrCode,
                            accent = MaterialTheme.colorScheme.secondary,
                            onClick = if (!sending) {
                                {
                                    feedback.selection()
                                    onUseWebdavFallback()
                                }
                            } else null
                        )
                    }
                    if (selectedIsHttpPeer) {
                        selectedDevice?.let { target ->
                            LobbyGroupItem(index = 1, count = browserRowCount) {
                                SettingsRow(
                                    title = "Open ${target.name.removePrefix("LoBBY-")} in browser",
                                    subtitle = target.baseUrl,
                                    icon = PhosphorIcons.Bold.Broadcast,
                                    accent = MaterialTheme.colorScheme.secondary,
                                    onClick = if (!sending) {
                                        { onOpenDeviceInBrowser(target) }
                                    } else null
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    detailDevice?.let { device ->
        val transport = device.transportUi()
        val isTrusted = transport == DeviceTransportUi.DIRECT_P2P || isTrustedDevice(device)
        val isSelected = selectedDevice != null &&
            selectedDevice.host == device.host &&
            selectedDevice.port == device.port &&
            selectedDevice.deviceId == device.deviceId
        SendDeviceDetailsDialog(
            device = device,
            transport = transport,
            trusted = isTrusted,
            selected = isSelected,
            onDismissRequest = { detailDevice = null }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SendDeviceGridCell(
    device: DiscoveredDevice,
    transport: DeviceTransportUi,
    selected: Boolean,
    trusted: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cellShape = RoundedCornerShape(16.dp)
    val cellBg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        label = "sendDeviceCellBg"
    )
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    }
    val tagContainer = when (transport) {
        DeviceTransportUi.DIRECT_P2P -> MaterialTheme.colorScheme.tertiaryContainer
        DeviceTransportUi.WIFI_DIRECT -> MaterialTheme.colorScheme.secondaryContainer
        DeviceTransportUi.LAN -> MaterialTheme.colorScheme.surfaceContainerLow
    }
    val tagContent = when (transport) {
        DeviceTransportUi.DIRECT_P2P -> MaterialTheme.colorScheme.onTertiaryContainer
        DeviceTransportUi.WIFI_DIRECT -> MaterialTheme.colorScheme.onSecondaryContainer
        DeviceTransportUi.LAN -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = cellShape,
        color = cellBg,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = modifier
            .clip(cellShape)
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            DeviceAvatarV2(
                name = device.name,
                trusted = trusted,
                platform = device.platform,
                size = 52.dp,
                avatarId = device.avatarId,
                avatarColorId = device.avatarColorId,
                state = if (selected) AvatarState.Selected else AvatarState.Idle,
                modifier = Modifier.lobbyAnchor("device:${device.baseUrl}")
            )
            Text(
                text = device.cleanDisplayName(),
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Surface(
                shape = CircleShape,
                color = tagContainer
            ) {
                Text(
                    text = transport.badge,
                    color = tagContent,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun SendDeviceDetailsDialog(
    device: DiscoveredDevice,
    transport: DeviceTransportUi,
    trusted: Boolean,
    selected: Boolean,
    onDismissRequest: () -> Unit
) {
    LobbyDialog(
        onDismissRequest = onDismissRequest,
        title = {
            Text(
                text = device.cleanDisplayName(),
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SendDeviceDetailRow(label = "Platform", value = device.platform.label)
                SendDeviceDetailRow(
                    label = "Transport",
                    value = "${transport.title} · ${transport.detail}"
                )
                SendDeviceDetailRow(
                    label = "Pairing",
                    value = if (trusted) "Paired · Encrypted" else "Not paired yet"
                )
                SendDeviceDetailRow(
                    label = "Selection",
                    value = if (selected) "Selected to send" else "Not selected"
                )
                SendDeviceDetailRow(
                    label = when (transport) {
                        DeviceTransportUi.DIRECT_P2P -> "Peer ID"
                        DeviceTransportUi.WIFI_DIRECT -> "Wi-Fi Direct address"
                        DeviceTransportUi.LAN -> "Local address"
                    },
                    value = device.detailAddress(),
                    monospace = true
                )
                val deviceId = device.deviceId?.trim().orEmpty()
                val peerId = if (transport == DeviceTransportUi.DIRECT_P2P) {
                    device.host.removePrefix("remotep2p://")
                } else {
                    ""
                }
                if (deviceId.isNotBlank() && deviceId != peerId) {
                    SendDeviceDetailRow(label = "Device ID", value = deviceId, monospace = true)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismissRequest) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun SendDeviceDetailRow(
    label: String,
    value: String,
    monospace: Boolean = false
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = value,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = if (monospace) 11.sp else 13.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = if (monospace) JetBrainsMonoFamily() else null
        )
    }
}

@Composable
internal fun SendHistoryLinkSection(
    historyCount: Int,
    onOpenHistory: () -> Unit
) {
    val feedback = LocalFeedback.current
    Box(Modifier.lobbyReveal(3, key = "sendHistory")) {
        LobbySection {
            LobbyGroupItem(index = 0, count = 1) {
                SettingsRow(
                    title = "Transfer history",
                    subtitle = if (historyCount == 0) "No transfers yet" else "$historyCount recorded transfer(s)",
                    icon = PhosphorIcons.Bold.Tray,
                    accent = MaterialTheme.colorScheme.primary,
                    onClick = {
                        feedback.selection()
                        onOpenHistory()
                    }
                )
            }
        }
    }
}

internal fun sendMimeIcon(mimeType: String, name: String) = when {
    mimeType.startsWith("audio/") || name.endsWith(".mp3", true) || name.endsWith(".flac", true) || name.endsWith(".wav", true) -> PhosphorIcons.Bold.MusicNote
    mimeType.startsWith("image/") -> PhosphorIcons.Bold.Image
    mimeType.startsWith("video/") -> PhosphorIcons.Bold.VideoCamera
    else -> PhosphorIcons.Bold.File
}

@Composable
internal fun sendMimeAccent(mimeType: String, name: String): Color = when {
    mimeType.startsWith("image/") -> MaterialTheme.colorScheme.secondary
    mimeType.startsWith("video/") -> MaterialTheme.colorScheme.tertiary
    mimeType.startsWith("audio/") || name.endsWith(".mp3", true) || name.endsWith(".flac", true) || name.endsWith(".wav", true) -> Color(0xFFFFB74D)
    else -> MaterialTheme.colorScheme.primary
}

internal fun friendlyFileKind(mimeType: String, name: String): String = when {
    mimeType.startsWith("image/") -> "Photo"
    mimeType.startsWith("video/") -> "Video"
    mimeType.startsWith("audio/") || name.endsWith(".mp3", true) || name.endsWith(".flac", true) || name.endsWith(".wav", true) -> "Audio"
    mimeType == "application/pdf" || name.endsWith(".pdf", true) -> "PDF"
    name.endsWith(".zip", true) || name.endsWith(".rar", true) || name.endsWith(".7z", true) || name.endsWith(".tar", true) -> "Archive"
    name.endsWith(".apk", true) -> "Android app"
    mimeType.startsWith("text/") || name.endsWith(".txt", true) || name.endsWith(".md", true) -> "Text"
    else -> "File"
}

@Composable
private fun QueuedFileThumbnail(
    item: QueuedSendFileUi,
    thumbnailLoader: (suspend (QueuedSendFileUi) -> ImageBitmap?)?,
    sizeDp: Int,
    cornerRadiusDp: Int
) {
    val thumb by produceState<ImageBitmap?>(initialValue = null, key1 = item.id, key2 = item.name) {
        value = if (thumbnailLoader != null && item.id.isNotBlank()) thumbnailLoader(item) else null
    }
    val bmp = thumb
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = item.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(sizeDp.dp)
                .clip(RoundedCornerShape(cornerRadiusDp.dp))
        )
    } else {
        TonalIconChip(
            icon = sendMimeIcon(item.mimeType, item.name),
            accent = sendMimeAccent(item.mimeType, item.name),
            sizeDp = sizeDp
        )
    }
}

@Composable
fun QueuedFilesPreviewSheet(
    selectedFiles: List<QueuedSendFileUi>,
    totalBytes: Long,
    sending: Boolean,
    onRemoveFile: (Int) -> Unit,
    onClearFiles: () -> Unit,
    thumbnailLoader: (suspend (QueuedSendFileUi) -> ImageBitmap?)? = null,
    onDismissRequest: () -> Unit
) {
    val feedback = LocalFeedback.current

    LobbyFluidSheet(
        onDismissRequest = onDismissRequest,
        fractionHeight = 0.82f,
        dismissThresholdFraction = 0.90f,
        headerContent = {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                SheetHeader(
                    title = "${selectedFiles.size} files queued",
                    subtitle = "Total ${formatFileSize(totalBytes)}",
                    icon = PhosphorIcons.Bold.FolderOpen,
                    accent = MaterialTheme.colorScheme.primary
                )
            }
        }
    ) { closeSheet ->
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(vertical = 4.dp)
            ) {
                itemsIndexed(selectedFiles, key = { index, item -> "${index}_${item.id}_${item.name}" }) { index, item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        QueuedFileThumbnail(
                            item = item,
                            thumbnailLoader = thumbnailLoader,
                            sizeDp = 38,
                            cornerRadiusDp = 10
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = item.name,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontFamily = ManropeFamily(),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${formatFileSize(item.size)} · ${friendlyFileKind(item.mimeType, item.name)}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = JetBrainsMonoFamily(),
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                        }
                        if (!sending) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .size(30.dp)
                                    .lobbyPressable(shape = CircleShape) {
                                        feedback.playHaptic(HapticEvent.LIGHT)
                                        onRemoveFile(index)
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = PhosphorIcons.Bold.X,
                                        contentDescription = "Remove ${item.name}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (!sending && selectedFiles.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LobbyOutlinedButton(
                        onClick = {
                            feedback.playHaptic(HapticEvent.LIGHT)
                            onClearFiles()
                        },
                        destructive = true,
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) {
                        Text("Clear all", fontWeight = FontWeight.SemiBold)
                    }
                    LobbyPrimaryButton(
                        text = "Close",
                        compact = true,
                        modifier = Modifier.weight(1f),
                        onClick = closeSheet
                    )
                }
            }
        }
    }
}
