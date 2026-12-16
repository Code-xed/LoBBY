package app.localbridge.desktop.core

import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Matches the Android sender's pre-transfer preview contract: the first image in
 * a transfer is embedded as a small base64 JPEG so the receiver can show it
 * before any encrypted bytes arrive. Old peers ignore the extra JSON field.
 */
internal fun encodeTransferPreview(file: File, mimeType: String): String? {
    if (!mimeType.startsWith("image/")) return null
    return try {
        val source = ImageIO.read(file) ?: return null
        val scale = minOf(1.0, MAX_PREVIEW_EDGE.toDouble() / max(source.width, source.height))
        val width = (source.width * scale).roundToInt().coerceAtLeast(1)
        val height = (source.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val graphics = scaled.createGraphics()
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            graphics.color = Color.WHITE
            graphics.fillRect(0, 0, width, height)
            graphics.drawImage(source, 0, 0, width, height, null)
        } finally {
            graphics.dispose()
        }

        var quality = 0.78f
        while (quality >= 0.52f) {
            val bytes = jpegBytes(scaled, quality) ?: return null
            if (bytes.size <= MAX_PREVIEW_BYTES) {
                return Base64.getEncoder().encodeToString(bytes)
            }
            quality -= 0.13f
        }
        null
    } catch (_: Exception) {
        null
    }
}

/** Decodes a sender-provided preview; returns null for malformed or oversized payloads. */
fun decodeTransferPreview(encoded: String?): BufferedImage? {
    if (encoded.isNullOrBlank() || encoded.length > 400_000) return null
    return try {
        val bytes = Base64.getMimeDecoder().decode(encoded)
        if (bytes.size > 300_000) null else ImageIO.read(ByteArrayInputStream(bytes))
    } catch (_: Exception) {
        null
    }
}

private fun jpegBytes(image: BufferedImage, quality: Float): ByteArray? {
    val writers = ImageIO.getImageWritersByFormatName("jpg")
    if (!writers.hasNext()) return null
    val writer = writers.next()
    val output = ByteArrayOutputStream()
    val stream = ImageIO.createImageOutputStream(output) ?: return null
    return try {
        writer.output = stream
        val param = writer.defaultWriteParam
        if (param.canWriteCompressed()) {
            param.compressionMode = ImageWriteParam.MODE_EXPLICIT
            param.compressionQuality = quality
        }
        writer.write(null, IIOImage(image, null, null), param)
        stream.flush()
        output.toByteArray()
    } catch (_: Exception) {
        null
    } finally {
        runCatching { stream.close() }
        writer.dispose()
    }
}

private const val MAX_PREVIEW_BYTES = 220_000
private const val MAX_PREVIEW_EDGE = 480
