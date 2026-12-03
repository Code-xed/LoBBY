package app.localbridge.shared.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.SettingsRow
import app.localbridge.shared.components.TonalIconChip
import app.localbridge.shared.components.deviceSigilPrimaryColor
import app.localbridge.shared.design.LocalAnimationMode
import app.localbridge.shared.design.LocalLobbyThemeSpec
import app.localbridge.shared.design.lobbyGlassSurface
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
import com.adamglin.phosphoricons.bold.Power
import com.adamglin.phosphoricons.bold.Trash
import com.adamglin.phosphoricons.bold.VideoCamera
import com.adamglin.phosphoricons.bold.X

/**
 * Revamped Transfers tab (S3 / S5) aligned with the expressive [LobbySection] and
 * [LobbyGroupItem] visual system, [FilePreviewStack], [DeviceAvatarV2], and [DropletLayer].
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
    onDeleteHistoryEntry: (TransferHistoryEntry) -> Unit,
    transferAccentColor: Color? = null,
    transferPaused: Boolean = false,
    onPauseTransfer: () -> Unit = {},
    onResumeTransfer: () -> Unit = {},
    onUseWebdavFallback: () -> Unit = {},
    running: Boolean = true,
    onToggleServer: () -> Unit = {},
    onClearFiles: () -> Unit = {}
) {
    val dropletController = LocalDropletController.current
    val animationMode = LocalAnimationMode.current
    val feedback = LocalFeedback.current
    val spec = LocalLobbyThemeSpec.current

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

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .lobbyReveal(0, key = "sendHeader"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("Transfers", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
            Text("Pick your files and choose someone nearby to send them to.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        Spacer(Modifier.width(10.dp))
        val powerBg = if (running) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primary
        val powerFg = if (running) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimary
        Surface(
            modifier = Modifier
                .lobbyPressable(shape = CircleShape) {
                    feedback.playHaptic(HapticEvent.MEDIUM)
                    onToggleServer()
                }
                .let {
                    if (spec.isGlass) it.lobbyGlassSurface(CircleShape, spec, powerBg, fillAlpha = 0.84f) else it
                },
            shape = CircleShape,
            color = if (spec.isGlass) Color.Transparent else powerBg,
            contentColor = powerFg
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (running) {
                    Box(
                        Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiary)
                    )
                } else {
                    Icon(PhosphorIcons.Bold.Power, contentDescription = null, tint = powerFg, modifier = Modifier.size(14.dp))
                }
                Text(
                    text = if (running) "Live · Off" else "Turn on",
                    color = powerFg,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }

    AnimatedVisibility(visible = !running) {
        val bannerShape = RoundedCornerShape(spec.cardRadiusDp.dp)
        val bannerBg = MaterialTheme.colorScheme.primaryContainer
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .let {
                    if (spec.isGlass) it.lobbyGlassSurface(bannerShape, spec, bannerBg, fillAlpha = spec.elevatedFillAlpha) else it
                },
            shape = bannerShape,
            color = if (spec.isGlass) Color.Transparent else bannerBg,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TonalIconChip(
                    icon = PhosphorIcons.Bold.Power,
                    accent = MaterialTheme.colorScheme.primary,
                    sizeDp = 42
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        "LoBBY is turned off",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        "Turn it on to find nearby phones and start sending.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.lobbyPressable(shape = CircleShape) {
                        feedback.playHaptic(HapticEvent.MEDIUM)
                        onToggleServer()
                    }
                ) {
                    Text(
                        text = "Turn on",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }

    AnimatedVisibility(visible = incomingTransfers.isNotEmpty()) {
        LobbySection(title = "Incoming transfers", accent = MaterialTheme.colorScheme.tertiary) {
            incomingTransfers.forEachIndexed { index, request ->
                LobbyGroupItem(index = index, count = incomingTransfers.size) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val senderColor = deviceSigilPrimaryColor(request.senderName)
                        val receivedFraction =
                            if (request.totalBytes > 0L) (request.receivedBytes.toFloat() / request.totalBytes).coerceIn(0f, 1f) else 0f
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            DeviceAvatarV2(
                                name = request.senderName,
                                trusted = true,
                                size = 44.dp,
                                state = if (request.status == "pending") AvatarState.Waiting else AvatarState.Transferring(receivedFraction),
                                showIncomingRipple = request.status == "pending",
                                ringColorOverride = senderColor
                            )
                            Column(Modifier.weight(1f)) {
                                Text(request.senderName, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                                Text(
                                    request.files.joinToString(" · ") { it.name },
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = ManropeFamily(),
                                    fontSize = 12.sp,
                                    maxLines = 2
                                )
                            }
                        }
                        if (request.status != "pending") {
                            ExpressiveProgressBar(progress = receivedFraction, style = progressBarStyle, colorOverride = senderColor)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    formatSpeed(request.speedBytesPerSecond),
                                    color = senderColor,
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
                    }
                }
            }
        }
    }

    // Polished file queue section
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
                            "Choose files to send",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Photos, videos, documents — or share straight to LoBBY from any app.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(2.dp))
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.lobbyPressable(shape = CircleShape, enabled = !sending) {
                                feedback.selection()
                                onPickFiles()
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(PhosphorIcons.Bold.Plus, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(15.dp))
                                Text("Select files", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
                            }
                        }
                    }
                }
            }
        } else {
            val fileRowsCount = selectedFiles.size + 1
            LobbySection(title = "Files to send", accent = MaterialTheme.colorScheme.primary) {
                LobbyGroupItem(index = 0, count = fileRowsCount) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        FilePreviewStack(files = selectedFiles)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "${selectedFiles.size} ${if (selectedFiles.size == 1) "file" else "files"} ready",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                "Total ${formatFileSize(totalQueuedBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = JetBrainsMonoFamily(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (!sending && selectedFiles.size > 1) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.lobbyPressable(shape = CircleShape) {
                                        feedback.playHaptic(HapticEvent.LIGHT)
                                        onClearFiles()
                                    }
                                ) {
                                    Text(
                                        "Clear",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                                    )
                                }
                            }
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.lobbyPressable(shape = CircleShape, enabled = !sending) {
                                    feedback.selection()
                                    onPickFiles()
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(PhosphorIcons.Bold.Plus, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(13.dp))
                                    Text("Add", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                }
                            }
                        }
                    }
                }
                selectedFiles.forEachIndexed { index, item ->
                    LobbyGroupItem(index = index + 1, count = fileRowsCount) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TonalIconChip(
                                icon = sendMimeIcon(item.mimeType, item.name),
                                accent = sendMimeAccent(item.mimeType, item.name),
                                sizeDp = 42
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
            }
        }
    }

    // Live outgoing transfer section
    AnimatedVisibility(visible = transferProgress != null) {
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

            LobbySection(title = "Live transfer", accent = MaterialTheme.colorScheme.primary) {
                LobbyGroupItem(index = 0, count = if (progress.fileBytes.isEmpty()) 1 else 2) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            selectedDevice?.let { peer ->
                                DeviceAvatarV2(
                                    name = peer.name,
                                    trusted = isTrustedDevice(peer),
                                    platform = peer.platform,
                                    size = 56.dp,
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
                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)) {
                                Text(
                                    "${(fraction * 100).toInt()}%",
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontFamily = JetBrainsMonoFamily(),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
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
                            val progressError = progress.error
                            val etaLabel = when {
                                progressError != null -> phase.label
                                progress.finished -> "Complete"
                                etaSeconds != null -> "${formatDuration(etaSeconds)} left"
                                progress.transferredBytes <= 0L -> "Starting…"
                                else -> "Estimating…"
                            }
                            Text(etaLabel, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = JetBrainsMonoFamily(), fontSize = 12.sp)
                        }
                        ExpressiveProgressBar(progress = fraction, style = progressBarStyle, colorOverride = transferAccentColor)
                        val transferError = progress.error
                        if (transferError != null) {
                            Text(transferError, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            val retryTarget = selectedDevice
                            if (!sending && retryTarget != null && selectedFiles.isNotEmpty() && (phase == SendPhase.FAILED || phase == SendPhase.DECLINED)) {
                                OutlinedButton(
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
                                    shape = CircleShape,
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Retry transfer") }
                            }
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
                                OutlinedButton(
                                    onClick = {
                                        feedback.selection()
                                        if (transferPaused) onResumeTransfer() else onPauseTransfer()
                                    },
                                    shape = CircleShape,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (transferPaused) "Resume" else "Pause")
                                }
                                OutlinedButton(
                                    onClick = {
                                        feedback.playHaptic(HapticEvent.WARNING)
                                        onCancelTransfer()
                                    },
                                    shape = CircleShape,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Cancel")
                                }
                            }
                        }
                    }
                }
                if (progress.fileBytes.isNotEmpty()) {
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
    }

    // Recipient selection & primary Send button
    Box(Modifier.lobbyReveal(2, key = "sendTo")) {
        val selectedPeer = selectedDevice
        val selectedPeerTrusted = selectedPeer?.let(isTrustedDevice) == true
        val listCount = if (nearbyDevices.isEmpty()) 1 else nearbyDevices.size
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LobbySection(title = "Send to", accent = MaterialTheme.colorScheme.primary) {
                if (nearbyDevices.isEmpty()) {
                    LobbyGroupItem(index = 0, count = 1) {
                        Text(
                            if (running) {
                                "Looking for nearby devices… Make sure LoBBY is turned on on their phone too."
                            } else {
                                "LoBBY is turned off. Turn it on above to find nearby devices."
                            },
                            modifier = Modifier.padding(16.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                    }
                } else {
                    nearbyDevices.forEachIndexed { index, device ->
                        val isSelected = selectedDevice?.baseUrl == device.baseUrl
                        val isTrusted = isTrustedDevice(device)
                        LobbyGroupItem(
                            index = index,
                            count = listCount,
                            selected = isSelected,
                            enabled = !sending,
                            onClick = {
                                feedback.playSound(SoundEvent.DEVICE_SELECT)
                                onSelectDevice(device)
                            }
                        ) {
                            Row(
                                Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                DeviceAvatarV2(
                                    name = device.name,
                                    trusted = isTrusted,
                                    platform = device.platform,
                                    size = 46.dp,
                                    state = if (isSelected) AvatarState.Selected else AvatarState.Idle,
                                    modifier = Modifier.lobbyAnchor("device:${device.baseUrl}")
                                )
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(device.name.removePrefix("LoBBY-"), color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${device.platform.label} · ${device.host}:${device.port}",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontFamily = JetBrainsMonoFamily(),
                                        fontSize = 11.sp
                                    )
                                    Text(
                                        if (isTrusted) "Paired · Trusted" else "Not paired yet",
                                        color = if (isTrusted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 10.sp
                                    )
                                }
                                Text(
                                    if (isSelected) "Selected ✓" else "Select",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            }

            if (selectedPeer != null && !selectedPeerTrusted) {
                OutlinedButton(
                    enabled = !pairingInProgress && !sending,
                    onClick = { feedback.selection(); onPairDevice(selectedPeer) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = CircleShape
                ) { Text(if (pairingInProgress) "Pairing…" else "Pair this device (optional)") }
            }

            LobbyPrimaryButton(
                text = when {
                    sending -> "Sending…"
                    selectedFiles.isEmpty() -> "Choose files to send"
                    selectedPeer == null -> "Pick a device above"
                    else -> "Send ${selectedFiles.size} ${if (selectedFiles.size == 1) "file" else "files"}"
                },
                icon = PhosphorIcons.Bold.PaperPlaneTilt,
                loading = sending,
                enabled = !sending && selectedFiles.isNotEmpty() && selectedPeer != null,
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

            if (sending) {
                OutlinedButton(
                    onClick = {
                        dropletController?.cancel()
                        onCancelTransfer()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = CircleShape
                ) { Text("Cancel transfer") }
            }

            if (transferStatus.isNotBlank()) {
                Text(transferStatus, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }

            OutlinedButton(
                onClick = {
                    feedback.selection()
                    onUseWebdavFallback()
                },
                modifier = Modifier.fillMaxWidth(),
                shape = CircleShape
            ) {
                Text("Having problems transferring? Use WebDAV mode instead", fontSize = 12.sp)
            }

            selectedDevice?.let { target ->
                LobbySection {
                    LobbyGroupItem(index = 0, count = 1) {
                        SettingsRow(
                            title = "Open this device in browser instead",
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

    // Transfer history accordion
    Box(Modifier.lobbyReveal(3, key = "sendHistory")) {
        SettingsAccordion(
            title = "Received & transfer history",
            subtitle = if (historyEntries.isEmpty()) "No transfers yet" else "${historyEntries.size} transfer(s) · Tap to view, open, share or delete",
            expanded = historyExpandedInSend,
            onToggle = onToggleHistory
        ) {
            if (historyEntries.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Completed files are saved in your shared folder.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { feedback.playHaptic(HapticEvent.WARNING); onClearHistory() }) {
                        Icon(PhosphorIcons.Bold.Trash, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clear all", fontSize = 12.sp)
                    }
                }
                LobbySection {
                    historyEntries.forEachIndexed { index, entry ->
                        LobbyGroupItem(
                            index = index,
                            count = historyEntries.size,
                            onClick = { onSelectHistoryEntry(entry) }
                        ) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    TonalIconChip(
                                        icon = sendMimeIcon(entry.mimeType, entry.name),
                                        accent = MaterialTheme.colorScheme.primary,
                                        sizeDp = 38
                                    )
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(entry.name, color = MaterialTheme.colorScheme.onSurface, fontFamily = ManropeFamily(), fontWeight = FontWeight.Medium, fontSize = 14.sp, maxLines = 2)
                                        Text(
                                            "${entry.sender} · ${formatFileSize(entry.size)}",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontFamily = JetBrainsMonoFamily(),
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
                                                onClick = { feedback.selection(); onOpenHistoryEntry(entry, false) },
                                                shape = CircleShape,
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                            ) { Text("Open", fontSize = 11.sp) }
                                            OutlinedButton(
                                                onClick = { feedback.selection(); onOpenHistoryEntry(entry, true) },
                                                shape = CircleShape,
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                            ) { Text("Share", fontSize = 11.sp) }
                                        }
                                        OutlinedButton(
                                            onClick = { feedback.playHaptic(HapticEvent.WARNING); onDeleteHistoryEntry(entry) },
                                            shape = CircleShape,
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                        ) { Text("Delete", fontSize = 11.sp) }
                                    }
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
}

private fun sendMimeIcon(mimeType: String, name: String) = when {
    mimeType.startsWith("audio/") || name.endsWith(".mp3", true) || name.endsWith(".flac", true) || name.endsWith(".wav", true) -> PhosphorIcons.Bold.MusicNote
    mimeType.startsWith("image/") -> PhosphorIcons.Bold.Image
    mimeType.startsWith("video/") -> PhosphorIcons.Bold.VideoCamera
    else -> PhosphorIcons.Bold.File
}

@Composable
private fun sendMimeAccent(mimeType: String, name: String): Color = when {
    mimeType.startsWith("image/") -> MaterialTheme.colorScheme.secondary
    mimeType.startsWith("video/") -> MaterialTheme.colorScheme.tertiary
    mimeType.startsWith("audio/") || name.endsWith(".mp3", true) || name.endsWith(".flac", true) || name.endsWith(".wav", true) -> Color(0xFFFFB74D)
    else -> MaterialTheme.colorScheme.primary
}

private fun friendlyFileKind(mimeType: String, name: String): String = when {
    mimeType.startsWith("image/") -> "Photo"
    mimeType.startsWith("video/") -> "Video"
    mimeType.startsWith("audio/") || name.endsWith(".mp3", true) || name.endsWith(".flac", true) || name.endsWith(".wav", true) -> "Audio"
    mimeType == "application/pdf" || name.endsWith(".pdf", true) -> "PDF"
    name.endsWith(".zip", true) || name.endsWith(".rar", true) || name.endsWith(".7z", true) || name.endsWith(".tar", true) -> "Archive"
    name.endsWith(".apk", true) -> "Android app"
    mimeType.startsWith("text/") || name.endsWith(".txt", true) || name.endsWith(".md", true) -> "Text"
    else -> "File"
}
