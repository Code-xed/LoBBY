package app.localbridge.desktop.core

import app.localbridge.shared.TransferFileInfo
import org.json.JSONObject
import java.io.File
import java.net.URLDecoder
import java.nio.file.Files
import java.util.Locale

data class PairingRequestUi(
    val nonce: String,
    val peerId: String,
    val peerName: String,
    val code: String
)

data class IncomingOfferUi(
    val id: String,
    val senderName: String,
    val files: List<TransferFileInfo>,
    val totalBytes: Long,
    val receivedBytes: Long,
    val status: String
) {
    val progress: Float
        get() = if (totalBytes <= 0L) 0f else (receivedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
}

data class SendUiState(
    val deviceName: String,
    val status: String,
    val totalBytes: Long = 0L,
    val transferredBytes: Long = 0L,
    val speedBytesPerSecond: Double = 0.0,
    val etaSeconds: Long? = null,
    val currentFile: String = "",
    val paused: Boolean = false,
    val finished: Boolean = false,
    val error: String? = null
) {
    val progress: Float
        get() = if (totalBytes <= 0L) 0f else (transferredBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
}

data class PairCodeUi(
    val peerName: String,
    val code: String
)

internal fun identityJson(identity: LocalIdentity, name: String): JSONObject = JSONObject()
    .put("deviceId", identity.deviceId)
    .put("publicKey", identity.publicKey)
    .put("name", name)
    .put("protocol", 1)

/**
 * Quotes a string the way Android's `org.json.JSONStringer` does, including the
 * `\/` escape. Transfer request signatures cover the serialized file list, and
 * Android re-serializes that list while verifying, so byte parity matters.
 */
internal fun androidJsonQuote(value: String): String {
    val out = StringBuilder(value.length + 2)
    out.append('"')
    for (c in value) {
        when (c) {
            '"', '\\', '/' -> out.append('\\').append(c)
            '\t' -> out.append("\\t")
            '\b' -> out.append("\\b")
            '\n' -> out.append("\\n")
            '\r' -> out.append("\\r")
            '\u000C' -> out.append("\\f")
            else -> if (c.code <= 0x1F) {
                out.append("\\u")
                out.append(c.code.toString(16).padStart(4, '0'))
            } else {
                out.append(c)
            }
        }
    }
    return out.append('"').toString()
}

/** Serializes the transfer file list exactly as the Android sender does when signing. */
internal fun filesArrayJson(files: List<TransferFileInfo>): String = buildString {
    append('[')
    files.forEachIndexed { index, file ->
        if (index > 0) append(',')
        append("{\"name\":").append(androidJsonQuote(file.name))
        append(",\"size\":").append(file.size)
        append(",\"mime\":").append(androidJsonQuote(file.mimeType))
        append('}')
    }
    append(']')
}

internal fun TransferFileInfo.toJson(): JSONObject = JSONObject()
    .put("name", name)
    .put("size", size)
    .put("mime", mimeType)

internal fun parseFileInfo(item: JSONObject): TransferFileInfo = TransferFileInfo(
    name = sanitizeFileName(item.getString("name")),
    size = item.getLong("size"),
    mimeType = item.optString("mime", "application/octet-stream")
)

internal fun queryParameter(rawQuery: String?, key: String): String? {
    if (rawQuery.isNullOrBlank()) return null
    return rawQuery.split('&').firstOrNull { it.substringBefore('=') == key }
        ?.substringAfter('=', "")
        ?.let { URLDecoder.decode(it, Charsets.UTF_8) }
}

internal fun sanitizeFileName(raw: String): String {
    var name = raw.substringAfterLast('/').substringAfterLast('\\')
    name = name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_")
        .trim()
        .trimEnd('.', ' ')
    if (name.isBlank() || name == "." || name == "..") name = "lobby-file"
    val reserved = setOf(
        "CON", "PRN", "AUX", "NUL",
        "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
        "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9"
    )
    val stem = name.substringBeforeLast('.', name).uppercase()
    if (stem in reserved) name = "_$name"
    return name.take(180).ifBlank { "lobby-file" }
}

internal fun uniqueFile(directory: File, original: String): File {
    directory.mkdirs()
    val safe = sanitizeFileName(original)
    var candidate = File(directory, safe)
    if (!candidate.exists()) return candidate
    val dot = safe.lastIndexOf('.')
    val base = if (dot > 0) safe.substring(0, dot) else safe
    val extension = if (dot > 0) safe.substring(dot) else ""
    var index = 1
    while (index < 10_000) {
        candidate = File(directory, "$base ($index)$extension")
        if (!candidate.exists()) return candidate
        index++
    }
    return File(directory, "$base-${System.currentTimeMillis()}$extension")
}

internal fun mimeTypeOf(file: File): String =
    runCatching { Files.probeContentType(file.toPath()) }.getOrNull()
        ?: when (file.extension.lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "mp4" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "mp3" -> "audio/mpeg"
            "pdf" -> "application/pdf"
            "zip" -> "application/zip"
            "apk" -> "application/vnd.android.package-archive"
            "txt" -> "text/plain"
            else -> "application/octet-stream"
        }

internal fun formatBytes(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0)
    bytes < 1024L * 1024L * 1024L -> String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0))
    else -> String.format(Locale.ROOT, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
}
