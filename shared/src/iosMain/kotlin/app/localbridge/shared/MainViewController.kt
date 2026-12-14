package app.localbridge.shared

import androidx.compose.ui.window.ComposeUIViewController

/**
 * Blank iOS Compose Multiplatform entry point for future Xcode/SwiftUI hosting.
 */
fun MainViewController() = ComposeUIViewController {
    LobbySharedScaffold(platformName = "iOS")
}

/** Blank iOS discovery scaffold (Bonjour/NSNetService integration pending). */
class IosDiscoveryPort : LobbyDiscoveryPort {
    override fun advertise(
        port: Int,
        deviceName: String,
        sharePath: String,
        deviceId: String?,
        avatarId: String,
        avatarColorId: String
    ) = Unit
    override fun startDiscovery(onChanged: (List<DiscoveredDevice>) -> Unit) {
        onChanged(emptyList())
    }
    override fun stopDiscovery() = Unit
    override fun stopAdvertising() = Unit
    override fun stop() = Unit
}

/** Blank iOS history store scaffold. */
class IosHistoryStorePort : HistoryStorePort {
    override fun load(): List<TransferHistoryEntry> = emptyList()
    override fun remove(id: String, name: String) = Unit
    override fun clear() = Unit
    override fun markAllSeen() = Unit
    override fun hasUnseen(entries: List<TransferHistoryEntry>): Boolean = false
}

/** Blank iOS WebDAV UI interface selector scaffold. */
class IosWebdavInterfacePort : WebdavInterfacePort {
    override fun loadInterfaces(): List<WebdavInterfaceInfo> = emptyList()
    override fun selectedInterfaceId(): String = "default"
    override fun saveSelectedInterface(id: String) = Unit
}
