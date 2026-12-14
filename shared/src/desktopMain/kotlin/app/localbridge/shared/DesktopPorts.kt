package app.localbridge.shared

/** Blank Desktop discovery scaffold (mDNS/JmmDNS integration pending). */
class DesktopDiscoveryPort : LobbyDiscoveryPort {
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

/** Blank Desktop history store scaffold. */
class DesktopHistoryStorePort : HistoryStorePort {
    override fun load(): List<TransferHistoryEntry> = emptyList()
    override fun remove(id: String, name: String) = Unit
    override fun clear() = Unit
    override fun markAllSeen() = Unit
    override fun hasUnseen(entries: List<TransferHistoryEntry>): Boolean = false
}

/** Blank Desktop WebDAV UI interface selector scaffold. */
class DesktopWebdavInterfacePort : WebdavInterfacePort {
    override fun loadInterfaces(): List<WebdavInterfaceInfo> = emptyList()
    override fun selectedInterfaceId(): String = "default"
    override fun saveSelectedInterface(id: String) = Unit
}
