package app.localbridge.shared

data class TransferFileInfo(
    val name: String,
    val size: Long,
    val mimeType: String
)

data class TransferHistoryEntry(
    val id: String,
    val name: String,
    val sender: String,
    val size: Long,
    val mimeType: String,
    val timestamp: Long,
    val status: String,
    val uri: String = ""
)

/** User-facing performance presets. Limits are ceilings; the scheduler may use fewer workers. */
enum class TransferProfile(val title: String) {
    BATTERY_SAVER("Battery Saver"),
    BALANCED("Balanced"),
    PERFORMANCE("Performance"),
    MAXIMUM_THROUGHPUT("Maximum Throughput"),
    CUSTOM("Custom")
}

data class TransferTuning(
    val maxParallelFiles: Int = 3,
    val connectionsPerFile: Int = 2,
    val maxConnections: Int = 6,
    val chunkSizeMiB: Int = 8,
    val bufferKiB: Int = 256,
    val adaptive: Boolean = true,
    val automaticBenchmark: Boolean = true
) {
    fun normalized(): TransferTuning {
        val files = maxParallelFiles.coerceIn(1, 8)
        val perFile = connectionsPerFile.coerceIn(1, 8)
        val total = maxConnections.coerceIn(1, 24)
        return copy(
            maxParallelFiles = files,
            connectionsPerFile = perFile,
            maxConnections = total,
            chunkSizeMiB = chunkSizeMiB.coerceIn(1, 32),
            bufferKiB = bufferKiB.coerceIn(64, 1024)
        )
    }

    companion object {
        fun preset(profile: TransferProfile): TransferTuning = when (profile) {
            TransferProfile.BATTERY_SAVER -> TransferTuning(1, 1, 1, 4, 128, false, false)
            TransferProfile.BALANCED -> TransferTuning(2, 2, 4, 8, 256, true, true)
            TransferProfile.PERFORMANCE -> TransferTuning(2, 3, 6, 8, 256, true, true)
            TransferProfile.MAXIMUM_THROUGHPUT -> TransferTuning(3, 4, 8, 8, 512, true, true)
            TransferProfile.CUSTOM -> TransferTuning()
        }.normalized()
    }
}

data class PairBenchmark(
    val peerId: String,
    val direction: String,
    val bestMedianMBps: Double,
    val optimalConnections: Int,
    val optimalParallelFiles: Int,
    val chunkSizeMiB: Int,
    val testedAt: Long
)

enum class ProgressBarStyle(val title: String, val subtitle: String) {
    WORMY_LINE("Wormy line", "Expressive animated wave"),
    SMOOTH_PILL("Smooth pill", "Rounded solid capsule"),
    SEGMENTED("Segmented", "Crisp stepped blocks"),
    PULSE_TRACK("Pulse glow", "Track with active beacon")
}

data class WebdavInterfaceInfo(
    val id: String,
    val name: String
)

enum class DevicePlatform(val txtKey: String, val label: String) {
    ANDROID("android", "Android"),
    IOS("ios", "iOS"),
    WINDOWS("windows", "Windows"),
    LINUX("linux", "Linux"),
    MACOS("macos", "macOS"),
    UNKNOWN("unknown", "Device");

    companion object {
        fun fromTxt(raw: String?): DevicePlatform {
            val normalized = raw?.trim()?.lowercase() ?: return UNKNOWN
            return values().firstOrNull { it.txtKey == normalized } ?: UNKNOWN
        }
    }
}

data class DiscoveredDevice(
    val name: String,
    val host: String,
    val port: Int,
    val sharePath: String = "/files",
    val deviceId: String? = null,
    val platform: DevicePlatform = DevicePlatform.UNKNOWN
) {
    val baseUrl: String get() = "http://${if (host.contains(':')) "[$host]" else host}:$port"
}

data class DeviceIdentity(
    val deviceId: String,
    val publicKey: String
)

data class TrustedPeerInfo(
    val deviceId: String,
    val name: String,
    val publicKey: String,
    val addedAt: Long
)

data class TransferProgress(
    val status: String,
    val transferredBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSecond: Double = 0.0,
    val etaSeconds: Long? = null,
    val currentFile: String = "",
    val currentFileIndex: Int = 0,
    val fileCount: Int = 0,
    val completedFiles: Int = 0,
    val fileBytes: List<Long> = emptyList(),
    val fileTotalBytes: List<Long> = emptyList(),
    val finished: Boolean = false,
    val error: String? = null
)
