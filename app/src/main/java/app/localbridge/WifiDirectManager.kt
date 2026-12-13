package app.localbridge

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.core.LobbyPorts
import app.localbridge.shared.WifiBandCapability
import app.localbridge.shared.WifiCapabilityInfo
import app.localbridge.shared.WifiStandardCapability

/**
 * Switchable 5 GHz Wi-Fi Direct (P2P) discovery and group manager.
 * Chains group setup -> peer discovery sequentially to avoid WifiP2pManager.BUSY (code 2),
 * and surfaces the live Group Owner IP (192.168.49.1) + SSID/passphrase for other devices.
 */
class WifiDirectManager(context: Context) {
    companion object {
        fun requiredPermission(): String = if (Build.VERSION.SDK_INT >= 33) {
            Manifest.permission.NEARBY_WIFI_DEVICES
        } else {
            Manifest.permission.ACCESS_FINE_LOCATION
        }

        fun hasRequiredPermissions(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, requiredPermission()) == PackageManager.PERMISSION_GRANTED
    }

    private val appContext = context.applicationContext
    private val manager: WifiP2pManager? =
        appContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var channel: WifiP2pManager.Channel? = null
    private var receiver: BroadcastReceiver? = null
    private var registered = false

    private var onPeersChanged: ((List<DiscoveredDevice>) -> Unit)? = null
    private var onConnectedPeer: ((DiscoveredDevice) -> Unit)? = null
    private var onHostGroupReady: ((goIp: String, ssid: String?, passphrase: String?) -> Unit)? = null
    private var onStatusChanged: ((String) -> Unit)? = null
    private var pendingTargetDevice: WifiP2pDevice? = null

    @SuppressLint("MissingPermission")
    fun start(
        asGroupHost: Boolean,
        onPeers: (List<DiscoveredDevice>) -> Unit,
        onConnected: (DiscoveredDevice) -> Unit,
        onHostReady: (goIp: String, ssid: String?, passphrase: String?) -> Unit = { _, _, _ -> },
        onStatus: (String) -> Unit
    ) {
        stop()
        val p2p = manager ?: run {
            onStatus("Wi-Fi Direct hardware unavailable")
            return
        }
        if (!hasRequiredPermissions(appContext)) {
            onStatus("Wi-Fi Direct permission required")
            return
        }

        onPeersChanged = onPeers
        onConnectedPeer = onConnected
        onHostGroupReady = onHostReady
        onStatusChanged = onStatus
        channel = p2p.initialize(appContext, Looper.getMainLooper(), null)

        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
        }

        val recv = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val ch = channel ?: return
                when (intent?.action) {
                    WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                        val state = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                        if (state != WifiP2pManager.WIFI_P2P_STATE_ENABLED) {
                            onStatusChanged?.invoke("Enable Wi-Fi to use Wi-Fi Direct")
                        }
                    }
                    WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                        if (!hasRequiredPermissions(appContext)) return
                        p2p.requestPeers(ch) { peerList ->
                            val devices = peerList.deviceList.map { d ->
                                DiscoveredDevice(
                                    name = d.deviceName.ifBlank { "LoBBY-P2P" },
                                    host = "p2p://${d.deviceAddress}",
                                    port = LobbyPorts.DEFAULT,
                                    platform = DevicePlatform.ANDROID,
                                    wifiCapability = WifiCapabilityInfo(
                                        maxBand = WifiBandCapability.BAND_5_GHZ,
                                        maxStandard = WifiStandardCapability.WIFI_5,
                                        activeFreqMhz = 5180,
                                        linkSpeedMbps = 0
                                    )
                                )
                            }
                            onPeersChanged?.invoke(devices)
                        }
                    }
                    WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                        if (!hasRequiredPermissions(appContext)) return
                        p2p.requestConnectionInfo(ch) { info: WifiP2pInfo? ->
                            if (info != null && info.groupFormed) {
                                val goHost = info.groupOwnerAddress?.hostAddress ?: "192.168.49.1"
                                if (!info.isGroupOwner) {
                                    val peerName = pendingTargetDevice?.deviceName?.ifBlank { "Wi-Fi Direct Host" }
                                        ?: "Wi-Fi Direct Host"
                                    val connected = DiscoveredDevice(
                                        name = peerName,
                                        host = goHost,
                                        port = LobbyPorts.DEFAULT,
                                        platform = DevicePlatform.ANDROID,
                                        wifiCapability = WifiCapabilityInfo(
                                            maxBand = WifiBandCapability.BAND_5_GHZ,
                                            maxStandard = WifiStandardCapability.WIFI_5,
                                            activeFreqMhz = 5180,
                                            linkSpeedMbps = 0
                                        )
                                    )
                                    onConnectedPeer?.invoke(connected)
                                    onStatusChanged?.invoke("Wi-Fi Direct connected ($goHost)")
                                } else {
                                    p2p.requestGroupInfo(ch) { grp: WifiP2pGroup? ->
                                        val ssid = grp?.networkName
                                        val pass = grp?.passphrase
                                        onHostGroupReady?.invoke(goHost, ssid, pass)
                                        val credHint = if (!ssid.isNullOrBlank() && !pass.isNullOrBlank()) {
                                            "Wi-Fi Direct 5 GHz ($ssid / $pass)"
                                        } else {
                                            "Wi-Fi Direct 5 GHz group hosting ($goHost)"
                                        }
                                        onStatusChanged?.invoke(credHint)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        receiver = recv
        if (Build.VERSION.SDK_INT >= 33) {
            appContext.registerReceiver(recv, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            appContext.registerReceiver(recv, filter)
        }
        registered = true

        val ch = channel ?: return
        // Delay slightly after stop() teardown so P2P stack isn't BUSY (code 2)
        mainHandler.postDelayed({
            if (channel !== ch) return@postDelayed
            if (asGroupHost) {
                create5GhzGroup(p2p, ch) {
                    beginPeerDiscovery(p2p, ch, retriesLeft = 2)
                }
            } else {
                beginPeerDiscovery(p2p, ch, retriesLeft = 2)
            }
        }, 250L)
    }

    @SuppressLint("MissingPermission")
    private fun beginPeerDiscovery(p2p: WifiP2pManager, ch: WifiP2pManager.Channel, retriesLeft: Int) {
        if (channel !== ch || !hasRequiredPermissions(appContext)) return
        p2p.discoverPeers(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                onStatusChanged?.invoke("Wi-Fi Direct active")
            }

            override fun onFailure(reason: Int) {
                if (reason == WifiP2pManager.BUSY && retriesLeft > 0) {
                    onStatusChanged?.invoke("Wi-Fi Direct busy, retrying…")
                    mainHandler.postDelayed({ beginPeerDiscovery(p2p, ch, retriesLeft - 1) }, 500L)
                } else {
                    val hint = when (reason) {
                        WifiP2pManager.BUSY -> "Wi-Fi Direct busy (enable Location / wait 2s)"
                        WifiP2pManager.P2P_UNSUPPORTED -> "Wi-Fi Direct not supported"
                        else -> "Wi-Fi Direct scan failed (enable Location / Wi-Fi)"
                    }
                    onStatusChanged?.invoke(hint)
                }
            }
        })
    }

    @SuppressLint("MissingPermission")
    private fun create5GhzGroup(p2p: WifiP2pManager, ch: WifiP2pManager.Channel, onDone: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val cfg = WifiP2pConfig.Builder()
                    .setNetworkName("DIRECT-LB-LoBBY")
                    .setPassphrase("LoBBY5GHzDirect")
                    .setGroupOperatingBand(WifiP2pConfig.GROUP_OWNER_BAND_5GHZ)
                    .build()
                p2p.createGroup(ch, cfg, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() = onDone()
                    override fun onFailure(reason: Int) {
                        p2p.createGroup(ch, object : WifiP2pManager.ActionListener {
                            override fun onSuccess() = onDone()
                            override fun onFailure(r2: Int) = onDone()
                        })
                    }
                })
                return
            }
        }
        p2p.createGroup(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() = onDone()
            override fun onFailure(reason: Int) = onDone()
        })
    }

    @SuppressLint("MissingPermission")
    fun connectToPeer(macAddress: String, displayName: String, onInitiated: (Boolean, String) -> Unit) {
        val p2p = manager ?: run {
            onInitiated(false, "Wi-Fi Direct unavailable")
            return
        }
        val ch = channel ?: run {
            onInitiated(false, "Wi-Fi Direct not initialized")
            return
        }
        if (!hasRequiredPermissions(appContext)) {
            onInitiated(false, "Wi-Fi Direct permission required")
            return
        }

        val cleanMac = macAddress.removePrefix("p2p://")
        pendingTargetDevice = WifiP2pDevice().apply {
            deviceAddress = cleanMac
            deviceName = displayName
        }

        val config = WifiP2pConfig().apply {
            deviceAddress = cleanMac
            wps.setup = WpsInfo.PBC
            groupOwnerIntent = 0 // Prefer receiver as Group Owner (192.168.49.1)
        }
        p2p.connect(ch, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                onInitiated(true, "Accept the Wi-Fi Direct prompt on $displayName…")
            }

            override fun onFailure(reason: Int) {
                onInitiated(false, "Wi-Fi Direct connect failed (code $reason)")
            }
        })
    }

    @SuppressLint("MissingPermission")
    fun stop() {
        mainHandler.removeCallbacksAndMessages(null)
        val p2p = manager
        val ch = channel
        if (p2p != null && ch != null && hasRequiredPermissions(appContext)) {
            runCatching { p2p.stopPeerDiscovery(ch, null) }
            runCatching { p2p.removeGroup(ch, null) }
        }
        if (registered && receiver != null) {
            runCatching { appContext.unregisterReceiver(receiver) }
        }
        registered = false
        receiver = null
        channel = null
        pendingTargetDevice = null
        onPeersChanged = null
        onConnectedPeer = null
        onHostGroupReady = null
        onStatusChanged = null
    }
}
