package app.localbridge.shared.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.components.LobbyOutlinedButton
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.components.TonalIconChip
import app.localbridge.shared.design.lobbyPressable
import app.localbridge.shared.formatFileSize
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.BookOpen
import com.adamglin.phosphoricons.bold.CaretDown
import com.adamglin.phosphoricons.bold.Check
import com.adamglin.phosphoricons.bold.Code
import com.adamglin.phosphoricons.bold.File
import com.adamglin.phosphoricons.bold.FolderOpen
import com.adamglin.phosphoricons.bold.HardDrives
import com.adamglin.phosphoricons.bold.Image
import com.adamglin.phosphoricons.bold.MusicNote
import com.adamglin.phosphoricons.bold.ShieldCheck
import com.adamglin.phosphoricons.bold.VideoCamera

@Composable
internal fun SelectorSectionHeader(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rotation by animateFloatAsState(targetValue = if (expanded) 180f else 0f, label = "sectionChevron")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .lobbyPressable(shape = RoundedCornerShape(12.dp), onClick = onToggle)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = PhosphorIcons.Bold.CaretDown,
            contentDescription = if (expanded) "Collapse $title" else "Expand $title",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer { rotationZ = rotation }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SelectorItemRow(
    node: FileSelectorNode,
    selected: Boolean,
    compactList: Boolean,
    thumbnailLoader: suspend (FileSelectorNode) -> ImageBitmap?,
    onRowClick: () -> Unit,
    onRowLongClick: () -> Unit,
    onToggleCheckbox: () -> Unit
) {
    val rowShape = RoundedCornerShape(if (compactList) 12.dp else 16.dp)
    val rowBg = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
    } else {
        Color.Transparent
    }
    val subtitleText = remember(node) {
        if (node.isFolder) {
            val countText = "${node.itemCount} ${if (node.itemCount == 1) "item" else "items"}"
            if (node.sizeBytes >= 0L) "$countText • ${formatFileSize(node.sizeBytes)}" else countText
        } else {
            val sizeText = if (node.sizeBytes >= 0L) formatFileSize(node.sizeBytes) else "Unknown size"
            val label = node.typeLabel.ifBlank { "File" }
            "$sizeText • $label"
        }
    }
    val compactMeta = remember(node) {
        if (node.isFolder) "${node.itemCount}" else if (node.sizeBytes >= 0L) formatFileSize(node.sizeBytes) else ""
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(rowBg, rowShape)
            .combinedClickable(
                onClick = onRowClick,
                onLongClick = onRowLongClick
            )
            .padding(horizontal = 8.dp, vertical = if (compactList) 4.dp else 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compactList) 8.dp else 10.dp)
    ) {
        NodePreviewBadge(
            node = node,
            selected = selected,
            sizeDp = if (compactList) 32 else 42,
            cornerDp = if (compactList) 9 else 12,
            thumbnailLoader = thumbnailLoader
        )

        if (compactList) {
            Text(
                text = node.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (compactMeta.isNotBlank()) {
                Text(
                    text = compactMeta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        } else {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = node.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitleText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        SelectorCheckbox(
            checked = selected,
            onClick = onToggleCheckbox
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SelectorGridCard(
    node: FileSelectorNode,
    selected: Boolean,
    thumbnailLoader: suspend (FileSelectorNode) -> ImageBitmap?,
    onCardClick: () -> Unit,
    onCardLongClick: () -> Unit,
    onToggleCheckbox: () -> Unit
) {
    val cardShape = RoundedCornerShape(16.dp)
    val cardBg = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f)
    }
    val borderColor = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    }
    val meta = remember(node) {
        if (node.isFolder) {
            "${node.itemCount} ${if (node.itemCount == 1) "item" else "items"}"
        } else {
            if (node.sizeBytes >= 0L) formatFileSize(node.sizeBytes) else node.typeLabel
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(cardBg, cardShape)
            .border(1.dp, borderColor, cardShape)
            .combinedClickable(
                onClick = onCardClick,
                onLongClick = onCardLongClick
            )
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.1f)
                .clip(RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            NodePreviewBadge(
                node = node,
                selected = selected,
                sizeDp = 96,
                cornerDp = 12,
                fillMax = true,
                thumbnailLoader = thumbnailLoader
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
            ) {
                SelectorCheckbox(
                    checked = selected,
                    onClick = onToggleCheckbox
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = node.name,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun NodePreviewBadge(
    node: FileSelectorNode,
    selected: Boolean,
    sizeDp: Int,
    cornerDp: Int,
    fillMax: Boolean = false,
    thumbnailLoader: suspend (FileSelectorNode) -> ImageBitmap?
) {
    val thumb by produceState<ImageBitmap?>(initialValue = null, key1 = node.id) {
        value = if (node.isFolder) null else thumbnailLoader(node)
    }
    val shape = RoundedCornerShape(cornerDp.dp)
    val boxModifier = if (fillMax) {
        Modifier.fillMaxSize().clip(shape)
    } else {
        Modifier.size(sizeDp.dp).clip(shape)
    }

    if (thumb != null) {
        Box(modifier = boxModifier) {
            Image(
                bitmap = thumb!!,
                contentDescription = node.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (node.mimeType.startsWith("video/")) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(3.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(3.dp)
                ) {
                    Icon(
                        imageVector = PhosphorIcons.Bold.VideoCamera,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(10.dp)
                    )
                }
            }
        }
    } else {
        val style = remember(node.isFolder, node.mimeType, node.name) {
            fileEmblemStyle(node)
        }
        val bg = when {
            node.isFolder && selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
            node.isFolder -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.62f)
            else -> style.accent.copy(alpha = if (selected) 0.26f else 0.16f)
        }
        val tint = if (node.isFolder) MaterialTheme.colorScheme.primary else style.accent
        Box(
            modifier = boxModifier.background(bg),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = style.icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(if (fillMax) 28.dp else (sizeDp * 0.44f).dp)
                )
                if (!node.isFolder && style.extTag.isNotBlank() && sizeDp >= 44) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = style.extTag,
                        fontSize = if (fillMax) 9.sp else 7.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = tint,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

internal data class FileEmblemStyle(
    val icon: ImageVector,
    val accent: Color,
    val extTag: String
)

internal fun fileEmblemStyle(node: FileSelectorNode): FileEmblemStyle {
    if (node.isFolder) {
        return FileEmblemStyle(PhosphorIcons.Bold.FolderOpen, Color(0xFF6B8BFF), "")
    }
    val lower = node.name.lowercase()
    val ext = lower.substringAfterLast('.', "").take(4).uppercase()
    return when {
        lower.endsWith(".apk") -> FileEmblemStyle(PhosphorIcons.Bold.Code, Color(0xFF287E64), "APK")
        node.mimeType == "application/pdf" || lower.endsWith(".pdf") ->
            FileEmblemStyle(PhosphorIcons.Bold.BookOpen, Color(0xFFD94A4A), "PDF")
        lower.endsWith(".zip") || lower.endsWith(".rar") || lower.endsWith(".7z") || lower.endsWith(".tar") || lower.endsWith(".gz") ->
            FileEmblemStyle(PhosphorIcons.Bold.HardDrives, Color(0xFFD98A2B), ext)
        node.mimeType.startsWith("image/") ->
            FileEmblemStyle(PhosphorIcons.Bold.Image, Color(0xFF8C6BFF), ext.ifBlank { "IMG" })
        node.mimeType.startsWith("video/") ->
            FileEmblemStyle(PhosphorIcons.Bold.VideoCamera, Color(0xFFE55D75), ext.ifBlank { "VID" })
        node.mimeType.startsWith("audio/") ->
            FileEmblemStyle(PhosphorIcons.Bold.MusicNote, Color(0xFFE0A12E), ext.ifBlank { "AUD" })
        lower.endsWith(".kt") || lower.endsWith(".java") || lower.endsWith(".js") ||
            lower.endsWith(".ts") || lower.endsWith(".tsx") || lower.endsWith(".json") ||
            lower.endsWith(".xml") || lower.endsWith(".html") || lower.endsWith(".css") || lower.endsWith(".py") ->
            FileEmblemStyle(PhosphorIcons.Bold.Code, Color(0xFF25A6C7), ext)
        node.mimeType.startsWith("text/") || lower.endsWith(".md") || lower.endsWith(".txt") ->
            FileEmblemStyle(PhosphorIcons.Bold.BookOpen, Color(0xFF4565D5), ext.ifBlank { "TXT" })
        else -> FileEmblemStyle(PhosphorIcons.Bold.File, Color(0xFF7D8597), ext)
    }
}

@Composable
internal fun SelectorCheckbox(
    checked: Boolean,
    onClick: () -> Unit
) {
    val boxShape = RoundedCornerShape(6.dp)
    val bg = if (checked) MaterialTheme.colorScheme.primary else Color.Transparent
    val border = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline

    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .lobbyPressable(shape = CircleShape, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(boxShape)
                .background(bg, boxShape)
                .border(1.75.dp, border, boxShape),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(
                    imageVector = PhosphorIcons.Bold.Check,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
internal fun SelectorEmptyOrPermissionState(
    hasStorageAccess: Boolean,
    hasSearchQuery: Boolean,
    filter: FileSelectorFilter,
    onRequestStorageAccess: () -> Unit,
    onAddFolder: () -> Unit,
    onOpenSystemPicker: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TonalIconChip(
            icon = if (!hasStorageAccess) PhosphorIcons.Bold.ShieldCheck else PhosphorIcons.Bold.FolderOpen,
            accent = MaterialTheme.colorScheme.primary,
            sizeDp = 52
        )
        Text(
            text = when {
                hasSearchQuery -> "No matching items"
                !hasStorageAccess -> "Storage access needed to browse"
                filter == FileSelectorFilter.FILES -> "No files in this folder"
                filter == FileSelectorFilter.FOLDERS -> "No subfolders here"
                else -> "This folder is empty"
            },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )
        Text(
            text = when {
                hasSearchQuery -> "Try another keyword or clear your search filter."
                !hasStorageAccess -> "Grant All Files Access to browse device folders directly, or tap Add Folder / System picker below."
                else -> "Open another folder or use Add Folder to pick any directory."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (!hasStorageAccess && !hasSearchQuery) {
            LobbyPrimaryButton(
                text = "Allow storage access",
                icon = PhosphorIcons.Bold.ShieldCheck,
                compact = true,
                onClick = onRequestStorageAccess
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LobbyOutlinedButton(
                    onClick = onAddFolder,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Add Folder", maxLines = 1)
                }
                LobbyOutlinedButton(
                    onClick = onOpenSystemPicker,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("System picker", maxLines = 1)
                }
            }
        }
    }
}

internal fun sortSelectorNodes(
    items: List<FileSelectorNode>,
    sortBy: FileSortBy,
    ascending: Boolean
): List<FileSelectorNode> {
    val comparator = when (sortBy) {
        FileSortBy.NAME -> compareBy<FileSelectorNode> { it.name.lowercase() }
        FileSortBy.SIZE -> compareBy<FileSelectorNode> {
            if (it.isFolder) it.itemCount.toLong() else it.sizeBytes
        }.thenBy { it.name.lowercase() }
        FileSortBy.DATE -> compareBy<FileSelectorNode> { it.lastModified }.thenBy { it.name.lowercase() }
        FileSortBy.TYPE -> compareBy<FileSelectorNode> {
            it.typeLabel.ifBlank { it.name.substringAfterLast('.', "") }.lowercase()
        }.thenBy { it.name.lowercase() }
    }
    return if (ascending) items.sortedWith(comparator) else items.sortedWith(comparator.reversed())
}
