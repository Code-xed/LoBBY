package app.localbridge.desktop.core

import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.LobbyDiscoveryPort
import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import java.util.concurrent.ConcurrentHashMap
import javax.jmdns.JmDNS
import javax.jmdns.ServiceEvent
import javax.jmdns.ServiceInfo
import javax.jmdns.ServiceListener

/**
 * Desktop implementation of the LoBBY mDNS discovery contract.
 *
 * Android advertises `_lobby._tcp.` through NsdManager; this uses JmDNS with the
 * same service type and TXT keys (path, plat, id), so both platforms see each
 * other on the same LAN.
 */
class DesktopDiscoveryPort : LobbyDiscoveryPort {
    private companion object {
        const val SERVICE_TYPE = "_lobby._tcp.local."
    }

    private val lock = Any()
    private val found = ConcurrentHashMap<String, DiscoveredDevice>()
    @Volatile private var jmDns: JmDNS? = null
    @Volatile private var serviceListener: ServiceListener? = null
    @Volatile private var registration: ServiceInfo? = null
    @Volatile private var onChanged: ((List<DiscoveredDevice>) -> Unit)? = null
    @Volatile private var advertisedDeviceId: String? = null

    @Synchronized
    override fun advertise(
        port: Int,
        deviceName: String,
        sharePath: String,
        deviceId: String?,
        avatarId: String,
        avatarColorId: String
    ) {
        stopAdvertising()
        advertisedDeviceId = deviceId
        runCatching {
            val dns = ensureDns()
            val properties = mutableMapOf<String, String>(
                "path" to sharePath,
                "name" to deviceName.removePrefix("LoBBY-").take(48),
                "plat" to DesktopPlatform.current.txtKey,
                "av" to avatarId.take(32),
                "ac" to avatarColorId.take(32)
            )
            deviceId?.takeIf { it.isNotBlank() }?.let { properties["id"] = it.take(64) }
            val info = ServiceInfo.create(
                SERVICE_TYPE,
                deviceName.take(50),
                port,
                0,
                0,
                properties
            )
            dns.registerService(info)
            registration = info
        }
    }

    @Synchronized
    override fun startDiscovery(onChanged: (List<DiscoveredDevice>) -> Unit) {
        stopDiscovery()
        found.clear()
        this.onChanged = onChanged
        runCatching {
            val dns = ensureDns()
            val listener = object : ServiceListener {
                override fun serviceAdded(event: ServiceEvent) {
                    runCatching { dns.requestServiceInfo(event.type, event.name) }
                }

                override fun serviceRemoved(event: ServiceEvent) {
                    found.remove(event.name)
                    publish()
                }

                override fun serviceResolved(event: ServiceEvent) {
                    val info = event.info ?: return
                    val host = info.inet4Addresses.firstOrNull()?.hostAddress
                        ?: info.inetAddresses.firstOrNull()?.hostAddress
                        ?: return
                    if (info.port !in 1..65535) return
                    val advertisedPath = info.getPropertyString("path")
                        ?.takeIf { it.matches(Regex("/[A-Za-z0-9_/-]+")) && !it.contains("//") }
                        ?: "/files"
                    val advertisedId = info.getPropertyString("id")
                        ?.takeIf { it.matches(Regex("[a-fA-F0-9]{16,64}")) }
                    if (!advertisedId.isNullOrBlank() && advertisedId == advertisedDeviceId) return
                    val advertisedName = info.getPropertyString("name")
                        ?.removePrefix("LoBBY-")
                        ?.trim()
                        ?.take(48)
                        ?.takeIf { it.isNotBlank() }
                        ?.let { "LoBBY-$it" }
                        ?: info.name
                    found[info.name] = DiscoveredDevice(
                        name = advertisedName,
                        host = host,
                        port = info.port,
                        sharePath = advertisedPath,
                        deviceId = advertisedId,
                        platform = DevicePlatform.fromTxt(info.getPropertyString("plat")),
                        avatarId = ProfileAvatarPreset.fromId(info.getPropertyString("av")).id,
                        avatarColorId = ProfileAvatarColorPreset.fromId(info.getPropertyString("ac")).id
                    )
                    publish()
                }
            }
            serviceListener = listener
            dns.addServiceListener(SERVICE_TYPE, listener)
        }
    }

    @Synchronized
    override fun stopDiscovery() {
        val dns = jmDns
        val listener = serviceListener
        serviceListener = null
        if (dns != null && listener != null) {
            runCatching { dns.removeServiceListener(SERVICE_TYPE, listener) }
        }
        found.clear()
        onChanged?.invoke(emptyList())
        onChanged = null
    }

    @Synchronized
    override fun stopAdvertising() {
        val dns = jmDns
        val info = registration
        registration = null
        if (dns != null && info != null) {
            runCatching { dns.unregisterService(info) }
        }
    }

    @Synchronized
    override fun stop() {
        stopDiscovery()
        stopAdvertising()
        runCatching { jmDns?.close() }
        jmDns = null
    }

    private fun ensureDns(): JmDNS {
        jmDns?.let { return it }
        return JmDNS.create().also { jmDns = it }
    }

    private fun publish() {
        val listener = onChanged ?: return
        listener(found.values.sortedBy { it.name.lowercase() })
    }
}
