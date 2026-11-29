package app.localbridge.shared

import kotlin.math.roundToLong

fun formatDecimalOne(value: Double): String {
    val tenths = (value * 10.0).roundToLong()
    val whole = tenths / 10L
    val frac = kotlin.math.abs(tenths % 10L)
    return "$whole.$frac"
}

fun formatDecimalTwo(value: Double): String {
    val hundredths = (value * 100.0).roundToLong()
    val whole = hundredths / 100L
    val frac = kotlin.math.abs(hundredths % 100L).toString().padStart(2, '0')
    return "$whole.$frac"
}

fun formatSpeed(bytesPerSecond: Double): String {
    if (bytesPerSecond <= 0.0) return "Starting…"
    val mb = bytesPerSecond / 1_000_000.0
    return if (mb >= 1.0) "${formatDecimalOne(mb)} MB/s" else "${(bytesPerSecond / 1024.0).roundToLong()} KB/s"
}

fun formatDuration(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val hours = safe / 3600L
    val minutes = (safe % 3600L) / 60L
    val remaining = safe % 60L
    return when {
        hours > 0L -> "${hours}h ${minutes}m"
        minutes > 0L -> "${minutes}m ${remaining}s"
        else -> "${remaining}s"
    }
}

fun formatFileSize(size: Long): String {
    if (size < 0L) return "Size unavailable"
    if (size < 1024L) return "$size B"
    val kb = size / 1024.0
    if (kb < 1024.0) return "${formatDecimalOne(kb)} KB"
    val mb = kb / 1024.0
    if (mb < 1024.0) return "${formatDecimalOne(mb)} MB"
    return "${formatDecimalTwo(mb / 1024.0)} GB"
}

fun normalizeSharePath(value: String): String {
    val cleaned = value.trim().ifBlank { "/files" }
    val withSlash = if (cleaned.startsWith('/')) cleaned else "/$cleaned"
    val normalized = withSlash.trimEnd('/').ifBlank { "/files" }
    require(normalized.matches(Regex("/[A-Za-z0-9_/-]+")) && !normalized.contains("//") && normalized.split('/').none { it == "." || it == ".." }) {
        "Use letters, numbers, hyphens, underscores, and slashes in the share path"
    }
    require(normalized != "/" && normalized != "/api" && normalized != "/api/files") {
        "Choose a share path other than /, /api, or /api/files"
    }
    return normalized
}

fun sanitizeIncomingFileName(value: String): String {
    val cleaned = value.replace('/', '_').replace('\\', '_').trim()
    require(cleaned.isNotBlank() && cleaned != "." && cleaned != "..") { "Invalid filename" }
    return cleaned.take(240)
}
