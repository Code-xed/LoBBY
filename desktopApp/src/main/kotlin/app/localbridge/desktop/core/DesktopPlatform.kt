package app.localbridge.desktop.core

import app.localbridge.shared.DevicePlatform

/**
 * The desktop client is one JVM application, but a few paths and labels need
 * to know which OS it is running on. Keep that detection in one place.
 */
object DesktopPlatform {
    val current: DevicePlatform by lazy { fromOsName(System.getProperty("os.name")) }

    val displayName: String
        get() = if (current == DevicePlatform.UNKNOWN) "Desktop" else current.label

    fun fromOsName(raw: String?): DevicePlatform {
        val os = raw.orEmpty().lowercase()
        return when {
            "mac" in os || "darwin" in os -> DevicePlatform.MACOS
            "win" in os -> DevicePlatform.WINDOWS
            "linux" in os -> DevicePlatform.LINUX
            else -> DevicePlatform.UNKNOWN
        }
    }
}
