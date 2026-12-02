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
 * Orion-inspired grouped section container: optional tinted title above a `28.dp`-clipped
 * column with `2.dp` gaps between [LobbyGroupItem] rows.
 */
@Composable
fun LobbySection(
    title: String? = null,
    accent: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val spec = LocalLobbyThemeSpec.current
    val sectionShape = RoundedCornerShape(if (spec.isGlass) 22.dp else 28.dp)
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
                .let { if (spec.isGlass) it.lobbyGlassSurface(sectionShape, spec, baseBg) else it },
            verticalArrangement = Arrangement.spacedBy(if (spec.isGlass) 1.dp else 2.dp),
            content = content
        )
    }
}

/**
 * Segmented grouped list item using `20.dp` outer / `4.dp` inner corners,
 * morphing both ends to `20.dp` with `secondaryContainer` when [selected].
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

    val topRadius by animateDpAsState(
        targetValue = if (isFirst || selected) 20.dp else 4.dp,
        animationSpec = motion.fastSpatialDp,
        label = "groupTopRadius"
    )
    val bottomRadius by animateDpAsState(
        targetValue = if (isLast || selected) 20.dp else 4.dp,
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
        color = if (spec.isGlass) {
            if (selected) bg.copy(alpha = 0.72f) else Color.Transparent
        } else {
            bg
        },
        contentColor = MaterialTheme.colorScheme.contentColorFor(bg).takeOrElse { MaterialTheme.colorScheme.onSurface }
    ) {
        content()
    }
}
