package app.localbridge.desktop.core

import app.localbridge.shared.core.LobbyFileNames
import java.io.File
import java.net.URLDecoder
import java.nio.file.Files

/** Progress for one file in an active outgoing transfer. */
data class SendFileUi(
    val name: String,
    val size: Long,
    val transferredBytes: Long = 0L
) {
    val done: Boolean get() = size <= 0L || transferredBytes >= size
    val progress: Float
        get() = if (size <= 0L) 1f else (transferredBytes.toFloat() / size).coerceIn(0f, 1f)
}

data class SendUiState(
    val deviceName: String,
    val status: String,
    val totalBytes: Long = 0L,
    val transferredBytes: Long = 0L,
    val speedBytesPerSecond: Double = 0.0,
    val etaSeconds: Long? = null,
    val currentFile: String = "",
    val files: List<SendFileUi> = emptyList(),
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

internal fun uniqueFile(directory: File, original: String, reserved: Set<String> = emptySet()): File {
    directory.mkdirs()
    val safe = sanitizeFileName(original)
    val name = LobbyFileNames.uniqueName(
        original = safe,
        exists = { candidate -> candidate in reserved || File(directory, candidate).exists() },
        onExhausted = {
            val dot = safe.lastIndexOf('.')
            val base = if (dot > 0) safe.substring(0, dot) else safe
            val extension = if (dot > 0) safe.substring(dot) else ""
            "$base-${System.currentTimeMillis()}$extension"
        }
    )
    return File(directory, name)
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
