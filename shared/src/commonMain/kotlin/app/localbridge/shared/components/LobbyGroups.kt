package app.localbridge.shared.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.localbridge.shared.design.LocalLobbyMotion
import app.localbridge.shared.design.LocalLobbyThemeSpec
import app.localbridge.shared.design.lobbyGlassSurface
import app.localbridge.shared.design.lobbyPressable

/**
 * Grouped section container whose outer corner radius, item gap, surface fill/blur,
 * and border stroke come strictly from [LocalLobbyThemeSpec].
 */
@Composable
fun LobbySection(
    title: String? = null,
    accent: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val spec = LocalLobbyThemeSpec.current
    val sectionShape = RoundedCornerShape(spec.shapes.cardRadiusDp.dp)
    val baseBg = MaterialTheme.colorScheme.surfaceContainer
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = accent,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(sectionShape)
                .let {
                    if (spec.isGlass || spec.hasBorderStroke) {
                        it.lobbyGlassSurface(sectionShape, spec, baseBg)
                    } else it
                },
            verticalArrangement = Arrangement.spacedBy(spec.surfaces.itemSpacingDp.dp),
            content = content
        )
    }
}

/**
 * Segmented grouped list item whose outer/inner corner radii, corner morphing,
 * elevation, and container fill adapt cleanly to the active theme definition.
 */
@Composable
fun LobbyGroupItem(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val motion = LocalLobbyMotion.current
    val spec = LocalLobbyThemeSpec.current
    val isFirst = index == 0
    val isLast = index == count - 1
    val outer = spec.shapes.groupOuterRadiusDp.dp
    val inner = spec.shapes.groupInnerRadiusDp.dp
    val morph = spec.motion.cornerMorphOnSelect

    val topRadius by animateDpAsState(
        targetValue = if (isFirst || (selected && morph)) outer else inner,
        animationSpec = motion.fastSpatialDp,
        label = "groupTopRadius"
    )
    val bottomRadius by animateDpAsState(
        targetValue = if (isLast || (selected && morph)) outer else inner,
        animationSpec = motion.fastSpatialDp,
        label = "groupBottomRadius"
    )
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else containerColor,
        animationSpec = motion.defaultEffectsColor,
        label = "groupBg"
    )

    val shape = RoundedCornerShape(
        topStart = topRadius,
        topEnd = topRadius,
        bottomStart = bottomRadius,
        bottomEnd = bottomRadius
    )

    val interactiveModifier = if (onClick != null) {
        modifier
            .fillMaxWidth()
            .lobbyPressable(shape = shape, enabled = enabled, onClick = onClick)
    } else {
        modifier
            .fillMaxWidth()
            .clip(shape)
    }

    Surface(
        modifier = interactiveModifier,
        shape = shape,
        shadowElevation = if (spec.isGlass || spec.hasBorderStroke) 0.dp else spec.shadows.cardElevationDp.dp,
        color = if (spec.isGlass || spec.hasBorderStroke) {
            if (selected) bg.copy(alpha = 0.72f) else Color.Transparent
        } else {
            bg
        },
        contentColor = MaterialTheme.colorScheme.contentColorFor(bg).takeOrElse { MaterialTheme.colorScheme.onSurface }
    ) {
        content()
    }
}
