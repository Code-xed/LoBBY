package app.localbridge.shared.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import app.localbridge.shared.design.tonal
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
import app.localbridge.shared.formatFileSize
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.ArrowLeft
import com.adamglin.phosphoricons.bold.ArrowRight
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
                    body = "Sent and received transfers appear here."
                )
            }
        } else {
            itemsIndexed(filtered, key = { idx, e -> "${e.id}_${e.name}_$idx" }) { _, entry ->
                HistoryFileCard(
                    entry = entry,
                    timestampText = formatTimestamp(entry.timestamp),
                    onClick = { detailEntry = entry }
                )
            }
        }

        item { Spacer(Modifier.size(136.dp)) }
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

@Composable
internal fun HistoryFileCard(
    entry: TransferHistoryEntry,
    timestampText: String,
    onClick: () -> Unit
) {
    val spec = LocalLobbyThemeSpec.current
    val cs = MaterialTheme.colorScheme
    val isDark = spec.isDark
    val icon = mimeIconFor(entry.mimeType, entry.name)
    val iconAccent = fileTypeAccent(
        mimeType = entry.mimeType,
        name = entry.name,
        imageAccent = cs.tertiary,
        docAccent = cs.primary,
        fallback = cs.primary
    )
    val iconTonal = tonal(iconAccent, dark = isDark)

    val isOutgoing = entry.direction == "out"
    val directionAccent = if (isOutgoing) cs.primary else cs.tertiary
    val directionTonal = tonal(directionAccent, dark = isDark)

    val isCompleted = entry.status.equals("completed", ignoreCase = true)
    val completedTonal = tonal(cs.tertiary, dark = isDark)

    val cardShape = RoundedCornerShape(spec.shapes.cardRadiusDp.coerceAtLeast(18f).dp)
    val cardSurface = lerp(cs.surfaceContainer, cs.tertiary, if (isDark) 0.04f else 0.03f)
    val cardBorderColor = lerp(
        cs.outlineVariant,
        cs.tertiary,
        if (isDark) 0.08f else 0.14f
    ).copy(alpha = if (isDark) 0.45f else 0.65f)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .lobbyPressable(shape = cardShape, onClick = onClick)
            .let {
                if (spec.isGlass) {
                    it.lobbyGlassSurface(cardShape, spec, cardSurface, fillAlpha = spec.elevatedFillAlpha)
                } else {
                    it
                }
            },
        shape = cardShape,
        color = if (spec.isGlass) Color.Transparent else cardSurface,
        contentColor = cs.onSurface,
        border = BorderStroke(spec.borders.cardStrokeDp.coerceAtLeast(0.85f).dp, cardBorderColor),
        shadowElevation = if (isDark || spec.isGlass) 0.dp else spec.shadows.cardElevationDp.coerceAtLeast(1.5f).dp
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(iconTonal.container, RoundedCornerShape(12.dp))
                    .border(0.75.dp, iconTonal.content.copy(alpha = 0.20f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTonal.content,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = entry.name,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = PhosphorIcons.Bold.ArrowRight,
                        contentDescription = null,
                        tint = directionTonal.content,
                        modifier = Modifier
                            .size(11.dp)
                            .graphicsLayer { rotationZ = if (isOutgoing) -45f else 135f }
                    )
                    Text(
                        text = if (isOutgoing) "To" else "From",
                        color = directionTonal.content,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Text(
                        text = "${entry.sender} · ${formatFileSize(entry.size)}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = JetBrainsMonoFamily(),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(
                    shape = CircleShape,
                    color = if (isCompleted) completedTonal.container else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(
                        0.75.dp,
                        if (isCompleted) completedTonal.content.copy(alpha = 0.22f)
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    )
                ) {
                    Text(
                        text = entry.status.replaceFirstChar { it.uppercaseChar() },
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.5.dp),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isCompleted) completedTonal.content else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                Text(
                    text = timestampText,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                    maxLines = 1
                )
            }
        }
    }
}

private fun fileTypeAccent(
    mimeType: String,
    name: String,
    imageAccent: Color,
    docAccent: Color,
    fallback: Color
): Color = when {
    mimeType.startsWith("image/") || name.endsWith(".png", true) || name.endsWith(".jpg", true) ||
        name.endsWith(".jpeg", true) || name.endsWith(".webp", true) || name.endsWith(".gif", true) ||
        name.endsWith(".heic", true) -> imageAccent
    mimeType == "application/vnd.android.package-archive" || name.endsWith(".apk", true) ||
        mimeType == "application/pdf" || name.endsWith(".pdf", true) ||
        mimeType.startsWith("text/") || name.endsWith(".txt", true) || name.endsWith(".md", true) ||
        name.endsWith(".doc", true) || name.endsWith(".docx", true) ||
        name.endsWith(".xls", true) || name.endsWith(".xlsx", true) ||
        name.endsWith(".ppt", true) || name.endsWith(".pptx", true) -> docAccent
    mimeType.startsWith("audio/") || name.endsWith(".mp3", true) ||
        name.endsWith(".flac", true) || name.endsWith(".wav", true) ||
        name.endsWith(".m4a", true) || name.endsWith(".ogg", true) -> Color(0xFF8B5CF6)
    mimeType.startsWith("video/") || name.endsWith(".mp4", true) ||
        name.endsWith(".mkv", true) || name.endsWith(".webm", true) ||
        name.endsWith(".mov", true) -> Color(0xFF0EA5E9)
    else -> fallback
}

private fun mimeIconFor(mimeType: String, name: String) = when {
    mimeType.startsWith("audio/") || name.endsWith(".mp3", true) || name.endsWith(".flac", true) || name.endsWith(".wav", true) -> PhosphorIcons.Bold.MusicNote
    mimeType.startsWith("image/") -> PhosphorIcons.Bold.Image
    mimeType.startsWith("video/") -> PhosphorIcons.Bold.VideoCamera
    else -> PhosphorIcons.Bold.File
}
