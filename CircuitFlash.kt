package com.example.circuitflash

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.isActive
import kotlin.math.*

enum class CircuitShape { Rect, Square, Dot, Diamond }
enum class CircuitPreset { Signal, Thermal, Sonar, Circuit, Mono }

data class CircuitFlashConfig(
    val colors: List<Color> = listOf(Color(0xFF96E4CB), Color(0xFF88E7EA)),
    val backgroundColor: Color = Color(0xFF0A0A0A),
    val shape: CircuitShape = CircuitShape.Rect,
    val cellSize: Float = 9f,
    val cellAspect: Float = 1.33f,
    val coverage: Float = .66f,
    val scale: Float = 1f,
    val drift: Float = 1f,
    val brightness: Float = 1f,
    val twinkle: Float = 1f,
    val signals: Float = 1f,
    val traceLength: Int = 7,
    val points: Int = 24,
    val labels: Int = 6,
    val rays: Float = 1f,
    val target: Offset = Offset(.62f, .44f),
    val focus: Float = 1f,
    val regions: Boolean = true,
    val status: Boolean = true,
    val grid: Float = 1f,
    val glow: Float = 1f,
    val grain: Float = 0f,
    val speed: Float = 1f,
    val seed: Int = 0,
    val interactive: Boolean = true,
    val intro: Boolean = true,
    val paused: Boolean = false
) {
    companion object {
        fun preset(preset: CircuitPreset): CircuitFlashConfig = when (preset) {
            CircuitPreset.Signal -> CircuitFlashConfig()
            CircuitPreset.Thermal -> CircuitFlashConfig(
                colors = listOf(Color(0xFFFFC56E), Color(0xFFFF8F4D)),
                shape = CircuitShape.Square, cellSize = 8f, cellAspect = 1f,
                coverage = .62f, scale = 1.3f, twinkle = 1.3f, signals = .6f,
                traceLength = 5, points = 18, labels = 5, target = Offset(.58f, .5f)
            )
            CircuitPreset.Sonar -> CircuitFlashConfig(
                colors = listOf(Color(0xFF9CC4FF), Color(0xFF6E8BFF)),
                shape = CircuitShape.Dot, cellSize = 10f, cellAspect = 1f,
                coverage = .74f, scale = 1.6f, twinkle = .8f, signals = 1.2f,
                traceLength = 8, points = 30, labels = 4, regions = false,
                target = Offset(.5f, .5f)
            )
            CircuitPreset.Circuit -> CircuitFlashConfig(
                colors = listOf(Color(0xFFB19EEF), Color(0xFF8B5CF6)),
                shape = CircuitShape.Rect, cellSize = 12f, cellAspect = 1.7f,
                coverage = .56f, scale = .8f, twinkle = .7f, signals = 2f,
                traceLength = 12, points = 16, labels = 6, target = Offset(.68f, .4f)
            )
            CircuitPreset.Mono -> CircuitFlashConfig(
                colors = listOf(Color(0xFFE5E5E5), Color(0xFFA3A3A3)),
                shape = CircuitShape.Rect, cellSize = 7f, cellAspect = 1.25f,
                coverage = .8f, scale = 1.2f, twinkle = 1.2f, signals = 1f,
                traceLength = 7, points = 32, labels = 8, target = Offset(.6f, .46f)
            )
        }
    }
}

@Stable
class CircuitFlashState internal constructor() {
    internal var time by mutableFloatStateOf(0f)
    internal var flashPoint by mutableStateOf<Offset?>(null)
    internal var replayKey by mutableIntStateOf(0)
    fun replay() { replayKey++; time = 0f }
    fun flash(x: Float = .5f, y: Float = .5f) { flashPoint = Offset(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f)) }
}

@Composable
fun rememberCircuitFlashState(): CircuitFlashState = remember { CircuitFlashState() }

@Composable
fun CircuitFlash(
    modifier: Modifier = Modifier,
    preset: CircuitPreset = CircuitPreset.Signal,
    config: CircuitFlashConfig = CircuitFlashConfig.preset(preset),
    state: CircuitFlashState = rememberCircuitFlashState()
) {
    var pointer by remember { mutableStateOf<Offset?>(null) }
    LaunchedEffect(config.paused, config.speed) {
        var last = 0L
        while (isActive) {
            withFrameNanos { now ->
                if (last != 0L && !config.paused) {
                    state.time += ((now - last) / 1e9f).coerceIn(0f, .05f) * config.speed.coerceIn(0f, 4f)
                }
                last = now
            }
        }
    }
    Canvas(
        modifier = modifier
            .pointerInput(config.interactive) {
                if (config.interactive) {
                    detectTapGestures { p ->
                        pointer = p
                        state.flash(p.x / size.width, p.y / size.height)
                    }
                }
            }
    ) {
        drawRect(config.backgroundColor)
        val w = size.width
        val h = size.height
        val t = state.time * config.drift
        val cell = config.cellSize.coerceIn(3f, 28f)
        val pitchX = cell * (1.45f + config.cellAspect * .18f)
        val pitchY = pitchX * config.cellAspect
        val cols = (w / pitchX).toInt() + 2
        val rows = (h / pitchY).toInt() + 2
        val ox = (w - (cols - 1) * pitchX) * .5f
        val oy = (h - (rows - 1) * pitchY) * .5f
        val c0 = config.colors.getOrElse(0) { Color(0xFF96E4CB) }
        val c1 = config.colors.getOrElse(1) { Color(0xFF88E7EA) }
        val dark = luminance(config.backgroundColor) < .45f
        val ink = if (dark) Color.White else Color(0xFF202A29)
        val target = pointer ?: Offset(config.target.x * w, config.target.y * h)
        val flash = state.flashPoint
        val fx = (flash?.x ?: -10f) * w
        val fy = (flash?.y ?: -10f) * h

        // Faint, offset grid and procedural terrain cells.
        for (gy in 0 until rows) for (gx in 0 until cols) {
            val x = ox + gx * pitchX
            val y = oy + gy * pitchY
            val nx = x / (230f * config.scale.coerceAtLeast(.2f))
            val ny = y / (230f * config.scale.coerceAtLeast(.2f))
            val field = terrain(nx, ny, t, config.seed)
            val density = smooth(.08f, .54f, field)
            val threshold = (1f - config.coverage.coerceIn(0f, 1f))
            val presence = smooth(threshold - .16f, threshold + .22f, density)
            if (presence < .12f) continue
            val wobble = .75f + .25f * noise(gx * .37f, gy * .41f, config.seed + 41)
            val d = hypot(x - target.x, y - target.y)
            val scan = if (config.intro) (1f - smooth(0f, max(w, h) * .9f, d - t * 85f)).coerceIn(0f, 1f) else 1f
            val sparkNoise = noise(gx.toFloat(), gy.toFloat(), config.seed + (t * 3).toInt())
            val flashDist = hypot(x - fx, y - fy)
            val tapSpark = if (flash != null) (1f - smooth(0f, pitchX * config.traceLength, flashDist)) else 0f
            val twinkle = (max(0f, sin(t * (2.1f + sparkNoise * 5f) + gx * 1.7f + gy)) * config.twinkle).coerceIn(0f, 1f)
            val energy = max(tapSpark, twinkle * .22f * config.signals)
            val alpha = (presence * scan * (.24f + .48f * wobble) * config.brightness).coerceIn(0f, .95f)
            val color = mix(config.backgroundColor, c0, alpha)
            val extentX = pitchX * .39f
            val extentY = pitchY * .39f
            val boost = energy * config.glow.coerceIn(0f, 3f)
            val cellColor = mix(color, mix(c0, c1, sparkNoise), boost.coerceIn(0f, .95f))
            if (config.grid > 0f && gx % 8 == 0) {
                drawLine(ink.copy(alpha = .035f * config.grid), Offset(x - pitchX / 2, y), Offset(x - pitchX / 2, y + pitchY), 1f)
            }
            when (config.shape) {
                CircuitShape.Dot -> drawCircle(cellColor.copy(alpha = alpha + boost * .4f), extentX * .72f, Offset(x, y))
                CircuitShape.Diamond -> {
                    val path = Path().apply { moveTo(x, y - extentY); lineTo(x + extentX, y); lineTo(x, y + extentY); lineTo(x - extentX, y); close() }
                    drawPath(path, cellColor.copy(alpha = alpha + boost * .4f))
                }
                else -> drawRect(cellColor.copy(alpha = alpha + boost * .4f),
                    Offset(x - extentX, y - extentY), Size(extentX * 2, extentY * 2))
            }
            if (boost > .18f) {
                drawCircle(c1.copy(alpha = (boost * .12f).coerceIn(0f, .3f)), pitchX * (1.1f + boost), Offset(x, y))
                drawRect(c1.copy(alpha = boost.coerceIn(0f, .75f)),
                    Offset(x - extentX * 1.3f, y - 1.2f), Size(extentX * 2.6f, 2.4f))
            }
        }

        val count = config.points.coerceIn(0, 64)
        val points = List(count) { i ->
            val px = (.08f + hash(i, config.seed + 9) * .84f) * w
            val py = (.12f + hash(i, config.seed + 73) * .76f) * h
            val driftX = sin(t * .16f + i * 2.1f) * 8f
            val driftY = cos(t * .13f + i * 1.7f) * 7f
            Offset((px + driftX).coerceIn(12f, w - 12f), (py + driftY).coerceIn(12f, h - 12f))
        }

        // Sector bounds around the two deterministic point clusters.
        if (config.regions && points.size >= 4) {
            for (side in 0..1) {
                val group = points.filterIndexed { i, _ -> i % 2 == side }
                val left = group.minOf { it.x } - 18f
                val top = group.minOf { it.y } - 18f
                val right = group.maxOf { it.x } + 18f
                val bottom = group.maxOf { it.y } + 18f
                drawRect(ink.copy(alpha = .24f), Offset(left, top), Size(right-left, bottom-top), style = Stroke(1.dp.toPx()))
            }
        }

        // Target and tracking rays.
        points.forEachIndexed { i, p ->
            if (config.rays > 0f) drawLine(c0.copy(alpha = (.12f * config.rays).coerceIn(0f, .45f)), p, target, 1f)
            val focused = (1f - smooth(0f, 65f, hypot(p.x-target.x, p.y-target.y))) * config.focus
            val box = 7f + focused.coerceIn(0f, 1f) * 5f
            drawRect((if (focused > .35f) c1 else c0).copy(alpha = .72f), Offset(p.x-box, p.y-box), Size(box*2, box*2), style = Stroke(1.dp.toPx()))
            if (i < config.labels) {
                val label = "X ${p.x.toInt().toString().padStart(3, '0')} Y ${p.y.toInt().toString().padStart(3, '0')}"
                drawLine(ink.copy(alpha = .45f), Offset(p.x + box + 2, p.y), Offset(p.x + box + 38, p.y), 1f)
            }
        }

        val targetSize = 18f
        drawRect(c1.copy(alpha = .9f), Offset(target.x-targetSize, target.y-targetSize), Size(targetSize*2, targetSize*2), style = Stroke(1.4f))
        drawLine(c1.copy(alpha = .9f), Offset(target.x-targetSize-6, target.y), Offset(target.x+targetSize+6, target.y), 1f)
        drawLine(c1.copy(alpha = .9f), Offset(target.x, target.y-targetSize-6), Offset(target.x, target.y+targetSize+6), 1f)

        if (config.status) {
            drawRect(ink.copy(alpha = .7f), Offset(12f, 12f), Size(116f, 20f), style = Stroke(1f))
            drawCircle(c0, 2.5f, Offset(20f, 22f))
            // Text is intentionally omitted here to keep the core renderer font-independent.
        }
        if (config.grain > 0f) {
            // Deterministic sparse grain; kept subtle to avoid excessive draw calls.
            for (i in 0 until (w*h/1800f*config.grain).toInt().coerceAtMost(1200)) {
                val gx = hash(i, config.seed + (t*30).toInt()) * w
                val gy = hash(i, config.seed + 991) * h
                drawCircle(Color.White.copy(alpha = .035f * config.grain), .45f, Offset(gx, gy))
            }
        }
    }
}

private fun hash(i: Int, seed: Int): Float {
    var x = i * 0x9E3779B9.toInt() + seed
    x = x xor (x ushr 16); x *= 0x7feb352d
    x = x xor (x ushr 15); x *= 0x846ca68b.toInt()
    x = x xor (x ushr 16)
    return (x ushr 8).toFloat() / 16777216f
}
private fun noise(x: Float, y: Float, seed: Int): Float {
    val xi = floor(x).toInt(); val yi = floor(y).toInt()
    val xf = x - xi; val yf = y - yi
    val u = xf*xf*(3f-2f*xf); val v = yf*yf*(3f-2f*yf)
    val a = hash(xi*73856093 xor yi*19349663, seed)
    val b = hash((xi+1)*73856093 xor yi*19349663, seed)
    val c = hash(xi*73856093 xor (yi+1)*19349663, seed)
    val d = hash((xi+1)*73856093 xor (yi+1)*19349663, seed)
    return ((a+(b-a)*u)*(1-v)+(c+(d-c)*u)*v)*2f-1f
}
private fun terrain(x: Float, y: Float, t: Float, seed: Int): Float {
    val a = noise(x*.7f+t*.025f, y*.7f+4.7f, seed)
    val b = noise(x*.7f+9.2f, y*.7f-t*.022f, seed)
    val qx = x + .65f*a; val qy = y + .65f*b
    return .6f*noise(qx+t*.04f,qy-t*.018f,seed) +
        .28f*noise(qx*2.07f+13.1f-t*.06f,qy*2.07f+t*.05f,seed) +
        .12f*noise(qx*4.23f+t*.1f,qy*4.23f+27.3f+t*.08f,seed)
}
private fun smooth(a: Float, b: Float, x: Float): Float {
    val v = ((x-a)/(b-a)).coerceIn(0f,1f); return v*v*(3f-2f*v)
}
private fun mix(a: Color, b: Color, t: Float) = Color(
    a.red+(b.red-a.red)*t, a.green+(b.green-a.green)*t,
    a.blue+(b.blue-a.blue)*t, a.alpha+(b.alpha-a.alpha)*t
)
private fun luminance(c: Color) = .2126f*c.red + .7152f*c.green + .0722f*c.blue
