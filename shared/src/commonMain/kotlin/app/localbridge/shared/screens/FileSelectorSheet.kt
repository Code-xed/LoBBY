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
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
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
    viewStyle: FileViewStyle = FileViewStyle.DETAIL,
    onSelectViewStyle: (FileViewStyle) -> Unit = {},
    thumbnailLoader: suspend (FileSelectorNode) -> ImageBitmap? = { null },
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

    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val currentFolderKey = breadcrumbs.lastOrNull()?.id ?: (activeSafRootId ?: "root")
    val scrollHistory = remember { mutableMapOf<String, Pair<Int, Int>>() }
    var previousFolderKey by remember { mutableStateOf(currentFolderKey) }
    var previousDepth by remember { mutableStateOf(breadcrumbs.size) }

    LaunchedEffect(currentFolderKey) {
        if (currentFolderKey == previousFolderKey) return@LaunchedEffect
        // Save the folder we are leaving so navigating back can restore its position.
        scrollHistory[previousFolderKey] = if (viewStyle == FileViewStyle.GRID) {
            gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset
        } else {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }
        val wentBack = breadcrumbs.size < previousDepth
        val targetScroll = if (wentBack) scrollHistory[currentFolderKey] else null
        if (targetScroll != null) {
            listState.scrollToItem(targetScroll.first, targetScroll.second)
            gridState.scrollToItem(targetScroll.first, targetScroll.second)
        } else {
            listState.scrollToItem(0, 0)
            gridState.scrollToItem(0, 0)
        }
        previousFolderKey = currentFolderKey
        previousDepth = breadcrumbs.size
    }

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
                                onDragStopped = {
                                    if (isClosing) return@draggable
                                    // Strongly biased to stay open: only dismiss when dragged down >= 90%.
                                    if (offsetY.value >= sheetHeightPx * 0.90f) {
                                        closeSheet()
                                    } else {
                                        snapBackOpen()
                                    }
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
                            color = if (isActive) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = if (isActive) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            border = BorderStroke(
                                1.dp,
                                if (isActive) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            ),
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
                                    imageVector = PhosphorIcons.Bold.HardDrives,
                                    contentDescription = null,
                                    tint = if (isActive) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "SAF · ${safRoot.label}",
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
                viewStyle = viewStyle,
                onSelectFilter = {
                    feedback.selection()
                    activeFilter = it
                },
                onSelectViewStyle = {
                    feedback.selection()
                    onSelectViewStyle(it)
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
                    viewStyle == FileViewStyle.GRID -> {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Adaptive(minSize = 108.dp),
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (activeFilter != FileSelectorFilter.FILES && allFolders.isNotEmpty()) {
                                item(key = "header-folders", span = { GridItemSpan(maxLineSpan) }) {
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
                                    gridItems(allFolders, key = { "folder-${it.id}" }) { folder ->
                                        SelectorGridCard(
                                            node = folder,
                                            selected = folder.id in selectedIds,
                                            thumbnailLoader = thumbnailLoader,
                                            onCardClick = {
                                                feedback.selection()
                                                onOpenFolder(folder)
                                            },
                                            onCardLongClick = {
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
                                item(key = "header-files", span = { GridItemSpan(maxLineSpan) }) {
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
                                    gridItems(allFiles, key = { "file-${it.id}" }) { file ->
                                        SelectorGridCard(
                                            node = file,
                                            selected = file.id in selectedIds,
                                            thumbnailLoader = thumbnailLoader,
                                            onCardClick = {
                                                feedback.selection()
                                                onToggleSelect(file)
                                            },
                                            onCardLongClick = {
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
                    else -> {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(if (viewStyle == FileViewStyle.LIST) 2.dp else 4.dp)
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
                                            compactList = viewStyle == FileViewStyle.LIST,
                                            thumbnailLoader = thumbnailLoader,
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
                                            compactList = viewStyle == FileViewStyle.LIST,
                                            thumbnailLoader = thumbnailLoader,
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
    viewStyle: FileViewStyle,
    onSelectFilter: (FileSelectorFilter) -> Unit,
    onSelectViewStyle: (FileViewStyle) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FileViewStyle.values().forEach { style ->
                        val active = style == viewStyle
                        Surface(
                            shape = CircleShape,
                            color = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            contentColor = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.lobbyPressable(shape = CircleShape) {
                                onSelectViewStyle(style)
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                ViewStyleGlyph(
                                    style = style,
                                    color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = style.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewStyleGlyph(style: FileViewStyle, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val stroke = 1.6.dp.toPx()
        when (style) {
            FileViewStyle.LIST -> {
                val ys = listOf(0.24f, 0.50f, 0.76f)
                ys.forEach { y ->
                    drawLine(
                        color = color,
                        start = Offset(size.width * 0.12f, size.height * y),
                        end = Offset(size.width * 0.88f, size.height * y),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                }
            }
            FileViewStyle.DETAIL -> {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(size.width * 0.1f, size.height * 0.18f),
                    size = androidx.compose.ui.geometry.Size(size.width * 0.28f, size.height * 0.64f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx())
                )
                drawLine(
                    color = color,
                    start = Offset(size.width * 0.48f, size.height * 0.34f),
                    end = Offset(size.width * 0.90f, size.height * 0.34f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = color,
                    start = Offset(size.width * 0.48f, size.height * 0.66f),
                    end = Offset(size.width * 0.78f, size.height * 0.66f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
            }
            FileViewStyle.GRID -> {
                val s = size.minDimension * 0.34f
                val r = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx())
                val coords = listOf(
                    Offset(size.width * 0.12f, size.height * 0.12f),
                    Offset(size.width * 0.54f, size.height * 0.12f),
                    Offset(size.width * 0.12f, size.height * 0.54f),
                    Offset(size.width * 0.54f, size.height * 0.54f)
                )
                coords.forEach { topLeft ->
                    drawRoundRect(
                        color = color,
                        topLeft = topLeft,
                        size = androidx.compose.ui.geometry.Size(s, s),
                        cornerRadius = r
                    )
                }
            }
        }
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
            .padding(horizontal = 10.dp, vertical = if (compactList) 6.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (compactList) 10.dp else 12.dp)
    ) {
        NodePreviewBadge(
            node = node,
            selected = selected,
            sizeDp = if (compactList) 36 else 46,
            cornerDp = if (compactList) 10 else 13,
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
private fun SelectorGridCard(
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
private fun NodePreviewBadge(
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

private data class FileEmblemStyle(
    val icon: ImageVector,
    val accent: Color,
    val extTag: String
)

private fun fileEmblemStyle(node: FileSelectorNode): FileEmblemStyle {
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
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
            modifier = Modifier
                .weight(1f)
                .lobbyPressable(shape = CircleShape, onClick = onAddFolder)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = PhosphorIcons.Bold.HardDrives,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "SAF Folder",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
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
