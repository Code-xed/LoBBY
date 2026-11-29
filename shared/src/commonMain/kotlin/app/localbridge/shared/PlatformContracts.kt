package app.localbridge.shared

/** Platform-neutral contract for local-network mDNS discovery and advertisement. */
interface LobbyDiscoveryPort {
    fun advertise(port: Int, deviceName: String, sharePath: String = "/files", deviceId: String? = null)
    fun startDiscovery(onChanged: (List<DiscoveredDevice>) -> Unit)
    fun stopDiscovery()
    fun stopAdvertising()
    fun stop()
}

/** Platform-neutral contract for transfer history persistence. */
interface HistoryStorePort {
    fun load(): List<TransferHistoryEntry>
    fun remove(id: String, name: String)
    fun clear()
    fun markAllSeen()
    fun hasUnseen(entries: List<TransferHistoryEntry> = load()): Boolean
}

/** Platform-neutral contract for bundled WebDAV UI discovery and selection. */
interface WebdavInterfacePort {
    fun loadInterfaces(): List<WebdavInterfaceInfo>
    fun selectedInterfaceId(): String
    fun saveSelectedInterface(id: String)
}
