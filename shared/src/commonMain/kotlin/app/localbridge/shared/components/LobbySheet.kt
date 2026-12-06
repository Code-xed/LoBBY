package app.localbridge.shared.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.localbridge.shared.design.LocalLobbyThemeSpec
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Allows buttons inside [LobbySheet] to trigger the animated hide transition
 * before invoking `onDismissRequest`.
 */
val LocalSheetClose = compositionLocalOf<() -> Unit> { {} }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LobbySheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val closeSheet: () -> Unit = {
        scope.launch {
            sheetState.hide()
            onDismissRequest()
        }
    }

    val spec = LocalLobbyThemeSpec.current
    val sheetBg = if (spec.surfaces.translucentSurfaces) {
        MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = spec.surfaces.sheetFillAlpha)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val topRadius = spec.shapes.sheetTopRadiusDp.dp

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = topRadius, topEnd = topRadius),
        containerColor = sheetBg,
        contentColor = MaterialTheme.colorScheme.onSurface,
        scrimColor = Color.Black.copy(alpha = spec.surfaces.scrimAlpha),
        tonalElevation = spec.shadows.sheetElevationDp.dp,
        sheetMaxWidth = 640.dp,
        modifier = modifier
    ) {
        CompositionLocalProvider(LocalSheetClose provides closeSheet) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                content = content
            )
        }
    }
}

@Composable
fun SheetHeader(
    title: String,
    icon: ImageVector,
    accent: Color = MaterialTheme.colorScheme.primary,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TonalIconChip(icon = icon, accent = accent, sizeDp = 44)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * Fluid spring-driven modal sheet that strongly resists accidental collapse:
 * dragging the top handle/header only dismisses when pulled down at least 90%
 * of the sheet height (or when tapping outside on the scrim); otherwise it
 * springs fluidly back open.
 */
@Composable
fun LobbyFluidSheet(
    onDismissRequest: () -> Unit,
    fractionHeight: Float = 0.88f,
    dismissThresholdFraction: Float = 0.90f,
    onBackPress: ((closeSheet: () -> Unit) -> Unit)? = null,
    headerContent: @Composable ColumnScope.(closeSheet: () -> Unit) -> Unit = {},
    bodyContent: @Composable ColumnScope.(closeSheet: () -> Unit) -> Unit
) {
    val scope = rememberCoroutineScope()
    val spec = LocalLobbyThemeSpec.current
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

    val sheetBg = if (spec.surfaces.translucentSurfaces) {
        MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = spec.surfaces.sheetFillAlpha)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }
    val topRadius = spec.shapes.sheetTopRadiusDp.dp
    val dragProgress = (offsetY.value / sheetHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val dynamicScrimAlpha = spec.surfaces.scrimAlpha * (1f - dragProgress)
    val scrimInteraction = remember { MutableInteractionSource() }
    // Capture host window's navigation bar inset because Dialog windows can report 0dp on edge-to-edge API 35.
    val hostNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val safeBottomPadding = if (hostNavBottom > 12.dp) hostNavBottom + 6.dp else 18.dp

    Dialog(
        onDismissRequest = {
            if (onBackPress != null) {
                onBackPress(closeSheet)
            } else {
                closeSheet()
            }
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnClickOutside = false
        )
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
                    .fillMaxHeight(fractionHeight)
                    .widthIn(max = 680.dp)
                    .onSizeChanged { size ->
                        if (size.height > 0) sheetHeightPx = size.height.toFloat()
                    }
                    .offset { IntOffset(0, offsetY.value.roundToInt()) }
            ) {
                CompositionLocalProvider(LocalSheetClose provides closeSheet) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = safeBottomPadding)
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
                                        if (offsetY.value >= sheetHeightPx * dismissThresholdFraction) {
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
                            headerContent(closeSheet)
                        }
                        bodyContent(closeSheet)
                    }
                }
            }
        }
    }
}
