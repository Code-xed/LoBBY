package app.localbridge.shared.core

import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.WifiCapabilityInfo

/**
 * Shared mDNS TXT codec for `_lobby._tcp.` advertisements.
 *
 * Android advertises/parses through `NsdManager` and desktop through JmDNS, but
 * the TXT keys, normalization, and validation rules must stay identical so both
 * platforms discover each other reliably (and so iOS/macOS can share the same
 * rules later).
 */
object LobbyDiscoveryCodec {
    val TXT_KEYS: List<String> = listOf("path", "name", "plat", "av", "ac", "wcap", "id")

    data class Advertisement(
        val deviceName: String,
        val sharePath: String,
        val deviceId: String?,
        val platform: DevicePlatform,
        val avatarId: String = ProfileAvatarPreset.SIGIL.id,
        val avatarColorId: String = ProfileAvatarColorPreset.ACCENT.id,
        val wifiCapability: WifiCapabilityInfo? = null
    )

    fun attributes(advertisement: Advertisement): Map<String, String> = buildMap {
        put("path", advertisement.sharePath)
        put("name", advertisement.deviceName.removePrefix("LOBBY-").removePrefix("LoBBY-").trim().take(48))
        put("plat", advertisement.platform.txtKey)
        put("av", ProfileAvatarPreset.fromId(advertisement.avatarId).id)
        put("ac", ProfileAvatarColorPreset.fromId(advertisement.avatarColorId).id)
        advertisement.wifiCapability?.let { put("wcap", it.toTxt()) }
        advertisement.deviceId
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { put("id", it.take(64)) }
    }

    fun parse(
        serviceName: String,
        host: String?,
        port: Int,
        attributes: Map<String, String>,
        ownDeviceId: String? = null
    ): DiscoveredDevice? {
        val address = host?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (port !in 1..65535) return null

        val advertisedPath = attributes["path"]
            ?.takeIf { it.matches(Regex("/[A-Za-z0-9_/-]+")) && !it.contains("//") }
            ?: "/files"
        val advertisedId = attributes["id"]?.takeIf { it.matches(Regex("[a-fA-F0-9]{16,64}")) }
        if (!ownDeviceId.isNullOrBlank() && advertisedId == ownDeviceId) return null

        val advertisedName = attributes["name"]
            ?.removePrefix("LOBBY-")
            ?.removePrefix("LoBBY-")
            ?.trim()
            ?.take(48)
            ?.takeIf { it.isNotBlank() }
            ?.let { "LoBBY-$it" }
            ?: serviceName

        return DiscoveredDevice(
            name = advertisedName,
            host = address,
            port = port,
            sharePath = advertisedPath,
            deviceId = advertisedId,
            platform = DevicePlatform.fromTxt(attributes["plat"]),
            wifiCapability = WifiCapabilityInfo.fromTxt(attributes["wcap"]),
            avatarId = ProfileAvatarPreset.fromId(attributes["av"]).id,
            avatarColorId = ProfileAvatarColorPreset.fromId(attributes["ac"]).id
        )
    }
}
