package app.localbridge.shared.brand

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

private const val DITHER_RIPPLE_DURATION_MS = 675L
private const val DITHER_LERP_FACTOR = 0.12f
private const val DITHER_SNAP_THRESHOLD = 0.01f

@Immutable
private data class DitheredGridPoints(
    val gridW: Int,
    val gridH: Int,
    val count: Int,
    val gridX: FloatArray,
    val gridY: FloatArray,
    val gradT: FloatArray
)

private class DitherParticleSystem(
    val count: Int,
    val baseX: FloatArray,
    val baseY: FloatArray,
    val offsetX: FloatArray,
    val offsetY: FloatArray,
    val gradT: FloatArray,
    val dotSize: Float
)

private data class DitherRipple(
    val x: Float,
    val y: Float,
    val startMs: Long
)

private fun buildDitheredGridPoints(
    config: LobbyBrandConfig,
    effectiveGridSize: Int
): DitheredGridPoints {
    val dither = config.dither
    val aspect = 271f / 395f
    val outH = effectiveGridSize.coerceIn(18, 180)
    val outW = max(12, (outH * aspect).roundToInt())

    val bitmap = ImageBitmap(outW, outH, ImageBitmapConfig.Argb8888)
    val canvas = androidx.compose.ui.graphics.Canvas(bitmap)
    val drawScope = CanvasDrawScope()

    val scale = min(outW.toFloat() / 271f, outH.toFloat() / 395f)
    val ox = (outW - 271f * scale) / 2f
    val oy = (outH - 395f * scale) / 2f

    val c0 = parseBrandColor(config.gradientStartHex, Color(0xFFA3E8B8))
    val c1 = parseBrandColor(config.gradientMidHex, Color(0xFF25C7B2))
    val c2 = parseBrandColor(config.gradientEndHex, Color(0xFF48D69B))
    val mono = parseBrandColor(config.wordmarkHex, Color.White)

    drawScope.draw(
        density = Density(1f),
        layoutDirection = LayoutDirection.Ltr,
        canvas = canvas,
        size = Size(outW.toFloat(), outH.toFloat())
    ) {
        val path = buildLobbyMarkPath(scale, ox, oy)
        if (config.staticMonochrome) {
            drawPath(path = path, color = mono)
        } else {
            drawPath(
                path = path,
                brush = Brush.linearGradient(
                    colorStops = arrayOf(0f to c0, 0.52f to c1, 1f to c2),
                    start = Offset(ox + 24f * scale, oy + 8f * scale),
                    end = Offset(ox + 245f * scale, oy + 387f * scale)
                )
            )
        }
    }

    val n = outW * outH
    val pixels = IntArray(n)
    bitmap.readPixels(pixels)

    val rawAlpha = IntArray(n)
    val preR = FloatArray(n)
    val preG = FloatArray(n)
    val preB = FloatArray(n)
    val preA = FloatArray(n)

    for (i in 0 until n) {
        val p = pixels[i]
        val a = (p ushr 24) and 0xFF
        val af = a / 255f
        rawAlpha[i] = a
        preR[i] = ((p ushr 16) and 0xFF) * af
        preG[i] = ((p ushr 8) and 0xFF) * af
        preB[i] = (p and 0xFF) * af
        preA[i] = a.toFloat()
    }

    val sigma = dither.blur * (outH / 395f).coerceAtLeast(0.35f)
    if (sigma > 0.1f) {
        val radius = ceil(sigma * 2.2f).toInt().coerceIn(1, 12)
        val kernel = FloatArray(radius * 2 + 1)
        var sum = 0f
        for (k in -radius..radius) {
            val w = exp(-(k * k) / (2f * sigma * sigma))
            kernel[k + radius] = w
            sum += w
        }
        for (i in kernel.indices) kernel[i] /= sum

        fun blurPass(src: FloatArray, horizontal: Boolean): FloatArray {
            val dst = FloatArray(n)
            for (y in 0 until outH) {
                for (x in 0 until outW) {
                    var acc = 0f
                    for (k in -radius..radius) {
                        val sx = if (horizontal) (x + k).coerceIn(0, outW - 1) else x
                        val sy = if (horizontal) y else (y + k).coerceIn(0, outH - 1)
                        acc += src[sy * outW + sx] * kernel[k + radius]
                    }
                    dst[y * outW + x] = acc
                }
            }
            return dst
        }

        val r1 = blurPass(blurPass(preR, true), false)
        val g1 = blurPass(blurPass(preG, true), false)
        val b1 = blurPass(blurPass(preB, true), false)
        val a1 = blurPass(blurPass(preA, true), false)
        r1.copyInto(preR)
        g1.copyInto(preG)
        b1.copyInto(preB)
        a1.copyInto(preA)
    }

    val grayscale = IntArray(n)
    val cFactor = (259f * (dither.contrast + 255f)) / (255f * (259f - dither.contrast).coerceAtLeast(1f))
    val gamma = dither.gamma.coerceIn(0.25f, 3.0f)

    for (i in 0 until n) {
        val blurAlpha = preA[i] / 255f
        var luma = if (blurAlpha > 0.01f) {
            (0.299f * preR[i] + 0.587f * preG[i] + 0.114f * preB[i]) / blurAlpha
        } else 0f

        if (dither.contrast != 0f) luma = cFactor * (luma - 128f) + 128f
        if (gamma != 1f) {
            luma = 255f * max(0f, luma / 255f).pow(1f / gamma)
        }
        grayscale[i] = luma.roundToInt().coerceIn(0, 255)
    }

    // Floyd-Steinberg error diffusion dithering (7/16, 3/16, 5/16, 1/16)
    val errors = FloatArray(n) { grayscale[it].toFloat() }
    val filledSet = HashSet<Int>(n / 2)
    val strength = dither.diffusionStrength
    val posX = ArrayList<Float>(n / 2)
    val posY = ArrayList<Float>(n / 2)

    for (y in 0 until outH) {
        val ltr = !dither.serpentine || (y % 2 == 0)
        var x = if (ltr) 0 else outW - 1
        val step = if (ltr) 1 else -1
        while (x in 0 until outW) {
            val idx = y * outW + x
            if (rawAlpha[idx] >= 128) {
                val oldVal = errors[idx]
                val newVal = if (oldVal > dither.threshold) 255f else 0f
                val err = (oldVal - newVal) * strength
                if (newVal > 0f) {
                    filledSet.add(idx)
                    if (!dither.invert) {
                        posX.add(x.toFloat())
                        posY.add(y.toFloat())
                    }
                }
                fun spread(nx: Int, ny: Int, weight: Float) {
                    if (nx !in 0 until outW || ny !in 0 until outH) return
                    val ni = ny * outW + nx
                    if (rawAlpha[ni] < 128) return
                    errors[ni] += err * weight
                }
                spread(x + step, y, 7f / 16f)
                spread(x - step, y + 1, 3f / 16f)
                spread(x, y + 1, 5f / 16f)
                spread(x + step, y + 1, 1f / 16f)
            }
            x += step
        }
    }

    if (dither.invert) {
        val rMask = (dither.cornerRadius * min(outW, outH)).roundToInt()
        for (y in 0 until outH) {
            for (x in 0 until outW) {
                val inside = when {
                    x >= rMask && x < outW - rMask -> true
                    y >= rMask && y < outH - rMask -> true
                    else -> {
                        val cx = if (x < rMask) rMask else outW - rMask - 1
                        val cy = if (y < rMask) rMask else outH - rMask - 1
                        val dx = x - cx
                        val dy = y - cy
                        dx * dx + dy * dy <= rMask * rMask
                    }
                }
                if (inside) {
                    val idx = y * outW + x
                    if (rawAlpha[idx] >= 128 && idx !in filledSet) {
                        posX.add(x.toFloat())
                        posY.add(y.toFloat())
                    }
                }
            }
        }
    }

    // Fallback safety: if extreme threshold/contrast eliminated all dots, include raw silhouette points
    if (posX.isEmpty()) {
        for (y in 0 until outH) {
            for (x in 0 until outW) {
                if (rawAlpha[y * outW + x] >= 128) {
                    posX.add(x.toFloat())
                    posY.add(y.toFloat())
                }
            }
        }
    }

    val count = posX.size
    val gx = FloatArray(count)
    val gy = FloatArray(count)
    val gt = FloatArray(count)
    val diagDenom = (outW + outH).toFloat().coerceAtLeast(1f)
    for (i in 0 until count) {
        gx[i] = posX[i]
        gy[i] = posY[i]
        gt[i] = ((posX[i] + posY[i]) / diagDenom).coerceIn(0f, 1f)
    }

    return DitheredGridPoints(
        gridW = outW,
        gridH = outH,
        count = count,
        gridX = gx,
        gridY = gy,
        gradT = gt
    )
}

/**
 * Interactive Floyd-Steinberg error-diffusion dithered LoBBY particle logo.
 * Mirrors the cursor scatter, release ripple wave, and zero-idle-cost frame loop
 * from `ditheredlogoexamplenotracking.tsx`.
 */
@Composable
fun LobbyDitheredLogo(
    config: LobbyBrandConfig = LobbyBrandConfig(),
    interactive: Boolean = true,
    gridSizeOverride: Int? = null,
    externalRippleTrigger: Int = 0,
    revealFraction: Float = 1f,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val minDimPx = min(canvasSize.width, canvasSize.height).toFloat()
    val minDimDp = with(density) { minDimPx.toDp().value }
    val effectiveGridSize = when {
        gridSizeOverride != null -> gridSizeOverride
        canvasSize.width <= 0 || canvasSize.height <= 0 -> config.dither.gridSize
        else -> {
            // Scale particle density smoothly relative to a 140dp reference viewport.
            val viewportScale = (minDimDp / 140f).coerceIn(0.42f, 1.35f)
            (config.dither.gridSize * viewportScale).roundToInt().coerceIn(28, 148)
        }
    }
    val grid = remember(
        effectiveGridSize,
        config.dither,
        config.gradientStartHex,
        config.gradientMidHex,
        config.gradientEndHex,
        config.staticMonochrome,
        config.wordmarkHex
    ) {
        buildDitheredGridPoints(config, effectiveGridSize)
    }

    var cursorX by remember { mutableStateOf(0f) }
    var cursorY by remember { mutableStateOf(0f) }
    var cursorActive by remember { mutableStateOf(false) }
    val ripples = remember { mutableStateListOf<DitherRipple>() }
    var frameTick by remember { mutableIntStateOf(0) }
    var currentMs by remember { mutableLongStateOf(0L) }
    var needsLoop by remember { mutableStateOf(false) }

    val system = remember(grid, canvasSize, config.dither.dotScale) {
        if (canvasSize.width <= 0 || canvasSize.height <= 0 || grid.count == 0) {
            null
        } else {
            val scaleFactor = max(
                0.5f,
                min(canvasSize.width.toFloat() / grid.gridW, canvasSize.height.toFloat() / grid.gridH)
            )
            val originX = (canvasSize.width - grid.gridW * scaleFactor) / 2f
            val originY = (canvasSize.height - grid.gridH * scaleFactor) / 2f
            val smallViewportBoost = if (minDimDp in 1f..64f) 1.08f else 1f
            DitherParticleSystem(
                count = grid.count,
                baseX = FloatArray(grid.count) { originX + grid.gridX[it] * scaleFactor },
                baseY = FloatArray(grid.count) { originY + grid.gridY[it] * scaleFactor },
                offsetX = FloatArray(grid.count),
                offsetY = FloatArray(grid.count),
                gradT = grid.gradT,
                dotSize = (scaleFactor * config.dither.dotScale * smallViewportBoost).coerceAtLeast(1.3f)
            )
        }
    }

    LaunchedEffect(externalRippleTrigger, canvasSize) {
        if (externalRippleTrigger > 0 && canvasSize.width > 0 && canvasSize.height > 0) {
            ripples.add(
                DitherRipple(
                    x = canvasSize.width * 0.5f,
                    y = canvasSize.height * 0.5f,
                    startMs = currentMs.takeIf { it > 0L } ?: 1L
                )
            )
            needsLoop = true
        }
    }

    val safeViewportPx = if (minDimPx > 0f) minDimPx else with(density) { 140.dp.toPx() }
    val rippleSpeedPx = safeViewportPx * 1.35f
    val rippleWidthPx = (safeViewportPx * 0.22f).coerceAtLeast(12f)
    val rippleForcePx = safeViewportPx * 0.12f
    val cursorRadiusPx = (safeViewportPx * 0.58f).coerceAtLeast(24f)
    val cursorRadiusSqPx = cursorRadiusPx * cursorRadiusPx
    val cursorForcePx = safeViewportPx * 0.24f

    LaunchedEffect(needsLoop, system) {
        if (!needsLoop || system == null) return@LaunchedEffect
        while (true) {
            val nowMs = withFrameMillis { it }
            currentMs = nowMs
            for (k in ripples.lastIndex downTo 0) {
                val r = ripples[k]
                if (r.startMs <= 1L) {
                    ripples[k] = r.copy(startMs = nowMs)
                } else if (nowMs - r.startMs >= DITHER_RIPPLE_DURATION_MS) {
                    ripples.removeAt(k)
                }
            }
            val numRipples = ripples.size
            val rippleMul = if (numRipples > 0) 1f + 0.5f * (numRipples - 1) else 0f
            var hasMotion = false

            for (i in 0 until system.count) {
                var fx = 0f
                var fy = 0f

                if (cursorActive) {
                    val vx = system.baseX[i] + system.offsetX[i] - cursorX
                    val vy = system.baseY[i] + system.offsetY[i] - cursorY
                    val d2 = vx * vx + vy * vy
                    if (d2 > 0.1f && d2 < cursorRadiusSqPx) {
                        val d = sqrt(d2)
                        val t = 1f - d / cursorRadiusPx
                        val f = t * t * t * cursorForcePx
                        fx += (vx / d) * f
                        fy += (vy / d) * f
                    }
                }

                for (k in 0 until numRipples) {
                    val rp = ripples[k]
                    val elapsed = (nowMs - rp.startMs).coerceAtLeast(0L)
                    val radius = (elapsed / 1000f) * rippleSpeedPx
                    val life = 1f - elapsed.toFloat() / DITHER_RIPPLE_DURATION_MS.toFloat()
                    val sx = system.baseX[i] - rp.x
                    val sy = system.baseY[i] - rp.y
                    val d = sqrt(sx * sx + sy * sy)
                    if (d < 0.1f) continue
                    val band = abs(d - radius)
                    if (band < rippleWidthPx) {
                        val wf = (1f - band / rippleWidthPx) * life * rippleForcePx * rippleMul
                        fx += (sx / d) * wf
                        fy += (sy / d) * wf
                    }
                }

                var nx = system.offsetX[i] + (fx - system.offsetX[i]) * DITHER_LERP_FACTOR
                var ny = system.offsetY[i] + (fy - system.offsetY[i]) * DITHER_LERP_FACTOR
                if (abs(nx) < DITHER_SNAP_THRESHOLD) nx = 0f
                if (abs(ny) < DITHER_SNAP_THRESHOLD) ny = 0f
                system.offsetX[i] = nx
                system.offsetY[i] = ny
                if (nx != 0f || ny != 0f) hasMotion = true
            }

            frameTick++
            if (!hasMotion && ripples.isEmpty() && !cursorActive) {
                needsLoop = false
                break
            }
        }
    }

    val c0 = parseBrandColor(config.gradientStartHex, Color(0xFFA3E8B8))
    val c1 = parseBrandColor(config.gradientMidHex, Color(0xFF25C7B2))
    val c2 = parseBrandColor(config.gradientEndHex, Color(0xFF48D69B))
    val mono = parseBrandColor(config.wordmarkHex, Color.White)

    // Precompute quantized 24-step gradient palette so particle rendering stays allocation-free
    val palette = remember(c0, c1, c2, mono, config.staticMonochrome) {
        Array(25) { step ->
            if (config.staticMonochrome) {
                mono
            } else {
                val t = step / 24f
                if (t <= 0.52f) {
                    lerp(c0, c1, (t / 0.52f).coerceIn(0f, 1f))
                } else {
                    lerp(c1, c2, ((t - 0.52f) / 0.48f).coerceIn(0f, 1f))
                }
            }
        }
    }

    val pointerModifier = if (interactive) {
        Modifier.pointerInput(system) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                cursorX = down.position.x
                cursorY = down.position.y
                cursorActive = true
                needsLoop = true

                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull() ?: break
                    cursorX = change.position.x
                    cursorY = change.position.y
                    if (event.type == PointerEventType.Release || !change.pressed) {
                        ripples.add(
                            DitherRipple(
                                x = change.position.x,
                                y = change.position.y,
                                startMs = currentMs.takeIf { it > 0L } ?: 1L
                            )
                        )
                        cursorActive = false
                        needsLoop = true
                        break
                    } else {
                        cursorActive = true
                        needsLoop = true
                    }
                }
            }
        }
    } else Modifier

    Canvas(
        modifier = modifier
            .aspectRatio(271f / 395f)
            .onSizeChanged { canvasSize = it }
            .then(pointerModifier)
    ) {
        @Suppress("UNUSED_VARIABLE")
        val tickRead = frameTick
        val sys = system ?: return@Canvas
        val clippedReveal = revealFraction.coerceIn(0f, 1f)
        if (clippedReveal <= 0.005f) return@Canvas

        clipRect(
            left = 0f,
            top = 0f,
            right = size.width,
            bottom = size.height * clippedReveal
        ) {
            val dotPx = sys.dotSize
            val halfPad = 0.25f
            val fullDot = dotPx + 0.5f
            val dotSizeObj = Size(fullDot, fullDot)
            for (i in 0 until sys.count) {
                val colorIdx = (sys.gradT[i] * 24f).roundToInt().coerceIn(0, 24)
                drawRect(
                    color = palette[colorIdx],
                    topLeft = Offset(sys.baseX[i] + sys.offsetX[i] - halfPad, sys.baseY[i] + sys.offsetY[i] - halfPad),
                    size = dotSizeObj
                )
            }
        }
    }
}
