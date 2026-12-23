package app.localbridge.shared

/** Compact transport presentation used by the Transfers device grid and details. */
enum class DeviceTransportUi(
    val badge: String,
    val title: String,
    val detail: String
) {
    DIRECT_P2P("P2P", "Direct P2P", "Relay-free encrypted QUIC"),
    WIFI_DIRECT("Wi-Fi Direct", "Wi-Fi Direct", "Direct 5 GHz peer-to-peer"),
    LAN("LAN", "LAN", "Local Wi-Fi or hotspot")
}

fun deviceTransportForHost(host: String): DeviceTransportUi = when {
    host.startsWith("remotep2p://") -> DeviceTransportUi.DIRECT_P2P
    host.startsWith("p2p://") -> DeviceTransportUi.WIFI_DIRECT
    else -> DeviceTransportUi.LAN
}

fun DiscoveredDevice.transportUi(): DeviceTransportUi = deviceTransportForHost(host)

fun DiscoveredDevice.cleanDisplayName(): String =
    name.removePrefix("LOBBY-").removePrefix("LoBBY-").trim().ifBlank { name }

fun DiscoveredDevice.detailAddress(): String = when (transportUi()) {
    DeviceTransportUi.DIRECT_P2P -> host.removePrefix("remotep2p://")
    DeviceTransportUi.WIFI_DIRECT -> host.removePrefix("p2p://")
    DeviceTransportUi.LAN -> "$host:$port"
}
