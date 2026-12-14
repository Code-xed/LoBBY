package app.localbridge

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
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
        val service = NsdServiceInfo().apply {
            serviceName = "LoBBY-$displayName"
            serviceType = SERVICE_TYPE
            setPort(port)
            setAttribute("path", sharePath)
            setAttribute("name", displayName)
            setAttribute("plat", if (isTablet) "tablet" else "android")
            setAttribute("wcap", WifiCapabilityProbe.probeLocal(appContext).toTxt())
            setAttribute("av", app.localbridge.shared.ProfileAvatarPreset.fromId(avatarId).id)
            setAttribute("ac", app.localbridge.shared.ProfileAvatarColorPreset.fromId(avatarColorId).id)
            deviceId?.let { setAttribute("id", it.take(64)) }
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
        if (info.port !in 1..65535) return
        val advertisedPath = info.attributes["path"]?.toString(Charsets.UTF_8)
            ?.takeIf { it.matches(Regex("/[A-Za-z0-9_/-]+")) && !it.contains("//") }
            ?: "/files"
        val advertisedId = info.attributes["id"]?.toString(Charsets.UTF_8)?.takeIf { it.matches(Regex("[a-fA-F0-9]{16,64}")) }
        val advertisedPlatform = app.localbridge.shared.DevicePlatform.fromTxt(
            info.attributes["plat"]?.toString(Charsets.UTF_8)
        )
        val advertisedWifi = app.localbridge.shared.WifiCapabilityInfo.fromTxt(
            info.attributes["wcap"]?.toString(Charsets.UTF_8)
        )
        val advertisedName = info.attributes["name"]?.toString(Charsets.UTF_8)
            ?.removePrefix("LoBBY-")
            ?.trim()
            ?.take(48)
            ?.takeIf { it.isNotBlank() }
            ?.let { "LoBBY-$it" }
            ?: info.serviceName
        val advertisedAvatar = app.localbridge.shared.ProfileAvatarPreset.fromId(
            info.attributes["av"]?.toString(Charsets.UTF_8)
        ).id
        val advertisedAvatarColor = app.localbridge.shared.ProfileAvatarColorPreset.fromId(
            info.attributes["ac"]?.toString(Charsets.UTF_8)
        ).id
        found[info.serviceName] = app.localbridge.shared.DiscoveredDevice(
            name = advertisedName,
            host = host,
            port = info.port,
            sharePath = advertisedPath,
            deviceId = advertisedId,
            platform = advertisedPlatform,
            wifiCapability = advertisedWifi,
            avatarId = advertisedAvatar,
            avatarColorId = advertisedAvatarColor
        )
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
