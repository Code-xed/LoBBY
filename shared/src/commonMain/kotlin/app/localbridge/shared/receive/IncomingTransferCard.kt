package app.localbridge.shared.receive

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.ExpressiveProgressBar
import app.localbridge.shared.JetBrainsMonoFamily
import app.localbridge.shared.ManropeFamily
import app.localbridge.shared.ProgressBarStyle
import app.localbridge.shared.TransferFileInfo
import app.localbridge.shared.components.AvatarState
import app.localbridge.shared.components.DeviceAvatarV2
import app.localbridge.shared.components.LobbyOutlinedButton
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.components.LobbySheet
import app.localbridge.shared.components.SheetHeader
import app.localbridge.shared.components.deviceSigilPrimaryColor
import app.localbridge.shared.feedback.LocalFeedback
import app.localbridge.shared.formatDuration
import app.localbridge.shared.formatFileSize
import app.localbridge.shared.formatSpeed
import app.localbridge.shared.IncomingTransferInfo
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Check
import com.adamglin.phosphoricons.bold.Eye
import com.adamglin.phosphoricons.bold.File
import com.adamglin.phosphoricons.bold.PaperPlaneTilt
import com.adamglin.phosphoricons.bold.Trash

private enum class IncomingFileTab(val label: String) {
    ALL("All"),
    ONGOING("Ongoing"),
    COMPLETED("Completed")
}

/**
 * Compact, visually structured incoming transfer card with overall progress,
 * inner All/Ongoing/Completed tabs, a bounded (~3-4 file) scrollable list,
 * and clickable completed-file actions (preview, share, delete).
 */
@Composable
fun IncomingTransferCard(
    request: IncomingTransferInfo,
    progressBarStyle: ProgressBarStyle,
    modifier: Modifier = Modifier,
    onDecideTransfer: ((id: String, accept: Boolean) -> Unit)? = null,
    onTogglePause: ((id: String, pause: Boolean) -> Unit)? = null,
    onPreviewFile: ((TransferFileInfo) -> Unit)? = null,
    onShareFile: ((TransferFileInfo) -> Unit)? = null,
    onDeleteFile: ((TransferFileInfo) -> Unit)? = null
) {
    val feedback = LocalFeedback.current
    val senderColor = deviceSigilPrimaryColor(request.senderName)
    val receivedFraction = if (request.totalBytes > 0L) {
        (request.receivedBytes.toFloat() / request.totalBytes).coerceIn(0f, 1f)
    } else 0f

    val isPaused = request.status == "paused"
    val avatarState = when (request.status) {
        "pending", "paused" -> AvatarState.Waiting
        "completed" -> AvatarState.Done
        "failed", "declined" -> AvatarState.Error
        else -> AvatarState.Transferring(receivedFraction)
    }

    var selectedTab by remember(request.id) { mutableStateOf(IncomingFileTab.ALL) }
    var actionFile by remember { mutableStateOf<TransferFileInfo?>(null) }

    val fileEntries = remember(request.files, request.fileReceivedBytes, request.status) {
        request.files.mapIndexed { idx, file ->
            val rec = request.fileReceivedBytes.getOrNull(idx) ?: 0L
            val frac = when {
                request.status == "completed" -> 1f
                file.size > 0L -> (rec.toFloat() / file.size).coerceIn(0f, 1f)
                request.status == "receiving" -> 0f
                else -> 1f
            }
            val done = request.status == "completed" || (file.size > 0L && rec >= file.size)
            Triple(file, frac, done)
        }
    }
    val completedCount = fileEntries.count { it.third }
    val ongoingCount = fileEntries.size - completedCount

    val filteredEntries = when (selectedTab) {
        IncomingFileTab.ALL -> fileEntries
        IncomingFileTab.ONGOING -> fileEntries.filter { !it.third }
        IncomingFileTab.COMPLETED -> fileEntries.filter { it.third }
    }

    Column(
        modifier = modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header: Avatar + Sender + Compact Stats / Speed
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DeviceAvatarV2(
                name = request.senderName,
                trusted = true,
                size = 46.dp,
                state = avatarState,
                showIncomingRipple = request.status == "pending",
                ringColorOverride = senderColor
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = request.senderName,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = CircleShape,
                        color = when (request.status) {
                            "completed" -> MaterialTheme.colorScheme.tertiaryContainer
                            "failed", "declined" -> MaterialTheme.colorScheme.errorContainer
                            "paused" -> MaterialTheme.colorScheme.surfaceContainerHigh
                            else -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                        }
                    ) {
                        Text(
                            text = request.status.replaceFirstChar { it.uppercase() },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = when (request.status) {
                                "completed" -> MaterialTheme.colorScheme.onTertiaryContainer
                                "failed", "declined" -> MaterialTheme.colorScheme.onErrorContainer
                                "paused" -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = if (request.status == "pending") {
                        "${request.files.size} file(s) · ${formatFileSize(request.totalBytes)}"
                    } else {
                        "$completedCount/${request.files.size} files · ${formatFileSize(request.receivedBytes)} / ${formatFileSize(request.totalBytes)}"
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = JetBrainsMonoFamily(),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (request.status != "pending" && request.status != "completed") {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (isPaused) "Paused" else formatSpeed(request.speedBytesPerSecond),
                        color = if (isPaused) MaterialTheme.colorScheme.onSurfaceVariant else senderColor,
                        fontFamily = JetBrainsMonoFamily(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isPaused) "Tap Resume" else request.etaSeconds?.let { "${formatDuration(it)} left" } ?: "ETA…",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = JetBrainsMonoFamily(),
                        fontSize = 10.sp
                    )
                }
            }
        }

        if (request.status == "pending" && onDecideTransfer != null) {
            Text(
                text = request.files.take(3).joinToString(" · ") { it.name } +
                    if (request.files.size > 3) " +${request.files.size - 3} more" else "",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LobbyPrimaryButton(
                    text = "Accept",
                    compact = true,
                    modifier = Modifier.weight(1f),
                    onClick = { onDecideTransfer(request.id, true) }
                )
                LobbyOutlinedButton(
                    onClick = { onDecideTransfer(request.id, false) },
                    destructive = true,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Decline")
                }
            }
        } else {
            ExpressiveProgressBar(
                progress = receivedFraction,
                style = progressBarStyle,
                colorOverride = senderColor,
                modifier = Modifier.fillMaxWidth()
            )
            if (onTogglePause != null && request.status in setOf("accepted", "receiving", "paused")) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    LobbyOutlinedButton(
                        onClick = { onTogglePause(request.id, !isPaused) }
                    ) {
                        Text(if (isPaused) "Resume" else "Pause", fontSize = 12.sp)
                    }
                }
            }

            // Segmented tabs inside the same container
            if (request.files.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val tabs = listOf(
                        IncomingFileTab.ALL to fileEntries.size,
                        IncomingFileTab.ONGOING to ongoingCount,
                        IncomingFileTab.COMPLETED to completedCount
                    )
                    tabs.forEach { (tab, count) ->
                        val active = selectedTab == tab
                        Surface(
                            shape = CircleShape,
                            color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = if (active) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) else null,
                            onClick = {
                                feedback.selection()
                                selectedTab = tab
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "${tab.label} ($count)",
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            // Bounded scrollable container (~3-4 files visible at once)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 224.dp)
            ) {
                if (filteredEntries.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (selectedTab == IncomingFileTab.COMPLETED) "No completed files yet" else "No ongoing files",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        filteredEntries.forEach { (file, fileFraction, isDone) ->
                            val canInteract = isDone && (onPreviewFile != null || onShareFile != null || onDeleteFile != null)
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isDone) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f) else Color.Transparent,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .then(
                                        if (canInteract) {
                                            Modifier.clickable {
                                                feedback.selection()
                                                actionFile = file
                                            }
                                        } else Modifier
                                    )
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (isDone) {
                                            Box(
                                                modifier = Modifier
                                                    .size(18.dp)
                                                    .background(MaterialTheme.colorScheme.tertiaryContainer, CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = PhosphorIcons.Bold.Check,
                                                    contentDescription = "Done",
                                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = file.name,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontFamily = ManropeFamily(),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = if (isDone) {
                                                if (canInteract) "Tap · ${formatFileSize(file.size)}" else formatFileSize(file.size)
                                            } else {
                                                "${(fileFraction * 100).toInt()}%"
                                            },
                                            color = if (isDone) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontFamily = JetBrainsMonoFamily(),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    if (!isDone) {
                                        ExpressiveProgressBar(
                                            progress = fileFraction,
                                            style = progressBarStyle,
                                            colorOverride = senderColor
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    actionFile?.let { file ->
        LobbySheet(onDismissRequest = { actionFile = null }) {
            SheetHeader(
                title = file.name,
                icon = PhosphorIcons.Bold.File,
                subtitle = "${formatFileSize(file.size)} · Received from ${request.senderName}"
            )
            onPreviewFile?.let { openFn ->
                LobbyPrimaryButton(
                    text = "Preview / Open",
                    icon = PhosphorIcons.Bold.Eye,
                    onClick = {
                        actionFile = null
                        openFn(file)
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                onShareFile?.let { shareFn ->
                    LobbyOutlinedButton(
                        onClick = {
                            actionFile = null
                            shareFn(file)
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(PhosphorIcons.Bold.PaperPlaneTilt, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Share")
                    }
                }
                onDeleteFile?.let { deleteFn ->
                    LobbyOutlinedButton(
                        onClick = {
                            actionFile = null
                            deleteFn(file)
                        },
                        destructive = true,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(PhosphorIcons.Bold.Trash, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Delete")
                    }
                }
            }
        }
    }
}
