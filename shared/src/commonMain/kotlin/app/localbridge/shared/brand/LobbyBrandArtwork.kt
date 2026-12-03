package app.localbridge.shared.brand

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.ManropeFamily
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

const val LOBBY_BRAND_TIMELINE_SECONDS = 1.65f

enum class LobbyBrandPreset(val title: String) {
    OFFICIAL_MINT("Official Mint"),
    OBSIDIAN_ELECTRIC("Obsidian Blue"),
    IOS_COBALT("iOS Cobalt"),
    MONOCHROME_FROST("Monochrome")
}

/**
 * In-app & splash emblem style used across Home header, About showcase, and launch splash.
 */
enum class LobbyLogoStyle(val title: String, val subtitle: String) {
    DITHERED("Dithered", "Interactive particle stipple"),
    CLASSIC_SVG("Classic SVG", "Clean 3-stop vector gradient"),
    MONOCHROME("Monochrome", "Minimal flat vector silhouette"),
    CUSTOM_IMAGE("Custom image", "Your own PNG/JPG logo badge")
}

/**
 * Switchable Android launcher icon alias targeting `MainActivity`.
 */
enum class LobbyLauncherIcon(
    val aliasClass: String,
    val title: String,
    val bgHex: String,
    val fgStartHex: String,
    val fgEndHex: String
) {
    MINT("app.localbridge.LauncherMint", "Mint", "#0B1119", "#A3E8B8", "#48D69B"),
    OBSIDIAN("app.localbridge.LauncherObsidian", "Obsidian", "#0B0D12", "#93C5FD", "#22D3EE"),
    COBALT("app.localbridge.LauncherCobalt", "Cobalt", "#050914", "#9AD2FF", "#64D2FF"),
    MONO("app.localbridge.LauncherMono", "Mono", "#0A0B0E", "#FFFFFF", "#A7B4CE")
}

@Immutable
data class LobbyDitherConfig(
    val enabled: Boolean = true,
    val gridSize: Int = 88,
    val dotScale: Float = 1.05f,
    val invert: Boolean = false,
    val cornerRadius: Float = 0.2f,
    val threshold: Float = 155f,
    val contrast: Float = 12f,
    val gamma: Float = 1.0f,
    val blur: Float = 2.5f,
    val diffusionStrength: Float = 1.0f,
    val serpentine: Boolean = true
)

@Immutable
data class LobbyBrandConfig(
    val backgroundHex: String = "#0B1119",
    val gradientStartHex: String = "#A3E8B8",
    val gradientMidHex: String = "#25C7B2",
    val gradientEndHex: String = "#48D69B",
    val upperSignalHex: String = "#25C7B2",
    val lowerSignalHex: String = "#48D69B",
    val pulseOutlineHex: String = "#C5F2D2",
    val wordmarkHex: String = "#F1F5F9",
    val taglineHex: String = "#8B9AA8",
    val ambientOpacity: Float = 0.22f,
    val glowIntensity: Float = 1.0f,
    val speedScale: Float = 1.0f,
    val loopAnimation: Boolean = false,
    val showSplashOnLaunch: Boolean = true,
    val showSignals: Boolean = false,
    val showWordmark: Boolean = true,
    val showPulseOutline: Boolean = true,
    val staticMonochrome: Boolean = false,
    val dither: LobbyDitherConfig = LobbyDitherConfig(),
    val logoStyle: LobbyLogoStyle = LobbyLogoStyle.DITHERED,
    val launcherIcon: LobbyLauncherIcon = LobbyLauncherIcon.MINT
) {
    /**
     * Switches the active in-app/splash logo style while keeping legacy dither/monochrome flags synchronized.
     */
    fun withLogoStyle(style: LobbyLogoStyle): LobbyBrandConfig = when (style) {
        LobbyLogoStyle.DITHERED -> copy(
            logoStyle = style,
            dither = dither.copy(enabled = true),
            staticMonochrome = false
        )
        LobbyLogoStyle.CLASSIC_SVG -> copy(
            logoStyle = style,
            dither = dither.copy(enabled = false),
            staticMonochrome = false
        )
        LobbyLogoStyle.MONOCHROME -> copy(
            logoStyle = style,
            dither = dither.copy(enabled = false),
            staticMonochrome = true
        )
        LobbyLogoStyle.CUSTOM_IMAGE -> copy(logoStyle = style)
    }

    fun applyPreset(preset: LobbyBrandPreset): LobbyBrandConfig = when (preset) {
        LobbyBrandPreset.OFFICIAL_MINT -> copy(
            backgroundHex = "#0B1119",
            gradientStartHex = "#A3E8B8",
            gradientMidHex = "#25C7B2",
            gradientEndHex = "#48D69B",
            upperSignalHex = "#25C7B2",
            lowerSignalHex = "#48D69B",
            pulseOutlineHex = "#C5F2D2",
            wordmarkHex = "#F1F5F9",
            taglineHex = "#8B9AA8"
        )
        LobbyBrandPreset.OBSIDIAN_ELECTRIC -> copy(
            backgroundHex = "#0B0D12",
            gradientStartHex = "#8C9EFF",
            gradientMidHex = "#5B7CFA",
            gradientEndHex = "#4CD4A9",
            upperSignalHex = "#5B7CFA",
            lowerSignalHex = "#4CD4A9",
            pulseOutlineHex = "#DCE4FF",
            wordmarkHex = "#F1F4FA",
            taglineHex = "#93A0B8"
        )
        LobbyBrandPreset.IOS_COBALT -> copy(
            backgroundHex = "#060913",
            gradientStartHex = "#5AC8FA",
            gradientMidHex = "#0A84FF",
            gradientEndHex = "#30D158",
            upperSignalHex = "#5AC8FA",
            lowerSignalHex = "#30D158",
            pulseOutlineHex = "#D6EAFF",
            wordmarkHex = "#F5F7FC",
            taglineHex = "#A7B4CE"
        )
        LobbyBrandPreset.MONOCHROME_FROST -> copy(
            backgroundHex = "#0B1119",
            gradientStartHex = "#FFFFFF",
            gradientMidHex = "#DCE4F0",
            gradientEndHex = "#A7B4CE",
            upperSignalHex = "#E2E8F0",
            lowerSignalHex = "#CBD5E1",
            pulseOutlineHex = "#FFFFFF",
            wordmarkHex = "#F8FAFC",
            taglineHex = "#94A3B8"
        )
    }

    fun serialize(): String = listOf(
        backgroundHex,
        gradientStartHex,
        gradientMidHex,
        gradientEndHex,
        upperSignalHex,
        lowerSignalHex,
        pulseOutlineHex,
        wordmarkHex,
        taglineHex,
        ambientOpacity.toString(),
        glowIntensity.toString(),
        speedScale.toString(),
        loopAnimation.toString(),
        showSplashOnLaunch.toString(),
        showSignals.toString(),
        showWordmark.toString(),
        showPulseOutline.toString(),
        staticMonochrome.toString(),
        dither.enabled.toString(),
        dither.gridSize.toString(),
        dither.dotScale.toString(),
        dither.invert.toString(),
        dither.cornerRadius.toString(),
        dither.threshold.toString(),
        dither.contrast.toString(),
        dither.gamma.toString(),
        dither.blur.toString(),
        dither.diffusionStrength.toString(),
        dither.serpentine.toString(),
        logoStyle.name,
        launcherIcon.name
    ).joinToString("|")

    companion object {
        fun deserialize(raw: String?): LobbyBrandConfig {
            if (raw.isNullOrBlank()) return LobbyBrandConfig()
            val p = raw.split("|")
            if (p.size < 9) return LobbyBrandConfig()
            val def = LobbyBrandConfig()
            val parsedStaticMono = p.getOrNull(17)?.toBooleanStrictOrNull() ?: def.staticMonochrome
            val parsedDitherEnabled = p.getOrNull(18)?.toBooleanStrictOrNull() ?: def.dither.enabled
            val parsedLogoStyle = LobbyLogoStyle.values().firstOrNull { it.name == p.getOrNull(29) }
                ?: when {
                    parsedStaticMono -> LobbyLogoStyle.MONOCHROME
                    parsedDitherEnabled -> LobbyLogoStyle.DITHERED
                    else -> LobbyLogoStyle.CLASSIC_SVG
                }
            val parsedLauncherIcon = LobbyLauncherIcon.values().firstOrNull { it.name == p.getOrNull(30) }
                ?: def.launcherIcon
            return LobbyBrandConfig(
                backgroundHex = p.getOrNull(0)?.takeIf { it.startsWith("#") } ?: def.backgroundHex,
                gradientStartHex = p.getOrNull(1)?.takeIf { it.startsWith("#") } ?: def.gradientStartHex,
                gradientMidHex = p.getOrNull(2)?.takeIf { it.startsWith("#") } ?: def.gradientMidHex,
                gradientEndHex = p.getOrNull(3)?.takeIf { it.startsWith("#") } ?: def.gradientEndHex,
                upperSignalHex = p.getOrNull(4)?.takeIf { it.startsWith("#") } ?: def.upperSignalHex,
                lowerSignalHex = p.getOrNull(5)?.takeIf { it.startsWith("#") } ?: def.lowerSignalHex,
                pulseOutlineHex = p.getOrNull(6)?.takeIf { it.startsWith("#") } ?: def.pulseOutlineHex,
                wordmarkHex = p.getOrNull(7)?.takeIf { it.startsWith("#") } ?: def.wordmarkHex,
                taglineHex = p.getOrNull(8)?.takeIf { it.startsWith("#") } ?: def.taglineHex,
                ambientOpacity = p.getOrNull(9)?.toFloatOrNull()?.coerceIn(0f, 0.7f) ?: def.ambientOpacity,
                glowIntensity = p.getOrNull(10)?.toFloatOrNull()?.coerceIn(0f, 2f) ?: def.glowIntensity,
                speedScale = p.getOrNull(11)?.toFloatOrNull()?.coerceIn(0.25f, 2.5f) ?: def.speedScale,
                loopAnimation = p.getOrNull(12)?.toBooleanStrictOrNull() ?: def.loopAnimation,
                showSplashOnLaunch = p.getOrNull(13)?.toBooleanStrictOrNull() ?: def.showSplashOnLaunch,
                showSignals = p.getOrNull(14)?.toBooleanStrictOrNull() ?: def.showSignals,
                showWordmark = p.getOrNull(15)?.toBooleanStrictOrNull() ?: def.showWordmark,
                showPulseOutline = p.getOrNull(16)?.toBooleanStrictOrNull() ?: def.showPulseOutline,
                staticMonochrome = parsedStaticMono,
                dither = LobbyDitherConfig(
                    enabled = parsedDitherEnabled,
                    gridSize = p.getOrNull(19)?.toIntOrNull()?.coerceIn(24, 180) ?: def.dither.gridSize,
                    dotScale = p.getOrNull(20)?.toFloatOrNull()?.coerceIn(0.4f, 2.0f) ?: def.dither.dotScale,
                    invert = p.getOrNull(21)?.toBooleanStrictOrNull() ?: def.dither.invert,
                    cornerRadius = p.getOrNull(22)?.toFloatOrNull()?.coerceIn(0f, 0.5f) ?: def.dither.cornerRadius,
                    threshold = p.getOrNull(23)?.toFloatOrNull()?.coerceIn(20f, 240f) ?: def.dither.threshold,
                    contrast = p.getOrNull(24)?.toFloatOrNull()?.coerceIn(-100f, 100f) ?: def.dither.contrast,
                    gamma = p.getOrNull(25)?.toFloatOrNull()?.coerceIn(0.3f, 2.5f) ?: def.dither.gamma,
                    blur = p.getOrNull(26)?.toFloatOrNull()?.coerceIn(0f, 10f) ?: def.dither.blur,
                    diffusionStrength = p.getOrNull(27)?.toFloatOrNull()?.coerceIn(0f, 1.5f) ?: def.dither.diffusionStrength,
                    serpentine = p.getOrNull(28)?.toBooleanStrictOrNull() ?: def.dither.serpentine
                ),
                logoStyle = parsedLogoStyle,
                launcherIcon = parsedLauncherIcon
            )
        }
    }
}

fun parseBrandColor(hex: String, fallback: Color): Color {
    val clean = hex.trim().removePrefix("#")
    return when (clean.length) {
        6 -> clean.toLongOrNull(16)?.let { Color(0xFF000000L or it) } ?: fallback
        8 -> clean.toLongOrNull(16)?.let { Color(it) } ?: fallback
        else -> fallback
    }
}

fun colorToHexRgb(color: Color): String {
    val r = (color.red * 255f).roundToInt().coerceIn(0, 255)
    val g = (color.green * 255f).roundToInt().coerceIn(0, 255)
    val b = (color.blue * 255f).roundToInt().coerceIn(0, 255)
    fun hex2(v: Int): String = v.toString(16).uppercase().padStart(2, '0')
    return "#${hex2(r)}${hex2(g)}${hex2(b)}"
}

/**
 * Exact quadratic Bezier silhouette from `lobby-icon.svg` (271 x 395 viewBox).
 */
internal fun buildLobbyMarkPath(scale: Float, offsetX: Float, offsetY: Float): Path {
    fun x(vx: Float) = offsetX + vx * scale
    fun y(vy: Float) = offsetY + vy * scale
    fun Path.q(cx: Float, cy: Float, ex: Float, ey: Float) =
        quadraticTo(x(cx), y(cy), x(ex), y(ey))

    return Path().apply {
        moveTo(x(31.50f), y(9.50f))
        q(27.00f, 11.00f, 24.00f, 13.00f)
        q(21.00f, 15.00f, 17.50f, 18.50f)
        q(14.00f, 22.00f, 11.50f, 27.00f)
        q(9.00f, 32.00f, 9.00f, 34.50f)
        q(9.00f, 37.00f, 8.50f, 37.50f)
        q(8.00f, 38.00f, 8.00f, 186.50f)
        q(8.00f, 335.00f, 8.50f, 335.50f)
        q(9.00f, 336.00f, 9.00f, 338.50f)
        q(9.00f, 341.00f, 10.50f, 345.50f)
        q(12.00f, 350.00f, 14.00f, 354.00f)
        q(16.00f, 358.00f, 18.00f, 361.00f)
        q(20.00f, 364.00f, 27.50f, 371.00f)
        q(35.00f, 378.00f, 41.00f, 381.00f)
        q(47.00f, 384.00f, 52.00f, 385.00f)
        q(57.00f, 386.00f, 57.50f, 386.50f)
        q(58.00f, 387.00f, 135.50f, 387.00f)
        q(213.00f, 387.00f, 213.50f, 386.50f)
        q(214.00f, 386.00f, 219.00f, 385.00f)
        q(224.00f, 384.00f, 228.50f, 382.00f)
        q(233.00f, 380.00f, 239.00f, 375.50f)
        q(245.00f, 371.00f, 249.50f, 365.50f)
        q(254.00f, 360.00f, 257.00f, 354.00f)
        q(260.00f, 348.00f, 260.00f, 346.50f)
        q(260.00f, 345.00f, 261.00f, 343.00f)
        q(262.00f, 341.00f, 262.00f, 338.50f)
        q(262.00f, 336.00f, 262.50f, 335.50f)
        q(263.00f, 335.00f, 263.00f, 327.50f)
        q(263.00f, 320.00f, 262.50f, 319.50f)
        q(262.00f, 319.00f, 262.00f, 316.50f)
        q(262.00f, 314.00f, 261.00f, 312.00f)
        q(260.00f, 310.00f, 260.00f, 308.50f)
        q(260.00f, 307.00f, 258.50f, 304.50f)
        q(257.00f, 302.00f, 257.00f, 301.00f)
        q(257.00f, 300.00f, 252.50f, 293.50f)
        q(248.00f, 287.00f, 242.00f, 282.00f)
        q(236.00f, 277.00f, 230.00f, 274.00f)
        q(224.00f, 271.00f, 221.00f, 270.00f)
        q(218.00f, 269.00f, 215.50f, 269.00f)
        q(213.00f, 269.00f, 212.50f, 268.50f)
        q(212.00f, 268.00f, 203.00f, 268.00f)
        q(194.00f, 268.00f, 193.50f, 268.50f)
        q(193.00f, 269.00f, 191.00f, 269.00f)
        q(189.00f, 269.00f, 187.00f, 270.00f)
        q(185.00f, 271.00f, 183.50f, 271.00f)
        q(182.00f, 271.00f, 177.00f, 273.50f)
        q(172.00f, 276.00f, 168.50f, 278.50f)
        q(165.00f, 281.00f, 153.50f, 292.50f)
        q(142.00f, 304.00f, 137.50f, 306.50f)
        q(133.00f, 309.00f, 129.50f, 309.50f)
        q(126.00f, 310.00f, 125.50f, 310.50f)
        q(125.00f, 311.00f, 120.50f, 311.00f)
        q(116.00f, 311.00f, 115.50f, 310.50f)
        q(115.00f, 310.00f, 111.50f, 309.50f)
        q(108.00f, 309.00f, 103.50f, 306.50f)
        q(99.00f, 304.00f, 94.00f, 298.50f)
        q(89.00f, 293.00f, 87.00f, 288.00f)
        q(85.00f, 283.00f, 85.00f, 274.50f)
        q(85.00f, 266.00f, 87.50f, 260.50f)
        q(90.00f, 255.00f, 118.00f, 227.00f)
        q(146.00f, 199.00f, 148.00f, 196.50f)
        q(150.00f, 194.00f, 152.50f, 188.00f)
        q(155.00f, 182.00f, 155.00f, 175.00f)
        q(155.00f, 168.00f, 153.50f, 163.50f)
        q(152.00f, 159.00f, 150.00f, 156.00f)
        q(148.00f, 153.00f, 145.00f, 150.00f)
        q(142.00f, 147.00f, 137.50f, 144.50f)
        q(133.00f, 142.00f, 130.00f, 141.50f)
        q(127.00f, 141.00f, 126.50f, 140.50f)
        q(126.00f, 140.00f, 120.50f, 140.00f)
        q(115.00f, 140.00f, 114.50f, 140.50f)
        q(114.00f, 141.00f, 112.50f, 141.00f)
        q(111.00f, 141.00f, 108.00f, 142.00f)
        q(105.00f, 143.00f, 96.00f, 150.00f)
        q(87.00f, 157.00f, 85.00f, 158.00f)
        q(83.00f, 159.00f, 79.00f, 159.50f)
        q(75.00f, 160.00f, 74.50f, 160.50f)
        q(74.00f, 161.00f, 70.50f, 161.00f)
        q(67.00f, 161.00f, 66.50f, 160.50f)
        q(66.00f, 160.00f, 62.00f, 159.50f)
        q(58.00f, 159.00f, 53.50f, 156.50f)
        q(49.00f, 154.00f, 45.00f, 150.00f)
        q(41.00f, 146.00f, 39.00f, 142.50f)
        q(37.00f, 139.00f, 36.00f, 136.00f)
        q(35.00f, 133.00f, 35.00f, 131.00f)
        q(35.00f, 129.00f, 34.50f, 128.50f)
        q(34.00f, 128.00f, 34.00f, 125.00f)
        q(34.00f, 122.00f, 34.50f, 121.50f)
        q(35.00f, 121.00f, 35.50f, 117.00f)
        q(36.00f, 113.00f, 38.00f, 109.00f)
        q(40.00f, 105.00f, 42.00f, 102.50f)
        q(44.00f, 100.00f, 55.00f, 89.00f)
        q(66.00f, 78.00f, 68.00f, 75.00f)
        q(70.00f, 72.00f, 73.00f, 64.50f)
        q(76.00f, 57.00f, 77.00f, 48.50f)
        q(78.00f, 40.00f, 77.50f, 39.50f)
        q(77.00f, 39.00f, 76.50f, 35.00f)
        q(76.00f, 31.00f, 74.00f, 27.00f)
        q(72.00f, 23.00f, 70.50f, 21.00f)
        q(69.00f, 19.00f, 65.50f, 16.00f)
        q(62.00f, 13.00f, 56.00f, 10.50f)
        q(50.00f, 8.00f, 43.00f, 8.00f)
        q(36.00f, 8.00f, 31.50f, 9.50f)
        close()
    }
}

private fun brandMarkBrush(config: LobbyBrandConfig, scale: Float, offsetX: Float, offsetY: Float): Brush {
    val c0 = parseBrandColor(config.gradientStartHex, Color(0xFFA3E8B8))
    val c1 = parseBrandColor(config.gradientMidHex, Color(0xFF25C7B2))
    val c2 = parseBrandColor(config.gradientEndHex, Color(0xFF48D69B))
    return Brush.linearGradient(
        colorStops = arrayOf(
            0.0f to c0,
            0.52f to c1,
            1.0f to c2
        ),
        start = Offset(offsetX + 24f * scale, offsetY + 8f * scale),
        end = Offset(offsetX + 245f * scale, offsetY + 387f * scale)
    )
}

@Composable
fun LobbyStaticLogoMark(
    config: LobbyBrandConfig = LobbyBrandConfig(),
    monochromeColor: Color? = null,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.aspectRatio(271f / 395f)) {
        val scale = minOf(size.width / 271f, size.height / 395f)
        val ox = (size.width - 271f * scale) / 2f
        val oy = (size.height - 395f * scale) / 2f
        val path = buildLobbyMarkPath(scale, ox, oy)
        if (monochromeColor != null || config.staticMonochrome) {
            val fill = monochromeColor ?: parseBrandColor(config.wordmarkHex, Color.White)
            drawPath(path = path, color = fill)
        } else {
            drawPath(path = path, brush = brandMarkBrush(config, scale, ox, oy))
        }
    }
}

/**
 * Unified brand emblem renderer supporting all [LobbyLogoStyle] variants (`DITHERED`,
 * `CLASSIC_SVG`, `MONOCHROME`, and `CUSTOM_IMAGE` with graceful fallback to vector mark).
 */
@Composable
fun LobbyActiveLogoMark(
    config: LobbyBrandConfig = LobbyBrandConfig(),
    customLogoBitmap: ImageBitmap? = null,
    interactive: Boolean = true,
    gridSizeOverride: Int? = null,
    externalRippleTrigger: Int = 0,
    customCornerRadiusDp: Int = 10,
    modifier: Modifier = Modifier
) {
    when {
        config.logoStyle == LobbyLogoStyle.CUSTOM_IMAGE && customLogoBitmap != null -> {
            Image(
                bitmap = customLogoBitmap,
                contentDescription = "LoBBY logo",
                contentScale = ContentScale.Crop,
                modifier = modifier
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(customCornerRadiusDp.dp))
            )
        }
        config.logoStyle == LobbyLogoStyle.DITHERED ||
            (config.logoStyle != LobbyLogoStyle.CLASSIC_SVG &&
                config.logoStyle != LobbyLogoStyle.MONOCHROME &&
                config.dither.enabled) -> {
            LobbyDitheredLogo(
                config = config,
                interactive = interactive,
                gridSizeOverride = gridSizeOverride,
                externalRippleTrigger = externalRippleTrigger,
                modifier = modifier
            )
        }
        else -> {
            val mono = config.logoStyle == LobbyLogoStyle.MONOCHROME || config.staticMonochrome
            LobbyStaticLogoMark(
                config = config.copy(staticMonochrome = mono),
                modifier = modifier
            )
        }
    }
}

/**
 * Native Compose animation of the clean approved LoBBY SVG silhouette (`lobby-icon.svg`),
 * animating scale, top-to-bottom reveal (or dithered particles), and subtle outline pulse.
 */
@Composable
fun LobbyAnimatedLogoMark(
    config: LobbyBrandConfig = LobbyBrandConfig(),
    customLogoBitmap: ImageBitmap? = null,
    playTrigger: Int = 0,
    manualTimeSec: Float? = null,
    useDither: Boolean = config.dither.enabled,
    interactive: Boolean = false,
    externalRippleTrigger: Int = 0,
    modifier: Modifier = Modifier
) {
    val isCustomImage = config.logoStyle == LobbyLogoStyle.CUSTOM_IMAGE && customLogoBitmap != null
    val effectiveUseDither = !isCustomImage && (
        config.logoStyle == LobbyLogoStyle.DITHERED ||
            (config.logoStyle != LobbyLogoStyle.CLASSIC_SVG &&
                config.logoStyle != LobbyLogoStyle.MONOCHROME &&
                useDither)
        )
    val effectiveMono = config.logoStyle == LobbyLogoStyle.MONOCHROME || config.staticMonochrome
    val animTime = remember { Animatable(0f) }
    var lockRippleCount by remember { mutableIntStateOf(0) }
    var lockedFiredForTrigger by remember { mutableStateOf(false) }
    val pulseInf = rememberInfiniteTransition(label = "brandPulse")
    val pulsePhase by pulseInf.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween((2600f / config.speedScale.coerceAtLeast(0.25f)).roundToInt(), easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulsePhase"
    )

    LaunchedEffect(playTrigger, config.loopAnimation, config.speedScale) {
        if (manualTimeSec != null) return@LaunchedEffect
        val durationMs = (LOBBY_BRAND_TIMELINE_SECONDS * 1000f / config.speedScale.coerceAtLeast(0.25f)).roundToInt()
        do {
            lockedFiredForTrigger = false
            animTime.snapTo(0f)
            animTime.animateTo(
                targetValue = LOBBY_BRAND_TIMELINE_SECONDS,
                animationSpec = tween(durationMillis = durationMs, easing = LinearEasing)
            )
            if (config.loopAnimation) delay(650L)
        } while (config.loopAnimation)
    }

    val timeSec = manualTimeSec ?: animTime.value
    val rawReveal = (timeSec / 0.90f).coerceIn(0f, 1f)
    val revealFraction = FastOutSlowInEasing.transform(rawReveal)
    val settleScale = 0.93f + 0.07f * FastOutSlowInEasing.transform((timeSec / 0.75f).coerceIn(0f, 1f))

    LaunchedEffect(timeSec, manualTimeSec, effectiveUseDither) {
        if (effectiveUseDither && manualTimeSec == null && !lockedFiredForTrigger && timeSec >= 0.45f) {
            lockedFiredForTrigger = true
            lockRippleCount++
        }
    }

    Box(
        modifier = modifier
            .aspectRatio(if (isCustomImage) 1f else 271f / 395f)
            .graphicsLayer {
                scaleX = settleScale
                scaleY = settleScale
            },
        contentAlignment = Alignment.Center
    ) {
        if (isCustomImage && customLogoBitmap != null) {
            Image(
                bitmap = customLogoBitmap,
                contentDescription = "LoBBY logo",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = revealFraction }
                    .clip(RoundedCornerShape(28.dp))
            )
        } else {
            if (effectiveUseDither) {
                LobbyDitheredLogo(
                    config = config,
                    interactive = interactive,
                    revealFraction = revealFraction,
                    externalRippleTrigger = lockRippleCount + externalRippleTrigger,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Canvas(Modifier.fillMaxSize()) {
                val scale = minOf(size.width / 271f, size.height / 395f)
                val ox = (size.width - 271f * scale) / 2f
                val oy = (size.height - 395f * scale) / 2f
                val markPath = buildLobbyMarkPath(scale, ox, oy)
                val pulseColor = parseBrandColor(config.pulseOutlineHex, Color(0xFFC5F2D2))

                if (!effectiveUseDither && revealFraction > 0f) {
                    clipRect(
                        left = ox - 4f * scale,
                        top = oy,
                        right = ox + 275f * scale,
                        bottom = oy + 395f * scale * revealFraction
                    ) {
                        if (effectiveMono) {
                            drawPath(path = markPath, color = parseBrandColor(config.wordmarkHex, Color.White))
                        } else {
                            drawPath(path = markPath, brush = brandMarkBrush(config, scale, ox, oy))
                        }
                    }
                }

                if (config.showPulseOutline && timeSec >= 0.95f) {
                    val alpha = if (manualTimeSec == null) {
                        ((sin(pulsePhase - PI.toFloat() / 2f) + 1f) * 0.5f) * 0.24f
                    } else {
                        val local = ((timeSec - 0.95f) / (LOBBY_BRAND_TIMELINE_SECONDS - 0.95f)).coerceIn(0f, 1f)
                        sin(local * PI.toFloat()) * 0.24f
                    }
                    if (alpha > 0.004f) {
                        drawPath(
                            path = markPath,
                            color = pulseColor.copy(alpha = alpha),
                            style = Stroke(width = (2.2f * scale).coerceAtLeast(1.2f), join = StrokeJoin.Round)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Full `432x900` splash composition matching `lobby-splash.svg`, cleanly animated without forming lines.
 */
@Composable
fun LobbySplashComposition(
    config: LobbyBrandConfig = LobbyBrandConfig(),
    customLogoBitmap: ImageBitmap? = null,
    playTrigger: Int = 0,
    manualTimeSec: Float? = null,
    staticOnly: Boolean = false,
    modifier: Modifier = Modifier
) {
    val animTime = remember { Animatable(if (staticOnly) LOBBY_BRAND_TIMELINE_SECONDS else 0f) }

    LaunchedEffect(playTrigger, staticOnly, config.loopAnimation, config.speedScale) {
        if (staticOnly) {
            animTime.snapTo(LOBBY_BRAND_TIMELINE_SECONDS)
            return@LaunchedEffect
        }
        if (manualTimeSec != null) return@LaunchedEffect
        val durationMs = (LOBBY_BRAND_TIMELINE_SECONDS * 1000f / config.speedScale.coerceAtLeast(0.25f)).roundToInt()
        do {
            animTime.snapTo(0f)
            animTime.animateTo(
                targetValue = LOBBY_BRAND_TIMELINE_SECONDS,
                animationSpec = tween(durationMillis = durationMs, easing = LinearEasing)
            )
            if (config.loopAnimation) delay(750L)
        } while (config.loopAnimation)
    }

    val effectiveTime = if (staticOnly) LOBBY_BRAND_TIMELINE_SECONDS else (manualTimeSec ?: animTime.value)
    val bgColor = parseBrandColor(config.backgroundHex, Color(0xFF0B1119))
    val ambientColor = parseBrandColor(config.gradientMidHex, Color(0xFF25C7B2))
    val wordmarkColor = parseBrandColor(config.wordmarkHex, Color(0xFFF1F5F9))
    val taglineColor = parseBrandColor(config.taglineHex, Color(0xFF8B9AA8))

    val wordmarkAlpha = if (staticOnly) 1f else ((effectiveTime - 0.45f) / 0.60f).coerceIn(0f, 1f)
    val taglineAlpha = if (staticOnly) 1f else ((effectiveTime - 0.62f) / 0.58f).coerceIn(0f, 1f)
    val ambientBoost = if (staticOnly) 1f else (0.4f + 0.6f * (effectiveTime / 0.9f).coerceIn(0f, 1f))

    BoxWithConstraints(
        modifier = modifier.background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        val unitScale = minOf(maxWidth.value / 432f, maxHeight.value / 900f).coerceAtLeast(0.2f)
        Canvas(Modifier.fillMaxSize()) {
            val ambientCenter = Offset(size.width * 0.5f, size.height * (385f / 900f))
            val ambientRadius = size.minDimension * 0.62f
            if (config.ambientOpacity > 0.005f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            ambientColor.copy(alpha = (config.ambientOpacity * ambientBoost).coerceIn(0f, 0.8f)),
                            Color.Transparent
                        ),
                        center = ambientCenter,
                        radius = ambientRadius
                    ),
                    radius = ambientRadius,
                    center = ambientCenter
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 24.dp)
        ) {
            val markWidth = (271f * 0.58f * unitScale).dp
            if (staticOnly) {
                LobbyActiveLogoMark(
                    config = config,
                    customLogoBitmap = customLogoBitmap,
                    interactive = false,
                    customCornerRadiusDp = 26,
                    modifier = Modifier.width(markWidth)
                )
            } else {
                LobbyAnimatedLogoMark(
                    config = config,
                    customLogoBitmap = customLogoBitmap,
                    playTrigger = playTrigger,
                    manualTimeSec = manualTimeSec,
                    modifier = Modifier.width(markWidth)
                )
            }

            if (config.showWordmark) {
                Spacer(Modifier.height((30f * unitScale).dp))
                Text(
                    text = "LoBBY",
                    fontFamily = ManropeFamily(),
                    fontWeight = FontWeight.Bold,
                    fontSize = (46f * unitScale).coerceAtLeast(16f).sp,
                    letterSpacing = (-1.6f * unitScale).sp,
                    color = wordmarkColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer { alpha = wordmarkAlpha }
                )
                Spacer(Modifier.height((6f * unitScale).dp))
                Text(
                    text = "LOCAL FILE SHARING",
                    fontFamily = ManropeFamily(),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (12f * unitScale).coerceAtLeast(7f).sp,
                    letterSpacing = (2.8f * unitScale).sp,
                    color = taglineColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer { alpha = taglineAlpha }
                )
            }
        }
    }
}

/**
 * Full-screen launch splash overlay mounted at the root of the app;
 * plays once on launch (or when triggered from Brand Studio) and fades out smoothly.
 */
@Composable
fun LobbySplashOverlay(
    visible: Boolean,
    config: LobbyBrandConfig,
    playTrigger: Int,
    onFinished: () -> Unit,
    customLogoBitmap: ImageBitmap? = null,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(visible, playTrigger, config.speedScale) {
        if (!visible) return@LaunchedEffect
        val totalMs = ((LOBBY_BRAND_TIMELINE_SECONDS + 0.15f) * 1000f / config.speedScale.coerceAtLeast(0.25f)).roundToInt()
        delay(totalMs.toLong())
        onFinished()
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(120, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(420, easing = FastOutSlowInEasing)),
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onFinished
                )
        ) {
            LobbySplashComposition(
                config = config.copy(loopAnimation = false),
                customLogoBitmap = customLogoBitmap,
                playTrigger = playTrigger,
                modifier = Modifier.fillMaxSize()
            )
            Surface(
                shape = CircleShape,
                color = Color.White.copy(alpha = 0.08f),
                contentColor = parseBrandColor(config.taglineHex, Color(0xFF8B9AA8)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 36.dp)
            ) {
                Text(
                    text = "Tap to skip",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }
    }
}
