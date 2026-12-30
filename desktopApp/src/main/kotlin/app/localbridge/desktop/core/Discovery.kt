package app.localbridge.desktop.core

import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.LobbyDiscoveryPort
import app.localbridge.shared.core.LobbyDiscoveryCodec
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
            val properties = LobbyDiscoveryCodec.attributes(
                LobbyDiscoveryCodec.Advertisement(
                    deviceName = deviceName,
                    sharePath = sharePath,
                    deviceId = deviceId,
                    platform = DesktopPlatform.current,
                    avatarId = avatarId,
                    avatarColorId = avatarColorId
                )
            ).toMutableMap()
            val info = ServiceInfo.create(
                SERVICE_TYPE,
                LobbyDiscoveryCodec.serviceInstanceName(deviceName, deviceId),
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
                    val attributes = buildMap<String, String> {
                        LobbyDiscoveryCodec.TXT_KEYS.forEach { key ->
                            info.getPropertyString(key)?.let { put(key, it) }
                        }
                    }
                    found[info.name] = LobbyDiscoveryCodec.parse(
                        serviceName = info.name,
                        host = host,
                        port = info.port,
                        attributes = attributes,
                        ownDeviceId = advertisedDeviceId
                    ) ?: return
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
