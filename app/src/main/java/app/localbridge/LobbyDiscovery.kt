package app.localbridge

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.core.LobbyApi
import app.localbridge.shared.core.LobbyDiscoveryCodec
import app.localbridge.shared.core.LobbyIdentityCrypto
import app.localbridge.shared.core.LobbyPorts
import app.localbridge.shared.core.LobbyProtocolJson
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Local-network discovery for LoBBY.
 *
 * This class only advertises/discovers an already-running TCP service. It does
 * not create a network, enable a hotspot, or depend on internet connectivity.
 * The service record is intentionally small and platform-neutral.
 *
 * Android NSD/mDNS remains the primary LAN discovery mechanism. Two LoBBY
 * installations in different Android profiles on the same device share one
 * network stack, but the platform mDNS responder does not reliably deliver one
 * profile's local advertisement to the other. A bounded loopback probe of the
 * LoBBY port range finds those local siblings and verifies their identity, then
 * merges them with the mDNS results without changing cross-device discovery.
 */
class LobbyDiscovery(context: Context) : app.localbridge.shared.LobbyDiscoveryPort {
    companion object {
        const val SERVICE_TYPE = "_lobby._tcp."
        const val PROBE_HEADER = "X-Lobby-Discovery-Probe"

        private const val LOCAL_PROBE_HOST = "127.0.0.1"
        private const val LOCAL_PROBE_CONNECT_TIMEOUT_MS = 250
        private const val LOCAL_PROBE_READ_TIMEOUT_MS = 500
        private const val LOCAL_PROBE_MAX_BYTES = 16 * 1024
        private const val LOCAL_PROBE_INTERVAL_MS = 2_000L
        private const val LOCAL_PROBE_MISS_LIMIT = 2
    }

    private val appContext = context.applicationContext
    private val manager = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private val found = ConcurrentHashMap<String, DiscoveredDevice>()
    private val localFound = ConcurrentHashMap<Int, DiscoveredDevice>()
    private var localProbeToken: AtomicBoolean? = null
    private var localProbeThread: Thread? = null
    @Volatile private var onDevicesChanged: ((List<DiscoveredDevice>) -> Unit)? = null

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
            serviceName = LobbyDiscoveryCodec.serviceInstanceName(deviceName, deviceId)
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
    override fun startDiscovery(onChanged: (List<DiscoveredDevice>) -> Unit) {
        stopDiscovery()
        found.clear()
        localFound.clear()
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
        startLocalProbe()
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

    private fun startLocalProbe() {
        stopLocalProbeLocked()
        val token = AtomicBoolean(true)
        val ports = LobbyPorts.localDiscoveryCandidates()
        val thread = Thread({
            val ownDeviceId = runCatching { LobbyIdentity.get(appContext).deviceId }.getOrNull()
            var lastPublished: Map<Int, DiscoveredDevice> = emptyMap()
            val misses = HashMap<Int, Int>()
            while (token.get()) {
                val scanned = HashMap<Int, DiscoveredDevice>()
                for (port in ports) {
                    if (!token.get()) break
                    probeLocalIdentity(port, ownDeviceId)?.let { scanned[port] = it }
                }
                if (!token.get()) break
                synchronized(this@LobbyDiscovery) {
                    if (localProbeToken !== token || !token.get()) return@synchronized
                    for (port in ports) {
                        val device = scanned[port]
                        if (device != null) {
                            misses.remove(port)
                            localFound[port] = device
                        } else if (localFound.containsKey(port)) {
                            val missesSoFar = (misses[port] ?: 0) + 1
                            if (missesSoFar >= LOCAL_PROBE_MISS_LIMIT) {
                                localFound.remove(port)
                                misses.remove(port)
                            } else {
                                misses[port] = missesSoFar
                            }
                        }
                    }
                    val snapshot = localFound.toMap()
                    if (snapshot != lastPublished) {
                        lastPublished = snapshot
                        publish()
                    }
                }
                if (!token.get()) break
                try {
                    Thread.sleep(LOCAL_PROBE_INTERVAL_MS)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }, "LOBBY-local-discovery").apply { isDaemon = true }
        localProbeToken = token
        localProbeThread = thread
        thread.start()
    }

    private fun probeLocalIdentity(port: Int, ownDeviceId: String?): DiscoveredDevice? {
        val connection = try {
            (URL("http://$LOCAL_PROBE_HOST:$port${LobbyApi.IDENTITY}")
                .openConnection(Proxy.NO_PROXY) as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                useCaches = false
                connectTimeout = LOCAL_PROBE_CONNECT_TIMEOUT_MS
                readTimeout = LOCAL_PROBE_READ_TIMEOUT_MS
                setRequestProperty(PROBE_HEADER, "1")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Connection", "close")
            }
        } catch (_: Exception) {
            return null
        }
        return try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            if (connection.contentLengthLong > LOCAL_PROBE_MAX_BYTES) return null
            val bytes = readBounded(connection.inputStream, LOCAL_PROBE_MAX_BYTES) ?: return null
            val json = JSONObject(String(bytes, Charsets.UTF_8))
            val identity = LobbyProtocolJson.parsePeerIdentity(json, fallbackName = "LoBBY device")
            if (identity.publicKey.isBlank() || identity.publicKey.length > 8192) return null
            if (LobbyIdentityCrypto.deviceId(identity.publicKey) != identity.deviceId) return null
            val isTablet = appContext.resources.configuration.smallestScreenWidthDp >= 600
            val attributes = mapOf(
                "name" to identity.name,
                "path" to json.optString("sharePath", "/files"),
                "plat" to if (isTablet) DevicePlatform.TABLET.txtKey else DevicePlatform.ANDROID.txtKey,
                "av" to identity.avatarId,
                "ac" to identity.avatarColorId,
                "id" to identity.deviceId
            )
            val parsed = LobbyDiscoveryCodec.parse(
                serviceName = identity.name,
                host = LOCAL_PROBE_HOST,
                port = port,
                attributes = attributes,
                ownDeviceId = ownDeviceId
            ) ?: return null
            if (parsed.deviceId != identity.deviceId) return null
            parsed
        } catch (_: Exception) {
            null
        } finally {
            connection.disconnect()
        }
    }

    private fun readBounded(input: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        input.use { stream ->
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                if (read == 0) continue
                if (out.size() + read > maxBytes) return null
                out.write(buffer, 0, read)
            }
        }
        return out.toByteArray()
    }

    private fun stopLocalProbeLocked() {
        localProbeToken?.set(false)
        localProbeToken = null
        localProbeThread?.interrupt()
        localProbeThread = null
        localFound.clear()
    }

    private fun publish() {
        val merged = LinkedHashMap<String, DiscoveredDevice>()
        found.values.forEach { device ->
            val key = device.deviceId?.let { "id:$it" } ?: "addr:${device.host}:${device.port}"
            merged[key] = device
        }
        localFound.values.forEach { device ->
            val key = device.deviceId?.let { "id:$it" } ?: "addr:${device.host}:${device.port}"
            merged.putIfAbsent(key, device)
        }
        onDevicesChanged?.invoke(merged.values.sortedBy { it.name.lowercase() })
    }

    @Synchronized
    override fun stopDiscovery() {
        stopLocalProbeLocked()
        val listener = discoveryListener
        discoveryListener = null
        if (listener != null) {
            try { manager.stopServiceDiscovery(listener) } catch (_: Exception) { }
        }
        found.clear()
        val callback = onDevicesChanged
        onDevicesChanged = null
        callback?.invoke(emptyList())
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
