package app.localbridge.shared.home

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import app.localbridge.shared.design.AnimationMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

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
    val intro: Boolean = true
) {
    fun toConfig(
        themeBackground: Color,
        isRadarActive: Boolean,
        mode: AnimationMode
    ): CircuitFlashConfig {
        val primary = parseHexColorOrNull(signalHex) ?: Color(0xFF96E4CB)
        val secondary = parseHexColorOrNull(accentHex) ?: Color(0xFF88E7EA)
        val bg = parseHexColorOrNull(backgroundHex) ?: themeBackground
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
        intro.toString()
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
                intro = parts[27].toBooleanStrictOrNull() ?: true
            )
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

/**
 * Allocation-free Compose Multiplatform port of the ReactBits CircuitFlash engine
 * (FBM domain-warped terrain, empirical coverage CDF, Poisson twinkles & directional
 * signal traces with bar-morphing, radial intro scan sweep, spring target reticle,
 * stateful tracking points with focus glints, sector regions, and collision-free HUD labels).
 */
internal class CircuitFlashEngine {

    private class TrackPoint {
        var mode: Int = 0 // 0=waiting, 1=active, 2=fading
        var wait: Float = 0f
        var x: Float = 0f // dp
        var y: Float = 0f // dp
        var vx: Float = 0f
        var vy: Float = 0f
        var life: Float = 0f
        var check: Float = 0f
        var alpha: Float = 0f
        var scale: Float = 1f
        var spin: Float = 0f
        var focus: Float = 0f
        var focusGoal: Float = 0f
        var focusUntil: Float = 0f
        var glint: Float = 0f
        var filled: Boolean = false
        var group: Int = -1
        var labelled: Boolean = false
        var labelAt: Float = 0f
        var labelOut: Float = -1f
        var corner: Int = 0
    }

    private class RegionBox {
        var l: Float = 0f
        var t: Float = 0f
        var r: Float = 0f
        var b: Float = 0f
        var vl: Float = 0f
        var vt: Float = 0f
        var vr: Float = 0f
        var vb: Float = 0f
        var alpha: Float = 0f
    }

    private class TraceRun {
        var cells = IntArray(64)
        var peaks = FloatArray(64)
        var hues = FloatArray(64)
        var hots = FloatArray(64)
        var count: Int = 0
        var start: Float = 0f
        var rate: Float = 46f
        var decay: Float = 0.75f
        var head: Int = 0
        var active: Boolean = false
    }

    private class TargetReticle {
        var x: Float = 0f
        var y: Float = 0f
        var vx: Float = 0f
        var vy: Float = 0f
        var gx: Float = 0f
        var gy: Float = 0f
        var gliding: Boolean = false
        var fromX: Float = 0f
        var fromY: Float = 0f
        var toX: Float = 0f
        var toY: Float = 0f
        var at: Float = 0f
        var dur: Float = 1f
        var dwellUntil: Float = 0f
        var still: Float = 0f
        var locked: Boolean = false
        var alpha: Float = 0f
        var scale: Float = 1f
        var spin: Float = 0f
        var tagAt: Float = 0f
        var placed: Boolean = false
    }

    private class Palette(
        val base: Color,
        val ink: Float,
        val tint: Color,
        val sparkA: Color,
        val sparkB: Color,
        val hot: Color,
        val line: Color,
        val mark: Color,
        val aim: Color,
        val focus: Color
    )

    // View dimensions in dp and px
    private var widthDp: Float = 1f
    private var heightDp: Float = 1f
    private var widthPx: Float = 1f
    private var heightPx: Float = 1f
    private var density: Float = 1f

    // Grid geometry in px
    private var pitchX: Float = 9f
    private var pitchY: Float = 12f
    private var originX: Float = 0f
    private var originY: Float = 0f
    private var cols: Int = 0
    private var rows: Int = 0
    private var visColStart: Int = 0
    private var visColEnd: Int = -1
    private var visRowStart: Int = 0
    private var visRowEnd: Int = -1
    private var gridStepX: Int = 10
    private var gridStepY: Int = 8
    private var gridShiftX: Int = 0
    private var gridShiftY: Int = 0

    // Cell & bar extents in px
    private var cellExtX: Float = 3f
    private var cellExtY: Float = 4f
    private var barExtX: Float = 1.5f
    private var barExtY: Float = 4.5f
    private var barWiden: Float = 1f
    private var boxRadiusDp: Float = 19f
    private var cellSizeDp: Float = 9f
    private var cellUnit: Float = 1f

    // Field & spark backing buffers (max 8192 active sparks, same as JS)
    private var fieldPresence = FloatArray(0)
    private var fieldBright = FloatArray(0)
    private var sparkSlotByCell = IntArray(0)
    private val sparkCells = IntArray(MAX_SPARKS)
    private val sparkStart = FloatArray(MAX_SPARKS)
    private val sparkBase = FloatArray(MAX_SPARKS)
    private val sparkPeak = FloatArray(MAX_SPARKS)
    private val sparkHue = FloatArray(MAX_SPARKS)
    private val sparkHot = FloatArray(MAX_SPARKS)
    private val sparkDecay = FloatArray(MAX_SPARKS)
    private var activeSparkCount: Int = 0

    // Trace run pool (fixed size 640 max, no per-frame allocation)
    private val tracePool = Array(128) { TraceRun() }

    // Simulation clocks & timers
    private var simTime: Float = 0f
    private var driftTime: Float = 0f
    private var twinkleTimer: Float = 0f
    private var signalTimer: Float = 0f
    private var focusTimer: Float = 1.2f
    private var threshold: Float = 0f
    private var freq: Float = 1f / 230f
    private var seedBits: UInt = 0u
    private var rngState: UInt = 0x12345678u

    // Intro scan state (px)
    private var introActive: Boolean = false
    private var introElapsed: Float = 0f
    private var scanCx: Float = 0f
    private var scanCy: Float = 0f
    private var scanMinR: Float = 0f
    private var scanMaxR: Float = 0f
    private var scanRadius: Float = 1e6f
    private var scanBand: Float = 60f

    // Pointer / HUD / Entity state (dp)
    private var pointerX: Float = 0f
    private var pointerY: Float = 0f
    private var pointerActiveUntil: Float = -1f
    private var statusRightDp: Float = 0f
    private var statusBottomDp: Float = 0f
    private val targetReticle = TargetReticle()
    private val regions = Array(2) { RegionBox() }
    private val points = ArrayList<TrackPoint>(64)
    private var phaseZ = FloatArray(4)
    private var fieldDirty: Boolean = true

    // Cached palette & config keys
    private var lastConfig: CircuitFlashConfig? = null
    private var palette: Palette? = null

    // Reusable drawing helpers (zero per-frame allocations)
    private val diamondPath = Path()
    private val occupiedRects = FloatArray(MAX_OCCUPIED * 4)
    private var occupiedCount: Int = 0

    init {
        resetRng(3.7f)
        driftTime = 400f * nextRand()
        for (i in 0 until 4) {
            phaseZ[i] = TWO_PI * nextRand()
        }
    }

    private fun resetRng(seedValue: Float) {
        val raw = floor(0x9e3779b1L.toDouble() * seedValue.toDouble()).toLong().toUInt()
        rngState = if (raw == 0u) 1u else raw
    }

    private fun nextRand(): Float {
        var t = rngState
        t = t xor (t shl 13)
        t = t xor (t shr 17)
        t = t xor (t shl 5)
        rngState = t
        return (t % 100000u).toFloat() / 100000f
    }

    fun triggerIntro(config: CircuitFlashConfig) {
        clearSparks()
        introActive = config.intro
        introElapsed = 0f
        targetReticle.alpha = if (introActive) 0f else 1f
        targetReticle.scale = if (introActive) 1.6f else 1f
        targetReticle.locked = false
        targetReticle.tagAt = simTime
        placeTargetAtConfig(config)
        scanCx = targetReticle.x * density
        scanCy = targetReticle.y * density
        scanRadius = if (introActive) scanMinR - scanBand else 1e6f
        for (i in points.indices) {
            val pt = points[i]
            pt.mode = 0
            pt.alpha = 0f
            pt.focus = 0f
            pt.focusGoal = 0f
            pt.labelled = false
            pt.wait = if (introActive) {
                0.25f + i.toFloat() / max(1, points.size) * 1.92f
            } else {
                0.08f + 0.8f * nextRand()
            }
        }
        regions[0].alpha = 0f
        regions[1].alpha = 0f
        fieldDirty = true
    }

    fun setDormant() {
        clearSparks()
        introActive = false
        scanRadius = 1e6f
        for (i in points.indices) {
            val pt = points[i]
            pt.mode = 0
            pt.alpha = 0f
            pt.labelled = false
        }
        regions[0].alpha = 0f
        regions[1].alpha = 0f
        fieldDirty = true
    }

    fun flash(xPx: Float, yPx: Float, config: CircuitFlashConfig) {
        if (cols <= 0 || rows <= 0 || config.paused) return
        val xDp = xPx / density
        val yDp = yPx / density
        pointerX = xDp
        pointerY = yDp
        pointerActiveUntil = simTime + 3.2f

        val col = dpToCol(xDp)
        val row = dpToRow(yDp)
        val cell = row * cols + col
        igniteSpark(cell, peak = 1f, hue = 1f, hot = 1f, decay = 0.8f)
        spawnSignalTrace(startCell = cell, dir = 1, lengthScale = 1.35f, forced = true, config = config)
        spawnSignalTrace(startCell = cell, dir = -1, lengthScale = 1.35f, forced = true, config = config)
        if (row - 1 >= visRowStart) {
            spawnSignalTrace((row - 1) * cols + col, dir = 1, lengthScale = 0.8f, forced = true, config = config)
        }
        if (row + 1 <= visRowEnd) {
            spawnSignalTrace((row + 1) * cols + col, dir = -1, lengthScale = 0.8f, forced = true, config = config)
        }
        targetReticle.scale = max(targetReticle.scale, 1.3f)
        focusNearestPoint(xDp, yDp, maxDistDp = 8f * boxRadiusDp)
    }

    fun updateLayoutAndConfig(
        wPx: Float,
        hPx: Float,
        density: Float,
        config: CircuitFlashConfig
    ) {
        val safeW = max(1f, wPx)
        val safeH = max(1f, hPx)
        val safeDensity = max(0.75f, density)
        val prevWDp = widthDp
        val prevHDp = heightDp

        val sizeChanged = abs(safeW - widthPx) > 0.5f ||
            abs(safeH - heightPx) > 0.5f ||
            abs(safeDensity - this.density) > 0.01f ||
            lastConfig?.cellSizeDp != config.cellSizeDp ||
            lastConfig?.cellAspect != config.cellAspect ||
            lastConfig?.shape != config.shape

        if (sizeChanged) {
            this.widthPx = safeW
            this.heightPx = safeH
            this.density = safeDensity
            this.widthDp = safeW / safeDensity
            this.heightDp = safeH / safeDensity

            if (prevWDp > 1f && prevHDp > 1f && (abs(prevWDp - widthDp) > 1f || abs(prevHDp - heightDp) > 1f)) {
                val sx = widthDp / prevWDp
                val sy = heightDp / prevHDp
                targetReticle.x *= sx
                targetReticle.gx *= sx
                targetReticle.toX *= sx
                targetReticle.fromX *= sx
                targetReticle.y *= sy
                targetReticle.gy *= sy
                targetReticle.toY *= sy
                targetReticle.fromY *= sy
                for (i in points.indices) {
                    points[i].x *= sx
                    points[i].y *= sy
                }
            }

            val csDp = config.cellSizeDp.coerceIn(4f, 48f)
            val aspect = config.cellAspect.coerceIn(0.6f, 2.5f)
            cellSizeDp = csDp

            val pX = max(3f, (csDp * safeDensity).roundToInt().toFloat())
            val pY = max(3f, (csDp * aspect * safeDensity).roundToInt().toFloat())
            val newCols = ceil(safeW / pX).toInt() + 1
            val newRows = ceil(safeH / pY).toInt() + 1
            val oX = floor((safeW - newCols * pX) / 2f)
            val oY = floor((safeH - newRows * pY) / 2f)

            val gridChanged = pX != pitchX || pY != pitchY || newCols != cols || newRows != rows || oX != originX || oY != originY
            pitchX = pX
            pitchY = pY
            originX = oX
            originY = oY

            if (newCols != cols || newRows != rows) {
                cols = newCols
                rows = newRows
                val total = cols * rows
                fieldPresence = FloatArray(total)
                fieldBright = FloatArray(total)
                sparkSlotByCell = IntArray(total) { -1 }
                activeSparkCount = 0
                for (i in tracePool.indices) tracePool[i].active = false
                fieldDirty = true
            } else if (gridChanged) {
                clearSparks()
            }

            visColStart = max(0, ceil(-originX / pitchX - 0.5f).toInt())
            visColEnd = min(cols - 1, floor((safeW - originX) / pitchX - 0.5f).toInt())
            visRowStart = max(0, ceil(-originY / pitchY - 0.5f).toInt())
            visRowEnd = min(rows - 1, floor((safeH - originY) / pitchY - 0.5f).toInt())

            gridStepX = max(2, (96f / csDp).roundToInt())
            gridStepY = max(2, (96f / (csDp * aspect)).roundToInt())
            gridShiftX = (cols / 2) % gridStepX
            gridShiftY = (rows / 2) % gridStepY

            when (config.shape) {
                CircuitShape.Square -> {
                    val e = snapParity(0.56f * min(pitchX, pitchY), pitchX)
                    cellExtX = e / 2f
                    cellExtY = e / 2f
                }
                CircuitShape.Dot -> {
                    val e = 0.30f * min(pitchX, pitchY)
                    cellExtX = e
                    cellExtY = e
                }
                CircuitShape.Diamond -> {
                    cellExtX = 0.40f * pitchX
                    cellExtY = 0.42f * pitchY
                }
                CircuitShape.Rect -> {
                    cellExtX = snapParity(0.56f * pitchX, pitchX) / 2f
                    cellExtY = snapParity(0.64f * pitchY, pitchY) / 2f
                }
            }

            val barW = snapParity(0.34f * pitchX, pitchX)
            val barH = snapParity(0.76f * pitchY, pitchY)
            val barWMax = snapParity(0.52f * pitchX, pitchX)
            barExtX = barW / 2f
            barExtY = barH / 2f
            barWiden = max(0f, (barWMax - barW) / 2f)

            cellUnit = (csDp / 9f).coerceIn(0.8f, 1.6f)
            boxRadiusDp = (2.1f * csDp).coerceIn(14f, 44f)

            if (!targetReticle.placed) {
                placeTargetAtConfig(config)
                if (config.intro) {
                    introActive = true
                    targetReticle.alpha = 0f
                    targetReticle.scale = 1.6f
                } else {
                    targetReticle.alpha = 1f
                }
            }
            scanCx = targetReticle.x * safeDensity
            scanCy = targetReticle.y * safeDensity
            val clampedX = scanCx.coerceIn(0f, safeW)
            val clampedY = scanCy.coerceIn(0f, safeH)
            scanMinR = hypot(scanCx - clampedX, scanCy - clampedY)
            scanMaxR = max(
                max(hypot(scanCx, scanCy), hypot(scanCx - safeW, scanCy)),
                max(hypot(scanCx, scanCy - safeH), hypot(scanCx - safeW, scanCy - safeH))
            )
            scanBand = 3.2f * max(pitchX, pitchY)
            if (!introActive) scanRadius = 1e6f
        }

        if (lastConfig != config || palette == null) {
            palette = buildPalette(config.primaryColor, config.secondaryColor, config.backgroundColor)
            val cov = config.coverage.coerceIn(0f, 1f)
            threshold = lookupCoverageThreshold(cov)
            freq = 1f / (230f * config.scale.coerceIn(0.2f, 6f))
            seedBits = (7919 * abs(config.seed) % 0x1000000).toUInt()

            val targetPoints = (config.points.coerceIn(0, 64) *
                sqrt((widthDp * heightDp) / 921600f).coerceIn(0.5f, 1.5f)).roundToInt()
            while (points.size < targetPoints) {
                val pt = TrackPoint()
                pt.wait = if (introActive) {
                    0.25f + points.size.toFloat() / max(1, targetPoints) * 1.92f
                } else {
                    0.1f + 1.2f * nextRand()
                }
                points.add(pt)
            }
            while (points.size > targetPoints) {
                points.removeAt(points.lastIndex)
            }
            lastConfig = config
            fieldDirty = true
        }
    }

    fun step(dtSec: Float, animate: Boolean, config: CircuitFlashConfig) {
        val dt = dtSec.coerceIn(0f, 0.05f)
        val simDt = if (animate && !config.paused) dt * config.speed.coerceIn(0f, 4f) else 0f

        if (simDt > 0f) {
            simTime += simDt
            driftTime += simDt * config.drift.coerceIn(0f, 6f)
            fieldDirty = true

            if (introActive) {
                introElapsed += simDt
                val t = (introElapsed / 2.4f).coerceIn(0f, 1f)
                val eased = 1f - (1f - t).pow(3f)
                scanRadius = scanMinR - scanBand + (scanMaxR - scanMinR + 2f * scanBand) * eased
                if (t >= 1f) {
                    introActive = false
                    scanRadius = 1e6f
                }
            }

            // Poisson twinkle triggers
            val twinkleRate = scaledCellRate(0.13f * config.twinkle.coerceIn(0f, 4f), config.coverage)
            if (twinkleRate > 0f) {
                twinkleTimer -= simDt
                var guard = 0
                while (twinkleTimer <= 0f && guard < 40) {
                    spawnTwinkle()
                    twinkleTimer += -ln(1f - 0.999f * nextRand()) / twinkleRate
                    guard++
                }
                if (twinkleTimer < 0f) twinkleTimer = 0f
            }

            // Poisson signal trace triggers
            val sigRate = scaledCellRate(config.signals.coerceIn(0f, 4f) / 1100f, config.coverage)
            if (sigRate > 0f) {
                signalTimer -= simDt
                var guard = 0
                while (signalTimer <= 0f && guard < 8) {
                    spawnSignalTrace(startCell = -1, dir = 0, lengthScale = 1f, forced = false, config = config)
                    signalTimer += -ln(1f - 0.999f * nextRand()) / sigRate
                    guard++
                }
                if (signalTimer < 0f) signalTimer = 0f
            }

            // Advance active trace runs
            for (i in tracePool.indices) {
                val run = tracePool[i]
                if (!run.active) continue
                val targetHead = min(run.count, floor((simTime - run.start) * run.rate).toInt() + 1)
                while (run.head < targetHead) {
                    val h = run.head
                    igniteSpark(run.cells[h], run.peaks[h], run.hues[h], run.hots[h], run.decay)
                    run.head++
                }
                if (run.head >= run.count) {
                    run.active = false
                }
            }

            // Decay active sparks (swap-remove)
            var i = activeSparkCount - 1
            while (i >= 0) {
                val level = evalSpark(i)
                if (level < 0f) {
                    val cell = sparkCells[i]
                    sparkSlotByCell[cell] = -1
                    activeSparkCount--
                    if (i != activeSparkCount) {
                        sparkCells[i] = sparkCells[activeSparkCount]
                        sparkStart[i] = sparkStart[activeSparkCount]
                        sparkBase[i] = sparkBase[activeSparkCount]
                        sparkPeak[i] = sparkPeak[activeSparkCount]
                        sparkHue[i] = sparkHue[activeSparkCount]
                        sparkHot[i] = sparkHot[activeSparkCount]
                        sparkDecay[i] = sparkDecay[activeSparkCount]
                        sparkSlotByCell[sparkCells[i]] = i
                    }
                }
                i--
            }

            // Update tracking points
            val margin = max(boxRadiusDp, 0.03f * min(widthDp, heightDp))
            for (pIdx in points.indices) {
                val pt = points[pIdx]
                when (pt.mode) {
                    0 -> {
                        pt.wait -= simDt
                        if (pt.wait <= 0f && !spawnPoint(pt, config)) {
                            pt.wait = if (introActive) 0.05f else 0.25f
                        }
                    }
                    1 -> {
                        pt.life -= simDt
                        val jitter = 4.2f * sqrt(simDt)
                        pt.vx += -pt.vx / 2.4f * simDt + (nextRand() + nextRand() + nextRand() - 1.5f) * 2f * jitter
                        pt.vy += -pt.vy / 2.4f * simDt + (nextRand() + nextRand() + nextRand() - 1.5f) * 2f * jitter
                        pt.x += pt.vx * simDt
                        pt.y += pt.vy * simDt
                        if ((pt.x < margin && pt.vx < 0f) || (pt.x > widthDp - margin && pt.vx > 0f)) pt.vx *= -1f
                        if ((pt.y < margin && pt.vy < 0f) || (pt.y > heightDp - margin && pt.vy > 0f)) pt.vy *= -1f

                        pt.check -= simDt
                        if (pt.check <= 0f) {
                            pt.check = 0.3f
                            val tv = sampleTerrainValue(dpToCol(pt.x), dpToRow(pt.y))
                            if (tv < 0.1f || inStatusZone(pt.x, pt.y)) {
                                pt.life = min(pt.life, 0.4f)
                            }
                        }
                        if (pt.focusGoal > 0f && simTime > pt.focusUntil) {
                            pt.focusGoal = 0f
                        }
                        if (pt.focus > 0.3f && simTime >= pt.glint) {
                            glintAroundPoint(pt)
                            pt.glint = simTime + 0.11f + 0.07f * nextRand()
                        }
                        if (pt.life <= 0f) {
                            fadeOutPoint(pt)
                        }
                    }
                    else -> {
                        if (pt.alpha < 0.01f) {
                            pt.mode = 0
                            pt.alpha = 0f
                            pt.labelled = false
                            pt.wait = 0.3f + 1.4f * nextRand()
                        }
                    }
                }
                val (ns, nv) = springStep(pt.scale, pt.spin, if (pt.mode == 2) 1.35f else 1f, 14f, simDt)
                pt.scale = ns
                pt.spin = nv
                val targetAlpha = if (pt.mode == 1) 1f else 0f
                pt.alpha += (targetAlpha - pt.alpha) * (1f - exp(-simDt / if (pt.mode == 1) 0.12f else 0.22f))
                pt.focus += (pt.focusGoal - pt.focus) * (1f - exp(-simDt / 0.16f))
                if (pt.labelled && pt.labelOut >= 0f && simTime - pt.labelOut > 0.2f) {
                    pt.labelled = false
                    pt.labelOut = -1f
                }
            }

            // Periodic focus selection
            val focusFreq = config.focus.coerceIn(0f, 4f)
            if (focusFreq > 0f && !introActive) {
                focusTimer -= simDt
                if (focusTimer <= 0f) {
                    focusTimer = (1.3f + 1.5f * nextRand()) / focusFreq
                    var eligibleCount = 0
                    for (pIdx in points.indices) {
                        val pt = points[pIdx]
                        if (pt.mode == 1 && pt.alpha > 0.9f && pt.focus < 0.1f) eligibleCount++
                    }
                    if (eligibleCount > 0) {
                        var pick = (nextRand() * eligibleCount).toInt().coerceIn(0, eligibleCount - 1)
                        for (pIdx in points.indices) {
                            val pt = points[pIdx]
                            if (pt.mode == 1 && pt.alpha > 0.9f && pt.focus < 0.1f) {
                                if (pick == 0) {
                                    focusPoint(pt, 1.1f + 0.8f * nextRand())
                                    break
                                }
                                pick--
                            }
                        }
                    }
                }
            }

            // Smooth region boxes
            val halfBox = boxRadiusDp / 2f
            val regPad = 1.5f * cellSizeDp
            for (g in 0 until 2) {
                val reg = regions[g]
                var cnt = 0
                var minX = Float.POSITIVE_INFINITY
                var minY = Float.POSITIVE_INFINITY
                var maxX = Float.NEGATIVE_INFINITY
                var maxY = Float.NEGATIVE_INFINITY
                for (pIdx in points.indices) {
                    val pt = points[pIdx]
                    if (pt.mode == 1 && pt.group == g && pt.alpha >= 0.6f) {
                        cnt++
                        minX = min(minX, pt.x - halfBox)
                        minY = min(minY, pt.y - halfBox)
                        maxX = max(maxX, pt.x + halfBox)
                        maxY = max(maxY, pt.y + halfBox)
                    }
                }
                val regTargetAlpha = if (config.regions && cnt >= 2) 1f else 0f
                if (regTargetAlpha > 0f) {
                    minX -= regPad
                    minY -= regPad
                    maxX += regPad
                    maxY += regPad
                    if (reg.alpha < 0.02f) {
                        reg.l = minX - 2f * regPad
                        reg.t = minY - 2f * regPad
                        reg.r = maxX + 2f * regPad
                        reg.b = maxY + 2f * regPad
                        reg.vl = 0f; reg.vt = 0f; reg.vr = 0f; reg.vb = 0f
                    }
                    val (nl, nvl) = springStep(reg.l, reg.vl, minX, 3.2f, simDt)
                    val (nt, nvt) = springStep(reg.t, reg.vt, minY, 3.2f, simDt)
                    val (nr, nvr) = springStep(reg.r, reg.vr, maxX, 3.2f, simDt)
                    val (nb, nvb) = springStep(reg.b, reg.vb, maxY, 3.2f, simDt)
                    reg.l = nl; reg.vl = nvl
                    reg.t = nt; reg.vt = nvt
                    reg.r = nr; reg.vr = nvr
                    reg.b = nb; reg.vb = nvb
                }
                reg.alpha += (regTargetAlpha - reg.alpha) * (1f - exp(-simDt / 0.35f))
            }
        }

        // Target reticle motion
        val pointerFollow = config.interactive && !config.paused && animate && pointerActiveUntil > simTime
        if (pointerFollow) {
            targetReticle.gx = pointerX
            targetReticle.gy = pointerY
            targetReticle.gliding = false
            targetReticle.dwellUntil = simTime + 2.4f
        } else if (simDt > 0f) {
            if (targetReticle.gliding) {
                val frac = (simTime - targetReticle.at) / targetReticle.dur
                val eased = quintic(frac)
                targetReticle.gx = targetReticle.fromX + (targetReticle.toX - targetReticle.fromX) * eased
                targetReticle.gy = targetReticle.fromY + (targetReticle.toY - targetReticle.fromY) * eased
                if (frac >= 1f) {
                    targetReticle.gliding = false
                    targetReticle.dwellUntil = simTime + 3f + 2.6f * nextRand()
                }
            } else if (simTime > targetReticle.dwellUntil && !introActive) {
                val baseTx = config.target.x.coerceIn(0.1f, 0.9f) * widthDp
                val baseTy = config.target.y.coerceIn(0.1f, 0.9f) * heightDp
                val ang = nextRand() * TWO_PI
                val rad = 0.35f + 0.65f * nextRand()
                targetReticle.fromX = targetReticle.gx
                targetReticle.fromY = targetReticle.gy
                targetReticle.toX = (baseTx + cos(ang) * rad * 0.2f * widthDp).coerceIn(0.12f * widthDp, 0.88f * widthDp)
                targetReticle.toY = (baseTy + sin(ang) * rad * 0.18f * heightDp).coerceIn(0.14f * heightDp, 0.86f * heightDp)
                targetReticle.at = simTime
                targetReticle.dur = 1.5f + 0.9f * nextRand()
                targetReticle.gliding = true
            }
        }

        val clampDt = if (animate) dt else 0f
        if (clampDt > 0f) {
            val omega = if (pointerFollow) 11f else 20f
            val (nx, nvx) = springStep(targetReticle.x, targetReticle.vx, targetReticle.gx, omega, clampDt)
            val (ny, nvy) = springStep(targetReticle.y, targetReticle.vy, targetReticle.gy, omega, clampDt)
            targetReticle.x = nx; targetReticle.vx = nvx
            targetReticle.y = ny; targetReticle.vy = nvy

            val spd = hypot(targetReticle.vx, targetReticle.vy)
            targetReticle.still = if (spd < 14f) targetReticle.still + clampDt else 0f
            if (!targetReticle.locked && targetReticle.still > 0.45f) {
                targetReticle.locked = true
                targetReticle.tagAt = simTime
                targetReticle.scale = max(targetReticle.scale, 1.18f)
                if (simDt > 0f) focusNearestPoint(targetReticle.x, targetReticle.y, 6f * boxRadiusDp)
            } else if (targetReticle.locked && spd > 60f) {
                targetReticle.locked = false
                targetReticle.tagAt = simTime
            }
            val (ns, nspin) = springStep(targetReticle.scale, targetReticle.spin, 1f, 15f, clampDt)
            targetReticle.scale = ns
            targetReticle.spin = nspin
            targetReticle.alpha += (1f - targetReticle.alpha) * (1f - exp(-clampDt / 0.2f))
        }

        if (fieldDirty) {
            recomputeField()
            fieldDirty = false
        }
    }

    fun draw(
        scope: DrawScope,
        textMeasurer: TextMeasurer,
        hudTextStyle: TextStyle,
        config: CircuitFlashConfig
    ) {
        val pal = palette ?: return
        if (cols <= 0 || rows <= 0) return

        with(scope) {
            val strokePx = max(1f, density.roundToInt().toFloat())
            val padPx = 6f * density
            val levelScale = (0.34f + 0.03f * pal.ink) * config.brightness.coerceIn(0f, 3f)
            val glowStrength = config.glow.coerceIn(0f, 3f)
            val gridAlpha = (0.07f + 0.02f * pal.ink) * config.grid.coerceIn(0f, 4f)
            val rayAlpha = 0.42f * config.rays.coerceIn(0f, 3f)
            val rayStroke = max(1f, (0.5f * density).roundToInt().toFloat())
            val maxLabels = config.labels.coerceIn(0, 16)

            // 1. Periodic background grid lines
            if (gridAlpha > 0.005f) {
                val lineCol = pal.line.copy(alpha = gridAlpha)
                for (c in visColStart..visColEnd) {
                    if (((c + gridStepX - gridShiftX) % gridStepX) == 0) {
                        val x = originX + c * pitchX + 0.5f
                        drawLine(lineCol, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                    }
                }
                for (r in visRowStart..visRowEnd) {
                    if (((r + gridStepY - gridShiftY) % gridStepY) == 0) {
                        val y = originY + r * pitchY + 0.5f
                        drawLine(lineCol, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                    }
                }
            }

            // 2. Terrain cells + active sparks + morphing signal bars + glow halo
            val hasScan = scanRadius < 100000f
            for (r in visRowStart..visRowEnd) {
                val cy = originY + (r + 0.5f) * pitchY
                val rowOff = r * cols
                for (c in visColStart..visColEnd) {
                    val idx = rowOff + c
                    val cx = originX + (c + 0.5f) * pitchX

                    var shown = 1f
                    var front = 0f
                    if (hasScan) {
                        val d = hypot(cx - scanCx, cy - scanCy)
                        shown = smoothstep(scanRadius, scanRadius - scanBand, d)
                        val x = (d - scanRadius + scanBand * 0.6f) / (scanBand * 0.45f)
                        front = exp(-x * x)
                    }

                    val presence = fieldPresence[idx] * shown
                    val bright = fieldBright[idx]
                    val slot = sparkSlotByCell[idx]
                    var level = if (slot >= 0) evalSpark(slot).coerceIn(0f, 1f) else 0f
                    var hue = if (slot >= 0) sparkHue[slot] else 0f
                    var hot = if (slot >= 0) sparkHot[slot] else 0f

                    val boot = front * presence * 0.42f
                    if (boot > level) {
                        level = boot
                        hue = 0f
                        hot = 0f
                    }

                    val morph = smoothstep(0.05f, 0.2f, level)
                    if (presence <= 0.002f && morph <= 0.002f) continue

                    val grow = 0.4f + 0.6f * smoothstep(0f, 1f, presence)
                    val stillMix = (levelScale * presence * bright).coerceIn(0f, 1f)
                    val stillColor = lerpColor(pal.base, pal.tint, stillMix)
                    val baseSpark = lerpColor(pal.sparkA, pal.sparkB, hue)
                    val sparkColor = lerpColor(baseSpark, pal.hot, hot * smoothstep(0.5f, 1f, level))
                    val finalColor = lerpColor(stillColor, sparkColor, smoothstep(0f, 0.8f, level))

                    // Soft glow halo behind active sparks
                    if (level > 0.05f && glowStrength > 0.01f) {
                        val haloAlpha = (level * level * glowStrength * 0.22f).coerceIn(0f, 0.45f)
                        drawCircle(
                            color = baseSpark.copy(alpha = haloAlpha),
                            radius = max(pitchX, pitchY) * 0.95f,
                            center = Offset(cx, cy)
                        )
                    }

                    val halfW = cellExtX * grow * (1f - morph) + (barExtX + barWiden * hot) * morph
                    val halfH = cellExtY * grow * (1f - morph) + barExtY * morph

                    if (morph > 0.35f || config.shape == CircuitShape.Rect || config.shape == CircuitShape.Square) {
                        drawRect(
                            color = finalColor,
                            topLeft = Offset(cx - halfW, cy - halfH),
                            size = Size(halfW * 2f, halfH * 2f)
                        )
                    } else if (config.shape == CircuitShape.Dot) {
                        drawCircle(
                            color = finalColor,
                            radius = min(halfW, halfH),
                            center = Offset(cx, cy)
                        )
                    } else {
                        diamondPath.reset()
                        diamondPath.moveTo(cx, cy - halfH)
                        diamondPath.lineTo(cx + halfW, cy)
                        diamondPath.lineTo(cx, cy + halfH)
                        diamondPath.lineTo(cx - halfW, cy)
                        diamondPath.close()
                        drawPath(diamondPath, color = finalColor)
                    }
                }
            }

            // 3. Filled tracking point backing boxes
            occupiedCount = 0
            for (i in points.indices) {
                val pt = points[i]
                if (pt.alpha < 0.01f || !pt.filled) continue
                val boxSize = (boxRadiusDp * pt.scale * (1f + pt.focus) * density).roundToInt().toFloat()
                val left = (pt.x * density - boxSize / 2f).roundToInt().toFloat()
                val top = (pt.y * density - boxSize / 2f).roundToInt().toFloat()
                drawRect(
                    color = pal.base.copy(alpha = (0.62f * pt.alpha * (1f - pt.focus)).coerceIn(0f, 1f)),
                    topLeft = Offset(left, top),
                    size = Size(boxSize, boxSize)
                )
            }

            // 4. Gradient rays from target reticle to active points
            val tgtW = (5f * cellSizeDp * density * targetReticle.scale).roundToInt().toFloat()
            val tgtH = (3.2f * cellSizeDp * density * targetReticle.scale).roundToInt().toFloat()
            val tgtCx = targetReticle.x * density
            val tgtCy = targetReticle.y * density
            if (rayAlpha > 0.01f && targetReticle.alpha > 0.01f) {
                for (i in points.indices) {
                    val pt = points[i]
                    if (pt.alpha <= 0.01f) continue
                    val boxSize = (boxRadiusDp * pt.scale * (1f + pt.focus) * density).roundToInt().toFloat()
                    val ptCx = pt.x * density
                    val ptCy = pt.y * density
                    val dx = ptCx - tgtCx
                    val dy = ptCy - tgtCy
                    val adx = abs(dx)
                    val ady = abs(dy)
                    if (adx + ady < 1f) continue
                    val startT = min(
                        if (adx > 1e-5f) tgtW / 2f / adx else Float.POSITIVE_INFINITY,
                        if (ady > 1e-5f) tgtH / 2f / ady else Float.POSITIVE_INFINITY
                    )
                    val endT = 1f - boxSize / 2f / max(adx, ady)
                    if (endT - startT <= 0.02f) continue
                    val sx = tgtCx + dx * startT
                    val sy = tgtCy + dy * startT
                    val ex = tgtCx + dx * endT
                    val ey = tgtCy + dy * endT
                    val a = (rayAlpha * pt.alpha * targetReticle.alpha).coerceIn(0f, 1f)
                    drawLine(
                        brush = Brush.linearGradient(
                            colors = listOf(pal.line.copy(alpha = 0.3f * a), pal.line.copy(alpha = a)),
                            start = Offset(sx, sy),
                            end = Offset(ex, ey)
                        ),
                        start = Offset(sx, sy),
                        end = Offset(ex, ey),
                        strokeWidth = rayStroke
                    )
                }
            }

            // 5. Sector region boxes
            val bothRegions = regions[0].alpha > 0.01f && regions[1].alpha > 0.01f
            if (config.regions) {
                for (g in 0 until 2) {
                    val reg = regions[g]
                    if (reg.alpha < 0.01f) continue
                    val l = (reg.l * density).roundToInt().toFloat()
                    val t = (reg.t * density).roundToInt().toFloat()
                    val r = (reg.r * density).roundToInt().toFloat()
                    val b = (reg.b * density).roundToInt().toFloat()
                    if (r - l <= strokePx || b - t <= strokePx) continue
                    drawRect(
                        color = pal.line.copy(alpha = (0.38f * reg.alpha).coerceIn(0f, 1f)),
                        topLeft = Offset(l + strokePx / 2f, t + strokePx / 2f),
                        size = Size(r - l - strokePx, b - t - strokePx),
                        style = Stroke(width = strokePx)
                    )
                }
            }

            // 6. Tracking point boxes
            for (i in points.indices) {
                val pt = points[i]
                if (pt.alpha < 0.01f) continue
                val boxSize = (boxRadiusDp * pt.scale * (1f + pt.focus) * density).roundToInt().toFloat()
                val left = (pt.x * density - boxSize / 2f).roundToInt().toFloat()
                val top = (pt.y * density - boxSize / 2f).roundToInt().toFloat()
                val boxColor = if (pt.focus > 0.5f) pal.focus else pal.mark
                val a = ((0.82f + 0.18f * pt.focus) * pt.alpha).coerceIn(0f, 1f)
                val boxCorner = CornerRadius(2.5f * density, 2.5f * density)
                drawRoundRect(
                    color = boxColor.copy(alpha = a),
                    topLeft = Offset(left + strokePx / 2f, top + strokePx / 2f),
                    size = Size(max(1f, boxSize - strokePx), max(1f, boxSize - strokePx)),
                    cornerRadius = boxCorner,
                    style = Stroke(width = strokePx)
                )
                recordOccupied(left - strokePx, top - strokePx, left + boxSize + strokePx, top + boxSize + strokePx)
            }

            // 7. Sector label pills
            if (config.regions && maxLabels > 0) {
                for (g in 0 until 2) {
                    val reg = regions[g]
                    if (reg.alpha < 0.01f) continue
                    val mid = (reg.l + reg.r) / 2f
                    val otherMid = (regions[1 - g].l + regions[1 - g].r) / 2f
                    val tag = if (!bothRegions) {
                        if (mid < widthDp / 2f) "SECTOR L" else "SECTOR R"
                    } else {
                        if (mid <= otherMid) "SECTOR L" else "SECTOR R"
                    }
                    val pillH = measurePillHeight(textMeasurer, hudTextStyle)
                    val x = (reg.l * density).roundToInt().toFloat()
                    val y = (reg.t * density).roundToInt().toFloat() - pillH - (4f * density).roundToInt()
                    val (pw, ph) = drawHudPill(
                        textMeasurer = textMeasurer,
                        style = hudTextStyle,
                        text = tag,
                        x = x,
                        y = y,
                        sinceSec = simTime + 10f,
                        alpha = reg.alpha,
                        pal = pal,
                        strokePx = strokePx
                    )
                    recordOccupied(x, y, x + pw, y + ph)
                }
            }

            // 8. Target reticle + TARGET / LOCK pill
            if (config.showTarget && targetReticle.alpha > 0.01f) {
                val left = (tgtCx - tgtW / 2f).roundToInt().toFloat()
                val top = (tgtCy - tgtH / 2f).roundToInt().toFloat()
                val aimCol = pal.aim.copy(alpha = (0.82f * targetReticle.alpha).coerceIn(0f, 1f))
                val aimCorner = CornerRadius(2.5f * density, 2.5f * density)
                drawRoundRect(
                    color = aimCol,
                    topLeft = Offset(left + strokePx / 2f, top + strokePx / 2f),
                    size = Size(tgtW - strokePx, tgtH - strokePx),
                    cornerRadius = aimCorner,
                    style = Stroke(width = strokePx)
                )
                val tickLen = (0.24f * tgtH).roundToInt().toFloat()
                val tickY = top + (tgtH / 2f).roundToInt().toFloat()
                drawLine(aimCol, Offset(left - tickLen, tickY), Offset(left, tickY), strokeWidth = strokePx)
                drawLine(aimCol, Offset(left + tgtW, tickY), Offset(left + tgtW + tickLen, tickY), strokeWidth = strokePx)
                recordOccupied(left - tickLen, top, left + tgtW + tickLen, top + tgtH)

                if (maxLabels > 0) {
                    val tag = if (targetReticle.locked) "LOCK" else "TARGET"
                    val measured = textMeasurer.measure(tag, hudTextStyle)
                    val hPad = (measured.size.height * 0.55f).roundToInt().toFloat()
                    val pillW = measured.size.width + 2f * hPad
                    val pillH = (measured.size.height * 1.45f).roundToInt().toFloat()
                    var pillX = left + tgtW + 9f * density
                    if (pillX + pillW > size.width - padPx) {
                        pillX = left - 9f * density - pillW
                    }
                    val pillY = max(padPx, top - 0.75f * pillH)
                    val (pw, ph) = drawHudPill(
                        textMeasurer = textMeasurer,
                        style = hudTextStyle,
                        text = tag,
                        x = pillX,
                        y = pillY,
                        sinceSec = simTime - targetReticle.tagAt,
                        alpha = targetReticle.alpha,
                        pal = pal,
                        strokePx = strokePx
                    )
                    recordOccupied(pillX, pillY, pillX + pw, pillY + ph)
                }
            }

            // 9. Top-left TRACKING N POINTS pill
            if (config.status) {
                var activeCount = 0
                for (i in points.indices) {
                    val pt = points[i]
                    if (pt.mode == 1 && pt.alpha > 0.5f) activeCount++
                }
                val marginPx = max(12f, 0.028f * min(widthDp, heightDp)) * density
                val (pw, ph) = drawHudPill(
                    textMeasurer = textMeasurer,
                    style = hudTextStyle,
                    text = "TRACKING $activeCount POINTS",
                    x = marginPx,
                    y = marginPx,
                    sinceSec = 10f,
                    alpha = 1f,
                    pal = pal,
                    strokePx = strokePx
                )
                recordOccupied(marginPx, marginPx, marginPx + pw, marginPx + ph)
                statusRightDp = (marginPx + pw) / density
                statusBottomDp = (marginPx + ph) / density
            } else {
                statusRightDp = 0f
                statusBottomDp = 0f
            }

            // 10. Coordinate labels (`X 000 Y 000`) with 4-corner collision avoidance
            if (maxLabels > 0) {
                val gapX = 5f * density
                val gapY = 6f * density
                for (i in points.indices) {
                    val pt = points[i]
                    if (!pt.labelled || pt.alpha < 0.01f) continue
                    val fullText = "X ${pad3(pt.x)} Y ${pad3(pt.y)}"
                    val revealed = floor((simTime - pt.labelAt) / 0.026f).toInt().coerceIn(0, fullText.length)
                    if (revealed <= 0) continue

                    val fadeOut = if (pt.labelOut >= 0f) {
                        1f - ((simTime - pt.labelOut) / 0.2f).coerceIn(0f, 1f)
                    } else 1f

                    val boxSize = (boxRadiusDp * pt.scale * (1f + pt.focus) * density).roundToInt().toFloat()
                    val bLeft = (pt.x * density - boxSize / 2f).roundToInt().toFloat()
                    val bTop = (pt.y * density - boxSize / 2f).roundToInt().toFloat()

                    val measured = textMeasurer.measure(fullText, hudTextStyle)
                    val tw = measured.size.width.toFloat()
                    val th = measured.size.height.toFloat()

                    var chosenCorner = -1
                    var drawX = 0f
                    var drawY = 0f
                    for (step in 0 until 4) {
                        val corner = (pt.corner + step) % 4
                        val cx = if (corner == 0 || corner == 1) bLeft + boxSize + gapX else bLeft - gapX - tw
                        val cy = if (corner == 0 || corner == 2) bTop - gapY - th * 0.5f else bTop + boxSize + gapY - th * 0.5f
                        if (isFreeRect(cx - 2f, cy, cx + tw + 2f, cy + th, padPx)) {
                            chosenCorner = corner
                            drawX = cx
                            drawY = cy
                            break
                        }
                    }
                    if (chosenCorner < 0) continue
                    pt.corner = chosenCorner
                    recordOccupied(drawX - 2f, drawY, drawX + tw + 2f, drawY + th)

                    val visibleText = if (revealed < fullText.length) {
                        fullText.substring(0, revealed)
                    } else fullText
                    drawText(
                        textMeasurer = textMeasurer,
                        text = visibleText,
                        topLeft = Offset(drawX.roundToInt().toFloat(), drawY.roundToInt().toFloat()),
                        style = hudTextStyle.copy(
                            color = pal.line.copy(alpha = (0.86f * pt.alpha * fadeOut).coerceIn(0f, 1f))
                        )
                    )
                }
            }
        }
    }

    private fun measurePillHeight(textMeasurer: TextMeasurer, style: TextStyle): Float {
        val m = textMeasurer.measure("0", style)
        return (m.size.height * 1.45f).roundToInt().toFloat()
    }

    private fun DrawScope.drawHudPill(
        textMeasurer: TextMeasurer,
        style: TextStyle,
        text: String,
        x: Float,
        y: Float,
        sinceSec: Float,
        alpha: Float,
        pal: Palette,
        strokePx: Float
    ): Pair<Float, Float> {
        val fullLayout = textMeasurer.measure(text, style)
        val hPad = (fullLayout.size.height * 0.52f).roundToInt().toFloat()
        val pillW = (fullLayout.size.width + 2f * hPad).roundToInt().toFloat()
        val pillH = (fullLayout.size.height * 1.45f).roundToInt().toFloat()
        val rx = x.roundToInt().toFloat()
        val ry = y.roundToInt().toFloat()
        val pillCorner = CornerRadius(4f * density, 4f * density)

        drawRoundRect(
            color = pal.base.copy(alpha = (0.82f * alpha).coerceIn(0f, 1f)),
            topLeft = Offset(rx, ry),
            size = Size(pillW, pillH),
            cornerRadius = pillCorner
        )
        drawRoundRect(
            color = pal.line.copy(alpha = (0.50f * alpha).coerceIn(0f, 1f)),
            topLeft = Offset(rx + strokePx / 2f, ry + strokePx / 2f),
            size = Size(max(1f, pillW - strokePx), max(1f, pillH - strokePx)),
            cornerRadius = pillCorner,
            style = Stroke(width = strokePx)
        )

        val revealed = floor(sinceSec / 0.026f).toInt().coerceIn(0, text.length)
        if (revealed > 0) {
            val sub = if (revealed < text.length) text.substring(0, revealed) else text
            val ty = ry + (pillH - fullLayout.size.height) / 2f
            drawText(
                textMeasurer = textMeasurer,
                text = sub,
                topLeft = Offset(rx + hPad, ty),
                style = style.copy(color = pal.line.copy(alpha = (0.92f * alpha).coerceIn(0f, 1f)))
            )
        }
        return pillW to pillH
    }

    private fun recordOccupied(l: Float, t: Float, r: Float, b: Float) {
        if (occupiedCount >= MAX_OCCUPIED) return
        val base = occupiedCount * 4
        occupiedRects[base] = l
        occupiedRects[base + 1] = t
        occupiedRects[base + 2] = r
        occupiedRects[base + 3] = b
        occupiedCount++
    }

    private fun isFreeRect(l: Float, t: Float, r: Float, b: Float, padPx: Float): Boolean {
        if (l < padPx || t < padPx || r > widthPx - padPx || b > heightPx - padPx) return false
        for (i in 0 until occupiedCount) {
            val base = i * 4
            if (l < occupiedRects[base + 2] &&
                r > occupiedRects[base] &&
                t < occupiedRects[base + 3] &&
                b > occupiedRects[base + 1]
            ) {
                return false
            }
        }
        return true
    }

    private fun recomputeField() {
        val pXCss = pitchX / density
        val pYCss = pitchY / density
        val oXCss = originX / density
        val oYCss = originY / density
        for (r in visRowStart..visRowEnd) {
            val qy = (oYCss + (r + 0.5f) * pYCss) * freq
            val rowOff = r * cols
            for (c in visColStart..visColEnd) {
                val qx = (oXCss + (c + 0.5f) * pXCss) * freq
                val f = terrain(qx, qy, driftTime, seedBits)
                val fine = wave(qx * 5.3f + 31.7f, qy * 5.3f - driftTime * 0.05f, seedBits) * 0.5f + 0.5f
                val densityVal = smoothstep(threshold - 0.08f, threshold + 0.14f, f) * (0.8f + 0.2f * fine) * 1.12f
                val pick = speck(c, r, seedBits + 101u)
                val presence = smoothstep(pick - 0.06f, pick + 0.06f, densityVal)
                val heat = smoothstep(threshold, threshold + 0.35f, f)
                val bright = (0.45f + 0.55f * heat) *
                    (0.55f + 0.8f * speck(c, r, seedBits + 202u)) *
                    (0.76f + 0.48f * fine)
                val idx = rowOff + c
                fieldPresence[idx] = presence
                fieldBright[idx] = bright.coerceIn(0f, 1.8f)
            }
        }
    }

    private fun sampleTerrainValue(col: Int, row: Int): Float {
        val c = col.coerceIn(0, max(0, cols - 1))
        val r = row.coerceIn(0, max(0, rows - 1))
        val qx = (originX / density + (c + 0.5f) * (pitchX / density)) * freq
        val qy = (originY / density + (r + 0.5f) * (pitchY / density)) * freq
        val f = terrain(qx, qy, driftTime, seedBits)
        val fine = wave(qx * 5.3f + 31.7f, qy * 5.3f - driftTime * 0.05f, seedBits) * 0.5f + 0.5f
        val densityVal = smoothstep(threshold - 0.08f, threshold + 0.14f, f) * (0.8f + 0.2f * fine) * 1.12f
        val pick = speck(c, r, seedBits + 101u)
        return smoothstep(pick - 0.06f, pick + 0.06f, densityVal)
    }

    private fun sampleTerrainHeat(col: Int, row: Int): Float {
        val qx = (originX / density + (col + 0.5f) * (pitchX / density)) * freq
        val qy = (originY / density + (row + 0.5f) * (pitchY / density)) * freq
        val f = terrain(qx, qy, driftTime, seedBits)
        return smoothstep(threshold, threshold + 0.35f, f)
    }

    private fun clearSparks() {
        for (i in 0 until activeSparkCount) {
            val cell = sparkCells[i]
            if (cell in sparkSlotByCell.indices) sparkSlotByCell[cell] = -1
        }
        activeSparkCount = 0
        for (i in tracePool.indices) tracePool[i].active = false
    }

    private fun evalSpark(slot: Int): Float {
        val dt = simTime - sparkStart[slot]
        if (dt < 0.045f) {
            return sparkBase[slot] + (sparkPeak[slot] - sparkBase[slot]) * quintic(dt / 0.045f)
        }
        val a = (dt - 0.045f) / sparkDecay[slot]
        return if (a >= 1f) -1f else sparkPeak[slot] * ((exp(-3.2f * a) - EXP_NEG_32) / (1f - EXP_NEG_32))
    }

    private fun igniteSpark(cell: Int, peak: Float, hue: Float, hot: Float, decay: Float) {
        if (cell < 0 || cell >= sparkSlotByCell.size) return
        var slot = sparkSlotByCell[cell]
        if (slot < 0) {
            if (activeSparkCount >= MAX_SPARKS) return
            slot = activeSparkCount
            activeSparkCount++
            sparkSlotByCell[cell] = slot
            sparkCells[slot] = cell
            sparkBase[slot] = 0f
        } else {
            sparkBase[slot] = max(0f, evalSpark(slot))
        }
        sparkStart[slot] = simTime
        sparkPeak[slot] = max(peak, sparkBase[slot])
        sparkHue[slot] = hue
        sparkHot[slot] = hot
        sparkDecay[slot] = decay
    }

    private fun pickSparkCell(minVal: Float): Int {
        if (visColEnd < visColStart || visRowEnd < visRowStart) return -1
        for (attempt in 0 until 10) {
            val c = visColStart + (nextRand() * (visColEnd - visColStart + 1)).toInt().coerceAtMost(visColEnd - visColStart)
            val r = visRowStart + (nextRand() * (visRowEnd - visRowStart + 1)).toInt().coerceAtMost(visRowEnd - visRowStart)
            val cell = r * cols + c
            if (!isInsideScan(cell)) continue
            val tv = sampleTerrainValue(c, r)
            val th = sampleTerrainHeat(c, r)
            if (tv > minVal && nextRand() < 0.35f + 0.65f * th) return cell
        }
        return -1
    }

    private fun spawnTwinkle() {
        val cell = pickSparkCell(0.3f)
        if (cell < 0) return
        var c = cell % cols
        var r = cell / cols
        val pick = nextRand()
        val len = if (pick < 0.42f) 1 else if (pick < 0.84f) 2 else 3
        val vertical = nextRand() < 0.18f
        val dir = if (nextRand() < 0.5f) -1 else 1
        val run = acquireTraceRun() ?: return
        run.cells[0] = cell
        var count = 1
        for (i in 1 until len) {
            if (vertical) r += dir else c += dir
            if (c < visColStart || c > visColEnd || r < visRowStart || r > visRowEnd) break
            run.cells[count++] = r * cols + c
        }
        populateTraceRun(run, count, hotChance = 0.1f, hueChance = 0.06f, rate = 140f, decay = 0.32f + 0.3f * nextRand(), minPeak = 0.5f)
    }

    private fun spawnSignalTrace(
        startCell: Int,
        dir: Int,
        lengthScale: Float,
        forced: Boolean,
        config: CircuitFlashConfig
    ) {
        val start = if (startCell >= 0) startCell else pickSparkCell(0.5f)
        if (start < 0) return
        val len = (config.traceLength.coerceIn(1, 40) * lengthScale * (0.55f + 0.9f * nextRand())).roundToInt().coerceIn(2, 64)
        val stepDir = if (dir != 0) dir else if (nextRand() < 0.5f) -1 else 1
        var c = start % cols
        var r = start / cols
        var justStepped = true
        val run = acquireTraceRun() ?: return
        run.cells[0] = start
        var count = 1
        for (i in 1 until len) {
            if (!justStepped && nextRand() < 0.16f) {
                r += if (nextRand() < 0.5f) -1 else 1
                if (r < visRowStart || r > visRowEnd) break
                justStepped = true
            } else {
                c += stepDir
                justStepped = false
            }
            if (c < visColStart || c > visColEnd) break
            val next = r * cols + c
            if (!forced && (!isInsideScan(next) || sampleTerrainValue(c, r) < 0.15f)) break
            run.cells[count++] = next
        }
        if (count >= 2 || forced) {
            populateTraceRun(
                run = run,
                count = count,
                hotChance = if (forced) 0.3f else 0.15f,
                hueChance = if (forced) 0.35f else 0.12f,
                rate = 46f * (0.8f + 0.4f * nextRand()),
                decay = 0.75f,
                minPeak = 0.55f
            )
        } else {
            run.active = false
        }
    }

    private fun acquireTraceRun(): TraceRun? {
        for (i in tracePool.indices) {
            if (!tracePool[i].active) return tracePool[i]
        }
        return null
    }

    private fun populateTraceRun(
        run: TraceRun,
        count: Int,
        hotChance: Float,
        hueChance: Float,
        rate: Float,
        decay: Float,
        minPeak: Float
    ) {
        if (count <= 0) {
            run.active = false
            return
        }
        for (i in 0 until count) {
            val isHot = nextRand() < hotChance
            run.peaks[i] = if (isHot) 1f else minPeak + nextRand() * (1f - minPeak)
            run.hues[i] = if (nextRand() < hueChance) 1f else 0f
            run.hots[i] = if (isHot) 1f else 0f
        }
        run.count = count
        run.start = simTime
        run.rate = rate
        run.decay = decay
        run.head = 0
        run.active = true
    }

    private fun spawnPoint(pt: TrackPoint, config: CircuitFlashConfig): Boolean {
        val groupRoll = nextRand()
        val group = if (config.regions) {
            if (groupRoll < 0.32f) 0 else if (groupRoll < 0.64f) 1 else -1
        } else -1
        val spread = 0.085f * min(widthDp, heightDp)
        val margin = max(boxRadiusDp, 0.03f * min(widthDp, heightDp))
        val minDistSq = (2.3f * boxRadiusDp).pow(2f)

        for (attempt in 0 until 14) {
            val px: Float
            val py: Float
            if (group >= 0) {
                val ang = nextRand() * TWO_PI
                val rad = spread * sqrt(-2f * ln(1f - 0.98f * nextRand())) * 0.75f
                px = sectorCenterX(group) + cos(ang) * rad
                py = sectorCenterY(group) + sin(ang) * rad
            } else {
                px = margin + nextRand() * max(1f, widthDp - 2f * margin)
                py = margin + nextRand() * max(1f, heightDp - 2f * margin)
            }
            if (px < margin || px > widthDp - margin || py < margin || py > heightDp - margin) continue

            val c = dpToCol(px)
            val r = dpToRow(py)
            val cell = r * cols + c
            val cxDp = (originX + (c + 0.5f) * pitchX) / density
            val cyDp = (originY + (r + 0.5f) * pitchY) / density

            if (introActive) {
                val dist = hypot(cxDp * density - scanCx, cyDp * density - scanCy)
                if (dist > scanRadius - scanBand || dist < scanRadius - 3.2f * scanBand) continue
            }
            if (sampleTerrainValue(c, r) < 0.55f || inStatusZone(cxDp, cyDp)) continue
            if (abs(cxDp - targetReticle.x) < 4f * boxRadiusDp && abs(cyDp - targetReticle.y) < 3f * boxRadiusDp) continue

            var tooClose = false
            for (i in points.indices) {
                val other = points[i]
                if (other !== pt && other.mode == 1) {
                    val dx = other.x - cxDp
                    val dy = other.y - cyDp
                    if (dx * dx + dy * dy < minDistSq) {
                        tooClose = true
                        break
                    }
                }
            }
            if (tooClose) continue

            pt.mode = 1
            pt.x = cxDp
            pt.y = cyDp
            pt.vx = 0f
            pt.vy = 0f
            pt.life = 8f + 12f * nextRand()
            pt.check = 0.3f
            pt.alpha = 0f
            pt.scale = 2f
            pt.spin = 0f
            pt.focus = 0f
            pt.focusGoal = 0f
            pt.filled = nextRand() < 0.38f
            pt.group = group
            val maxLabels = config.labels.coerceIn(0, 16)
            var activeLabels = 0
            for (i in points.indices) {
                if (points[i].labelled && points[i].labelOut < 0f) activeLabels++
            }
            pt.labelled = activeLabels < maxLabels
            pt.labelAt = simTime + 0.16f
            pt.labelOut = -1f
            igniteSpark(cell, peak = 0.95f, hue = 0f, hot = 0.5f, decay = 0.5f)
            return true
        }
        return false
    }

    private fun fadeOutPoint(pt: TrackPoint) {
        pt.mode = 2
        pt.focusGoal = 0f
        if (pt.labelled && pt.labelOut < 0f) pt.labelOut = simTime
    }

    private fun focusPoint(pt: TrackPoint, dur: Float) {
        pt.focusGoal = 1f
        pt.focusUntil = simTime + dur
        pt.glint = simTime
    }

    private fun focusNearestPoint(xDp: Float, yDp: Float, maxDistDp: Float) {
        var best: TrackPoint? = null
        var bestDist = maxDistDp
        for (i in points.indices) {
            val pt = points[i]
            if (pt.mode != 1 || pt.alpha < 0.8f) continue
            val d = hypot(pt.x - xDp, pt.y - yDp)
            if (d < bestDist) {
                bestDist = d
                best = pt
            }
        }
        best?.let { focusPoint(it, 1.6f + 0.6f * nextRand()) }
    }

    private fun glintAroundPoint(pt: TrackPoint) {
        val half = boxRadiusDp * (1f + pt.focus) / 2f - 2f
        val cMin = dpToCol(pt.x - half)
        val cMax = dpToCol(pt.x + half)
        val rMin = dpToRow(pt.y - half)
        val rMax = dpToRow(pt.y + half)
        for (r in rMin..rMax) {
            for (c in cMin..cMax) {
                val cell = r * cols + c
                val cxDp = (originX + (c + 0.5f) * pitchX) / density
                val cyDp = (originY + (r + 0.5f) * pitchY) / density
                if (abs(cxDp - pt.x) <= half && abs(cyDp - pt.y) <= half && nextRand() >= 0.18f) {
                    igniteSpark(cell, 0.8f + 0.2f * nextRand(), 1f, if (nextRand() < 0.14f) 1f else 0f, 0.42f)
                }
            }
        }
    }

    private fun placeTargetAtConfig(config: CircuitFlashConfig) {
        val tx = config.target.x.coerceIn(0.05f, 0.95f) * widthDp
        val ty = config.target.y.coerceIn(0.05f, 0.95f) * heightDp
        targetReticle.x = tx
        targetReticle.gx = tx
        targetReticle.fromX = tx
        targetReticle.toX = tx
        targetReticle.y = ty
        targetReticle.gy = ty
        targetReticle.fromY = ty
        targetReticle.toY = ty
        targetReticle.vx = 0f
        targetReticle.vy = 0f
        targetReticle.gliding = false
        targetReticle.dwellUntil = simTime + 2.6f
        targetReticle.placed = true
    }

    private fun sectorCenterX(group: Int): Float = widthDp * if (group == 0) {
        0.24f + 0.05f * sin(0.07f * simTime + phaseZ[0])
    } else {
        0.77f + 0.05f * sin(0.06f * simTime + phaseZ[2])
    }

    private fun sectorCenterY(group: Int): Float = heightDp * if (group == 0) {
        0.66f + 0.06f * cos(0.05f * simTime + phaseZ[1])
    } else {
        0.30f + 0.06f * cos(0.08f * simTime + phaseZ[3])
    }

    private fun inStatusZone(xDp: Float, yDp: Float): Boolean =
        xDp - boxRadiusDp < statusRightDp && yDp - boxRadiusDp < statusBottomDp

    private fun isInsideScan(cell: Int): Boolean {
        if (!introActive) return true
        val cx = originX + (cell % cols + 0.5f) * pitchX
        val cy = originY + (cell / cols + 0.5f) * pitchY
        return hypot(cx - scanCx, cy - scanCy) < scanRadius - scanBand
    }

    private fun dpToCol(xDp: Float): Int =
        ((xDp * density - originX) / pitchX - 0.5f).roundToInt().coerceIn(visColStart, max(visColStart, visColEnd))

    private fun dpToRow(yDp: Float): Int =
        ((yDp * density - originY) / pitchY - 0.5f).roundToInt().coerceIn(visRowStart, max(visRowStart, visRowEnd))

    private fun scaledCellRate(base: Float, coverage: Float): Float {
        val visCells = max(1, (visColEnd - visColStart + 1) * (visRowEnd - visRowStart + 1))
        return base * coverage.coerceIn(0.05f, 1f) * 0.75f * visCells
    }

    private fun buildPalette(first: Color, second: Color, bg: Color): Palette {
        val baseLab = rgbToOklab(bg)
        val firstLch = oklabToLch(rgbToOklab(first))
        val secLch = oklabToLch(rgbToOklab(second))
        val ink = smoothstep(0.5f, 0.72f, baseLab[0])

        val darkTint = clampChroma(firstLch[0], firstLch[1], firstLch[2])
        val darkSparkA = clampChroma(max(firstLch[0], 0.80f), firstLch[1], firstLch[2])
        val darkSparkB = clampChroma(max(secLch[0], 0.78f), secLch[1], secLch[2])
        val darkHot = clampChroma(0.97f, 0.30f * min(firstLch[1], 0.12f), firstLch[2])
        val darkLine = clampChroma(0.90f, 0.012f, firstLch[2])
        val darkMark = clampChroma(0.86f, 0.55f * min(firstLch[1], 0.10f), firstLch[2])
        val darkAim = clampChroma(max(firstLch[0], 0.82f), firstLch[1], firstLch[2])
        val darkFocus = clampChroma(max(secLch[0], 0.84f), secLch[1], secLch[2])

        val lightTint = clampChroma(min(firstLch[0], 0.56f), 1.05f * firstLch[1], firstLch[2])
        val lightSparkA = clampChroma(firstLch[0].coerceIn(0.46f, 0.60f), 1.25f * firstLch[1], firstLch[2])
        val lightSparkB = clampChroma(secLch[0].coerceIn(0.44f, 0.58f), 1.25f * secLch[1], secLch[2])
        val lightHot = clampChroma(0.32f, 0.85f * firstLch[1], firstLch[2])
        val lightLine = clampChroma(0.26f, 0.012f, firstLch[2])
        val lightMark = clampChroma(0.36f, 0.70f * min(firstLch[1], 0.10f), firstLch[2])
        val lightAim = clampChroma(0.48f, 1.20f * firstLch[1], firstLch[2])
        val lightFocus = clampChroma(0.50f, 1.20f * secLch[1], secLch[2])

        return Palette(
            base = bg,
            ink = ink,
            tint = oklabToColor(lerpLab(darkTint, lightTint, ink)),
            sparkA = oklabToColor(lerpLab(darkSparkA, lightSparkA, ink)),
            sparkB = oklabToColor(lerpLab(darkSparkB, lightSparkB, ink)),
            hot = oklabToColor(lerpLab(darkHot, lightHot, ink)),
            line = oklabToColor(lerpLab(darkLine, lightLine, ink)),
            mark = oklabToColor(lerpLab(darkMark, lightMark, ink)),
            aim = oklabToColor(lerpLab(darkAim, lightAim, ink)),
            focus = oklabToColor(lerpLab(darkFocus, lightFocus, ink))
        )
    }

    companion object {
        private const val MAX_SPARKS = 8192
        private const val MAX_OCCUPIED = 128
        private const val TWO_PI = (2.0 * PI).toFloat()
        private const val ANGLE_SCALE = (2.0 * PI / 16777216.0).toFloat()
        private val EXP_NEG_32 = exp(-3.2f)

        private val coverageTable: FloatArray by lazy {
            var s = 0x9e3779b1L.toUInt() * 7u
            if (s == 0u) s = 1u
            fun rand(): Float {
                s = s xor (s shl 13)
                s = s xor (s shr 17)
                s = s xor (s shl 5)
                return (s % 100000u).toFloat() / 100000f
            }
            val samples = FloatArray(4000)
            for (i in samples.indices) {
                val x = 300f * rand() + 40f
                val y = 300f * rand() + 40f
                val t = 200f * rand()
                samples[i] = terrain(x, y, t, 0u)
            }
            samples.sort()
            FloatArray(101) { i ->
                val idx = ((i / 100f) * 3999f).roundToInt().coerceIn(0, 3999)
                samples[idx]
            }
        }

        private fun lookupCoverageThreshold(coverage: Float): Float {
            val pos = 100f * (1f - coverage).coerceIn(0f, 1f)
            val idx = floor(pos).toInt().coerceAtMost(99)
            return coverageTable[idx] + (coverageTable[idx + 1] - coverageTable[idx]) * (pos - idx)
        }

        private fun snapParity(target: Float, pitch: Float): Float {
            val p = pitch.toInt()
            val parity = p % 2
            val snapped = 2 * ((target - parity) / 2f).roundToInt() + parity
            return max(if (parity != 0) parity else 2, snapped).toFloat()
        }

        private fun pad3(v: Float): String {
            val n = max(0, v.roundToInt())
            return when {
                n < 10 -> "00$n"
                n < 100 -> "0$n"
                else -> n.toString()
            }
        }

        private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
            val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        private fun quintic(x: Float): Float {
            val t = x.coerceIn(0f, 1f)
            return t * t * t * (t * (6f * t - 15f) + 10f)
        }

        private fun springStep(pos: Float, vel: Float, target: Float, omega: Float, dt: Float): Pair<Float, Float> {
            val d = pos - target
            val n = vel + omega * d
            val e = exp(-omega * dt)
            return (target + (d + n * dt) * e) to ((vel - omega * n * dt) * e)
        }

        private fun scramble(v: UInt): UInt {
            var x = v
            x = x xor (x shr 16)
            x *= 0x7feb352du
            x = x xor (x shr 15)
            x *= 0x846ca68bu
            x = x xor (x shr 16)
            return x
        }

        private fun slopeDot(cx: UInt, cy: UInt, seed: UInt, dx: Float, dy: Float): Float {
            val h = scramble((cx * 0x9e3779b1u) xor scramble(cy xor seed))
            val ang = (h shr 8).toFloat() * ANGLE_SCALE
            return cos(ang) * dx + sin(ang) * dy
        }

        private fun wave(px: Float, py: Float, seed: UInt): Float {
            val ix = floor(px).toInt()
            val iy = floor(py).toInt()
            val fx = px - ix
            val fy = py - iy
            val ux = fx * fx * fx * (fx * (fx * 6f - 15f) + 10f)
            val uy = fy * fy * fy * (fy * (fy * 6f - 15f) + 10f)
            val cx = (ix + 32768).toUInt()
            val cy = (iy + 32768).toUInt()
            val a = slopeDot(cx, cy, seed, fx, fy)
            val b = slopeDot(cx + 1u, cy, seed, fx - 1f, fy)
            val d = slopeDot(cx, cy + 1u, seed, fx, fy - 1f)
            val e = slopeDot(cx + 1u, cy + 1u, seed, fx - 1f, fy - 1f)
            val m = a + (b - a) * ux
            return (m + (d + (e - d) * ux - m) * uy) * 1.4142135f
        }

        private fun terrain(qx: Float, qy: Float, t: Float, seed: UInt): Float {
            val wx = qx + 0.7f * wave(qx * 0.6f + 0.031f * t, qy * 0.6f + 4.7f, seed)
            val wy = qy + 0.7f * wave(qx * 0.6f + 9.2f, qy * 0.6f - 0.027f * t, seed)
            return 0.6f * wave(wx + 0.045f * t, wy - 0.018f * t, seed) +
                0.28f * wave(wx * 2.07f + 13.1f - 0.07f * t, wy * 2.07f + 0.05f * t, seed) +
                0.12f * wave(wx * 4.23f + 0.11f * t, wy * 4.23f + 27.3f + 0.09f * t, seed)
        }

        private fun speck(col: Int, row: Int, lane: UInt): Float {
            val h = scramble((col.toUInt() * 0x85ebca6bu) xor scramble((row.toUInt() * 0xc2b2ae35u) xor lane))
            return (h shr 8).toFloat() / 16777216f
        }

        private fun lerpColor(a: Color, b: Color, t: Float): Color {
            val k = t.coerceIn(0f, 1f)
            return Color(
                red = a.red + (b.red - a.red) * k,
                green = a.green + (b.green - a.green) * k,
                blue = a.blue + (b.blue - a.blue) * k,
                alpha = a.alpha + (b.alpha - a.alpha) * k
            )
        }

        private fun srgbToLinear(c: Float): Float =
            if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)

        private fun linearToSrgb(c: Float): Float {
            val v = c.coerceIn(0f, 1f)
            return if (v <= 0.0031308f) 12.92f * v else 1.055f * v.pow(1f / 2.4f) - 0.055f
        }

        private fun rgbToOklab(c: Color): FloatArray {
            val r = srgbToLinear(c.red)
            val g = srgbToLinear(c.green)
            val b = srgbToLinear(c.blue)
            val l = (0.41222147f * r + 0.53633255f * g + 0.05144599f * b).pow(1f / 3f)
            val m = (0.21190350f * r + 0.68069955f * g + 0.10739696f * b).pow(1f / 3f)
            val s = (0.08830246f * r + 0.28171884f * g + 0.62997870f * b).pow(1f / 3f)
            return floatArrayOf(
                0.21045426f * l + 0.79361780f * m - 0.00407205f * s,
                1.97799850f * l - 2.42859220f * m + 0.45059371f * s,
                0.02590404f * l + 0.78277177f * m - 0.80867577f * s
            )
        }

        private fun oklabToLinearRgb(lab: FloatArray): FloatArray {
            val l0 = lab[0] + 0.39633778f * lab[1] + 0.21580376f * lab[2]
            val m0 = lab[0] - 0.10556135f * lab[1] - 0.06385417f * lab[2]
            val s0 = lab[0] - 0.08948418f * lab[1] - 1.29148555f * lab[2]
            val l = l0 * l0 * l0
            val m = m0 * m0 * m0
            val s = s0 * s0 * s0
            return floatArrayOf(
                4.07674166f * l - 3.30771159f * m + 0.23096993f * s,
                -1.26843800f * l + 2.60975740f * m - 0.34131940f * s,
                -0.00419609f * l - 0.70341861f * m + 1.70761470f * s
            )
        }

        private fun oklabToLch(lab: FloatArray): FloatArray =
            floatArrayOf(lab[0], hypot(lab[1], lab[2]), (180.0 * atan2(lab[2].toDouble(), lab[1].toDouble()) / PI).toFloat())

        private fun lchToOklab(l: Float, c: Float, hDeg: Float): FloatArray {
            val rad = hDeg * PI.toFloat() / 180f
            return floatArrayOf(l, c * cos(rad), c * sin(rad))
        }

        private fun inGamut(lab: FloatArray): Boolean {
            val rgb = oklabToLinearRgb(lab)
            return min(rgb[0], min(rgb[1], rgb[2])) > -5e-4f && max(rgb[0], max(rgb[1], rgb[2])) < 1.0005f
        }

        private fun clampChroma(l: Float, c: Float, hDeg: Float): FloatArray {
            val cl = l.coerceIn(0f, 1f)
            var lo = 0f
            var hi = max(0f, c)
            val direct = lchToOklab(cl, hi, hDeg)
            if (inGamut(direct)) return direct
            repeat(16) {
                val mid = (lo + hi) * 0.5f
                if (inGamut(lchToOklab(cl, mid, hDeg))) lo = mid else hi = mid
            }
            return lchToOklab(cl, lo, hDeg)
        }

        private fun lerpLab(a: FloatArray, b: FloatArray, t: Float): FloatArray =
            floatArrayOf(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t)

        private fun oklabToColor(lab: FloatArray): Color {
            val rgb = oklabToLinearRgb(lab)
            return Color(
                red = linearToSrgb(rgb[0]),
                green = linearToSrgb(rgb[1]),
                blue = linearToSrgb(rgb[2]),
                alpha = 1f
            )
        }
    }
}
