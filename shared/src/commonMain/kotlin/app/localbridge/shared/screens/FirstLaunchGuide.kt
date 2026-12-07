package app.localbridge.shared.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.localbridge.shared.components.LobbyOutlinedButton
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.components.TonalIconChip
import app.localbridge.shared.design.LocalLobbyThemeSpec
import app.localbridge.shared.design.lobbyGlassSurface
import app.localbridge.shared.design.lobbyPressable
import app.localbridge.shared.feedback.LocalFeedback
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Broadcast
import com.adamglin.phosphoricons.bold.Check
import com.adamglin.phosphoricons.bold.FolderOpen
import com.adamglin.phosphoricons.bold.QrCode
import com.adamglin.phosphoricons.bold.ShieldCheck
import kotlinx.coroutines.launch

/** Platform-neutral permission status shown on the final slide of [FirstLaunchGuideOverlay]. */
data class GuidePermissionItem(
    val id: String,
    val title: String,
    val description: String,
    val granted: Boolean,
    val icon: ImageVector,
    val accent: Color,
    val onRequest: () -> Unit
)

/**
 * Full-screen interactive first-launch guide shown after the splash animation finishes.
 * Features 4 slides (Welcome, Quick Start, Security & Speed, and skippable Permissions)
 * with custom animated vector/Canvas illustrations.
 */
@Composable
fun FirstLaunchGuideOverlay(
    permissions: List<GuidePermissionItem>,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pagerState = rememberPagerState(pageCount = { 4 })
    val scope = rememberCoroutineScope()
    val feedback = LocalFeedback.current
    val spec = LocalLobbyThemeSpec.current

    Surface(
        modifier = modifier
            .fillMaxSize()
            .zIndex(30f),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Text(
                        text = "LoBBY Guide · ${pagerState.currentPage + 1}/4",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                TextButton(
                    onClick = {
                        feedback.selection()
                        onFinish()
                    }
                ) {
                    Text("Skip", fontWeight = FontWeight.SemiBold)
                }
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) { page ->
                when (page) {
                    0 -> WelcomeSlide()
                    1 -> QuickStartSlide()
                    2 -> SecuritySpeedSlide()
                    else -> PermissionsSlide(permissions = permissions)
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(4) { idx ->
                    val active = idx == pagerState.currentPage
                    val dotWidth by animateDpAsState(targetValue = if (active) 24.dp else 8.dp, label = "guideDot")
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .width(dotWidth)
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            )
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedVisibility(visible = pagerState.currentPage > 0) {
                    LobbyOutlinedButton(
                        onClick = {
                            feedback.selection()
                            scope.launch {
                                pagerState.animateScrollToPage((pagerState.currentPage - 1).coerceAtLeast(0))
                            }
                        }
                    ) {
                        Text("Back", fontWeight = FontWeight.SemiBold)
                    }
                }
                val isLast = pagerState.currentPage == 3
                val allGranted = permissions.all { it.granted }
                LobbyPrimaryButton(
                    text = when {
                        !isLast -> "Next"
                        allGranted -> "Get Started"
                        else -> "Skip for now & Start"
                    },
                    compact = true,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        feedback.selection()
                        if (isLast) {
                            onFinish()
                        } else {
                            scope.launch {
                                pagerState.animateScrollToPage(pagerState.currentPage + 1)
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun WelcomeSlide() {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val transition = rememberInfiniteTransition(label = "welcomeRadar")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "pulse"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(210.dp)
                .padding(8.dp)
        ) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension * 0.46f

            drawCircle(
                brush = Brush.radialGradient(
                    listOf(primary.copy(alpha = 0.22f), tertiary.copy(alpha = 0.08f), Color.Transparent),
                    center = c,
                    radius = maxR
                ),
                radius = maxR,
                center = c
            )
            listOf(0.38f, 0.64f, 0.90f).forEach { frac ->
                drawCircle(
                    color = primary.copy(alpha = 0.26f),
                    radius = maxR * frac,
                    center = c,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
            val waveR = maxR * (0.28f + 0.68f * pulse)
            drawCircle(
                color = tertiary.copy(alpha = (1f - pulse) * 0.65f),
                radius = waveR,
                center = c,
                style = Stroke(width = 2.5.dp.toPx())
            )
            // Center phone node
            drawRoundRect(
                color = primary,
                topLeft = Offset(c.x - 18.dp.toPx(), c.y - 26.dp.toPx()),
                size = Size(36.dp.toPx(), 52.dp.toPx()),
                cornerRadius = CornerRadius(9.dp.toPx(), 9.dp.toPx())
            )
            drawCircle(color = Color.White, radius = 4.dp.toPx(), center = Offset(c.x, c.y + 16.dp.toPx()))
            // Orbiting peer nodes
            drawCircle(color = tertiary, radius = 9.dp.toPx(), center = Offset(c.x + maxR * 0.56f, c.y - maxR * 0.42f))
            drawCircle(color = primary, radius = 7.dp.toPx(), center = Offset(c.x - maxR * 0.62f, c.y + maxR * 0.34f))
        }

        Spacer(Modifier.height(14.dp))
        Text(
            text = "Welcome to LoBBY",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Share files, photos, APKs, and entire folders at full local Wi-Fi speed — no internet, no cloud, and no size limits.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun QuickStartSlide() {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(130.dp)
                .padding(horizontal = 12.dp)
        ) {
            val y = size.height * 0.5f
            val xs = listOf(size.width * 0.18f, size.width * 0.50f, size.width * 0.82f)
            drawLine(
                brush = Brush.horizontalGradient(listOf(primary, tertiary)),
                start = Offset(xs[0], y),
                end = Offset(xs[2], y),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
            val nodeColors = listOf(primary, secondary, tertiary)
            xs.forEachIndexed { idx, x ->
                drawCircle(color = nodeColors[idx].copy(alpha = 0.22f), radius = 28.dp.toPx(), center = Offset(x, y))
                drawCircle(color = nodeColors[idx], radius = 16.dp.toPx(), center = Offset(x, y))
            }
        }

        Text(
            text = "Quick Start in 3 Steps",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(14.dp))

        QuickStartStepRow(
            step = "1",
            title = "Turn on Radar",
            subtitle = "Tap Power on Home so nearby LoBBY devices can discover you.",
            icon = PhosphorIcons.Bold.Broadcast,
            accent = primary
        )
        Spacer(Modifier.height(8.dp))
        QuickStartStepRow(
            step = "2",
            title = "Pick Files or Folders",
            subtitle = "Use the unified picker with thumbnails, sort, grid view, and SAF folders.",
            icon = PhosphorIcons.Bold.FolderOpen,
            accent = secondary
        )
        Spacer(Modifier.height(8.dp))
        QuickStartStepRow(
            step = "3",
            title = "Send or Share via QR",
            subtitle = "Tap a nearby peer to send natively, or turn on Browser & QR for any phone/PC.",
            icon = PhosphorIcons.Bold.QrCode,
            accent = tertiary
        )
    }
}

@Composable
private fun QuickStartStepRow(
    step: String,
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color
) {
    val spec = LocalLobbyThemeSpec.current
    val shape = RoundedCornerShape(18.dp)
    val bg = MaterialTheme.colorScheme.surfaceContainerHigh
    Surface(
        shape = shape,
        color = if (spec.isGlass) Color.Transparent else bg,
        modifier = Modifier
            .fillMaxWidth()
            .let { if (spec.isGlass) it.lobbyGlassSurface(shape, spec, bg, fillAlpha = 0.84f) else it }
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TonalIconChip(icon = icon, accent = accent, sizeDp = 40)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "$step. $title",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun SecuritySpeedSlide() {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(180.dp)
                .padding(8.dp)
        ) {
            val w = size.width
            val h = size.height
            val shield = Path().apply {
                moveTo(w * 0.5f, h * 0.12f)
                lineTo(w * 0.82f, h * 0.24f)
                lineTo(w * 0.80f, h * 0.56f)
                quadraticTo(w * 0.72f, h * 0.78f, w * 0.5f, h * 0.88f)
                quadraticTo(w * 0.28f, h * 0.78f, w * 0.20f, h * 0.56f)
                lineTo(w * 0.18f, h * 0.24f)
                close()
            }
            drawPath(
                path = shield,
                brush = Brush.verticalGradient(listOf(primary.copy(alpha = 0.28f), tertiary.copy(alpha = 0.18f)))
            )
            drawPath(
                path = shield,
                color = primary,
                style = Stroke(width = 3.dp.toPx(), join = StrokeJoin.Round)
            )
            // Lightning bolt inside shield
            val bolt = Path().apply {
                moveTo(w * 0.54f, h * 0.31f)
                lineTo(w * 0.39f, h * 0.52f)
                lineTo(w * 0.51f, h * 0.52f)
                lineTo(w * 0.45f, h * 0.71f)
                lineTo(w * 0.62f, h * 0.48f)
                lineTo(w * 0.50f, h * 0.48f)
                close()
            }
            drawPath(path = bolt, color = tertiary)
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = "Private & Blazing Fast",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Native transfers use signed 6-digit pairing, AES-GCM encrypted parallel chunks, and optional 5 GHz Wi-Fi Direct when no router is nearby.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun PermissionsSlide(permissions: List<GuidePermissionItem>) {
    val feedback = LocalFeedback.current
    val spec = LocalLobbyThemeSpec.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(8.dp))
        TonalIconChip(
            icon = PhosphorIcons.Bold.ShieldCheck,
            accent = MaterialTheme.colorScheme.primary,
            sizeDp = 52
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Permissions (All Optional)",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Grant what you need now or skip any permission and enable it later in Settings.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(14.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            permissions.forEach { perm ->
                val shape = RoundedCornerShape(18.dp)
                val bg = MaterialTheme.colorScheme.surfaceContainerHigh
                Surface(
                    shape = shape,
                    color = if (spec.isGlass) Color.Transparent else bg,
                    border = if (perm.granted) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f))
                    } else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .let { if (spec.isGlass) it.lobbyGlassSurface(shape, spec, bg, fillAlpha = 0.84f) else it }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        TonalIconChip(icon = perm.icon, accent = perm.accent, sizeDp = 42)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = perm.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = perm.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (perm.granted) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(PhosphorIcons.Bold.Check, contentDescription = null, modifier = Modifier.size(13.dp))
                                    Text("Allowed", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        } else {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.lobbyPressable(shape = CircleShape) {
                                    feedback.selection()
                                    perm.onRequest()
                                }
                            ) {
                                Text(
                                    text = "Allow",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
