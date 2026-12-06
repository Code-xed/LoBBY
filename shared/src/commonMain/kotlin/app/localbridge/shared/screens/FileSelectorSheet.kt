package app.localbridge.shared.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt
import app.localbridge.shared.components.LobbyLoadingBlob
import app.localbridge.shared.components.LobbyOutlinedButton
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.components.TonalIconChip
import app.localbridge.shared.design.LocalLobbyThemeSpec
import app.localbridge.shared.design.lobbyGlassSurface
import app.localbridge.shared.design.lobbyPressable
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
import app.localbridge.shared.formatFileSize
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.ArrowLeft
import com.adamglin.phosphoricons.bold.BookOpen
import com.adamglin.phosphoricons.bold.CaretDown
import com.adamglin.phosphoricons.bold.CaretRight
import com.adamglin.phosphoricons.bold.Check
import com.adamglin.phosphoricons.bold.Code
import com.adamglin.phosphoricons.bold.File
import com.adamglin.phosphoricons.bold.FolderOpen
import com.adamglin.phosphoricons.bold.HardDrives
import com.adamglin.phosphoricons.bold.Image
import com.adamglin.phosphoricons.bold.MusicNote
import com.adamglin.phosphoricons.bold.ShieldCheck
import com.adamglin.phosphoricons.bold.Trash
import com.adamglin.phosphoricons.bold.VideoCamera
import com.adamglin.phosphoricons.bold.X
import kotlinx.coroutines.launch

/**
 * Unified modal sheet for browsing and selecting both files and folders together.
 * Folders open when tapped on the row and select recursively when toggled via checkbox
 * or long-press; files toggle selection on row or checkbox tap.
 */
@Composable
fun FileSelectorSheet(
    nodes: List<FileSelectorNode>,
    breadcrumbs: List<FileSelectorBreadcrumb>,
    selectedIds: Set<String>,
    totalSelectedCount: Int,
    loading: Boolean,
    confirming: Boolean,
    hasStorageAccess: Boolean,
    savedSafRoots: List<FileSelectorBreadcrumb> = emptyList(),
    activeSafRootId: String? = null,
    onOpenSafRoot: (FileSelectorBreadcrumb) -> Unit = {},
    showAllFilesChip: Boolean = false,
    canSelectCurrentFolder: Boolean = false,
    isCurrentFolderSelected: Boolean = false,
    onResetToAllFiles: () -> Unit = {},
    onSelectCurrentFolder: () -> Unit = {},
    onNavigateBreadcrumb: (FileSelectorBreadcrumb) -> Unit,
    onNavigateUp: () -> Unit,
    onOpenFolder: (FileSelectorNode) -> Unit,
    onToggleSelect: (FileSelectorNode) -> Unit,
    onSelectAllVisible: (List<FileSelectorNode>) -> Unit,
    onClearAll: () -> Unit,
    onAddFolder: () -> Unit,
    onOpenSystemPicker: () -> Unit,
    onRequestStorageAccess: () -> Unit,
    onConfirmSelection: () -> Unit,
    onDismissRequest: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val feedback = LocalFeedback.current
    val spec = LocalLobbyThemeSpec.current

    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(FileSelectorFilter.ALL) }
    var foldersExpanded by remember { mutableStateOf(true) }
    var filesExpanded by remember { mutableStateOf(true) }

    var sheetHeightPx by remember { mutableFloatStateOf(1600f) }
    val offsetY = remember { Animatable(1600f) }
    var isClosing by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        offsetY.animateTo(
            targetValue = 0f,
            animationSpec = spring(
                dampingRatio = 0.86f,
                stiffness = Spring.StiffnessMediumLow
            )
        )
    }

    val closeSheet: () -> Unit = {
        if (!isClosing) {
            isClosing = true
            scope.launch {
                offsetY.animateTo(
                    targetValue = sheetHeightPx.coerceAtLeast(1000f),
                    animationSpec = tween(durationMillis = 210)
                )
                onDismissRequest()
            }
        }
    }

    val snapBackOpen: () -> Unit = {
        scope.launch {
            offsetY.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.82f,
                    stiffness = Spring.StiffnessMedium
                )
            )
        }
    }

    val filteredBySearch = remember(nodes, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) nodes else nodes.filter { it.name.contains(q, ignoreCase = true) }
    }
    val allFolders = remember(filteredBySearch) { filteredBySearch.filter { it.isFolder } }
    val allFiles = remember(filteredBySearch) { filteredBySearch.filter { !it.isFolder } }
    val visibleItems = remember(activeFilter, filteredBySearch, allFolders, allFiles) {
        when (activeFilter) {
            FileSelectorFilter.ALL -> filteredBySearch
            FileSelectorFilter.FILES -> allFiles
            FileSelectorFilter.FOLDERS -> allFolders
        }
    }
    val allVisibleSelected = visibleItems.isNotEmpty() && visibleItems.all { it.id in selectedIds }

    val sheetBg = if (spec.surfaces.translucentSurfaces) {
        MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = spec.surfaces.sheetFillAlpha)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val topRadius = spec.shapes.sheetTopRadiusDp.dp
    val dragProgress = (offsetY.value / sheetHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val dynamicScrimAlpha = spec.surfaces.scrimAlpha * (1f - dragProgress)
    val scrimInteraction = remember { MutableInteractionSource() }

    Dialog(
        onDismissRequest = closeSheet,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = dynamicScrimAlpha))
                    .clickable(
                        interactionSource = scrimInteraction,
                        indication = null,
                        onClick = closeSheet
                    )
            )

            Surface(
                shape = RoundedCornerShape(topStart = topRadius, topEnd = topRadius),
                color = sheetBg,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = spec.shadows.sheetElevationDp.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.92f)
                    .widthIn(max = 680.dp)
                    .onSizeChanged { size ->
                        if (size.height > 0) sheetHeightPx = size.height.toFloat()
                    }
                    .offset { IntOffset(0, offsetY.value.roundToInt()) }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .draggable(
                                orientation = Orientation.Vertical,
                                state = rememberDraggableState { delta ->
                                    if (!isClosing) {
                                        scope.launch {
                                            offsetY.snapTo((offsetY.value + delta).coerceAtLeast(0f))
                                        }
                                    }
                                },
                                onDragStopped = { velocity ->
                                    if (isClosing) return@draggable
                                    // Flicking up always snaps back open regardless of drag depth.
                                    val shouldDismiss = when {
                                        velocity < -250f -> false
                                        velocity > 900f -> true
                                        else -> offsetY.value > sheetHeightPx * 0.48f
                                    }
                                    if (shouldDismiss) closeSheet() else snapBackOpen()
                                }
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp, bottom = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(36.dp)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
                            )
                        }

                        SelectorTopBar(
                            allVisibleSelected = allVisibleSelected,
                            hasVisibleItems = visibleItems.isNotEmpty(),
                            onClose = closeSheet,
                            onToggleSelectAll = {
                                feedback.selection()
                                onSelectAllVisible(visibleItems)
                            }
                        )
                    }

            Spacer(Modifier.height(8.dp))

            SelectorSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                onOpenSystemPicker = {
                    feedback.selection()
                    onOpenSystemPicker()
                },
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            if (savedSafRoots.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    savedSafRoots.forEach { safRoot ->
                        val isActive = safRoot.id == activeSafRootId
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.lobbyPressable(shape = RoundedCornerShape(999.dp)) {
                                feedback.selection()
                                onOpenSafRoot(safRoot)
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = PhosphorIcons.Bold.FolderOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = safRoot.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            if (breadcrumbs.isNotEmpty() || showAllFilesChip) {
                Spacer(Modifier.height(10.dp))
                SelectorBreadcrumbs(
                    breadcrumbs = breadcrumbs,
                    showAllFilesChip = showAllFilesChip,
                    canSelectCurrentFolder = canSelectCurrentFolder,
                    isCurrentFolderSelected = isCurrentFolderSelected,
                    onResetToAllFiles = {
                        feedback.selection()
                        onResetToAllFiles()
                    },
                    onSelectCurrentFolder = {
                        feedback.playHaptic(HapticEvent.MEDIUM)
                        onSelectCurrentFolder()
                    },
                    onNavigateUp = {
                        feedback.selection()
                        onNavigateUp()
                    },
                    onNavigateBreadcrumb = { crumb ->
                        feedback.selection()
                        onNavigateBreadcrumb(crumb)
                    },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }

            Spacer(Modifier.height(10.dp))

            SelectorFilterTabs(
                activeFilter = activeFilter,
                totalCount = filteredBySearch.size,
                filesCount = allFiles.size,
                foldersCount = allFolders.size,
                onSelectFilter = {
                    feedback.selection()
                    activeFilter = it
                },
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            Spacer(Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when {
                    loading -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            LobbyLoadingBlob(size = 36.dp, color = MaterialTheme.colorScheme.primary)
                            Text(
                                "Scanning folder…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    visibleItems.isEmpty() -> {
                        SelectorEmptyOrPermissionState(
                            hasStorageAccess = hasStorageAccess,
                            hasSearchQuery = searchQuery.isNotBlank(),
                            filter = activeFilter,
                            onRequestStorageAccess = {
                                feedback.selection()
                                onRequestStorageAccess()
                            },
                            onAddFolder = {
                                feedback.selection()
                                onAddFolder()
                            },
                            onOpenSystemPicker = {
                                feedback.selection()
                                onOpenSystemPicker()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 28.dp)
                        )
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (activeFilter != FileSelectorFilter.FILES && allFolders.isNotEmpty()) {
                                item(key = "header-folders") {
                                    SelectorSectionHeader(
                                        title = "Folders",
                                        expanded = foldersExpanded,
                                        onToggle = {
                                            feedback.selection()
                                            foldersExpanded = !foldersExpanded
                                        }
                                    )
                                }
                                if (foldersExpanded) {
                                    items(allFolders, key = { "folder-${it.id}" }) { folder ->
                                        SelectorItemRow(
                                            node = folder,
                                            selected = folder.id in selectedIds,
                                            onRowClick = {
                                                feedback.selection()
                                                onOpenFolder(folder)
                                            },
                                            onRowLongClick = {
                                                feedback.playHaptic(HapticEvent.MEDIUM)
                                                onToggleSelect(folder)
                                            },
                                            onToggleCheckbox = {
                                                feedback.selection()
                                                onToggleSelect(folder)
                                            }
                                        )
                                    }
                                }
                            }

                            if (activeFilter != FileSelectorFilter.FOLDERS && allFiles.isNotEmpty()) {
                                item(key = "header-files") {
                                    SelectorSectionHeader(
                                        title = "Files",
                                        expanded = filesExpanded,
                                        onToggle = {
                                            feedback.selection()
                                            filesExpanded = !filesExpanded
                                        },
                                        modifier = Modifier.padding(
                                            top = if (activeFilter == FileSelectorFilter.ALL && allFolders.isNotEmpty()) 8.dp else 0.dp
                                        )
                                    )
                                }
                                if (filesExpanded) {
                                    items(allFiles, key = { "file-${it.id}" }) { file ->
                                        SelectorItemRow(
                                            node = file,
                                            selected = file.id in selectedIds,
                                            onRowClick = {
                                                feedback.selection()
                                                onToggleSelect(file)
                                            },
                                            onRowLongClick = {
                                                feedback.playHaptic(HapticEvent.MEDIUM)
                                                onToggleSelect(file)
                                            },
                                            onToggleCheckbox = {
                                                feedback.selection()
                                                onToggleSelect(file)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            SelectorBottomBar(
                selectedCount = totalSelectedCount,
                confirming = confirming,
                onAddFolder = {
                    feedback.selection()
                    onAddFolder()
                },
                onClear = {
                    feedback.playHaptic(HapticEvent.LIGHT)
                    onClearAll()
                },
                onDone = {
                    feedback.playHaptic(HapticEvent.MEDIUM)
                    onConfirmSelection()
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )
                }
            }
        }
    }
}

@Composable
private fun SelectorTopBar(
    allVisibleSelected: Boolean,
    hasVisibleItems: Boolean,
    onClose: () -> Unit,
    onToggleSelectAll: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .lobbyPressable(shape = CircleShape, onClick = onClose),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = PhosphorIcons.Bold.X,
                contentDescription = "Close",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = "Select Files or Folders",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        TextButton(
            onClick = onToggleSelectAll,
            enabled = hasVisibleItems
        ) {
            Text(
                text = if (allVisibleSelected) "Deselect All" else "Select All",
                fontWeight = FontWeight.SemiBold,
                color = if (hasVisibleItems) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
            )
        }
    }
}

@Composable
private fun SelectorSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onOpenSystemPicker: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spec = LocalLobbyThemeSpec.current
    val shape = RoundedCornerShape(999.dp)
    val bg = MaterialTheme.colorScheme.surfaceContainerHigh
    val iconColor = MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(46.dp)
                .let {
                    if (spec.isGlass) {
                        it.lobbyGlassSurface(shape, spec, bg, fillAlpha = 0.85f)
                    } else {
                        it.background(bg, shape)
                    }
                }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SearchGlyph(color = iconColor, modifier = Modifier.size(18.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search files or folders...",
                        color = iconColor.copy(alpha = 0.8f),
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            AnimatedVisibility(visible = query.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .lobbyPressable(shape = CircleShape) { onQueryChange("") },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = PhosphorIcons.Bold.X,
                        contentDescription = "Clear search",
                        tint = iconColor,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .height(46.dp)
                .lobbyPressable(shape = CircleShape, onClick = onOpenSystemPicker)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = PhosphorIcons.Bold.HardDrives,
                    contentDescription = "System picker",
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "System",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun SearchGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = 2.dp.toPx()
        val r = size.minDimension * 0.32f
        val center = Offset(size.width * 0.42f, size.height * 0.42f)
        drawCircle(
            color = color,
            radius = r,
            center = center,
            style = Stroke(width = stroke)
        )
        drawLine(
            color = color,
            start = Offset(center.x + r * 0.72f, center.y + r * 0.72f),
            end = Offset(size.width * 0.88f, size.height * 0.88f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun SelectorBreadcrumbs(
    breadcrumbs: List<FileSelectorBreadcrumb>,
    showAllFilesChip: Boolean,
    canSelectCurrentFolder: Boolean,
    isCurrentFolderSelected: Boolean,
    onResetToAllFiles: () -> Unit,
    onSelectCurrentFolder: () -> Unit,
    onNavigateUp: () -> Unit,
    onNavigateBreadcrumb: (FileSelectorBreadcrumb) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (breadcrumbs.size > 1) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .size(30.dp)
                    .lobbyPressable(shape = CircleShape, onClick = onNavigateUp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = PhosphorIcons.Bold.ArrowLeft,
                        contentDescription = "Up one folder",
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (showAllFilesChip) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.lobbyPressable(
                        shape = RoundedCornerShape(999.dp),
                        onClick = onResetToAllFiles
                    )
                ) {
                    Text(
                        text = "All Files",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
                if (breadcrumbs.isNotEmpty()) {
                    Icon(
                        imageVector = PhosphorIcons.Bold.CaretRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
            breadcrumbs.forEachIndexed { index, crumb ->
                val isCurrent = index == breadcrumbs.lastIndex
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isCurrent) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f)
                    },
                    contentColor = if (isCurrent) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.lobbyPressable(
                        shape = RoundedCornerShape(999.dp),
                        enabled = !isCurrent,
                        onClick = { onNavigateBreadcrumb(crumb) }
                    )
                ) {
                    Text(
                        text = crumb.label,
                        fontSize = 12.sp,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
                if (!isCurrent) {
                    Icon(
                        imageVector = PhosphorIcons.Bold.CaretRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
        if (canSelectCurrentFolder) {
            Surface(
                shape = CircleShape,
                color = if (isCurrentFolderSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer,
                contentColor = if (isCurrentFolderSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.lobbyPressable(shape = CircleShape, onClick = onSelectCurrentFolder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isCurrentFolderSelected) {
                        Icon(
                            imageVector = PhosphorIcons.Bold.Check,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                    Text(
                        text = if (isCurrentFolderSelected) "Folder Selected" else "Select Folder",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun SelectorFilterTabs(
    activeFilter: FileSelectorFilter,
    totalCount: Int,
    filesCount: Int,
    foldersCount: Int,
    onSelectFilter: (FileSelectorFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilterPillTab(
            label = "All ($totalCount)",
            icon = PhosphorIcons.Bold.File,
            selected = activeFilter == FileSelectorFilter.ALL,
            onClick = { onSelectFilter(FileSelectorFilter.ALL) },
            modifier = Modifier.weight(1f)
        )
        FilterPillTab(
            label = "Files ($filesCount)",
            icon = PhosphorIcons.Bold.BookOpen,
            selected = activeFilter == FileSelectorFilter.FILES,
            onClick = { onSelectFilter(FileSelectorFilter.FILES) },
            modifier = Modifier.weight(1f)
        )
        FilterPillTab(
            label = "Folders ($foldersCount)",
            icon = PhosphorIcons.Bold.FolderOpen,
            selected = activeFilter == FileSelectorFilter.FOLDERS,
            onClick = { onSelectFilter(FileSelectorFilter.FOLDERS) },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun FilterPillTab(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    val fg = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = CircleShape,
            color = bg,
            contentColor = fg,
            modifier = Modifier
                .fillMaxWidth()
                .lobbyPressable(shape = CircleShape, onClick = onClick)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = label,
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .width(if (selected) 34.dp else 0.dp)
                .height(2.5.dp)
                .clip(CircleShape)
                .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
        )
    }
}

@Composable
private fun SelectorSectionHeader(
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
private fun SelectorItemRow(
    node: FileSelectorNode,
    selected: Boolean,
    onRowClick: () -> Unit,
    onRowLongClick: () -> Unit,
    onToggleCheckbox: () -> Unit
) {
    val rowShape = RoundedCornerShape(16.dp)
    val rowBg = if (selected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
    } else {
        Color.Transparent
    }
    val icon = remember(node.isFolder, node.mimeType, node.name) {
        nodeIconFor(node)
    }
    val iconContainerBg = when {
        selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
        node.isFolder -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val iconTint = when {
        selected || node.isFolder -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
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

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(rowBg, rowShape)
            .combinedClickable(
                onClick = onRowClick,
                onLongClick = onRowLongClick
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(iconContainerBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(21.dp)
            )
        }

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

        SelectorCheckbox(
            checked = selected,
            onClick = onToggleCheckbox
        )
    }
}

@Composable
private fun SelectorCheckbox(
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
private fun SelectorBottomBar(
    selectedCount: Int,
    confirming: Boolean,
    onAddFolder: () -> Unit,
    onClear: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spec = LocalLobbyThemeSpec.current
    val barShape = RoundedCornerShape(28.dp)
    val barBg = MaterialTheme.colorScheme.surfaceContainerHigh

    Row(
        modifier = modifier
            .fillMaxWidth()
            .let {
                if (spec.isGlass) {
                    it.lobbyGlassSurface(barShape, spec, barBg, fillAlpha = 0.92f)
                } else {
                    it
                        .background(barBg, barShape)
                        .border(
                            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                            barShape
                        )
                }
            }
            .padding(start = 8.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .clip(CircleShape)
                .lobbyPressable(shape = CircleShape, onClick = onAddFolder)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = PhosphorIcons.Bold.FolderOpen,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(17.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "SAF Folder",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box(
            modifier = Modifier
                .width(1.dp)
                .height(22.dp)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        )

        val clearEnabled = selectedCount > 0 && !confirming
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .lobbyPressable(shape = CircleShape, enabled = clearEnabled, onClick = onClear)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = PhosphorIcons.Bold.Trash,
                contentDescription = null,
                tint = if (clearEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Clear",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (clearEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                maxLines = 1
            )
        }

        val doneEnabled = selectedCount > 0 && !confirming
        Surface(
            shape = CircleShape,
            color = if (doneEnabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = if (doneEnabled) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.lobbyPressable(shape = CircleShape, enabled = doneEnabled, onClick = onDone)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (confirming) {
                    LobbyLoadingBlob(size = 16.dp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Text(
                    text = if (confirming) "Adding…" else "Done ($selectedCount)",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun SelectorEmptyOrPermissionState(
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

private fun nodeIconFor(node: FileSelectorNode): ImageVector {
    if (node.isFolder) return PhosphorIcons.Bold.FolderOpen
    val lowerName = node.name.lowercase()
    return when {
        node.mimeType.startsWith("image/") -> PhosphorIcons.Bold.Image
        node.mimeType.startsWith("video/") -> PhosphorIcons.Bold.VideoCamera
        node.mimeType.startsWith("audio/") -> PhosphorIcons.Bold.MusicNote
        lowerName.endsWith(".kt") ||
            lowerName.endsWith(".java") ||
            lowerName.endsWith(".js") ||
            lowerName.endsWith(".ts") ||
            lowerName.endsWith(".tsx") ||
            lowerName.endsWith(".json") ||
            lowerName.endsWith(".xml") ||
            lowerName.endsWith(".html") ||
            lowerName.endsWith(".css") ||
            lowerName.endsWith(".py") -> PhosphorIcons.Bold.Code
        node.mimeType == "application/pdf" ||
            node.mimeType.startsWith("text/") ||
            lowerName.endsWith(".md") ||
            lowerName.endsWith(".txt") -> PhosphorIcons.Bold.BookOpen
        else -> PhosphorIcons.Bold.File
    }
}
