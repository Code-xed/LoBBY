package app.localbridge.shared.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import app.localbridge.shared.components.LobbyExpressiveShape
import app.localbridge.shared.components.LobbyOutlinedButton
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.components.TonalIconChip
import app.localbridge.shared.design.LocalLobbyThemeSpec
import app.localbridge.shared.design.tonal
import app.localbridge.shared.feedback.LocalFeedback
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Broadcast
import com.adamglin.phosphoricons.bold.Check
import com.adamglin.phosphoricons.bold.Globe
import com.adamglin.phosphoricons.bold.PaperPlaneTilt
import com.adamglin.phosphoricons.bold.QrCode
import kotlinx.coroutines.launch

/** Capabilities that gate whether a release announcement is relevant in this build. */
enum class WhatsNewFeature {
    DIRECT_P2P
}

/** One reusable slide in a [WhatsNewRelease] onboarding announcement. */
data class WhatsNewSlide(
    val id: String,
    val eyebrow: String,
    val title: String,
    val body: String,
    val bullets: List<String> = emptyList(),
    val icon: ImageVector,
    val accent: Color
) {
    init {
        require(id.isNotBlank()) { "WhatsNewSlide id must not be blank" }
        require(title.isNotBlank()) { "WhatsNewSlide title must not be blank" }
        require(bullets.all { it.isNotBlank() }) { "WhatsNewSlide bullets must not be blank" }
    }
}

/**
 * A versioned update announcement. Add a new entry to [WhatsNewCatalog.releases] for
 * future updates; the overlay renders any release without screen-specific code.
 */
data class WhatsNewRelease(
    val id: String,
    val versionLabel: String = "",
    val slides: List<WhatsNewSlide>,
    val requiredFeatures: Set<WhatsNewFeature> = emptySet()
) {
    init {
        require(id.isNotBlank()) { "WhatsNewRelease id must not be blank" }
        require(slides.isNotEmpty()) { "WhatsNewRelease must contain at least one slide" }
    }
}

/** Ordered release catalog (oldest to newest) for the reusable What's New onboarding. */
object WhatsNewCatalog {
    val directP2pRelease = WhatsNewRelease(
        id = "direct-p2p-v1",
        versionLabel = "0.8",
        requiredFeatures = setOf(WhatsNewFeature.DIRECT_P2P),
        slides = listOf(
            WhatsNewSlide(
                id = "direct-p2p",
                eyebrow = "DIRECT P2P",
                title = "Direct P2P is here",
                body = "Send files straight between two devices over the internet — no account, no relay server, and no cloud copy.",
                bullets = listOf(
                    "Encrypted, authenticated QUIC connection",
                    "Verified, resumable file transfers",
                    "Relay-free by design: no TURN or circuit fallback"
                ),
                icon = PhosphorIcons.Bold.Broadcast,
                accent = Color(0xFF38BDF8)
            ),
            WhatsNewSlide(
                id = "pairing",
                eyebrow = "PAIR ONCE",
                title = "Pair once, stay trusted",
                body = "Direct P2P peers are paired with single-use signed invitations. Each device keeps an explicit trust list, so unpaired peers are rejected before any file is exchanged.",
                bullets = listOf(
                    "Share an invite link or QR code",
                    "Accepting the invitation pairs both devices",
                    "Remove a peer at any time to revoke trust"
                ),
                icon = PhosphorIcons.Bold.QrCode,
                accent = Color(0xFF2DD4BF)
            ),
            WhatsNewSlide(
                id = "transfers",
                eyebrow = "TRANSFERS",
                title = "Send directly from Transfers",
                body = "Paired peers show up in your Transfers tab with a P2P badge. Choose files, tap a device card to select it, and long-press any device to see its full details.",
                bullets = listOf(
                    "Tap a device card to select or deselect it",
                    "The recipient approves each incoming transfer",
                    "Interrupted downloads resume where they stopped"
                ),
                icon = PhosphorIcons.Bold.PaperPlaneTilt,
                accent = Color(0xFF818CF8)
            ),
            WhatsNewSlide(
                id = "direct-path",
                eyebrow = "GOOD TO KNOW",
                title = "Getting a direct path",
                body = "Direct P2P needs a network route both devices can reach. LoBBY tries direct addresses and coordinated hole punching, and will not silently fall back to a relay.",
                bullets = listOf(
                    "Keep LoBBY running on both devices",
                    "Enable Internet discovery in Direct P2P settings if a peer changes networks",
                    "Symmetric or strict NATs may still block direct-only transfers"
                ),
                icon = PhosphorIcons.Bold.Globe,
                accent = Color(0xFFFB923C)
            )
        )
    )

    /** Append newer releases after existing entries; [latestRelease] picks the newest match. */
    val releases: List<WhatsNewRelease> = listOf(directP2pRelease)

    fun latestRelease(availableFeatures: Set<WhatsNewFeature> = emptySet()): WhatsNewRelease? =
        releases.lastOrNull { release ->
            release.requiredFeatures.all { feature -> feature in availableFeatures }
        }

    fun release(id: String, availableFeatures: Set<WhatsNewFeature> = emptySet()): WhatsNewRelease? =
        releases.firstOrNull { release ->
            release.id == id && release.requiredFeatures.all { feature -> feature in availableFeatures }
        }
}

/**
 * Full-screen reusable What's New flow for a [WhatsNewRelease]. Swipe or use the
 * buttons to step through data-driven slides; Skip and the final action both call
 * [onFinish], letting the host persist that this release was seen.
 */
@Composable
fun WhatsNewOverlay(
    release: WhatsNewRelease,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pagerState = rememberPagerState(pageCount = { release.slides.size })
    val scope = rememberCoroutineScope()
    val feedback = LocalFeedback.current
    val lastPage = release.slides.lastIndex

    Surface(
        modifier = modifier
            .fillMaxSize()
            .zIndex(31f),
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
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = if (release.versionLabel.isNotBlank()) {
                            "WHAT'S NEW · ${release.versionLabel}"
                        } else {
                            "WHAT'S NEW"
                        },
                        color = MaterialTheme.colorScheme.primary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp
                    )
                    Text(
                        text = "A quick look at what changed",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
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
                WhatsNewSlidePage(slide = release.slides[page])
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(release.slides.size) { idx ->
                    val active = idx == pagerState.currentPage
                    val dotWidth by animateDpAsState(
                        targetValue = if (active) 24.dp else 8.dp,
                        label = "whatsNewDot"
                    )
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
                val isLast = pagerState.currentPage == lastPage
                LobbyPrimaryButton(
                    text = if (isLast) "Got it" else "Next",
                    compact = true,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        feedback.selection()
                        if (isLast) {
                            onFinish()
                        } else {
                            scope.launch {
                                pagerState.animateScrollToPage((pagerState.currentPage + 1).coerceAtMost(lastPage))
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun WhatsNewSlidePage(slide: WhatsNewSlide) {
    val spec = LocalLobbyThemeSpec.current
    val pair = tonal(
        accent = slide.accent,
        dark = spec.isDark,
        surfaceBase = MaterialTheme.colorScheme.surfaceContainer,
        onSurfaceBase = MaterialTheme.colorScheme.onSurface
    )
    val heroShape = RoundedCornerShape(spec.shapes.cardRadiusDp.coerceAtLeast(24f).dp)
    val tileShape = RoundedCornerShape(spec.shapes.groupOuterRadiusDp.coerceAtLeast(18f).dp)
    val heroBorder = if (spec.isGlass || spec.hasBorderStroke) {
        BorderStroke(spec.borders.cardStrokeDp.coerceAtLeast(0.85f).dp, pair.content.copy(alpha = 0.22f))
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 2.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = heroShape,
            color = pair.container,
            contentColor = pair.content,
            border = heroBorder
        ) {
            Box(Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .size(156.dp)
                        .align(Alignment.BottomEnd)
                        .offset(34.dp, 34.dp)
                        .graphicsLayer { rotationZ = 18f }
                        .background(pair.content.copy(alpha = 0.10f), LobbyExpressiveShape.FLOWER_6.toComposeShape())
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TonalIconChip(icon = slide.icon, accent = slide.accent, sizeDp = 54)
                        Surface(
                            shape = CircleShape,
                            color = pair.content.copy(alpha = 0.16f),
                            contentColor = pair.content
                        ) {
                            Text(
                                text = slide.eyebrow,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.1.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = slide.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = pair.content
                        )
                        Text(
                            text = slide.body,
                            style = MaterialTheme.typography.bodyMedium,
                            color = pair.content.copy(alpha = 0.86f)
                        )
                    }
                }
            }
        }

        if (slide.bullets.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                slide.bullets.chunked(2).forEach { rowBullets ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowBullets.forEach { bullet ->
                            Surface(
                                modifier = Modifier.weight(1f),
                                shape = tileShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                                border = BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f)
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(pair.content.copy(alpha = 0.18f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = PhosphorIcons.Bold.Check,
                                            contentDescription = null,
                                            tint = pair.content,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                    Text(
                                        text = bullet,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                        if (rowBullets.size == 1 && slide.bullets.size > 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
