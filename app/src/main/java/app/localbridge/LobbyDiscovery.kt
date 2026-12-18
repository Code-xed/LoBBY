package app.localbridge

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.core.LobbyDiscoveryCodec
import java.util.concurrent.ConcurrentHashMap

/**
 * Local-network discovery for LoBBY.
 *
 * This class only advertises/discovers an already-running TCP service. It does
 * not create a network, enable a hotspot, or depend on internet connectivity.
 * The service record is intentionally small and platform-neutral.
 */
class LobbyDiscovery(context: Context) : app.localbridge.shared.LobbyDiscoveryPort {
    companion object {
        const val SERVICE_TYPE = "_lobby._tcp."
    }

    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private val found = ConcurrentHashMap<String, app.localbridge.shared.DiscoveredDevice>()
    @Volatile private var onDevicesChanged: ((List<app.localbridge.shared.DiscoveredDevice>) -> Unit)? = null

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
        val isTablet = appContext.resources.configuration.smallestScreenWidthDp >= 600
        val displayName = deviceName.removePrefix("LoBBY-").take(48)
        val attributes = LobbyDiscoveryCodec.attributes(
            LobbyDiscoveryCodec.Advertisement(
                deviceName = deviceName,
                sharePath = sharePath,
                deviceId = deviceId,
                platform = if (isTablet) DevicePlatform.TABLET else DevicePlatform.ANDROID,
                avatarId = avatarId,
                avatarColorId = avatarColorId,
                wifiCapability = WifiCapabilityProbe.probeLocal(appContext)
            )
        )
        val service = NsdServiceInfo().apply {
            serviceName = "LoBBY-$displayName"
            serviceType = SERVICE_TYPE
            setPort(port)
            attributes.forEach { (key, value) -> setAttribute(key, value) }
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        try {
            manager.registerService(service, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
            registrationListener = null
        }
    }

    @Synchronized
    override fun startDiscovery(onChanged: (List<app.localbridge.shared.DiscoveredDevice>) -> Unit) {
        stopDiscovery()
        found.clear()
        onDevicesChanged = onChanged
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { stopDiscovery() }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) { stopDiscovery() }
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                found.remove(serviceInfo.serviceName)
                publish()
            }
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (serviceInfo.serviceType.trimEnd('.') != SERVICE_TYPE.trimEnd('.')) return
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        manager.registerServiceInfoCallback(
                            serviceInfo,
                            java.util.concurrent.Executor { it.run() },
                            object : NsdManager.ServiceInfoCallback {
                                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit
                                override fun onServiceUpdated(info: NsdServiceInfo) {
                                    handleResolvedService(info)
                                    runCatching { manager.unregisterServiceInfoCallback(this) }
                                }
                                override fun onServiceLost() = Unit
                                override fun onServiceInfoCallbackUnregistered() = Unit
                            }
                        )
                    } else {
                        @Suppress("DEPRECATION")
                        manager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                            override fun onServiceResolved(info: NsdServiceInfo) {
                                handleResolvedService(info)
                            }
                        })
                    }
                } catch (_: Exception) { }
            }
        }
        discoveryListener = listener
        try {
            manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
            discoveryListener = null
        }
    }

    private fun handleResolvedService(info: NsdServiceInfo) {
        val host = if (Build.VERSION.SDK_INT >= 34) {
            (info.hostAddresses.firstOrNull { it is java.net.Inet4Address }
                ?: info.hostAddresses.firstOrNull())?.hostAddress
        } else {
            @Suppress("DEPRECATION")
            info.host?.hostAddress
        } ?: return
        val attributes = info.attributes.mapValues { (_, value) -> value.toString(Charsets.UTF_8) }
        found[info.serviceName] = LobbyDiscoveryCodec.parse(
            serviceName = info.serviceName,
            host = host,
            port = info.port,
            attributes = attributes
        ) ?: return
        publish()
    }

    private fun publish() {
        onDevicesChanged?.invoke(found.values.sortedBy { it.name.lowercase() })
    }

    @Synchronized
    override fun stopDiscovery() {
        val listener = discoveryListener ?: return
        discoveryListener = null
        try { manager.stopServiceDiscovery(listener) } catch (_: Exception) { }
        found.clear()
        onDevicesChanged?.invoke(emptyList())
        onDevicesChanged = null
    }

    @Synchronized
    override fun stopAdvertising() {
        val listener = registrationListener ?: return
        registrationListener = null
        try { manager.unregisterService(listener) } catch (_: Exception) { }
    }

    override fun stop() {
        stopDiscovery()
        stopAdvertising()
    }
}
