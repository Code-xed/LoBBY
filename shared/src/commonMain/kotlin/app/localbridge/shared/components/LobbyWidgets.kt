package app.localbridge.shared.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.design.AnimationMode
import app.localbridge.shared.design.LocalAnimationMode
import app.localbridge.shared.design.LocalLobbyThemeSpec
import app.localbridge.shared.design.lobbyGlassSurface
import app.localbridge.shared.design.rememberLobbyClock
import app.localbridge.shared.screens.QueuedSendFileUi
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.File
import com.adamglin.phosphoricons.bold.Image
import com.adamglin.phosphoricons.bold.MusicNote
import com.adamglin.phosphoricons.bold.VideoCamera
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Full-width 56 dp primary action button that swaps its leading icon for [LobbyLoadingBlob]
 * while [loading] is true.
 */
@Composable
fun LobbyPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    loading: Boolean = false,
    enabled: Boolean = true
) {
    val spec = LocalLobbyThemeSpec.current
    val btnShape = if (spec.isGlass) RoundedCornerShape(16.dp) else CircleShape
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = btnShape,
        colors = if (spec.isGlass) {
            ButtonDefaults.buttonColors(
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                disabledContainerColor = Color.Transparent,
                disabledContentColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.45f)
            )
        } else {
            ButtonDefaults.buttonColors()
        },
        contentPadding = PaddingValues(horizontal = 20.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .let {
                if (spec.isGlass) {
                    it.lobbyGlassSurface(
                        shape = btnShape,
                        spec = spec,
                        baseColor = MaterialTheme.colorScheme.primary,
                        fillAlpha = 0.86f
                    )
                } else it
            }
    ) {
        if (loading) {
            LobbyLoadingBlob(size = 22.dp, color = MaterialTheme.colorScheme.onPrimary)
            Spacer(Modifier.width(10.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    }
}

/**
 * Authored 3-lobe morphing loading blob driven by [rememberLobbyClock].
 */
@Composable
fun LobbyLoadingBlob(
    size: Dp = 44.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    val clock by rememberLobbyClock()
    val spec = LocalLobbyThemeSpec.current
    val mode = LocalAnimationMode.current

    if (spec.useCupertinoSpinner) {
        val activeTick = if (mode == AnimationMode.FULL) ((clock * 12f).toInt() % 12) else 0
        Canvas(modifier.size(size)) {
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val outerR = this.size.minDimension * 0.44f
            val innerR = this.size.minDimension * 0.22f
            val strokeW = (this.size.minDimension * 0.085f).coerceAtLeast(1.5f)
            for (i in 0 until 12) {
                val angle = (i * 30f - 90f) * (PI.toFloat() / 180f)
                val dist = (i - activeTick + 12) % 12
                val alpha = 0.20f + 0.80f * (dist / 11f)
                val sx = cx + innerR * cos(angle)
                val sy = cy + innerR * sin(angle)
                val ex = cx + outerR * cos(angle)
                val ey = cy + outerR * sin(angle)
                drawLine(
                    color = color.copy(alpha = alpha),
                    start = Offset(sx, sy),
                    end = Offset(ex, ey),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
            }
        }
        return
    }

    val t = clock * (2f * PI.toFloat() / 1.4f)

    Canvas(modifier.size(size)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val baseR = this.size.minDimension * 0.36f
        val path = Path()
        val steps = 64
        for (i in 0..steps) {
            val theta = (i.toFloat() / steps) * (2f * PI.toFloat())
            val radius = baseR * (1f + 0.12f * sin(3f * theta + t) + 0.06f * sin(5f * theta - 1.3f * t))
            val x = cx + radius * cos(theta)
            val y = cy + radius * sin(theta)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        drawPath(path = path, color = color)
    }
}

/**
 * Centered empty state with a 96 dp illustration slot and 64 dp vertical padding.
 */
@Composable
fun LobbyEmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    illustration: @Composable () -> Unit = { LobbyLoadingBlob(size = 72.dp, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)) }
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(32.dp)),
            contentAlignment = Alignment.Center
        ) {
            illustration()
        }
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/**
 * Overlapping stack of up to 3 file MIME tiles with an optional `+N` overflow badge.
 */
@Composable
fun FilePreviewStack(
    files: List<QueuedSendFileUi>,
    modifier: Modifier = Modifier
) {
    val visible = files.take(3)
    val overflow = (files.size - visible.size).coerceAtLeast(0)
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.height(56.dp)) {
            visible.forEachIndexed { index, file ->
                val icon = when {
                    file.mimeType.startsWith("audio/") || file.name.endsWith(".mp3", true) || file.name.endsWith(".flac", true) || file.name.endsWith(".wav", true) -> PhosphorIcons.Bold.MusicNote
                    file.mimeType.startsWith("image/") -> PhosphorIcons.Bold.Image
                    file.mimeType.startsWith("video/") -> PhosphorIcons.Bold.VideoCamera
                    else -> PhosphorIcons.Bold.File
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = when (index) {
                        0 -> MaterialTheme.colorScheme.primaryContainer
                        1 -> MaterialTheme.colorScheme.secondaryContainer
                        else -> MaterialTheme.colorScheme.tertiaryContainer
                    },
                    modifier = Modifier
                        .offset(x = (index * 22).dp)
                        .size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = file.name,
                            tint = when (index) {
                                0 -> MaterialTheme.colorScheme.onPrimaryContainer
                                1 -> MaterialTheme.colorScheme.onSecondaryContainer
                                else -> MaterialTheme.colorScheme.onTertiaryContainer
                            },
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
        if (overflow > 0) {
            Spacer(Modifier.width(((visible.size - 1).coerceAtLeast(0) * 22 + 12).dp))
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text(
                    "+$overflow",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
