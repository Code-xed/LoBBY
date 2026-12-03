package app.localbridge.shared.brand

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.JetBrainsMonoFamily
import app.localbridge.shared.components.LobbyFilterChip
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.SettingsSlider
import app.localbridge.shared.components.SettingsToggle
import app.localbridge.shared.design.LocalLobbyThemeSpec
import app.localbridge.shared.design.lobbyGlassSurface
import app.localbridge.shared.design.lobbyPressable
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.fill.Play
import kotlin.math.roundToInt

private enum class BrandAssetPreview(val label: String) {
    ACTIVE_MARK("Active"),
    ANIMATED_ICON("Anim Icon"),
    STATIC_ICON("Static Icon"),
    ANIMATED_SPLASH("Anim Splash"),
    STATIC_SPLASH("Static Splash")
}

private enum class BrandColorSlot(val label: String) {
    BACKGROUND("Background"),
    GRAD_START("Grad Top"),
    GRAD_MID("Grad Mid"),
    GRAD_END("Grad Bottom"),
    PULSE_OUTLINE("Pulse Edge"),
    WORDMARK("Wordmark"),
    TAGLINE("Tagline")
}

private fun LobbyBrandConfig.hexFor(slot: BrandColorSlot): String = when (slot) {
    BrandColorSlot.BACKGROUND -> backgroundHex
    BrandColorSlot.GRAD_START -> gradientStartHex
    BrandColorSlot.GRAD_MID -> gradientMidHex
    BrandColorSlot.GRAD_END -> gradientEndHex
    BrandColorSlot.PULSE_OUTLINE -> pulseOutlineHex
    BrandColorSlot.WORDMARK -> wordmarkHex
    BrandColorSlot.TAGLINE -> taglineHex
}

private fun LobbyBrandConfig.withHex(slot: BrandColorSlot, hex: String): LobbyBrandConfig = when (slot) {
    BrandColorSlot.BACKGROUND -> copy(backgroundHex = hex)
    BrandColorSlot.GRAD_START -> copy(gradientStartHex = hex)
    BrandColorSlot.GRAD_MID -> copy(gradientMidHex = hex)
    BrandColorSlot.GRAD_END -> copy(gradientEndHex = hex)
    BrandColorSlot.PULSE_OUTLINE -> copy(pulseOutlineHex = hex)
    BrandColorSlot.WORDMARK -> copy(wordmarkHex = hex)
    BrandColorSlot.TAGLINE -> copy(taglineHex = hex)
}

private fun phaseDescription(t: Float): String = when {
    t < 0.45f -> "Silhouette reveal starting"
    t < 0.90f -> "Full silhouette settle"
    t < 1.25f -> "Wordmark & tagline fade-in"
    else -> "Locked · subtle outline pulse"
}

/**
 * Interactive Brand & Asset Studio debugger inside Settings allowing live
 * inspection, scrubbing, color channel editing, and fullscreen splash previews.
 */
@Composable
fun LobbyBrandStudioContent(
    config: LobbyBrandConfig,
    onUpdateConfig: (LobbyBrandConfig) -> Unit,
    onLaunchFullscreenSplash: () -> Unit,
    customLogoBitmap: ImageBitmap? = null,
    onPickCustomLogo: () -> Unit = {},
    onClearCustomLogo: () -> Unit = {},
    onSelectLauncherIcon: (LobbyLauncherIcon) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var previewMode by remember { mutableStateOf(BrandAssetPreview.ACTIVE_MARK) }
    var playTrigger by remember { mutableIntStateOf(0) }
    var rippleTrigger by remember { mutableIntStateOf(0) }
    var scrubEnabled by remember { mutableStateOf(false) }
    var scrubTimeSec by remember { mutableFloatStateOf(1.25f) }
    var transparentBgPreview by remember { mutableStateOf(true) }
    var activeSlot by remember { mutableStateOf(BrandColorSlot.GRAD_MID) }

    val spec = LocalLobbyThemeSpec.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 0. Custom Logo & Home Screen Icon Switcher
        LobbyLogoAndIconSwitcherSection(
            config = config,
            customLogoBitmap = customLogoBitmap,
            onUpdateConfig = onUpdateConfig,
            onPickCustomLogo = onPickCustomLogo,
            onClearCustomLogo = onClearCustomLogo,
            onSelectLauncherIcon = onSelectLauncherIcon
        )

        // 1. Live Asset Stage
        LobbySection(title = "Asset preview stage", accent = Color(0xFF25C7B2)) {
            LobbyGroupItem(index = 0, count = 2) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BrandAssetPreview.values().forEach { asset ->
                            LobbyFilterChip(
                                selected = previewMode == asset,
                                onClick = {
                                    previewMode = asset
                                    playTrigger++
                                },
                                label = asset.label
                            )
                        }
                    }

                    val stageBg = parseBrandColor(config.backgroundHex, Color(0xFF0B1119))
                    val stageShape = RoundedCornerShape(22.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(290.dp)
                            .clip(stageShape)
                            .let {
                                it.background(stageBg)
                            }
                            .border(
                                width = 1.dp,
                                color = if (spec.isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.12f),
                                shape = stageShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (transparentBgPreview && (previewMode == BrandAssetPreview.ACTIVE_MARK || previewMode == BrandAssetPreview.ANIMATED_ICON || previewMode == BrandAssetPreview.STATIC_ICON)) {
                            CheckerboardBackdrop(Modifier.fillMaxSize())
                        }

                        val manualT = if (scrubEnabled) scrubTimeSec else null
                        when (previewMode) {
                            BrandAssetPreview.ACTIVE_MARK -> {
                                LobbyActiveLogoMark(
                                    config = config,
                                    customLogoBitmap = customLogoBitmap,
                                    interactive = true,
                                    externalRippleTrigger = rippleTrigger,
                                    customCornerRadiusDp = 28,
                                    modifier = Modifier.height(210.dp)
                                )
                            }
                            BrandAssetPreview.ANIMATED_ICON -> {
                                LobbyAnimatedLogoMark(
                                    config = config,
                                    customLogoBitmap = customLogoBitmap,
                                    playTrigger = playTrigger,
                                    manualTimeSec = manualT,
                                    interactive = true,
                                    externalRippleTrigger = rippleTrigger,
                                    modifier = Modifier.height(210.dp)
                                )
                            }
                            BrandAssetPreview.STATIC_ICON -> {
                                LobbyStaticLogoMark(
                                    config = config,
                                    modifier = Modifier.height(195.dp)
                                )
                            }
                            BrandAssetPreview.ANIMATED_SPLASH -> {
                                LobbySplashComposition(
                                    config = config,
                                    customLogoBitmap = customLogoBitmap,
                                    playTrigger = playTrigger,
                                    manualTimeSec = manualT,
                                    staticOnly = false,
                                    modifier = Modifier
                                        .height(266.dp)
                                        .aspectRatio(432f / 900f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                                )
                            }
                            BrandAssetPreview.STATIC_SPLASH -> {
                                LobbySplashComposition(
                                    config = config,
                                    customLogoBitmap = customLogoBitmap,
                                    staticOnly = true,
                                    modifier = Modifier
                                        .height(266.dp)
                                        .aspectRatio(432f / 900f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(16.dp))
                                )
                            }
                        }

                        if (previewMode == BrandAssetPreview.ACTIVE_MARK || previewMode == BrandAssetPreview.ANIMATED_ICON || previewMode == BrandAssetPreview.ANIMATED_SPLASH) {
                            Surface(
                                shape = CircleShape,
                                color = Color.Black.copy(alpha = 0.48f),
                                contentColor = Color.White,
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(10.dp)
                            ) {
                                Text(
                                    text = when {
                                        previewMode == BrandAssetPreview.ACTIVE_MARK && config.logoStyle == LobbyLogoStyle.DITHERED ->
                                            "Drag or tap logo to ripple · grid ${config.dither.gridSize}"
                                        previewMode == BrandAssetPreview.ACTIVE_MARK ->
                                            "${config.logoStyle.title} active"
                                        scrubEnabled -> {
                                            val s = (scrubTimeSec * 100f).roundToInt() / 100f
                                            "${s}s · ${phaseDescription(scrubTimeSec)}"
                                        }
                                        else -> "Live · ${((config.speedScale * 100).roundToInt() / 100f)}x"
                                    },
                                    fontFamily = JetBrainsMonoFamily(),
                                    fontSize = 10.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (previewMode == BrandAssetPreview.ACTIVE_MARK && config.logoStyle == LobbyLogoStyle.DITHERED) {
                            OutlinedButton(
                                onClick = { rippleTrigger++ },
                                modifier = Modifier.weight(1f),
                                shape = CircleShape
                            ) {
                                Icon(PhosphorIcons.Fill.Play, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Ripple")
                            }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    scrubEnabled = false
                                    playTrigger++
                                },
                                modifier = Modifier.weight(1f),
                                shape = CircleShape
                            ) {
                                Icon(PhosphorIcons.Fill.Play, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Replay")
                            }
                        }
                        if (previewMode == BrandAssetPreview.ACTIVE_MARK || previewMode == BrandAssetPreview.ANIMATED_ICON || previewMode == BrandAssetPreview.STATIC_ICON) {
                            OutlinedButton(
                                onClick = { transparentBgPreview = !transparentBgPreview },
                                modifier = Modifier.weight(1f),
                                shape = CircleShape
                            ) {
                                Text(if (transparentBgPreview) "Grid: On" else "Grid: Off")
                            }
                        }
                    }

                    LobbyPrimaryButton(
                        text = "Launch fullscreen splash",
                        icon = PhosphorIcons.Fill.Play,
                        onClick = onLaunchFullscreenSplash
                    )
                }
            }

            LobbyGroupItem(index = 1, count = 2) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsToggle(
                        title = "Manual timeline scrubber",
                        subtitle = if (scrubEnabled) "Dragging pauses auto-play" else "Switch on to inspect individual animation frames",
                        checked = scrubEnabled,
                        onCheckedChange = { scrubEnabled = it }
                    )
                    if (scrubEnabled) {
                        val tFormatted = ((scrubTimeSec * 100f).roundToInt() / 100f).toString()
                        SettingsSlider(
                            title = phaseDescription(scrubTimeSec),
                            valueLabel = "${tFormatted}s",
                            value = scrubTimeSec,
                            valueRange = 0f..LOBBY_BRAND_TIMELINE_SECONDS,
                            onValueChange = { scrubTimeSec = it }
                        )
                    }
                    SettingsSlider(
                        title = "Playback speed",
                        valueLabel = "${((config.speedScale * 100f).roundToInt() / 100f)}x",
                        value = config.speedScale,
                        valueRange = 0.25f..2.5f,
                        onValueChange = { onUpdateConfig(config.copy(speedScale = it)) }
                    )
                }
            }
        }

        // 2. Color Presets & Channel Editor
        LobbySection(title = "Brand palette & channels", accent = Color(0xFF48D69B)) {
            LobbyGroupItem(index = 0, count = 2) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Quick presets",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LobbyBrandPreset.values().forEach { preset ->
                            val selected = preset == LobbyBrandPreset.OFFICIAL_MINT && config.backgroundHex == "#0B1119" && config.gradientMidHex == "#25C7B2"
                            LobbyFilterChip(
                                selected = selected,
                                onClick = { onUpdateConfig(config.applyPreset(preset)) },
                                label = preset.title
                            )
                        }
                    }

                    Text(
                        "Tap any color slot to customize",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    BrandColorSlot.values().toList().chunked(3).forEach { rowSlots ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowSlots.forEach { slot ->
                                val hex = config.hexFor(slot)
                                val swatch = parseBrandColor(hex, Color(0xFF25C7B2))
                                val selected = activeSlot == slot
                                val chipShape = RoundedCornerShape(14.dp)
                                val baseBg = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .lobbyPressable(shape = chipShape, onClick = { activeSlot = slot })
                                        .let {
                                            if (spec.isGlass) it.lobbyGlassSurface(chipShape, spec, baseBg) else it
                                        },
                                    shape = chipShape,
                                    color = if (spec.isGlass) Color.Transparent else baseBg,
                                    contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                    border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        Box(
                                            Modifier
                                                .size(16.dp)
                                                .clip(CircleShape)
                                                .background(swatch)
                                                .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Text(slot.label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                            Text(hex, fontFamily = JetBrainsMonoFamily(), fontSize = 9.sp, maxLines = 1)
                                        }
                                    }
                                }
                            }
                            repeat(3 - rowSlots.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            LobbyGroupItem(index = 1, count = 2) {
                val currentHex = config.hexFor(activeSlot)
                val currentColor = parseBrandColor(currentHex, Color(0xFF25C7B2))
                val r = (currentColor.red * 255f).roundToInt()
                val g = (currentColor.green * 255f).roundToInt()
                val b = (currentColor.blue * 255f).roundToInt()
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(currentColor)
                                    .border(1.5.dp, Color.White.copy(alpha = 0.5f), CircleShape)
                            )
                            Column {
                                Text(activeSlot.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                Text(currentHex, fontFamily = JetBrainsMonoFamily(), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                        TextButton(onClick = {
                            val defHex = LobbyBrandConfig().hexFor(activeSlot)
                            onUpdateConfig(config.withHex(activeSlot, defHex))
                        }) {
                            Text("Reset slot", fontSize = 12.sp)
                        }
                    }

                    val quickSwatches = listOf(
                        "#0B1119", "#060913", "#111827", "#FFFFFF",
                        "#A3E8B8", "#25C7B2", "#48D69B", "#C5F2D2",
                        "#0A84FF", "#5B7CFA", "#5AC8FA", "#30D158",
                        "#FF6B6B", "#FFB74D", "#F1F5F9", "#8B9AA8"
                    )
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        quickSwatches.forEach { hex ->
                            val swColor = parseBrandColor(hex, Color.Gray)
                            Box(
                                Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(swColor)
                                    .border(
                                        width = if (hex.equals(currentHex, ignoreCase = true)) 2.dp else 1.dp,
                                        color = if (hex.equals(currentHex, ignoreCase = true)) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.35f),
                                        shape = CircleShape
                                    )
                                    .clickable { onUpdateConfig(config.withHex(activeSlot, hex)) }
                            )
                        }
                    }

                    RgbChannelSlider("Red", r, Color(0xFFFF5A5F)) { newR ->
                        onUpdateConfig(config.withHex(activeSlot, colorToHexRgb(Color(newR / 255f, currentColor.green, currentColor.blue))))
                    }
                    RgbChannelSlider("Green", g, Color(0xFF34C759)) { newG ->
                        onUpdateConfig(config.withHex(activeSlot, colorToHexRgb(Color(currentColor.red, newG / 255f, currentColor.blue))))
                    }
                    RgbChannelSlider("Blue", b, Color(0xFF0A84FF)) { newB ->
                        onUpdateConfig(config.withHex(activeSlot, colorToHexRgb(Color(currentColor.red, currentColor.green, newB / 255f))))
                    }
                }
            }
        }

        // 3. Layer & Behavior Controls
        LobbySection(title = "Layers & launch behavior", accent = Color(0xFF5B7CFA)) {
            LobbyGroupItem(index = 0, count = 5) {
                SettingsToggle(
                    title = "Animated splash on launch",
                    subtitle = "Play the clean LoBBY splash reveal when opening the app",
                    checked = config.showSplashOnLaunch,
                    onCheckedChange = { onUpdateConfig(config.copy(showSplashOnLaunch = it)) }
                )
            }
            LobbyGroupItem(index = 1, count = 5) {
                SettingsToggle(
                    title = "Loop preview animation",
                    subtitle = "Continuously replay the icon & splash preview sequence",
                    checked = config.loopAnimation,
                    onCheckedChange = { onUpdateConfig(config.copy(loopAnimation = it)) }
                )
            }
            LobbyGroupItem(index = 2, count = 5) {
                SettingsToggle(
                    title = "Finishing outline pulse",
                    subtitle = "Subtle perimeter shimmer after silhouette reveal finishes",
                    checked = config.showPulseOutline,
                    onCheckedChange = { onUpdateConfig(config.copy(showPulseOutline = it)) }
                )
            }
            LobbyGroupItem(index = 3, count = 5) {
                SettingsToggle(
                    title = "Wordmark & tagline",
                    subtitle = "Show independent LoBBY + LOCAL FILE SHARING labels on splash",
                    checked = config.showWordmark,
                    onCheckedChange = { onUpdateConfig(config.copy(showWordmark = it)) }
                )
            }
            LobbyGroupItem(index = 4, count = 5) {
                SettingsToggle(
                    title = "Monochrome icon fill",
                    subtitle = "Switch between 3-stop gradient and solid currentColor silhouette",
                    checked = config.logoStyle == LobbyLogoStyle.MONOCHROME || config.staticMonochrome,
                    onCheckedChange = {
                        onUpdateConfig(
                            config.withLogoStyle(
                                if (it) LobbyLogoStyle.MONOCHROME
                                else if (config.dither.enabled) LobbyLogoStyle.DITHERED
                                else LobbyLogoStyle.CLASSIC_SVG
                            )
                        )
                    }
                )
            }
        }

        LobbySection(title = "Dithered particle engine", accent = Color(0xFF25C7B2)) {
            LobbyGroupItem(index = 0, count = 4) {
                SettingsToggle(
                    title = "Enable dithered logo",
                    subtitle = "Render interactive error-diffusion particles across header, About & splash",
                    checked = config.logoStyle == LobbyLogoStyle.DITHERED,
                    onCheckedChange = {
                        onUpdateConfig(
                            config.withLogoStyle(
                                if (it) LobbyLogoStyle.DITHERED
                                else if (config.staticMonochrome) LobbyLogoStyle.MONOCHROME
                                else LobbyLogoStyle.CLASSIC_SVG
                            )
                        )
                    }
                )
            }
            LobbyGroupItem(index = 1, count = 4) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsSlider(
                        title = "Grid resolution",
                        valueLabel = "${config.dither.gridSize}",
                        value = config.dither.gridSize.toFloat(),
                        valueRange = 28f..160f,
                        onValueChange = { onUpdateConfig(config.copy(dither = config.dither.copy(gridSize = it.roundToInt()))) }
                    )
                    SettingsSlider(
                        title = "Dot scale",
                        valueLabel = "${((config.dither.dotScale * 100f).roundToInt() / 100f)}x",
                        value = config.dither.dotScale,
                        valueRange = 0.5f..1.8f,
                        onValueChange = { onUpdateConfig(config.copy(dither = config.dither.copy(dotScale = it))) }
                    )
                    SettingsSlider(
                        title = "Threshold",
                        valueLabel = "${config.dither.threshold.roundToInt()}",
                        value = config.dither.threshold,
                        valueRange = 40f..240f,
                        onValueChange = { onUpdateConfig(config.copy(dither = config.dither.copy(threshold = it))) }
                    )
                }
            }
            LobbyGroupItem(index = 2, count = 4) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SettingsSlider(
                        title = "Pre-dither blur",
                        valueLabel = "${((config.dither.blur * 10f).roundToInt() / 10f)}",
                        value = config.dither.blur,
                        valueRange = 0f..8f,
                        onValueChange = { onUpdateConfig(config.copy(dither = config.dither.copy(blur = it))) }
                    )
                    SettingsSlider(
                        title = "Contrast",
                        valueLabel = "${config.dither.contrast.roundToInt()}",
                        value = config.dither.contrast,
                        valueRange = -80f..100f,
                        onValueChange = { onUpdateConfig(config.copy(dither = config.dither.copy(contrast = it))) }
                    )
                    SettingsSlider(
                        title = "Gamma",
                        valueLabel = "${((config.dither.gamma * 100f).roundToInt() / 100f)}",
                        value = config.dither.gamma,
                        valueRange = 0.4f..2.2f,
                        onValueChange = { onUpdateConfig(config.copy(dither = config.dither.copy(gamma = it))) }
                    )
                    SettingsSlider(
                        title = "Diffusion strength",
                        valueLabel = "${((config.dither.diffusionStrength * 100f).roundToInt() / 100f)}",
                        value = config.dither.diffusionStrength,
                        valueRange = 0f..1.5f,
                        onValueChange = { onUpdateConfig(config.copy(dither = config.dither.copy(diffusionStrength = it))) }
                    )
                }
            }
            LobbyGroupItem(index = 3, count = 4) {
                Column {
                    SettingsToggle(
                        title = "Invert mask",
                        subtitle = "Flip filled dots into negative-space stipple",
                        checked = config.dither.invert,
                        onCheckedChange = { onUpdateConfig(config.copy(dither = config.dither.copy(invert = it))) }
                    )
                    SettingsToggle(
                        title = "Serpentine error scan",
                        subtitle = "Alternate scanline direction for smoother stipple distribution",
                        checked = config.dither.serpentine,
                        onCheckedChange = { onUpdateConfig(config.copy(dither = config.dither.copy(serpentine = it))) }
                    )
                }
            }
        }

        LobbySection(title = "Glow tuning & reset", accent = Color(0xFF8C9EFF)) {
            LobbyGroupItem(index = 0, count = 2) {
                SettingsSlider(
                    title = "Splash ambient glow",
                    valueLabel = "${(config.ambientOpacity * 100f).roundToInt()}%",
                    value = config.ambientOpacity,
                    valueRange = 0f..0.6f,
                    onValueChange = { onUpdateConfig(config.copy(ambientOpacity = it)) }
                )
            }
            LobbyGroupItem(index = 1, count = 2) {
                Box(Modifier.padding(14.dp)) {
                    OutlinedButton(
                        onClick = {
                            onClearCustomLogo()
                            onSelectLauncherIcon(LobbyLauncherIcon.MINT)
                            onUpdateConfig(LobbyBrandConfig())
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = CircleShape,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("Reset all brand assets to defaults")
                    }
                }
            }
        }
    }
}

/**
 * Shared section allowing instant switching between built-in logo renderers, user-picked
 * custom images, and Android adaptive launcher icons.
 */
@Composable
fun LobbyLogoAndIconSwitcherSection(
    config: LobbyBrandConfig,
    customLogoBitmap: ImageBitmap?,
    onUpdateConfig: (LobbyBrandConfig) -> Unit,
    onPickCustomLogo: () -> Unit,
    onClearCustomLogo: () -> Unit,
    onSelectLauncherIcon: (LobbyLauncherIcon) -> Unit
) {
    LobbySection(title = "Logo & app icon switcher", accent = Color(0xFF25C7B2)) {
        LobbyGroupItem(index = 0, count = 2) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "In-app & splash logo",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                LobbyLogoStyle.values().toList().chunked(2).forEach { rowStyles ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowStyles.forEach { style ->
                            LobbyFilterChip(
                                selected = config.logoStyle == style,
                                onClick = {
                                    onUpdateConfig(config.withLogoStyle(style))
                                    if (style == LobbyLogoStyle.CUSTOM_IMAGE && customLogoBitmap == null) {
                                        onPickCustomLogo()
                                    }
                                },
                                label = style.title,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (customLogoBitmap != null) {
                        Image(
                            bitmap = customLogoBitmap,
                            contentDescription = "Custom logo preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(10.dp))
                        )
                    }
                    OutlinedButton(
                        onClick = onPickCustomLogo,
                        modifier = Modifier.weight(1f),
                        shape = CircleShape
                    ) {
                        Text(if (customLogoBitmap != null) "Replace custom image" else "Choose custom image")
                    }
                    if (customLogoBitmap != null) {
                        TextButton(onClick = onClearCustomLogo) {
                            Text("Remove", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                Text(
                    text = config.logoStyle.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        LobbyGroupItem(index = 1, count = 2) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Home screen app icon",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LobbyLauncherIcon.values().forEach { iconVariant ->
                        val selected = config.launcherIcon == iconVariant
                        val tileShape = RoundedCornerShape(16.dp)
                        val bg = parseBrandColor(iconVariant.bgHex, Color(0xFF0B1119))
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(tileShape)
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.14f),
                                    shape = tileShape
                                )
                                .clickable {
                                    onUpdateConfig(config.copy(launcherIcon = iconVariant))
                                    onSelectLauncherIcon(iconVariant)
                                }
                                .padding(vertical = 10.dp, horizontal = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(bg),
                                contentAlignment = Alignment.Center
                            ) {
                                LobbyStaticLogoMark(
                                    config = LobbyBrandConfig(
                                        gradientStartHex = iconVariant.fgStartHex,
                                        gradientMidHex = iconVariant.fgEndHex,
                                        gradientEndHex = iconVariant.fgEndHex
                                    ),
                                    modifier = Modifier.height(22.dp)
                                )
                            }
                            Text(
                                text = iconVariant.title,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                Text(
                    text = "Switches the launcher icon on your home screen. Some Android launchers take a few seconds to refresh.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun RgbChannelSlider(
    label: String,
    value: Int,
    accent: Color,
    onChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(42.dp)
        )
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt().coerceIn(0, 255)) },
            valueRange = 0f..255f,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = accent.copy(alpha = 0.24f)
            ),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value.toString().padStart(3, ' '),
            fontFamily = JetBrainsMonoFamily(),
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(28.dp)
        )
    }
}

@Composable
private fun CheckerboardBackdrop(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val cell = 14.dp.toPx()
        val cols = (size.width / cell).toInt() + 1
        val rows = (size.height / cell).toInt() + 1
        val lightCell = Color.White.copy(alpha = 0.06f)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                if ((r + c) % 2 == 0) {
                    drawRect(
                        color = lightCell,
                        topLeft = Offset(c * cell, r * cell),
                        size = Size(cell, cell)
                    )
                }
            }
        }
    }
}
