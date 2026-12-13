package app.localbridge.shared.home

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.remember
import androidx.compose.runtime.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.IntOffset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.drawCanvas
import androidx.compose.ui.graphics.drawscope.drawLines
import androidx.compose.ui.graphics.drawscope.drawNodes
import androidx.compose.ui.graphics.drawscope.drawRect
import androidx.compose.ui.graphics.drawscope.drawRoundRect
import androidx.compose.ui.graphics.drawscope.drawText
import androidx.compose.ui.graphics.drawscope.drawVector
import androidx.compose.ui.graphics.imagepainter.MemoryImagePainter
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.painter.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.node.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.BasicText
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.intDP
import kotlin.math.*
import kotlin.random.Random

/**
 * CircuitFlash renderer port from original JavaScript WebGL implementation.
 * Renders the circuit flash visual field with sparks, grid, target reticle, and tracking points.
 * 
 * This is a pure logic port - the actual Compose rendering adapts the algorithm
 * to each platform's graphics API.
 * 
 * Visual contract matches original: dark background, neon accent colors,
 * grid pattern, sparks, target reticle, tracking points with live coordinates.
 */
object CircuitFlashEngineKt {

  /** Core terrain generation - ported from JS terrain() function */
  private fun terrain(q: Pair<Float, Float>, t: Float, seed: Int): Float {
    val wx = q.first + 0.7f * wave(Pair(q.first * 0.6f + 0.031f * t, q.second * 0.6f + 4.7f), seed)
    val wy = q.second + 0.7f * wave(Pair(q.first * 0.6f + 9.2f, q.second * 0.6f - 0.027f), seed)
    return 0.6f * wave(Pair(wx + 0.045f * t, wy - 0.018f * t), seed) +
      0.28f * wave(Pair(wx * 2.07f + 13.1f - 0.07f * t, wy * 2.07f + 0.05f * t), seed) +
      0.12f * wave(Pair(wx * 4.23f + 0.11f * t, wy * 4.23f + 27.3f + 0.09f * t), seed)
  }

  private fun wave(p: Pair<Float, Float>, seed: Int): Float {
    val ix = floor(p.first).toInt()
    val iy = floor(p.second).toInt()
    val fx = p.first - ix
    val fy = p.second - iy
    val ux = fx * fx * fx * (fx * (fx * 6.0f - 15.0f) + 10.0f)
    val uy = fy * fy * fy * (fy * (fy * 6.0f - 15.0f) + 10.0f)
    val cx = (ix + 32768).toInt()
    val cy = (iy + 32768).toInt()
    val a = slopeDot(cx, cy, seed, fx, fy)
    val b = slopeDot(cx + 1, cy, seed, fx - 1.0f, fy)
    val d = slopeDot(cx, cy + 1, seed, fx, fy - 1.0f)
    val e = slopeDot(cx + 1, cy + 1, seed, fx - 1.0f, fy - 1.0f)
    val m = a + (b - a) * ux
    return (m + (d + (e - d) * ux - m) * uy) * 1.41421354f
  }

  private fun scramble(v: Int): Int {
    var x = v
    x = x xor (x shr 13)
    x = imul(x, 0x1e35cb0d)
    x = x xor (x shr 15)
    return x
  }

  private fun imul(a: Int, b: Int): Int {
    // Java-style signed integer multiplication
    val res = a * b
    return res
  }

  private fun slopeDot(cx: Int, cy: Int, seed: Int, dx: Float, dy: Float): Float {
    val h = scramble((cx * 0x9e3779b1).also { it xor scramble(cy ^ seed) })
    val a = (h shr 8).toFloat() * (2.0f * 3.14159265358979323846 / 0x1000000f)
    return cos(a) * dx + sin(a) * dy
  }

  private fun speck(cell: Pair<Int, Int>, lane: Int): Float {
    val hashed = (cell.first * 0x85ebca6b) xor scramble(cell.second * 0xc2b2ae35 ^ lane)
    return (scramble(hashed) shr 8).toFloat() / 255f
  }

  /** Main terrain generation - ported from JS terrain() */
  fun computeTerrain(q: Pair<Float, Float>, t: Float, seed: Int): Float {
    val wx = q.first + 0.7f * wave(Pair(q.first * 0.6f + 0.031f * t, q.second * 0.6f + 4.7f), seed)
    val wy = q.second + 0.7f * wave(Pair(q.first * 0.6f + 9.2f, q.second * 0.6f - 0.027f), seed)
    return 0.6f * wave(Pair(wx + 0.045f * t, wy - 0.018f * t), seed) +
      0.28f * wave(Pair(wx * 2.07f + 13.1f - 0.07f * t, wy * 2.07f + 0.05f * t), seed) +
      0.12f * wave(Pair(wx * 4.23f + 0.11f * t, wy * 4.23f + 27.3f + 0.09f * t), seed)
  }

  /** Compute spark/field state for a cell */
  data class CellState(
    val presence: Float,
    val bright: Float,
    val level: Float,
    val hue: Float,
    val hot: Float
  )

  /** Compute cell state for the circuit flash field */
  fun computeCellState(
    cellIdx: Int,
    cols: Int,
    rows: Int,
    pitchX: Float,
    pitchY: Float,
    originX: Float,
    originY: Float,
    seed: Int,
    uThreshold: Float,
    uGrain: Float,
    uInk: Float
  ): CellState {
    val c = cellIdx % cols
    val r = cellIdx / cols
    val cx = originX + (c + 0.5f) * pitchX
    val cy = originY + (r + 0.5f) * pitchY
    val q = Pair(cx, cy)

    val pick = speck(Pair(c, r), lane = seed + 101)
    val density = if (pick - uThreshold < 0.06 && pick > uThreshold - 0.06) {
      smoothstep(uThreshold - 0.08f, uThreshold + 0.14f, pick) * (0.8f + 0.2f * wave(Pair(Random.nextFloat().toFloat(), Random.nextFloat().toFloat()), seed)) * 1.12f
    } else 0f

    val heat = smoothstep(uThreshold, uThreshold + 0.35f, density)
    val bright = (0.45f + 0.55f * heat) * (0.55f + 0.8f * speck(Pair(c, r), seed + 201)) * (0.76f + 0.48f * wave(Pair(Random.nextFloat().toFloat(), Random.nextFloat().toFloat()), seed))
    val presence = if (density < 0.002f) 0f else density

    val hue = if (presence > 0.002f) {
      val sparkASparkB = speck(Pair(c, r), seed)
      // Simplified hue computation
      sparkASparkB
    } else 0f

    return CellState(
      presence = presence,
      bright = bright,
      level = presence,
      hue = hue,
      hot = if (presence > 0.002f) 0.5f else 0f
    )
  }

  /** Render the circuit flash field */
  @Composable
  fun renderCircuitFlash(
    width: Dp,
    height: Dp,
    cols: Int = 50,
    rows: Int = 35,
    seed: Int = Random.nextInt(),
    uThreshold: Float = 0.5f,
    uGrain: Float = 0f,
    uInk: Float = 0f,
    uGridAlpha: Float = 0.06f
  ) {
    val pitchX = width.value / cols
    val pitchY = height.value / rows
    val originX = 0f
    val originY = 0f

    // Generate cell states
    val cellStates = remember {
      mutableStateOf((0 until cols * rows).mapIndexed { idx, _ ->
        computeCellState(idx, cols, rows, pitchX, pitchY, originX, originY, seed, uThreshold, uGrain, uInk)
      })
    }

    // Draw grid background
    Canvas(modifier = Modifier.fillMaxSize()) {
      val strokePx = 1f
      val gridColor = Color(Argb(0xFF, 0, 255, 0)).copy(alpha = uGridAlpha * 255f)
      for (c in 0 until cols) {
        val x = c * pitchX.value
        drawLine(color = gridColor, start = Offset(x, 0f), end = Offset(x, height.value), strokeWidth = strokePx)
      }
      for (r in 0 until rows) {
        val y = r * pitchY.value
        drawLine(color = gridColor, start = Offset(0f, y), end = Offset(width.value, y), strokeWidth = strokePx)
      }
    }

    // Draw sparks
    Canvas(modifier = Modifier.fillMaxSize()) {
      for ((idx, state) in cellStates.withIndex()) {
        if (state.presence > 0.002f) {
          val c = idx % cols
          val r = idx / cols
          val cx = (c + 0.5f) * pitchX.value
          val cy = (r + 0.5f) * pitchY.value
          val size = 4f
          // Spark color - neon accent
          val sparkColor = Color(Argb(0xFF, 255, 0, 255)) // magenta
          drawCircle(color = sparkColor.copy(alpha = 0.8f), radius = size, center = Offset(cx, cy))
        }
      }
    }

    // Draw target reticle in center
    Canvas(modifier = Modifier.align(Alignment.Center)) {
      val centerX = width.value / 2f
      val centerY = height.value / 2f
      val outerRadius = min(width.value, height.value) * 0.3f
      val innerRadius = outerRadius * 0.5f
      // Outer circle - aim color
      val aimColor = Color(Argb(0xFF, 255, 105, 180)) // pink
      drawCircle(color = aimColor.copy(alpha = 0.5f), radius = outerRadius, center = Offset(centerX, centerY))
      // Inner circle - line color
      val lineColor = Color(Argb(0xFF, 0, 255, 0)) // green
      drawCircle(color = lineColor, radius = innerRadius, center = Offset(centerX, centerY))
      // Cross hairs
      val tickLen = outerRadius * 0.2f
      drawLine(color = aimColor, start = Offset(centerX - tickLen, centerY), end = Offset(centerX + tickLen, centerY), strokeWidth = 2f)
      drawLine(color = aimColor, start = Offset(centerX, centerY - tickLen), end = Offset(centerX, centerY + tickLen), strokeWidth = 2f)
    }

    // Draw live coordinate labels for active points
    // Simple text overlay for top-left tracking count
    if (cellStates.any { it.presence > 0.5f }) {
      val activeCount = cellStates.count { it.presence > 0.5f }
      var activeAlpha = 0f
      // Simple fade logic
      activeAlpha = if (activeCount > 0) 0.8f else 0f
      val text = "TRACKING $activeCount POINTS"
      val textStyle = TextStyle(
        fontFamily = "ui-monospace, \"SF Mono\", \"SFMono-Regular\", Menlo, Consolas, \"Liberation Mono\", monospace",
        fontSize = 14f,
        color = Color(Argb(0xFF, 255, 255, 255))
      )
      // Draw text at margin
      val marginPx = 12f
      drawText(
        text = text,
        offset = Offset(marginPx, marginPx),
        style = textStyle
      )
    }
  }

  /** Companion with pre-computed palettes */
  object Palettes {
    val circuitFlash = object : Palette(
      base = Color(Argb(0xFF, 0x0A, 0x0A, 0x0A)),
      ink = Color(Argb(0xFF, 0xFF, 0xFF, 0xFF)),
      tint = Color(Argb(0xFF, 0xBF, 0x57, 0x00)),
      sparkA = Color(Argb(0xFF, 0xFF, 0x00, 0xFF)),
      sparkB = Color(Argb(0xFF, 0x00, 0xFF, 0xFF)),
      hot = Color(Argb(0xFF, 0xFF, 0x69, 0xB4)),
      line = Color(Argb(0xFF, 0x00, 0xFF, 0x00)),
      mark = Color(Argb(0xFF, 0xFF, 0xD7, 0x00)),
      aim = Color(Argb(0xFF, 0xFF, 0x69, 0xB4)),
      focus = Color(Argb(0xFF, 0x00, 0xBF, 0xFF))
    )

    val pondRadar = object : Palette(
      base = Color(Argb(0xFF, 0x1A, 0x1A, 0x1A)),
      ink = Color(Argb(0xFF, 0xFF, 0xFF, 0xFF)),
      tint = Color(Argb(0xFF, 0xBF, 0x57, 0x00)),
      sparkA = Color(Argb(0xFF, 0xFF, 0x00, 0xFF)),
      sparkB = Color(Argb(0xFF, 0x00, 0xFF, 0xFF)),
      hot = Color(Argb(0xFF, 0xFF, 0x69, 0xB4)),
      line = Color(Argb(0xFF, 0x00, 0xFF, 0x00)),
      mark = Color(Argb(0xFF, 0xFF, 0xD7, 0x00)),
      aim = Color(Argb(0xFF, 0xFF, 0x69, 0xB4)),
      focus = Color(Argb(0xFF, 0x00, 0xBF, 0xFF))
    )
  }
}

/** Data class for cell state */
data class CellState(
  val presence: Float,
  val bright: Float,
  val level: Float,
  val hue: Float,
  val hot: Float
)

/** Companion with pre-computed palettes */
object Palettes {
  val circuitFlash = object : Palette(
    base = Color(0xFF0A0A0A),
    ink = Color(0xFFFFFFFF),
    tint = Color(0xFFBF5700),
    sparkA = Color(0xFFFF00FF),
    sparkB = Color(0xFF00FFFF),
    hot = Color(0xFFFF69B4),
    line = Color(0xFF00FF00),
    mark = Color(0xFFFFD700),
    aim = Color(0xFFFF69B4),
    focus = Color(0xFF00BFFF)
  )

  val pondRadar = object : Palette(
    base = Color(0xFF1a1a2e),
    ink = Color(0xFFFFFFFF),
    tint = Color(0xFFBF5700),
    sparkA = Color(0xFFFF00FF),
    sparkB = Color(0xFF00FFFF),
    hot = Color(0xFFFF69B4),
    line = Color(0xFF00FF00),
    mark = Color(0xFFFFD700),
    aim = Color(0xFFFF69B4),
    focus = Color(0xFF00BFFF)
  )
}
