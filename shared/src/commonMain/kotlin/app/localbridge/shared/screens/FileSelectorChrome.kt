package app.localbridge.shared.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.components.LobbyDialog
import app.localbridge.shared.components.LobbyLoadingBlob
import app.localbridge.shared.components.LobbyTextField
import app.localbridge.shared.design.LocalLobbyThemeSpec
import app.localbridge.shared.design.lobbyGlassSurface
import app.localbridge.shared.design.lobbyPressable
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.ArrowLeft
import com.adamglin.phosphoricons.bold.BookOpen
import com.adamglin.phosphoricons.bold.CaretDown
import com.adamglin.phosphoricons.bold.CaretRight
import com.adamglin.phosphoricons.bold.Check
import com.adamglin.phosphoricons.bold.File
import com.adamglin.phosphoricons.bold.FolderOpen
import com.adamglin.phosphoricons.bold.HardDrives
import com.adamglin.phosphoricons.bold.Trash
import com.adamglin.phosphoricons.bold.X

@Composable
internal fun SelectorTopBar(
    allVisibleSelected: Boolean,
    hasVisibleItems: Boolean,
    onClose: () -> Unit,
    onToggleSelectAll: () -> Unit,
    onInvertSelection: () -> Unit,
    onOpenRegexSelect: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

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
        Box {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.padding(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = if (allVisibleSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        contentColor = if (allVisibleSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .size(32.dp)
                            .lobbyPressable(
                                shape = CircleShape,
                                enabled = hasVisibleItems,
                                onClick = onToggleSelectAll
                            )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = PhosphorIcons.Bold.Check,
                                contentDescription = if (allVisibleSelected) "Deselect all" else "Select all",
                                tint = if (!hasVisibleItems) {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                } else if (allVisibleSelected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .lobbyPressable(
                                shape = CircleShape,
                                enabled = hasVisibleItems,
                                onClick = { menuExpanded = true }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = PhosphorIcons.Bold.CaretDown,
                            contentDescription = "Selection options",
                            tint = if (hasVisibleItems) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false }
            ) {
                DropdownMenuItem(
                    text = { Text(if (allVisibleSelected) "Deselect all" else "Select all") },
                    onClick = {
                        menuExpanded = false
                        onToggleSelectAll()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Invert selection") },
                    onClick = {
                        menuExpanded = false
                        onInvertSelection()
                    }
                )
                DropdownMenuItem(
                    text = { Text("Regex select (Advanced)") },
                    onClick = {
                        menuExpanded = false
                        onOpenRegexSelect()
                    }
                )
            }
        }
    }
}

@Composable
internal fun SelectorSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onOpenSystemPicker: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spec = LocalLobbyThemeSpec.current
    val shape = RoundedCornerShape(999.dp)
    val bg = MaterialTheme.colorScheme.surfaceContainerHigh
    val iconColor = MaterialTheme.colorScheme.onSurfaceVariant
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val pillInteraction = remember { MutableInteractionSource() }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(46.dp)
                .clip(shape)
                .let {
                    if (spec.isGlass) {
                        it.lobbyGlassSurface(shape, spec, bg, fillAlpha = 0.85f)
                    } else {
                        it.background(bg, shape)
                    }
                }
                .clickable(
                    interactionSource = pillInteraction,
                    indication = null
                ) {
                    focusRequester.requestFocus()
                    keyboardController?.show()
                }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SearchGlyph(color = iconColor, modifier = Modifier.size(18.dp))
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 14.sp
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    }
                ),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .focusRequester(focusRequester),
                decorationBox = { innerTextField ->
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = "Search files or folders...",
                                color = iconColor.copy(alpha = 0.8f),
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        innerTextField()
                    }
                }
            )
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
internal fun SearchGlyph(color: Color, modifier: Modifier = Modifier) {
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
internal fun SelectorBreadcrumbs(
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
internal fun SelectorFilterTabs(
    activeFilter: FileSelectorFilter,
    totalCount: Int,
    filesCount: Int,
    foldersCount: Int,
    viewStyle: FileViewStyle,
    sortBy: FileSortBy,
    sortAscending: Boolean,
    onSelectFilter: (FileSelectorFilter) -> Unit,
    onSelectViewStyle: (FileViewStyle) -> Unit,
    onChangeSort: (FileSortBy, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var sortMenuOpen by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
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
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    modifier = Modifier.lobbyPressable(shape = CircleShape) { sortMenuOpen = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "Sort: ${sortBy.label} ${if (sortAscending) "↑" else "↓"}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                        Icon(
                            imageVector = PhosphorIcons.Bold.CaretDown,
                            contentDescription = "Change sort",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
                DropdownMenu(
                    expanded = sortMenuOpen,
                    onDismissRequest = { sortMenuOpen = false }
                ) {
                    FileSortBy.values().forEach { option ->
                        val selected = option == sortBy
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (selected) "${option.label} (${if (sortAscending) "Ascending" else "Descending"})" else option.label,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            onClick = {
                                sortMenuOpen = false
                                val nextAsc = if (option == sortBy) !sortAscending else (option == FileSortBy.NAME || option == FileSortBy.TYPE)
                                onChangeSort(option, nextAsc)
                            }
                        )
                    }
                }
            }

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.padding(2.dp),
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
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                ViewStyleGlyph(
                                    style = style,
                                    color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(12.dp)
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
internal fun ViewStyleGlyph(style: FileViewStyle, color: Color, modifier: Modifier = Modifier) {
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
                    size = Size(size.width * 0.28f, size.height * 0.64f),
                    cornerRadius = CornerRadius(2.dp.toPx())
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
                val r = CornerRadius(2.dp.toPx())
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
                        size = Size(s, s),
                        cornerRadius = r
                    )
                }
            }
        }
    }
}

@Composable
internal fun FilterPillTab(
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
internal fun SelectorBottomBar(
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
            .padding(start = 6.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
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
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = PhosphorIcons.Bold.HardDrives,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "SAF Folder",
                    fontSize = 12.sp,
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
                .height(20.dp)
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        )

        val clearEnabled = selectedCount > 0 && !confirming
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .lobbyPressable(shape = CircleShape, enabled = clearEnabled, onClick = onClear)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = PhosphorIcons.Bold.Trash,
                contentDescription = null,
                tint = if (clearEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "Clear",
                fontSize = 12.sp,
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
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (confirming) {
                    LobbyLoadingBlob(size = 16.dp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Text(
                    text = if (confirming) "Preparing…" else "Done ($selectedCount)",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
internal fun RegexSelectionDialog(
    visibleItems: List<FileSelectorNode>,
    onApplyMatches: (List<FileSelectorNode>) -> Unit,
    onDismissRequest: () -> Unit
) {
    var pattern by remember { mutableStateOf("") }
    val presets = remember { listOf("\\.apk$", "\\.(jpg|png|webp)$", "\\.pdf$", "^IMG_") }
    val compiled = remember(pattern) {
        if (pattern.isBlank()) {
            Result.success<Regex?>(null)
        } else {
            runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }
        }
    }
    val regex = compiled.getOrNull()
    val errorText = compiled.exceptionOrNull()?.message
    val matches = remember(visibleItems, regex) {
        if (regex == null) emptyList() else visibleItems.filter { regex.containsMatchIn(it.name) }
    }

    LobbyDialog(
        onDismissRequest = onDismissRequest,
        title = { Text("Regex select") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Match visible files & folders by pattern (case-insensitive).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LobbyTextField(
                    value = pattern,
                    onValueChange = { pattern = it },
                    placeholder = { Text("e.g. .*\\.apk$") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { preset ->
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.lobbyPressable(shape = CircleShape) { pattern = preset }
                        ) {
                            Text(
                                text = preset,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
                when {
                    errorText != null -> Text(
                        text = "Invalid regex: $errorText",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    pattern.isNotBlank() -> Text(
                        text = "Matches ${matches.size} of ${visibleItems.size} visible items",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = matches.isNotEmpty(),
                onClick = { onApplyMatches(matches) }
            ) {
                Text("Select (${matches.size})")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text("Cancel")
            }
        }
    )
}
