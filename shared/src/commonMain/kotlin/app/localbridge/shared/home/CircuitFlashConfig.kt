package app.localbridge.shared.home

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import app.localbridge.shared.design.AnimationMode

enum class CircuitShape {
    Rect,
    Square,
    Dot,
    Diamond
}

enum class CircuitPreset {
    Signal,
    Thermal,
    Sonar,
    Circuit,
    Mono
}

@Immutable
data class CircuitFlashConfig(
    val primaryColor: Color = Color(0xFF96E4CB),
    val secondaryColor: Color = Color(0xFF88E7EA),
    val backgroundColor: Color = Color(0xFF0A0A0A),
    val cellSizeDp: Float = 9f,
    val cellAspect: Float = 1.33f,
    val shape: CircuitShape = CircuitShape.Rect,
    val coverage: Float = 0.66f,
    val scale: Float = 1f,
    val drift: Float = 1f,
    val brightness: Float = 1f,
    val twinkle: Float = 1f,
    val signals: Float = 1f,
    val traceLength: Int = 7,
    val points: Int = 24,
    val labels: Int = 6,
    val rays: Float = 1f,
    val target: Offset = Offset(0.62f, 0.44f),
    val focus: Float = 1f,
    val regions: Boolean = true,
    val status: Boolean = true,
    val grid: Float = 1f,
    val glow: Float = 1f,
    val speed: Float = 1f,
    val seed: Int = 0,
    val interactive: Boolean = true,
    val intro: Boolean = true,
    val paused: Boolean = false,
    val showTarget: Boolean = true
) {
    companion object {
        fun fromPreset(
            preset: CircuitPreset,
            backgroundColor: Color = Color(0xFF0A0A0A)
        ): CircuitFlashConfig = when (preset) {
            CircuitPreset.Signal -> CircuitFlashConfig(
                primaryColor = Color(0xFF96E4CB),
                secondaryColor = Color(0xFF88E7EA),
                backgroundColor = backgroundColor,
                shape = CircuitShape.Rect,
                cellSizeDp = 9f,
                cellAspect = 1.33f,
                coverage = 0.66f,
                scale = 1f,
                twinkle = 1f,
                signals = 1f,
                traceLength = 7,
                points = 24,
                labels = 6,
                regions = true,
                target = Offset(0.62f, 0.44f)
            )
            CircuitPreset.Thermal -> CircuitFlashConfig(
                primaryColor = Color(0xFFFFC56E),
                secondaryColor = Color(0xFFFF8F4D),
                backgroundColor = backgroundColor,
                shape = CircuitShape.Square,
                cellSizeDp = 8f,
                cellAspect = 1f,
                coverage = 0.62f,
                scale = 1.3f,
                twinkle = 1.3f,
                signals = 0.6f,
                traceLength = 5,
                points = 18,
                labels = 5,
                regions = true,
                target = Offset(0.58f, 0.50f)
            )
            CircuitPreset.Sonar -> CircuitFlashConfig(
                primaryColor = Color(0xFF9CC4FF),
                secondaryColor = Color(0xFF6E8BFF),
                backgroundColor = backgroundColor,
                shape = CircuitShape.Dot,
                cellSizeDp = 10f,
                cellAspect = 1f,
                coverage = 0.74f,
                scale = 1.6f,
                twinkle = 0.8f,
                signals = 1.2f,
                traceLength = 8,
                points = 30,
                labels = 4,
                regions = false,
                target = Offset(0.50f, 0.50f)
            )
            CircuitPreset.Circuit -> CircuitFlashConfig(
                primaryColor = Color(0xFFB19EEF),
                secondaryColor = Color(0xFF8B5CF6),
                backgroundColor = backgroundColor,
                shape = CircuitShape.Rect,
                cellSizeDp = 12f,
                cellAspect = 1.7f,
                coverage = 0.56f,
                scale = 0.8f,
                twinkle = 0.7f,
                signals = 2f,
                traceLength = 12,
                points = 16,
                labels = 6,
                regions = true,
                target = Offset(0.68f, 0.40f)
            )
            CircuitPreset.Mono -> CircuitFlashConfig(
                primaryColor = Color(0xFFE5E5E5),
                secondaryColor = Color(0xFFA3A3A3),
                backgroundColor = backgroundColor,
                shape = CircuitShape.Rect,
                cellSizeDp = 7f,
                cellAspect = 1.25f,
                coverage = 0.80f,
                scale = 1.2f,
                twinkle = 1.2f,
                signals = 1f,
                traceLength = 7,
                points = 32,
                labels = 8,
                regions = true,
                target = Offset(0.60f, 0.46f)
            )
        }
    }
}

@Immutable
data class CircuitFlashSettings(
    val preset: CircuitPreset = CircuitPreset.Signal,
    val signalHex: String = "#96E4CB",
    val accentHex: String = "#88E7EA",
    val backgroundHex: String = "",
    val shape: CircuitShape = CircuitShape.Rect,
    val cellSizeDp: Float = 9f,
    val cellAspect: Float = 1.33f,
    val coverage: Float = 0.66f,
    val scale: Float = 1f,
    val drift: Float = 1f,
    val brightness: Float = 1f,
    val twinkle: Float = 1f,
    val signals: Float = 1f,
    val traceLength: Int = 7,
    val points: Int = 24,
    val labels: Int = 6,
    val rays: Float = 1f,
    val focus: Float = 1f,
    val targetX: Float = 0.62f,
    val targetY: Float = 0.44f,
    val grid: Float = 1f,
    val glow: Float = 1f,
    val speed: Float = 1f,
    val seed: Int = 0,
    val regions: Boolean = true,
    val status: Boolean = true,
    val interactive: Boolean = true,
    val intro: Boolean = true,
    val lightBackgroundHex: String = "",
    val autoAdaptBackground: Boolean = true
) {
    /**
     * Resolves the effective canvas background color for [isDark], automatically pairing
     * dark <-> light counterparts when [autoAdaptBackground] is enabled unless manually overridden.
     */
    fun resolveBackground(themeBackground: Color, isDark: Boolean): Color {
        val explicitHex = if (isDark) backgroundHex else lightBackgroundHex
        val parsedExplicit = parseHexColorOrNull(explicitHex)
        if (!autoAdaptBackground) {
            val fallbackHex = if (isDark) lightBackgroundHex else backgroundHex
            return parsedExplicit ?: parseHexColorOrNull(fallbackHex) ?: themeBackground
        }
        if (parsedExplicit != null) {
            return adaptColorForMode(parsedExplicit, isDark)
        }
        val otherHex = if (isDark) lightBackgroundHex else backgroundHex
        val parsedOther = parseHexColorOrNull(otherHex)
        return if (parsedOther != null) {
            adaptColorForMode(parsedOther, isDark)
        } else {
            themeBackground
        }
    }

    fun toConfig(
        themeBackground: Color,
        isRadarActive: Boolean,
        mode: AnimationMode,
        isDark: Boolean = themeBackground.luminance() < 0.42f
    ): CircuitFlashConfig {
        val primary = parseHexColorOrNull(signalHex) ?: Color(0xFF96E4CB)
        val secondary = parseHexColorOrNull(accentHex) ?: Color(0xFF88E7EA)
        val bg = resolveBackground(themeBackground = themeBackground, isDark = isDark)
        return if (!isRadarActive) {
            CircuitFlashConfig(
                primaryColor = primary,
                secondaryColor = secondary,
                backgroundColor = bg,
                cellSizeDp = cellSizeDp,
                cellAspect = cellAspect,
                shape = shape,
                coverage = (coverage * 0.85f).coerceIn(0.2f, 1f),
                scale = scale,
                drift = 0f,
                brightness = 0.14f,
                twinkle = 0f,
                signals = 0f,
                traceLength = traceLength,
                points = 0,
                labels = 0,
                rays = 0f,
                target = Offset(targetX, targetY),
                focus = 0f,
                regions = false,
                status = false,
                grid = (grid * 0.25f).coerceIn(0f, 1f),
                glow = 0f,
                speed = 0f,
                seed = seed,
                interactive = false,
                intro = false,
                paused = true,
                showTarget = false
            )
        } else {
            CircuitFlashConfig(
                primaryColor = primary,
                secondaryColor = secondary,
                backgroundColor = bg,
                cellSizeDp = cellSizeDp,
                cellAspect = cellAspect,
                shape = shape,
                coverage = coverage,
                scale = scale,
                drift = drift,
                brightness = brightness,
                twinkle = twinkle,
                signals = signals,
                traceLength = traceLength,
                points = points,
                labels = labels,
                rays = rays,
                target = Offset(targetX, targetY),
                focus = focus,
                regions = regions,
                status = status,
                grid = grid,
                glow = glow,
                speed = speed,
                seed = seed,
                interactive = interactive,
                intro = intro && mode == AnimationMode.FULL,
                paused = mode == AnimationMode.OFF,
                showTarget = true
            )
        }
    }

    fun serialize(): String = listOf(
        preset.name,
        signalHex,
        accentHex,
        backgroundHex,
        shape.name,
        cellSizeDp.toString(),
        cellAspect.toString(),
        coverage.toString(),
        scale.toString(),
        drift.toString(),
        brightness.toString(),
        twinkle.toString(),
        signals.toString(),
        traceLength.toString(),
        points.toString(),
        labels.toString(),
        rays.toString(),
        focus.toString(),
        targetX.toString(),
        targetY.toString(),
        grid.toString(),
        glow.toString(),
        speed.toString(),
        seed.toString(),
        regions.toString(),
        status.toString(),
        interactive.toString(),
        intro.toString(),
        lightBackgroundHex,
        autoAdaptBackground.toString()
    ).joinToString("|")

    companion object {
        fun fromPreset(preset: CircuitPreset): CircuitFlashSettings = when (preset) {
            CircuitPreset.Signal -> CircuitFlashSettings(
                preset = CircuitPreset.Signal,
                signalHex = "#96E4CB",
                accentHex = "#88E7EA",
                shape = CircuitShape.Rect,
                cellSizeDp = 9f,
                cellAspect = 1.33f,
                coverage = 0.66f,
                scale = 1f,
                twinkle = 1f,
                signals = 1f,
                traceLength = 7,
                points = 24,
                labels = 6,
                regions = true,
                targetX = 0.62f,
                targetY = 0.44f
            )
            CircuitPreset.Thermal -> CircuitFlashSettings(
                preset = CircuitPreset.Thermal,
                signalHex = "#FFC56E",
                accentHex = "#FF8F4D",
                shape = CircuitShape.Square,
                cellSizeDp = 8f,
                cellAspect = 1f,
                coverage = 0.62f,
                scale = 1.3f,
                twinkle = 1.3f,
                signals = 0.6f,
                traceLength = 5,
                points = 18,
                labels = 5,
                regions = true,
                targetX = 0.58f,
                targetY = 0.50f
            )
            CircuitPreset.Sonar -> CircuitFlashSettings(
                preset = CircuitPreset.Sonar,
                signalHex = "#9CC4FF",
                accentHex = "#6E8BFF",
                shape = CircuitShape.Dot,
                cellSizeDp = 10f,
                cellAspect = 1f,
                coverage = 0.74f,
                scale = 1.6f,
                twinkle = 0.8f,
                signals = 1.2f,
                traceLength = 8,
                points = 30,
                labels = 4,
                regions = false,
                targetX = 0.50f,
                targetY = 0.50f
            )
            CircuitPreset.Circuit -> CircuitFlashSettings(
                preset = CircuitPreset.Circuit,
                signalHex = "#B19EEF",
                accentHex = "#8B5CF6",
                shape = CircuitShape.Rect,
                cellSizeDp = 12f,
                cellAspect = 1.7f,
                coverage = 0.56f,
                scale = 0.8f,
                twinkle = 0.7f,
                signals = 2f,
                traceLength = 12,
                points = 16,
                labels = 6,
                regions = true,
                targetX = 0.68f,
                targetY = 0.40f
            )
            CircuitPreset.Mono -> CircuitFlashSettings(
                preset = CircuitPreset.Mono,
                signalHex = "#E5E5E5",
                accentHex = "#A3A3A3",
                shape = CircuitShape.Rect,
                cellSizeDp = 7f,
                cellAspect = 1.25f,
                coverage = 0.80f,
                scale = 1.2f,
                twinkle = 1.2f,
                signals = 1f,
                traceLength = 7,
                points = 32,
                labels = 8,
                regions = true,
                targetX = 0.60f,
                targetY = 0.46f
            )
        }

        fun deserialize(raw: String?): CircuitFlashSettings {
            if (raw.isNullOrBlank()) return CircuitFlashSettings()
            val parts = raw.split('|')
            if (parts.size < 28) return CircuitFlashSettings()
            return CircuitFlashSettings(
                preset = runCatching { CircuitPreset.valueOf(parts[0]) }.getOrDefault(CircuitPreset.Signal),
                signalHex = parts[1].ifBlank { "#96E4CB" },
                accentHex = parts[2].ifBlank { "#88E7EA" },
                backgroundHex = parts[3],
                shape = runCatching { CircuitShape.valueOf(parts[4]) }.getOrDefault(CircuitShape.Rect),
                cellSizeDp = parts[5].toFloatOrNull()?.coerceIn(5f, 20f) ?: 9f,
                cellAspect = parts[6].toFloatOrNull()?.coerceIn(0.8f, 2.2f) ?: 1.33f,
                coverage = parts[7].toFloatOrNull()?.coerceIn(0.2f, 1f) ?: 0.66f,
                scale = parts[8].toFloatOrNull()?.coerceIn(0.4f, 3f) ?: 1f,
                drift = parts[9].toFloatOrNull()?.coerceIn(0f, 4f) ?: 1f,
                brightness = parts[10].toFloatOrNull()?.coerceIn(0.3f, 2f) ?: 1f,
                twinkle = parts[11].toFloatOrNull()?.coerceIn(0f, 3f) ?: 1f,
                signals = parts[12].toFloatOrNull()?.coerceIn(0f, 4f) ?: 1f,
                traceLength = parts[13].toIntOrNull()?.coerceIn(2, 24) ?: 7,
                points = parts[14].toIntOrNull()?.coerceIn(0, 48) ?: 24,
                labels = parts[15].toIntOrNull()?.coerceIn(0, 16) ?: 6,
                rays = parts[16].toFloatOrNull()?.coerceIn(0f, 2f) ?: 1f,
                focus = parts[17].toFloatOrNull()?.coerceIn(0f, 3f) ?: 1f,
                targetX = parts[18].toFloatOrNull()?.coerceIn(0.1f, 0.9f) ?: 0.62f,
                targetY = parts[19].toFloatOrNull()?.coerceIn(0.1f, 0.9f) ?: 0.44f,
                grid = parts[20].toFloatOrNull()?.coerceIn(0f, 3f) ?: 1f,
                glow = parts[21].toFloatOrNull()?.coerceIn(0f, 3f) ?: 1f,
                speed = parts[22].toFloatOrNull()?.coerceIn(0f, 3f) ?: 1f,
                seed = parts[23].toIntOrNull()?.coerceIn(0, 20) ?: 0,
                regions = parts[24].toBooleanStrictOrNull() ?: true,
                status = parts[25].toBooleanStrictOrNull() ?: true,
                interactive = parts[26].toBooleanStrictOrNull() ?: true,
                intro = parts[27].toBooleanStrictOrNull() ?: true,
                lightBackgroundHex = parts.getOrNull(28).orEmpty(),
                autoAdaptBackground = parts.getOrNull(29)?.toBooleanStrictOrNull() ?: true
            )
        }

        private val DARK_TO_LIGHT_PAIR_HEX = mapOf(
            "0A0A0A" to Color(0xFFF5F6FA),
            "0B0D12" to Color(0xFFF1F4FA),
            "131720" to Color(0xFFEAEFF8),
            "111827" to Color(0xFFE7EEF9)
        )

        private val LIGHT_TO_DARK_PAIR_HEX = mapOf(
            "F6F7FB" to Color(0xFF0B0D12),
            "F5F6FA" to Color(0xFF0A0A0A),
            "F1F4FA" to Color(0xFF0B0D12),
            "EAEFF8" to Color(0xFF131720),
            "E7EEF9" to Color(0xFF111827),
            "F6F3EC" to Color(0xFF15120E)
        )

        /**
         * Returns a luminance-appropriate counterpart when [color] doesn't match [isDark],
         * preserving the color's chromatic bias.
         */
        fun adaptColorForMode(color: Color, isDark: Boolean): Color {
            val rInt = (color.red * 255f + 0.5f).toInt().coerceIn(0, 255)
            val gInt = (color.green * 255f + 0.5f).toInt().coerceIn(0, 255)
            val bInt = (color.blue * 255f + 0.5f).toInt().coerceIn(0, 255)
            val key = ((rInt shl 16) or (gInt shl 8) or bInt).toString(16).uppercase().padStart(6, '0')
            if (!isDark) {
                DARK_TO_LIGHT_PAIR_HEX[key]?.let { return it }
                if (color.luminance() >= 0.45f) return color
                val avg = (color.red + color.green + color.blue) / 3f
                val baseLight = 0.945f - (avg.coerceIn(0f, 0.3f) * 0.14f)
                return Color(
                    red = (baseLight + (color.red - avg) * 0.65f).coerceIn(0.84f, 0.98f),
                    green = (baseLight + (color.green - avg) * 0.65f).coerceIn(0.84f, 0.98f),
                    blue = (baseLight + (color.blue - avg) * 0.65f).coerceIn(0.84f, 0.98f),
                    alpha = 1f
                )
            } else {
                LIGHT_TO_DARK_PAIR_HEX[key]?.let { return it }
                if (color.luminance() < 0.42f) return color
                val avg = (color.red + color.green + color.blue) / 3f
                val baseDark = 0.055f + ((1f - avg).coerceIn(0f, 0.3f) * 0.08f)
                return Color(
                    red = (baseDark + (color.red - avg) * 0.45f).coerceIn(0.03f, 0.16f),
                    green = (baseDark + (color.green - avg) * 0.45f).coerceIn(0.03f, 0.16f),
                    blue = (baseDark + (color.blue - avg) * 0.45f).coerceIn(0.03f, 0.16f),
                    alpha = 1f
                )
            }
        }

        fun parseHexColorOrNull(hex: String): Color? {
            val clean = hex.trim().removePrefix("#")
            if (clean.length != 6 && clean.length != 8) return null
            val value = clean.toLongOrNull(16) ?: return null
            return if (clean.length == 6) {
                Color((0xFF000000L or value).toInt())
            } else {
                Color(value.toInt())
            }
        }
    }
}
