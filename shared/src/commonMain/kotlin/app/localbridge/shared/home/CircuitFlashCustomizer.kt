package app.localbridge.shared.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import app.localbridge.shared.components.LobbySlider
import app.localbridge.shared.components.LobbyTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.JetBrainsMonoFamily
import app.localbridge.shared.components.LobbyFilterChip
import app.localbridge.shared.components.LobbySwitch
import app.localbridge.shared.design.AnimationMode
import app.localbridge.shared.design.LocalAnimationMode
import app.localbridge.shared.design.LocalLobbyThemeSpec
import kotlin.math.roundToInt

private val SIGNAL_SWATCHES = listOf(
    "#96E4CB", "#FFC56E", "#9CC4FF", "#B19EEF", "#E5E5E5", "#4CD4A9", "#5B7CFA", "#FF6B6B"
)

private val ACCENT_SWATCHES = listOf(
    "#88E7EA", "#FF8F4D", "#6E8BFF", "#8B5CF6", "#A3A3A3", "#8C9EFF", "#38BDF8", "#F472B6"
)

private val BACKGROUND_SWATCHES_DARK = listOf(
    "" to "Auto",
    "#0A0A0A" to "Obsidian",
    "#0B0D12" to "Night",
    "#131720" to "Slate",
    "#111827" to "Deep"
)

private val BACKGROUND_SWATCHES_LIGHT = listOf(
    "" to "Auto",
    "#F6F7FB" to "Day",
    "#EAEFF8" to "Mist",
    "#F6F3EC" to "Paper",
    "#E7EEF9" to "Ice"
)

@Composable
fun CircuitFlashCustomizer(
    settings: CircuitFlashSettings,
    onUpdateSettings: (CircuitFlashSettings) -> Unit,
    modifier: Modifier = Modifier
) {
    val mode = LocalAnimationMode.current
    val themeSpec = LocalLobbyThemeSpec.current
    val isDark = themeSpec.isDark
    val mono = JetBrainsMonoFamily()
    val textMeasurer = rememberTextMeasurer()
    val themeBg = MaterialTheme.colorScheme.surfaceContainerLow
    val previewBg = settings.resolveBackground(themeBackground = themeBg, isDark = isDark)
    val previewConfig = remember(settings, previewBg, mode, isDark) {
        settings.toConfig(
            themeBackground = previewBg,
            isRadarActive = true,
            mode = mode,
            isDark = previewBg.luminance() < 0.42f
        )
    }
    val previewEngine = remember { CircuitFlashEngine() }
    var frameTick by remember { mutableIntStateOf(0) }
    var showAdvanced by remember { mutableStateOf(false) }

    LaunchedEffect(mode, previewConfig) {
        if (mode == AnimationMode.OFF) {
            previewEngine.step(0f, animate = false, config = previewConfig)
            frameTick++
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                val dt = if (lastNanos == 0L) 1f / 60f else (nanos - lastNanos) / 1_000_000_000f
                lastNanos = nanos
                val mult = if (mode == AnimationMode.REDUCED) 0.4f else 1f
                previewEngine.step(dt * mult, animate = true, config = previewConfig)
                frameTick++
            }
        }
    }

    val hudStyle = remember(mono) {
        TextStyle(fontFamily = mono, fontSize = 9.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.8.sp)
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Circuit Flash customizer",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { previewEngine.triggerIntro(previewConfig) }) {
                    Text("Replay")
                }
                TextButton(onClick = { onUpdateSettings(CircuitFlashSettings()) }) {
                    Text("Reset")
                }
            }
        }

        // Live interactive preview
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(146.dp)
                .clip(RoundedCornerShape(20.dp)),
            shape = RoundedCornerShape(20.dp),
            color = previewBg,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f))
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(previewConfig) {
                        detectTapGestures { offset ->
                            previewEngine.flash(offset.x, offset.y, previewConfig)
                        }
                    }
            ) {
                val t = frameTick
                if (t >= 0) {
                    previewEngine.updateLayoutAndConfig(size.width, size.height, density, previewConfig)
                    previewEngine.draw(this, textMeasurer, hudStyle, previewConfig)
                }
            }
        }

        // Presets
        Text("Preset", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CircuitPreset.values().forEach { preset ->
                LobbyFilterChip(
                    selected = settings.preset == preset,
                    onClick = {
                        val next = CircuitFlashSettings.fromPreset(preset).copy(
                            backgroundHex = settings.backgroundHex,
                            lightBackgroundHex = settings.lightBackgroundHex,
                            autoAdaptBackground = settings.autoAdaptBackground
                        )
                        onUpdateSettings(next)
                    },
                    label = preset.name
                )
            }
        }

        // Signal, Accent, Background color pickers
        ColorSwatchRow(
            title = "Signal color",
            hex = settings.signalHex,
            swatches = SIGNAL_SWATCHES,
            onSelectHex = { onUpdateSettings(settings.copy(signalHex = it)) }
        )
        ColorSwatchRow(
            title = "Accent color",
            hex = settings.accentHex,
            swatches = ACCENT_SWATCHES,
            onSelectHex = { onUpdateSettings(settings.copy(accentHex = it)) }
        )
        val activeBgHex = if (isDark) settings.backgroundHex else settings.lightBackgroundHex
        val swatches = if (isDark) {
            BACKGROUND_SWATCHES_DARK + BACKGROUND_SWATCHES_LIGHT.drop(1)
        } else {
            BACKGROUND_SWATCHES_LIGHT + BACKGROUND_SWATCHES_DARK.drop(1)
        }
        BackgroundSwatchRow(
            modeLabel = if (isDark) "Dark" else "Light",
            selectedHex = activeBgHex,
            swatches = swatches,
            previewAutoColor = if (settings.autoAdaptBackground) previewBg else themeBg,
            onSelectHex = { hex ->
                val isOppositePolarity = hex.isNotBlank() &&
                    (CircuitFlashSettings.parseHexColorOrNull(hex)?.luminance() ?: 0f)
                        .let { lum -> if (isDark) lum >= 0.45f else lum < 0.42f }
                val updated = if (isDark) {
                    settings.copy(
                        backgroundHex = hex,
                        autoAdaptBackground = if (isOppositePolarity) false else settings.autoAdaptBackground
                    )
                } else {
                    settings.copy(
                        lightBackgroundHex = hex,
                        autoAdaptBackground = if (isOppositePolarity) false else settings.autoAdaptBackground
                    )
                }
                onUpdateSettings(updated)
            }
        )
        ToggleRow("Auto-adapt Dark & Light background", settings.autoAdaptBackground) {
            onUpdateSettings(settings.copy(autoAdaptBackground = it))
        }

        // Shape
        Text("Cell shape", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CircuitShape.values().forEach { shape ->
                LobbyFilterChip(
                    selected = settings.shape == shape,
                    onClick = { onUpdateSettings(settings.copy(shape = shape)) },
                    label = shape.name
                )
            }
        }

        // Quick boolean toggles
        ToggleRow("Regions (Sector boxes)", settings.regions) { onUpdateSettings(settings.copy(regions = it)) }
        ToggleRow("Status HUD pill", settings.status) { onUpdateSettings(settings.copy(status = it)) }
        ToggleRow("Interactive tap bursts", settings.interactive) { onUpdateSettings(settings.copy(interactive = it)) }
        ToggleRow("Intro scan sweep", settings.intro) { onUpdateSettings(settings.copy(intro = it)) }

        // Expandable sliders
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable { showAdvanced = !showAdvanced },
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Fine-tune parameters",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    if (showAdvanced) "Hide" else "Show all",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        AnimatedVisibility(visible = showAdvanced) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FloatParamSlider("Cell Size", settings.cellSizeDp, 5f..20f, "dp", 0) {
                    onUpdateSettings(settings.copy(cellSizeDp = it.roundToInt().toFloat()))
                }
                FloatParamSlider("Cell Aspect", settings.cellAspect, 0.8f..2.2f, "", 2) {
                    onUpdateSettings(settings.copy(cellAspect = it))
                }
                FloatParamSlider("Coverage", settings.coverage, 0.2f..1f, "", 2) {
                    onUpdateSettings(settings.copy(coverage = it))
                }
                FloatParamSlider("Scale", settings.scale, 0.4f..3f, "", 2) {
                    onUpdateSettings(settings.copy(scale = it))
                }
                FloatParamSlider("Drift", settings.drift, 0f..4f, "", 2) {
                    onUpdateSettings(settings.copy(drift = it))
                }
                FloatParamSlider("Brightness", settings.brightness, 0.3f..2f, "", 2) {
                    onUpdateSettings(settings.copy(brightness = it))
                }
                FloatParamSlider("Twinkle", settings.twinkle, 0f..3f, "", 2) {
                    onUpdateSettings(settings.copy(twinkle = it))
                }
                FloatParamSlider("Signals", settings.signals, 0f..4f, "", 2) {
                    onUpdateSettings(settings.copy(signals = it))
                }
                IntParamSlider("Trace Length", settings.traceLength, 2..24) {
                    onUpdateSettings(settings.copy(traceLength = it))
                }
                IntParamSlider("Points", settings.points, 0..48) {
                    onUpdateSettings(settings.copy(points = it))
                }
                IntParamSlider("Labels", settings.labels, 0..16) {
                    onUpdateSettings(settings.copy(labels = it))
                }
                FloatParamSlider("Rays", settings.rays, 0f..2f, "", 2) {
                    onUpdateSettings(settings.copy(rays = it))
                }
                FloatParamSlider("Focus", settings.focus, 0f..3f, "", 2) {
                    onUpdateSettings(settings.copy(focus = it))
                }
                FloatParamSlider("Target X", settings.targetX, 0.1f..0.9f, "", 2) {
                    onUpdateSettings(settings.copy(targetX = it))
                }
                FloatParamSlider("Target Y", settings.targetY, 0.1f..0.9f, "", 2) {
                    onUpdateSettings(settings.copy(targetY = it))
                }
                FloatParamSlider("Grid", settings.grid, 0f..3f, "", 2) {
                    onUpdateSettings(settings.copy(grid = it))
                }
                FloatParamSlider("Glow", settings.glow, 0f..3f, "", 2) {
                    onUpdateSettings(settings.copy(glow = it))
                }
                FloatParamSlider("Speed", settings.speed, 0f..3f, "", 2) {
                    onUpdateSettings(settings.copy(speed = it))
                }
                IntParamSlider("Seed", settings.seed, 0..20) {
                    onUpdateSettings(settings.copy(seed = it))
                }
            }
        }
    }
}

@Composable
private fun ColorSwatchRow(
    title: String,
    hex: String,
    swatches: List<String>,
    onSelectHex: (String) -> Unit
) {
    var hexInput by remember(hex) { mutableStateOf(hex) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(hex.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            swatches.forEach { sw ->
                val color = CircuitFlashSettings.parseHexColorOrNull(sw) ?: Color.White
                val selected = hex.equals(sw, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(
                            width = if (selected) 2.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                            shape = CircleShape
                        )
                        .clickable { onSelectHex(sw) }
                )
            }
            Spacer(Modifier.width(4.dp))
            LobbyTextField(
                value = hexInput,
                onValueChange = { next ->
                    hexInput = next
                    if (CircuitFlashSettings.parseHexColorOrNull(next) != null) {
                        onSelectHex(if (next.startsWith("#")) next else "#$next")
                    }
                },
                singleLine = true,
                modifier = Modifier.width(108.dp)
            )
        }
    }
}

@Composable
private fun BackgroundSwatchRow(
    modeLabel: String,
    selectedHex: String,
    swatches: List<Pair<String, String>>,
    previewAutoColor: Color,
    onSelectHex: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "Background ($modeLabel mode)",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            swatches.forEach { (hex, label) ->
                val selected = selectedHex.equals(hex, ignoreCase = true)
                val dotColor = CircuitFlashSettings.parseHexColorOrNull(hex) ?: previewAutoColor
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectHex(hex) },
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), CircleShape)
                        )
                        Text(label, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        LobbySwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun FloatParamSlider(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    unit: String,
    decimals: Int,
    onValueChange: (Float) -> Unit
) {
    val formatted = when (decimals) {
        0 -> "${value.roundToInt()}$unit"
        1 -> "${((value * 10f).roundToInt() / 10f)}$unit"
        else -> "${((value * 100f).roundToInt() / 100f)}$unit"
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(formatted, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            LobbySlider(value = value.coerceIn(range.start, range.endInclusive), onValueChange = onValueChange, valueRange = range)
        }
    }
}

@Composable
private fun IntParamSlider(
    title: String,
    value: Int,
    range: IntRange,
    onValueChange: (Int) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
                Text(value.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            LobbySlider(
                value = value.coerceIn(range.first, range.last).toFloat(),
                onValueChange = { onValueChange(it.roundToInt().coerceIn(range.first, range.last)) },
                valueRange = range.first.toFloat()..range.last.toFloat()
            )
        }
    }
}
