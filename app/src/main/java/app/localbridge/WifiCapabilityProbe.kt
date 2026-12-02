package app.localbridge

import android.content.Context
import android.content.Intent
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import app.localbridge.shared.WifiBandCapability
import app.localbridge.shared.WifiCapabilityInfo
import app.localbridge.shared.WifiStandardCapability

/**
 * Probes local Wi-Fi hardware capabilities and active link telemetry on Android.
 * Used for `_lobby._tcp.` TXT capability exchange (`wcap`) and suboptimal-link advising.
 */
object WifiCapabilityProbe {

    fun probeLocal(context: Context): WifiCapabilityInfo {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return WifiCapabilityInfo()

        val supports6Ghz = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            runCatching { wifi.is6GHzBandSupported }.getOrDefault(false)
        val supports5Ghz = runCatching { wifi.is5GHzBandSupported }.getOrDefault(false)

        val maxBand = when {
            supports6Ghz -> WifiBandCapability.BAND_6_GHZ
            supports5Ghz -> WifiBandCapability.BAND_5_GHZ
            else -> WifiBandCapability.BAND_2_4_GHZ
        }

        val maxStandard = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    runCatching { wifi.isWifiStandardSupported(ScanResult.WIFI_STANDARD_11BE) }.getOrDefault(false) ->
                    WifiStandardCapability.WIFI_7
                runCatching { wifi.isWifiStandardSupported(ScanResult.WIFI_STANDARD_11AX) }.getOrDefault(false) ->
                    WifiStandardCapability.WIFI_6
                runCatching { wifi.isWifiStandardSupported(ScanResult.WIFI_STANDARD_11AC) }.getOrDefault(false) ->
                    WifiStandardCapability.WIFI_5
                else -> WifiStandardCapability.WIFI_4
            }
        } else if (supports5Ghz) {
            WifiStandardCapability.WIFI_5
        } else {
            WifiStandardCapability.WIFI_4
        }

        @Suppress("DEPRECATION")
        val info = runCatching { wifi.connectionInfo }.getOrNull()
        val freq = info?.frequency?.takeIf { it > 0 } ?: 0
        val speed = info?.linkSpeed?.takeIf { it > 0 } ?: 0

        return WifiCapabilityInfo(
            maxBand = maxBand,
            maxStandard = maxStandard,
            activeFreqMhz = freq,
            linkSpeedMbps = speed
        )
    }

    fun openHotspotSettings(context: Context) {
        val actions = listOf(
            "android.settings.TETHER_SETTINGS",
            Settings.ACTION_WIRELESS_SETTINGS,
            Settings.ACTION_WIFI_SETTINGS
        )
        for (action in actions) {
            val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            val resolved = runCatching {
                context.packageManager.resolveActivity(intent, 0) != null
            }.getOrDefault(false)
            if (resolved) {
                val started = runCatching { context.startActivity(intent) }.isSuccess
                if (started) return
            }
        }
    }
}
