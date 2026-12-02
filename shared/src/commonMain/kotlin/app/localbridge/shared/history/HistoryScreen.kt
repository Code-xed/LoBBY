package app.localbridge.shared.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.JetBrainsMonoFamily
import app.localbridge.shared.SectionLabel
import app.localbridge.shared.TransferHistoryEntry
import app.localbridge.shared.components.LobbyEmptyState
import app.localbridge.shared.components.LobbyFilterChip
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.LobbySheet
import app.localbridge.shared.components.LocalSheetClose
import app.localbridge.shared.components.SheetHeader
import app.localbridge.shared.design.LocalLobbyThemeSpec
import app.localbridge.shared.design.lobbyGlassSurface
import app.localbridge.shared.design.lobbyPressable
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
import app.localbridge.shared.formatFileSize
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.ArrowLeft
import com.adamglin.phosphoricons.bold.File
import com.adamglin.phosphoricons.bold.Image
import com.adamglin.phosphoricons.bold.MusicNote
import com.adamglin.phosphoricons.bold.Trash
import com.adamglin.phosphoricons.bold.Tray
import com.adamglin.phosphoricons.bold.VideoCamera

private enum class HistoryFilter(val label: String) {
    ALL("All"),
    RECEIVED("Received"),
    SENT("Sent")
}

/**
 * Dedicated Transfer History screen (S7) with All / Received / Sent filters,
 * lazy grouped rows, empty state, and detail sheet.
 */
@Composable
fun HistoryScreen(
    entries: List<TransferHistoryEntry>,
    formatTimestamp: (Long) -> String,
    onBack: () -> Unit,
    onOpenEntry: (TransferHistoryEntry, share: Boolean) -> Unit,
    onDeleteEntry: (TransferHistoryEntry) -> Unit,
    onClearAll: () -> Unit,
    listState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier
) {
    var filter by remember { mutableStateOf(HistoryFilter.ALL) }
    var detailEntry by remember { mutableStateOf<TransferHistoryEntry?>(null) }
    val feedback = LocalFeedback.current

    val filtered = remember(entries, filter) {
        when (filter) {
            HistoryFilter.ALL -> entries
            HistoryFilter.RECEIVED -> entries.filter { it.direction != "out" }
            HistoryFilter.SENT -> entries.filter { it.direction == "out" }
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HistoryHeaderActionPill(
                        label = "Back",
                        icon = PhosphorIcons.Bold.ArrowLeft,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        onClick = onBack
                    )
                    if (entries.isNotEmpty()) {
                        HistoryHeaderActionPill(
                            label = "Clear all",
                            icon = PhosphorIcons.Bold.Trash,
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.error,
                            onClick = {
                                feedback.playHaptic(HapticEvent.WARNING)
                                onClearAll()
                            }
                        )
                    }
                }
                Text(
                    "Transfer history",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HistoryFilter.values().forEach { item ->
                        LobbyFilterChip(
                            selected = filter == item,
                            onClick = { feedback.selection(); filter = item },
                            label = item.label
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            item {
                LobbyEmptyState(
                    title = "No transfers yet",
                    body = "Completed received and sent transfers will appear here."
                )
            }
        } else {
            itemsIndexed(filtered, key = { idx, e -> "${e.id}_${e.name}_$idx" }) { index, entry ->
                val icon = mimeIconFor(entry.mimeType, entry.name)
                LobbyGroupItem(
                    index = index,
                    count = filtered.size,
                    onClick = { detailEntry = entry }
                ) {
                    Row(
                        Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            Modifier
                                .size(40.dp)
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(18.dp))
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(entry.name, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium, maxLines = 1)
                            val dirLabel = if (entry.direction == "out") "To ${entry.sender}" else "From ${entry.sender}"
                            Text(
                                "$dirLabel · ${formatFileSize(entry.size)}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = JetBrainsMonoFamily(),
                                fontSize = 11.sp
                            )
                        }
                        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Surface(
                                shape = CircleShape,
                                color = if (entry.status == "completed") MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Text(
                                    entry.status,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (entry.status == "completed") MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(formatTimestamp(entry.timestamp), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.size(120.dp)) }
    }

    detailEntry?.let { entry ->
        LobbySheet(onDismissRequest = { detailEntry = null }) {
            val closeSheet = LocalSheetClose.current
            SheetHeader(
                title = entry.name,
                subtitle = "${if (entry.direction == "out") "Sent to" else "Received from"} ${entry.sender} · ${formatFileSize(entry.size)}",
                icon = PhosphorIcons.Bold.Tray
            )
            LobbySection {
                LobbyGroupItem(index = 0, count = 2, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Status", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        Text(entry.status.uppercase(), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
                    }
                }
                LobbyGroupItem(index = 1, count = 2, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Time", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        Text(formatTimestamp(entry.timestamp), fontFamily = JetBrainsMonoFamily(), fontSize = 12.sp)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (entry.status == "completed" && entry.uri.isNotBlank()) {
                    Button(
                        onClick = {
                            closeSheet()
                            onOpenEntry(entry, false)
                        },
                        modifier = Modifier.weight(1f),
                        shape = CircleShape
                    ) { Text("Open") }
                    OutlinedButton(
                        onClick = {
                            closeSheet()
                            onOpenEntry(entry, true)
                        },
                        modifier = Modifier.weight(1f),
                        shape = CircleShape
                    ) { Text("Share") }
                }
                OutlinedButton(
                    onClick = {
                        feedback.playHaptic(HapticEvent.WARNING)
                        closeSheet()
                        onDeleteEntry(entry)
                    },
                    modifier = Modifier.weight(1f),
                    shape = CircleShape,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            }
        }
    }
}

@Composable
private fun HistoryHeaderActionPill(
    label: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    val spec = LocalLobbyThemeSpec.current
    val shape = CircleShape
    Surface(
        modifier = Modifier
            .lobbyPressable(shape = shape, onClick = onClick)
            .let {
                if (spec.isGlass) {
                    it.lobbyGlassSurface(shape, spec, containerColor, fillAlpha = spec.elevatedFillAlpha)
                } else {
                    it
                }
            },
        shape = shape,
        color = if (spec.isGlass) Color.Transparent else containerColor,
        contentColor = contentColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

private fun mimeIconFor(mimeType: String, name: String) = when {
    mimeType.startsWith("audio/") || name.endsWith(".mp3", true) || name.endsWith(".flac", true) || name.endsWith(".wav", true) -> PhosphorIcons.Bold.MusicNote
    mimeType.startsWith("image/") -> PhosphorIcons.Bold.Image
    mimeType.startsWith("video/") -> PhosphorIcons.Bold.VideoCamera
    else -> PhosphorIcons.Bold.File
}
