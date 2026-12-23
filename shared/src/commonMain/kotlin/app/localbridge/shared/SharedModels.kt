package app.localbridge.shared

data class TransferFileInfo(
    val name: String,
    val size: Long,
    val mimeType: String,
    /** Optional sender-generated image thumbnail, base64-encoded JPEG. */
    val preview: String? = null
)

data class TransferHistoryEntry(
    val id: String,
    val name: String,
    val sender: String,
    val size: Long,
    val mimeType: String,
    val timestamp: Long,
    val status: String,
    val uri: String = "",
    val direction: String = "in"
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
    WORMY_LINE("Wormy line", "Animated wave"),
    SMOOTH_PILL("Smooth pill", "Solid bar"),
    SEGMENTED("Segmented", "Stepped blocks"),
    PULSE_TRACK("Pulse glow", "Pulsing track")
}

enum class RadarStyle(val title: String, val subtitle: String) {
    POND_RADAR("Pond Radar", "Concentric ripples"),
    CIRCUIT_FLASH("Circuit Flash", "Dot-matrix field")
}

enum class DiscoveryTransportMode(val title: String, val subtitle: String) {
    LAN_MDNS("Local Wi-Fi / Hotspot", "Discover devices on the same network"),
    WIFI_DIRECT("Wi-Fi Direct (5 GHz)", "Direct 5 GHz peer-to-peer without a router"),
    REMOTE_P2P("Direct P2P", "Relay-free direct QUIC over internet")
}

data class WebdavInterfaceInfo(
    val id: String,
    val name: String
)

enum class DevicePlatform(val txtKey: String, val label: String) {
    ANDROID("android", "Android"),
    IOS("ios", "iPhone / iOS"),
    TABLET("tablet", "Tablet"),
    WINDOWS("windows", "Windows"),
    LINUX("linux", "Linux"),
    MACOS("macos", "macOS"),
    UNKNOWN("unknown", "Device");

    companion object {
        fun fromTxt(raw: String?): DevicePlatform {
            val normalized = raw?.trim()?.lowercase() ?: return UNKNOWN
            return when (normalized) {
                "android", "android-phone", "phone" -> ANDROID
                "ios", "iphone", "iphoneos" -> IOS
                "tablet", "ipad", "ipados", "android-tablet" -> TABLET
                "windows", "win", "win32", "win64" -> WINDOWS
                "linux", "ubuntu", "debian", "fedora", "arch" -> LINUX
                "macos", "mac", "darwin", "osx" -> MACOS
                else -> values().firstOrNull { it.txtKey == normalized } ?: UNKNOWN
            }
        }
    }
}

enum class ProfileAvatarPreset(val id: String, val label: String) {
    SIGIL("sigil", "Sigil"),
    USER("user", "Person"),
    ROBOT("robot", "Bot"),
    CAT("cat", "Cat"),
    GHOST("ghost", "Ghost"),
    ALIEN("alien", "Alien"),
    PLANET("planet", "Orbit"),
    SPARKLE("sparkle", "Spark");

    companion object {
        fun fromId(raw: String?): ProfileAvatarPreset {
            val key = raw?.trim()?.lowercase() ?: return SIGIL
            return values().firstOrNull { it.id == key } ?: SIGIL
        }
    }
}

enum class ProfileAvatarColorPreset(val id: String, val label: String) {
    ACCENT("accent", "Theme Accent"),
    OCEAN("ocean", "Ocean"),
    AURORA("aurora", "Aurora"),
    SUNSET("sunset", "Sunset"),
    ROSE("rose", "Rose"),
    VIOLET("violet", "Violet"),
    MINT("mint", "Mint");

    companion object {
        fun fromId(raw: String?): ProfileAvatarColorPreset {
            val key = raw?.trim()?.lowercase() ?: return ACCENT
            return values().firstOrNull { it.id == key } ?: ACCENT
        }
    }
}

data class LocalProfile(
    val displayName: String,
    val avatarId: String = ProfileAvatarPreset.SIGIL.id,
    val avatarColorId: String = ProfileAvatarColorPreset.ACCENT.id
)

enum class WifiBandCapability(val rank: Int, val label: String) {
    BAND_2_4_GHZ(1, "2.4 GHz"),
    BAND_5_GHZ(2, "5 GHz"),
    BAND_6_GHZ(3, "6 GHz")
}

enum class WifiStandardCapability(val gen: Int, val label: String) {
    WIFI_4(4, "Wi-Fi 4"),
    WIFI_5(5, "Wi-Fi 5"),
    WIFI_6(6, "Wi-Fi 6"),
    WIFI_7(7, "Wi-Fi 7")
}

data class WifiCapabilityInfo(
    val maxBand: WifiBandCapability = WifiBandCapability.BAND_2_4_GHZ,
    val maxStandard: WifiStandardCapability = WifiStandardCapability.WIFI_4,
    val activeFreqMhz: Int = 0,
    val linkSpeedMbps: Int = 0
) {
    val activeBand: WifiBandCapability?
        get() = when {
            activeFreqMhz in 2400..2500 -> WifiBandCapability.BAND_2_4_GHZ
            activeFreqMhz in 4900..5900 -> WifiBandCapability.BAND_5_GHZ
            activeFreqMhz in 5925..7125 -> WifiBandCapability.BAND_6_GHZ
            else -> null
        }

    val summaryLabel: String
        get() = buildString {
            append("${maxBand.label} · ${maxStandard.label}")
            if (activeFreqMhz > 0) {
                append(" (active ${activeBand?.label ?: "${activeFreqMhz} MHz"}")
                if (linkSpeedMbps > 0) append(" @ $linkSpeedMbps Mbps")
                append(")")
            }
        }

    fun toTxt(): String = "${maxBand.rank}:${maxStandard.gen}:$activeFreqMhz:$linkSpeedMbps"

    companion object {
        fun fromTxt(raw: String?): WifiCapabilityInfo? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.trim().split(':')
            if (parts.size < 2) return null
            val bandRank = parts[0].toIntOrNull() ?: return null
            val stdGen = parts[1].toIntOrNull() ?: return null
            val freq = parts.getOrNull(2)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            val speed = parts.getOrNull(3)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
            val band = WifiBandCapability.values().firstOrNull { it.rank == bandRank } ?: WifiBandCapability.BAND_2_4_GHZ
            val std = WifiStandardCapability.values().firstOrNull { it.gen == stdGen } ?: WifiStandardCapability.WIFI_4
            return WifiCapabilityInfo(band, std, freq, speed)
        }
    }
}

data class WifiLinkNegotiation(
    val mutualBand: WifiBandCapability,
    val mutualStandard: WifiStandardCapability,
    val activeFreqMhz: Int,
    val linkSpeedMbps: Int,
    val isSuboptimalOn24Ghz: Boolean
) {
    val mutualLabel: String get() = "${mutualBand.label} · ${mutualStandard.label}"

    companion object {
        fun negotiate(local: WifiCapabilityInfo?, peer: WifiCapabilityInfo?): WifiLinkNegotiation? {
            if (local == null || peer == null) return null
            val band = if (local.maxBand.rank <= peer.maxBand.rank) local.maxBand else peer.maxBand
            val std = if (local.maxStandard.gen <= peer.maxStandard.gen) local.maxStandard else peer.maxStandard
            val activeFreq = if (local.activeFreqMhz > 0) local.activeFreqMhz else peer.activeFreqMhz
            val speed = if (local.linkSpeedMbps > 0) local.linkSpeedMbps else peer.linkSpeedMbps
            val on24 = activeFreq in 2400..2500
            val canHigher = band.rank >= WifiBandCapability.BAND_5_GHZ.rank
            return WifiLinkNegotiation(
                mutualBand = band,
                mutualStandard = std,
                activeFreqMhz = activeFreq,
                linkSpeedMbps = speed,
                isSuboptimalOn24Ghz = on24 && canHigher
            )
        }
    }
}

data class DiscoveredDevice(
    val name: String,
    val host: String,
    val port: Int,
    val sharePath: String = "/files",
    val deviceId: String? = null,
    val platform: DevicePlatform = DevicePlatform.UNKNOWN,
    val wifiCapability: WifiCapabilityInfo? = null,
    val avatarId: String = ProfileAvatarPreset.SIGIL.id,
    val avatarColorId: String = ProfileAvatarColorPreset.ACCENT.id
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
    val addedAt: Long,
    val avatarId: String = ProfileAvatarPreset.SIGIL.id,
    val avatarColorId: String = ProfileAvatarColorPreset.ACCENT.id
)

/** Explicit lifecycle phase for an outgoing native transfer (S5). */
enum class SendPhase(val label: String) {
    PREPARING("Preparing files…"),
    CONNECTING("Connecting…"),
    PAIRING("Pairing…"),
    AWAITING_ACCEPTANCE("Waiting for approval…"),
    SENDING("Sending…"),
    FINALIZING("Finalizing…"),
    COMPLETED("Transfer complete"),
    DECLINED("Declined by receiver"),
    FAILED("Transfer failed"),
    CANCELLED("Transfer cancelled")
}

/** Receiver-side transfer snapshot shared by Android, desktop and future targets. */
data class IncomingTransferInfo(
    val id: String,
    val senderName: String,
    val files: List<TransferFileInfo>,
    val totalBytes: Long,
    val status: String,
    val senderId: String = "",
    val createdAt: Long = 0L,
    val receivedBytes: Long = 0L,
    val fileReceivedBytes: List<Long> = emptyList(),
    val speedBytesPerSecond: Double = 0.0,
    val etaSeconds: Long? = null
) {
    val progress: Float
        get() = if (totalBytes <= 0L) 0f else (receivedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
}

/** Lightweight UI summary of a persisted, resumable outgoing transfer. */
data class ResumableSendUi(
    val transferId: String,
    val receiverName: String,
    val fileCount: Int,
    val totalBytes: Long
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
    val error: String? = null,
    val phase: SendPhase? = null
) {
    fun resolvedPhase(): SendPhase {
        phase?.let { return it }
        val err = error?.lowercase()
        return when {
            err != null && "cancel" in err -> SendPhase.CANCELLED
            err != null && "declin" in err -> SendPhase.DECLINED
            err != null -> SendPhase.FAILED
            finished -> SendPhase.COMPLETED
            status.contains("finaliz", ignoreCase = true) -> SendPhase.FINALIZING
            status.contains("approv", ignoreCase = true) || status.contains("wait", ignoreCase = true) -> SendPhase.AWAITING_ACCEPTANCE
            status.contains("pair", ignoreCase = true) -> SendPhase.PAIRING
            status.contains("connect", ignoreCase = true) -> SendPhase.CONNECTING
            status.contains("prepar", ignoreCase = true) -> SendPhase.PREPARING
            else -> SendPhase.SENDING
        }
    }
}
