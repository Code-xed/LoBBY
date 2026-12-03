package app.localbridge.shared.design.tokens

import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Multi-format CSS / W3C / TailwindThemeMaker token value parser supporting:
 * - Hex (`#RGB`, `#RGBA`, `#RRGGBB`, `#RRGGBBAA`)
 * - `rgb(...)` / `rgba(...)` and bare `R G B` triplets
 * - `hsl(...)` / `hsla(...)` and bare shadcn `H S% L%` triplets
 * - `oklch(L C H [/ A])` (Tailwind CSS v4 / TailwindThemeMaker native color space)
 * - CSS dimensions (`rem`, `px`, `dp`, `em`) -> Compose Float Dp
 */
object ColorTokenParser {
    fun parseColorOrNull(raw: String?): Color? {
        val v = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (v.startsWith("#")) return parseHex(v)
        val lower = v.lowercase()
        return when {
            lower.startsWith("oklch(") && lower.endsWith(")") -> parseOklch(v.substring(6, v.length - 1))
            (lower.startsWith("hsl(") || lower.startsWith("hsla(")) && lower.endsWith(")") -> {
                val open = v.indexOf('(')
                parseHsl(v.substring(open + 1, v.length - 1))
            }
            (lower.startsWith("rgb(") || lower.startsWith("rgba(")) && lower.endsWith(")") -> {
                val open = v.indexOf('(')
                parseRgb(v.substring(open + 1, v.length - 1))
            }
            lower == "transparent" -> Color.Transparent
            lower == "white" -> Color.White
            lower == "black" -> Color.Black
            v.contains('%') -> parseHsl(v) // shadcn bare "221.2 83.2% 53.3%"
            else -> parseBareTriplet(v) // "244 246 248"
        }
    }

    fun toHex(color: Color): String {
        val r = (color.red * 255f).roundToInt().coerceIn(0, 255)
        val g = (color.green * 255f).roundToInt().coerceIn(0, 255)
        val b = (color.blue * 255f).roundToInt().coerceIn(0, 255)
        val a = (color.alpha * 255f).roundToInt().coerceIn(0, 255)
        fun h(x: Int) = x.toString(16).uppercase().padStart(2, '0')
        return if (a < 255) "#${h(r)}${h(g)}${h(b)}${h(a)}" else "#${h(r)}${h(g)}${h(b)}"
    }

    fun parseDimensionDpOrNull(raw: String?): Float? {
        val s = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            s.endsWith("rem") -> s.removeSuffix("rem").trim().toFloatOrNull()?.times(16f)
            s.endsWith("em") -> s.removeSuffix("em").trim().toFloatOrNull()?.times(16f)
            s.endsWith("px") -> s.removeSuffix("px").trim().toFloatOrNull()
            s.endsWith("dp") -> s.removeSuffix("dp").trim().toFloatOrNull()
            else -> s.toFloatOrNull()
        }
    }

    fun parseDurationMsOrNull(raw: String?): Int? {
        val s = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        return when {
            s.endsWith("ms") -> s.removeSuffix("ms").trim().toFloatOrNull()?.roundToInt()
            s.endsWith("s") -> s.removeSuffix("s").trim().toFloatOrNull()?.times(1000f)?.roundToInt()
            else -> s.toFloatOrNull()?.roundToInt()
        }
    }

    fun parseFontWeightOrNull(raw: String?): Int? {
        val s = raw?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        s.toIntOrNull()?.let { return it.coerceIn(100, 900) }
        return when (s) {
            "thin" -> 100
            "extralight", "extra-light" -> 200
            "light" -> 300
            "normal", "regular" -> 400
            "medium" -> 500
            "semibold", "semi-bold" -> 600
            "bold" -> 700
            "extrabold", "extra-bold" -> 800
            "black" -> 900
            else -> null
        }
    }

    private fun parseHex(raw: String): Color? {
        val h = raw.removePrefix("#")
        return when (h.length) {
            3 -> {
                val r = h[0].digitToIntOrNull(16) ?: return null
                val g = h[1].digitToIntOrNull(16) ?: return null
                val b = h[2].digitToIntOrNull(16) ?: return null
                Color(red = (r * 17) / 255f, green = (g * 17) / 255f, blue = (b * 17) / 255f)
            }
            4 -> {
                val r = h[0].digitToIntOrNull(16) ?: return null
                val g = h[1].digitToIntOrNull(16) ?: return null
                val b = h[2].digitToIntOrNull(16) ?: return null
                val a = h[3].digitToIntOrNull(16) ?: return null
                Color(red = (r * 17) / 255f, green = (g * 17) / 255f, blue = (b * 17) / 255f, alpha = (a * 17) / 255f)
            }
            6 -> {
                val rgb = h.toLongOrNull(16) ?: return null
                Color(0xFF000000L or rgb)
            }
            8 -> {
                // CSS hex #RRGGBBAA
                val rgba = h.toLongOrNull(16) ?: return null
                val r = ((rgba shr 24) and 0xFF).toInt()
                val g = ((rgba shr 16) and 0xFF).toInt()
                val b = ((rgba shr 8) and 0xFF).toInt()
                val a = (rgba and 0xFF).toInt()
                Color(r / 255f, g / 255f, b / 255f, a / 255f)
            }
            else -> null
        }
    }

    private fun parseBareTriplet(raw: String): Color? {
        val parts = raw.split(' ', '\t', ',').mapNotNull { it.trim().takeIf(String::isNotEmpty) }
        if (parts.size != 3) return null
        val r = parts[0].toFloatOrNull() ?: return null
        val g = parts[1].toFloatOrNull() ?: return null
        val b = parts[2].toFloatOrNull() ?: return null
        return Color((r / 255f).coerceIn(0f, 1f), (g / 255f).coerceIn(0f, 1f), (b / 255f).coerceIn(0f, 1f))
    }

    private fun parseRgb(body: String): Color? {
        val slashSplit = body.split('/')
        val channels = slashSplit[0].split(',', ' ').mapNotNull { it.trim().takeIf(String::isNotEmpty) }
        if (channels.size < 3) return null
        fun ch(s: String): Float? = if (s.endsWith("%")) {
            s.removeSuffix("%").toFloatOrNull()?.div(100f)?.coerceIn(0f, 1f)
        } else {
            s.toFloatOrNull()?.div(255f)?.coerceIn(0f, 1f)
        }
        val r = ch(channels[0]) ?: return null
        val g = ch(channels[1]) ?: return null
        val b = ch(channels[2]) ?: return null
        val alphaRaw = slashSplit.getOrNull(1) ?: channels.getOrNull(3)
        val a = parseAlpha(alphaRaw) ?: 1f
        return Color(r, g, b, a)
    }

    private fun parseHsl(body: String): Color? {
        val slashSplit = body.split('/')
        val parts = slashSplit[0].split(',', ' ').mapNotNull { it.trim().takeIf(String::isNotEmpty) }
        if (parts.size < 3) return null
        val hDeg = parseAngleDeg(parts[0]) ?: return null
        val s = parts[1].removeSuffix("%").toFloatOrNull()?.div(100f)?.coerceIn(0f, 1f) ?: return null
        val l = parts[2].removeSuffix("%").toFloatOrNull()?.div(100f)?.coerceIn(0f, 1f) ?: return null
        val alphaRaw = slashSplit.getOrNull(1) ?: parts.getOrNull(3)
        val a = parseAlpha(alphaRaw) ?: 1f

        val c = (1f - abs(2f * l - 1f)) * s
        val hPrime = (((hDeg % 360f) + 360f) % 360f) / 60f
        val x = c * (1f - abs(hPrime % 2f - 1f))
        val m = l - c / 2f
        val (r1, g1, b1) = when {
            hPrime < 1f -> Triple(c, x, 0f)
            hPrime < 2f -> Triple(x, c, 0f)
            hPrime < 3f -> Triple(0f, c, x)
            hPrime < 4f -> Triple(0f, x, c)
            hPrime < 5f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color(
            red = (r1 + m).coerceIn(0f, 1f),
            green = (g1 + m).coerceIn(0f, 1f),
            blue = (b1 + m).coerceIn(0f, 1f),
            alpha = a
        )
    }

    private fun parseOklch(body: String): Color? {
        val slashSplit = body.split('/')
        val parts = slashSplit[0].split(',', ' ').mapNotNull { it.trim().takeIf(String::isNotEmpty) }
        if (parts.size < 3) return null
        val lRaw = parts[0]
        val l = if (lRaw.endsWith("%")) {
            (lRaw.removeSuffix("%").toDoubleOrNull() ?: return null) / 100.0
        } else {
            lRaw.toDoubleOrNull() ?: return null
        }
        val c = parts[1].toDoubleOrNull() ?: return null
        val hDeg = parseAngleDeg(parts[2])?.toDouble() ?: return null
        val a = parseAlpha(slashSplit.getOrNull(1)) ?: 1f

        val hRad = hDeg * PI / 180.0
        val okA = c * cos(hRad)
        val okB = c * sin(hRad)

        // OKLab -> LMS (cube root) -> LMS -> linear sRGB
        val l_ = l + 0.3963377774 * okA + 0.2158037573 * okB
        val m_ = l - 0.1055613458 * okA - 0.0638541728 * okB
        val s_ = l - 0.0894841775 * okA - 1.2914855480 * okB

        val lmsL = l_ * l_ * l_
        val lmsM = m_ * m_ * m_
        val lmsS = s_ * s_ * s_

        val linR = +4.0767416621 * lmsL - 3.3077115913 * lmsM + 0.2309699292 * lmsS
        val linG = -1.2684380046 * lmsL + 2.6097574011 * lmsM - 0.3413193965 * lmsS
        val linB = -0.0041960863 * lmsL - 0.7034186147 * lmsM + 1.7076147010 * lmsS

        fun linearToSrgb(u: Double): Float {
            val clamped = u.coerceIn(0.0, 1.0)
            val srgb = if (clamped <= 0.0031308) {
                12.92 * clamped
            } else {
                1.055 * clamped.pow(1.0 / 2.4) - 0.055
            }
            return srgb.toFloat().coerceIn(0f, 1f)
        }

        return Color(
            red = linearToSrgb(linR),
            green = linearToSrgb(linG),
            blue = linearToSrgb(linB),
            alpha = a
        )
    }

    private fun parseAngleDeg(raw: String): Float? {
        val s = raw.trim().lowercase()
        return when {
            s.endsWith("deg") -> s.removeSuffix("deg").toFloatOrNull()
            s.endsWith("rad") -> s.removeSuffix("rad").toFloatOrNull()?.times((180.0 / PI).toFloat())
            s.endsWith("turn") -> s.removeSuffix("turn").toFloatOrNull()?.times(360f)
            else -> s.toFloatOrNull()
        }
    }

    private fun parseAlpha(raw: String?): Float? {
        val s = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return if (s.endsWith("%")) {
            s.removeSuffix("%").toFloatOrNull()?.div(100f)?.coerceIn(0f, 1f)
        } else {
            s.toFloatOrNull()?.coerceIn(0f, 1f)
        }
    }
}
