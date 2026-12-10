package app.localbridge.shared.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.components.LobbyFluidSheet
import app.localbridge.shared.components.LobbyLoadingBlob
import app.localbridge.shared.design.lobbyPressable
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.HardDrives
import kotlinx.coroutines.delay

/**
 * Unified modal sheet for browsing and selecting both files and folders together.
 * Folders open when tapped on the row and select recursively when toggled via checkbox
 * or long-press; files toggle selection on row or checkbox tap.
 */
@Composable
fun FileSelectorSheet(
    nodes: List<FileSelectorNode>,
    breadcrumbs: List<FileSelectorBreadcrumb>,
    isSelected: (String) -> Boolean,
    totalSelectedCount: Int,
    selectedCountProvider: () -> Int = { totalSelectedCount },
    loading: Boolean,
    confirming: Boolean,
    hasStorageAccess: Boolean,
    viewStyle: FileViewStyle = FileViewStyle.DETAIL,
    onSelectViewStyle: (FileViewStyle) -> Unit = {},
    sortBy: FileSortBy = FileSortBy.NAME,
    sortAscending: Boolean = true,
    onChangeSort: (FileSortBy, Boolean) -> Unit = { _, _ -> },
    scrollMemory: MutableMap<String, Pair<Int, Int>> = remember { mutableMapOf() },
    bottomInsetDp: Dp = 24.dp,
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
    onInvertVisibleSelection: (List<FileSelectorNode>) -> Unit = {},
    onSelectMatchingVisible: (List<FileSelectorNode>) -> Unit = onSelectAllVisible,
    onClearAll: () -> Unit,
    onAddFolder: () -> Unit,
    onOpenSystemPicker: () -> Unit,
    onRequestStorageAccess: () -> Unit,
    onConfirmSelection: () -> Unit,
    onDismissRequest: () -> Unit
) {
    val feedback = LocalFeedback.current

    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(FileSelectorFilter.ALL) }
    var foldersExpanded by remember { mutableStateOf(true) }
    var filesExpanded by remember { mutableStateOf(true) }
    var confirmCloseHint by remember { mutableStateOf(false) }
    var showRegexDialog by remember { mutableStateOf(false) }

    // Keep reactive copies inside FileSelectorSheet so Dialog sub-composition updates immediately on tap.
    var currentViewStyle by remember(viewStyle) { mutableStateOf(viewStyle) }
    var currentSortBy by remember(sortBy) { mutableStateOf(sortBy) }
    var currentSortAscending by remember(sortAscending) { mutableStateOf(sortAscending) }

    LaunchedEffect(confirmCloseHint) {
        if (confirmCloseHint) {
            delay(2200)
            confirmCloseHint = false
        }
    }

    val currentFolderKey = breadcrumbs.lastOrNull()?.id ?: (activeSafRootId ?: "root")
    val savedScroll = scrollMemory[currentFolderKey] ?: (0 to 0)
    val keyedListState = key(currentFolderKey) {
        rememberLazyListState(
            initialFirstVisibleItemIndex = savedScroll.first,
            initialFirstVisibleItemScrollOffset = savedScroll.second
        )
    }
    val keyedGridState = key(currentFolderKey) {
        rememberLazyGridState(
            initialFirstVisibleItemIndex = savedScroll.first,
            initialFirstVisibleItemScrollOffset = savedScroll.second
        )
    }

    LaunchedEffect(currentFolderKey) {
        confirmCloseHint = false
    }

    LaunchedEffect(searchQuery) {
        if (currentViewStyle == FileViewStyle.GRID) {
            keyedGridState.scrollToItem(0)
        } else {
            keyedListState.scrollToItem(0)
        }
    }

    LaunchedEffect(currentFolderKey, keyedListState, keyedGridState, currentViewStyle) {
        snapshotFlow {
            if (currentViewStyle == FileViewStyle.GRID) {
                keyedGridState.firstVisibleItemIndex to keyedGridState.firstVisibleItemScrollOffset
            } else {
                keyedListState.firstVisibleItemIndex to keyedListState.firstVisibleItemScrollOffset
            }
        }.collect { pos ->
            scrollMemory[currentFolderKey] = pos
        }
    }

    val filteredBySearch = remember(nodes, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) nodes else nodes.filter { it.name.contains(q, ignoreCase = true) }
    }
    val allFolders = remember(filteredBySearch, currentSortBy, currentSortAscending) {
        sortSelectorNodes(filteredBySearch.filter { it.isFolder }, currentSortBy, currentSortAscending)
    }
    val allFiles = remember(filteredBySearch, currentSortBy, currentSortAscending) {
        sortSelectorNodes(filteredBySearch.filter { !it.isFolder }, currentSortBy, currentSortAscending)
    }
    val visibleItems = remember(activeFilter, allFolders, allFiles) {
        when (activeFilter) {
            FileSelectorFilter.ALL -> allFolders + allFiles
            FileSelectorFilter.FILES -> allFiles
            FileSelectorFilter.FOLDERS -> allFolders
        }
    }
    val allVisibleSelected = visibleItems.isNotEmpty() && visibleItems.all { isSelected(it.id) }

    LobbyFluidSheet(
        onDismissRequest = onDismissRequest,
        fractionHeight = 0.94f,
        dismissThresholdFraction = 0.90f,
        bottomInsetDp = bottomInsetDp,
        onBackPress = { closeSheet ->
            if (breadcrumbs.size > 1) {
                confirmCloseHint = false
                feedback.selection()
                onNavigateUp()
            } else if (confirmCloseHint) {
                closeSheet()
            } else {
                feedback.playHaptic(HapticEvent.LIGHT)
                confirmCloseHint = true
            }
        },
        headerContent = { closeSheet ->
            SelectorTopBar(
                allVisibleSelected = allVisibleSelected,
                hasVisibleItems = visibleItems.isNotEmpty(),
                onClose = closeSheet,
                onToggleSelectAll = {
                    feedback.selection()
                    onSelectAllVisible(visibleItems)
                },
                onInvertSelection = {
                    feedback.selection()
                    onInvertVisibleSelection(visibleItems)
                },
                onOpenRegexSelect = {
                    feedback.selection()
                    showRegexDialog = true
                }
            )
        }
    ) { _ ->
        Spacer(Modifier.height(6.dp))

        SelectorSearchBar(
            query = searchQuery,
            onQueryChange = { searchQuery = it },
            onOpenSystemPicker = {
                feedback.selection()
                onOpenSystemPicker()
            },
            modifier = Modifier.padding(horizontal = 14.dp)
        )

        if (savedSafRoots.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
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
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = PhosphorIcons.Bold.HardDrives,
                                contentDescription = null,
                                tint = if (isActive) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp)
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
            Spacer(Modifier.height(6.dp))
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
                modifier = Modifier.padding(horizontal = 14.dp)
            )
        }

        Spacer(Modifier.height(6.dp))

        SelectorFilterTabs(
            activeFilter = activeFilter,
            totalCount = filteredBySearch.size,
            filesCount = allFiles.size,
            foldersCount = allFolders.size,
            viewStyle = currentViewStyle,
            sortBy = currentSortBy,
            sortAscending = currentSortAscending,
            onSelectFilter = {
                feedback.selection()
                activeFilter = it
            },
            onSelectViewStyle = { style ->
                feedback.selection()
                currentViewStyle = style
                onSelectViewStyle(style)
            },
            onChangeSort = { newSort, asc ->
                feedback.selection()
                currentSortBy = newSort
                currentSortAscending = asc
                onChangeSort(newSort, asc)
            },
            modifier = Modifier.padding(horizontal = 14.dp)
        )

        Spacer(Modifier.height(4.dp))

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
                currentViewStyle == FileViewStyle.GRID -> {
                    LazyVerticalGrid(
                        state = keyedGridState,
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
                                        selected = isSelected(folder.id),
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
                                        selected = isSelected(file.id),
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
                        state = keyedListState,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(if (currentViewStyle == FileViewStyle.LIST) 2.dp else 4.dp)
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
                                        selected = isSelected(folder.id),
                                        compactList = currentViewStyle == FileViewStyle.LIST,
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
                                        selected = isSelected(file.id),
                                        compactList = currentViewStyle == FileViewStyle.LIST,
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
            if (confirming) {
                val confirmingCount = selectedCountProvider()
                val blockInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.42f))
                        .clickable(
                            interactionSource = blockInteraction,
                            indication = null,
                            onClick = {}
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 6.dp,
                        modifier = Modifier.padding(horizontal = 28.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            LobbyLoadingBlob(size = 38.dp, color = MaterialTheme.colorScheme.primary)
                            Text(
                                text = "Preparing files…",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Collecting $confirmingCount selected item(s)…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(visible = confirmCloseHint) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .fillMaxWidth()
            ) {
                Text(
                    text = "Press back again to close file browser",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        SelectorBottomBar(
            selectedCount = selectedCountProvider(),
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
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
        )

        if (showRegexDialog) {
            RegexSelectionDialog(
                visibleItems = visibleItems,
                onApplyMatches = { matches ->
                    feedback.playHaptic(HapticEvent.MEDIUM)
                    onSelectMatchingVisible(matches)
                    showRegexDialog = false
                },
                onDismissRequest = { showRegexDialog = false }
            )
        }
    }
}
