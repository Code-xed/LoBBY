package app.localbridge.desktop.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.desktop.DesktopController
import app.localbridge.desktop.core.SendUiState
import app.localbridge.shared.ExpressiveProgressBar
import app.localbridge.shared.TransferHistoryEntry
import app.localbridge.shared.core.OutgoingCheckpoint
import app.localbridge.shared.formatDuration
import app.localbridge.shared.formatFileSize
import app.localbridge.shared.components.LobbyFilterChip
import app.localbridge.shared.components.LobbyOutlinedButton
import app.localbridge.shared.components.LobbyPrimaryButton
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.CaretRight
import com.adamglin.phosphoricons.bold.Check
import com.adamglin.phosphoricons.bold.Devices
import com.adamglin.phosphoricons.bold.File as FileIcon
import com.adamglin.phosphoricons.bold.FolderOpen
import com.adamglin.phosphoricons.bold.Lightning
import com.adamglin.phosphoricons.bold.PaperPlaneTilt
import com.adamglin.phosphoricons.bold.Trash
import com.adamglin.phosphoricons.bold.Tray
import com.adamglin.phosphoricons.bold.X

@Composable
internal fun TransfersScreen(controller: DesktopController) {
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
        if (!controller.sending && controller.resumableSends.isNotEmpty()) {
            item { SectionHeader("Interrupted transfers") }
            itemsIndexed(controller.resumableSends) { _, checkpoint ->
                ResumableSendCard(controller, checkpoint)
            }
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
                        LobbyFilterChip(
                            selected = historyFilter == key,
                            onClick = { historyFilter = key },
                            label = label
                        )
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
private fun ResumableSendCard(controller: DesktopController, checkpoint: OutgoingCheckpoint) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = CardShape,
        color = colors.secondaryContainer.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                PhosphorIcons.Bold.PaperPlaneTilt,
                contentDescription = null,
                tint = colors.onSecondaryContainer,
                modifier = Modifier.size(16.dp)
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = "To ${checkpoint.receiverName.removePrefix("LoBBY-")}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${checkpoint.files.size} file(s) · ${formatFileSize(checkpoint.totalBytes)}",
                    fontSize = 11.sp,
                    color = colors.onSecondaryContainer.copy(alpha = 0.78f),
                    maxLines = 1
                )
            }
            TextButton(onClick = { controller.discardResumableSend(checkpoint.transferId) }) {
                Text("Discard", fontSize = 12.sp)
            }
            LobbyPrimaryButton(
                text = "Resume",
                compact = true,
                onClick = { controller.resumeSend(checkpoint) }
            )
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
                    LobbyOutlinedButton(onClick = controller::resumeSend) {
                        Icon(PhosphorIcons.Bold.Lightning, contentDescription = null, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Resume", fontSize = 12.sp)
                    }
                } else if (!state.finished) {
                    LobbyOutlinedButton(onClick = controller::pauseSend) {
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
                        LobbyPrimaryButton(
                            text = "Retry",
                            onClick = controller::retrySend,
                            compact = true
                        )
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
                    text = "${formatFileSize(state.transferredBytes)} / ${formatFileSize(state.totalBytes)}",
                    fontSize = 11.sp,
                    color = colors.onPrimaryContainer.copy(alpha = 0.8f)
                )
                Spacer(Modifier.weight(1f))
                if (state.speedBytesPerSecond > 0.0 && !state.paused && !state.finished) {
                    Text(
                        text = "${formatFileSize(state.speedBytesPerSecond.toLong())}/s" +
                            (state.etaSeconds?.let { " · ${formatDuration(it)} left" } ?: ""),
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
                            text = "${formatFileSize(file.transferredBytes)} / ${formatFileSize(file.size)}",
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
                    text = "${if (incoming) "From" else "To"} ${entry.sender} · ${formatFileSize(entry.size)} · ${formatTime(entry.timestamp)}",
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
