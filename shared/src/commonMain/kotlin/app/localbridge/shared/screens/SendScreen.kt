package app.localbridge.shared.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.IncomingTransferInfo
import app.localbridge.shared.ProgressBarStyle
import app.localbridge.shared.ResumableSendUi
import app.localbridge.shared.SendPhase
import app.localbridge.shared.TransferHistoryEntry
import app.localbridge.shared.TransferProgress
import app.localbridge.shared.formatFileSize
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.TonalIconChip
import app.localbridge.shared.design.LocalLobbyThemeSpec
import app.localbridge.shared.design.lobbyGlassSurface
import app.localbridge.shared.design.lobbyReveal
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
import app.localbridge.shared.feedback.SoundEvent
import app.localbridge.shared.receive.IncomingTransferCard
import app.localbridge.shared.send.LocalDropletController
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Power

/**
 * Revamped Transfers tab (S3 / S5) aligned with the expressive [LobbySection] and
 * [LobbyGroupItem] visual system, [FilePreviewStack], [DeviceAvatarV2], and [DropletLayer].
 */
@Composable
fun SendScreen(
    incomingTransfers: List<IncomingTransferInfo>,
    selectedFiles: List<QueuedSendFileUi>,
    sending: Boolean,
    transferProgress: TransferProgress?,
    nearbyDevices: List<DiscoveredDevice>,
    selectedDevice: DiscoveredDevice?,
    isTrustedDevice: (DiscoveredDevice) -> Boolean,
    pairingInProgress: Boolean,
    transferStatus: String,
    progressBarStyle: ProgressBarStyle,
    historyEntries: List<TransferHistoryEntry>,
    onBackHome: () -> Unit,
    onPickFiles: () -> Unit,
    onRemoveFile: (Int) -> Unit,
    onSelectDevice: (DiscoveredDevice) -> Unit,
    onDeselectDevice: () -> Unit = {},
    onPairDevice: (DiscoveredDevice) -> Unit,
    onStartTransfer: (DiscoveredDevice) -> Unit,
    onCancelTransfer: () -> Unit,
    onOpenDeviceInBrowser: (DiscoveredDevice) -> Unit,
    onOpenHistoryEntry: (TransferHistoryEntry, share: Boolean) -> Unit,
    onDeleteHistoryEntry: (TransferHistoryEntry) -> Unit,
    onDecideTransfer: (String, Boolean) -> Unit = { _, _ -> },
    onSetTransferPaused: (String, Boolean) -> Unit = { _, _ -> },
    resumableSends: List<ResumableSendUi> = emptyList(),
    onResumeSend: (String) -> Unit = {},
    onDiscardResumableSend: (String) -> Unit = {},
    onOpenHistory: () -> Unit = {},
    transferAccentColor: Color? = null,
    transferPaused: Boolean = false,
    onPauseTransfer: () -> Unit = {},
    onResumeTransfer: () -> Unit = {},
    onUseWebdavFallback: () -> Unit = {},
    showWebdavFallback: Boolean = true,
    running: Boolean = true,
    onToggleServer: () -> Unit = {},
    onClearFiles: () -> Unit = {},
    onDismissTransfer: () -> Unit = {},
    onOpenQueuedFiles: (() -> Unit)? = null,
    thumbnailLoader: (suspend (QueuedSendFileUi) -> ImageBitmap?)? = null
) {
    val dropletController = LocalDropletController.current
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

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .lobbyReveal(0, key = "sendHeader"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("Transfers", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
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
                        "Turn on to find nearby devices and send files.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    )
                }
                LobbyPrimaryButton(
                    text = "Turn on",
                    compact = true,
                    onClick = {
                        feedback.playHaptic(HapticEvent.MEDIUM)
                        onToggleServer()
                    }
                )
            }
        }
    }

    AnimatedVisibility(visible = incomingTransfers.isNotEmpty()) {
        LobbySection(title = "Incoming transfers", accent = MaterialTheme.colorScheme.tertiary) {
            incomingTransfers.forEachIndexed { index, request ->
                LobbyGroupItem(index = index, count = incomingTransfers.size) {
                    IncomingTransferCard(
                        request = request,
                        progressBarStyle = progressBarStyle,
                        onDecideTransfer = onDecideTransfer,
                        onTogglePause = onSetTransferPaused,
                        onPreviewFile = { file ->
                            historyEntries.firstOrNull { it.name == file.name }?.let { onOpenHistoryEntry(it, false) }
                        },
                        onShareFile = { file ->
                            historyEntries.firstOrNull { it.name == file.name }?.let { onOpenHistoryEntry(it, true) }
                        },
                        onDeleteFile = { file ->
                            historyEntries.firstOrNull { it.name == file.name }?.let { onDeleteHistoryEntry(it) }
                        }
                    )
                }
            }
        }
    }

    AnimatedVisibility(visible = !sending && resumableSends.isNotEmpty()) {
        LobbySection(title = "Interrupted transfers", accent = MaterialTheme.colorScheme.secondary) {
            resumableSends.forEachIndexed { index, item ->
                LobbyGroupItem(index = index, count = resumableSends.size) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "To ${item.receiverName.removePrefix("LoBBY-")}",
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${item.fileCount} file(s) · ${formatFileSize(item.totalBytes)}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                maxLines = 1
                            )
                        }
                        TextButton(onClick = { onDiscardResumableSend(item.transferId) }) {
                            Text("Discard", fontSize = 12.sp)
                        }
                        LobbyPrimaryButton(
                            text = "Resume",
                            compact = true,
                            onClick = { onResumeSend(item.transferId) }
                        )
                    }
                }
            }
        }
    }

    SendQueuedFilesSection(
        selectedFiles = selectedFiles,
        sending = sending,
        onPickFiles = onPickFiles,
        onRemoveFile = onRemoveFile,
        onClearFiles = onClearFiles,
        onOpenQueuedFiles = onOpenQueuedFiles,
        thumbnailLoader = thumbnailLoader
    )

    AnimatedVisibility(visible = transferProgress != null) {
        transferProgress?.let { progress ->
            SendLiveTransferCard(
                progress = progress,
                selectedFiles = selectedFiles,
                selectedDevice = selectedDevice,
                isTrustedDevice = isTrustedDevice,
                sending = sending,
                transferPaused = transferPaused,
                progressBarStyle = progressBarStyle,
                transferAccentColor = transferAccentColor,
                onStartTransfer = onStartTransfer,
                onPauseTransfer = onPauseTransfer,
                onResumeTransfer = onResumeTransfer,
                onCancelTransfer = onCancelTransfer,
                onDismissTransfer = onDismissTransfer
            )
        }
    }

    SendTargetAndActionsSection(
        nearbyDevices = nearbyDevices,
        selectedDevice = selectedDevice,
        selectedFilesCount = selectedFiles.size,
        running = running,
        sending = sending,
        pairingInProgress = pairingInProgress,
        transferStatus = transferStatus,
        isTrustedDevice = isTrustedDevice,
        onPickFiles = onPickFiles,
        onSelectDevice = onSelectDevice,
        onDeselectDevice = onDeselectDevice,
        onPairDevice = onPairDevice,
        onStartTransfer = onStartTransfer,
        onCancelTransfer = onCancelTransfer,
        onUseWebdavFallback = onUseWebdavFallback,
        showWebdavFallback = showWebdavFallback,
        onOpenDeviceInBrowser = onOpenDeviceInBrowser
    )

    SendHistoryLinkSection(
        historyCount = historyEntries.size,
        onOpenHistory = onOpenHistory
    )
}
