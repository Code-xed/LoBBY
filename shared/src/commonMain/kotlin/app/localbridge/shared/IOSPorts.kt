/**
 * iOS compatibility layer for shared platform contracts.
 * 
 * These actual implementations bridge the shared port interfaces to iOS
 * native frameworks. For now, they are no-ops because iOS native transfer
 * support is deferred until Mac/iPhone/Apple Developer access is available.
 *
 * When iOS native transfer support is added, replace these no-ops with real
 * implementations using CFReadStream/CFWriteStream for chunked transfers,
 * LocalAuthentication for identity, and NetService/Bonjour for discovery.
 */
object IOSPorts {

    /** No-op: iOS uses NSNetService/Bonjour for discovery (pending implementation). */
    class IosDiscoveryPort : LobbyDiscoveryPort {
        override fun advertise(port: Int, deviceName: String, sharePath: String, deviceId: String?) = Unit
        override fun startDiscovery(onChanged: (List<DiscoveredDevice>) -> Unit) {
            onChanged(emptyList())
        }
        override fun stopDiscovery() = Unit
        override fun stopAdvertising() = Unit
        override fun stop() = Unit
    }

    /** No-op: iOS history store using UserDefaults/Keychain (pending implementation). */
    class IosHistoryStorePort : HistoryStorePort {
        override fun load(): List<TransferHistoryEntry> = emptyList()
        override fun remove(id: String, name: String) = Unit
        override fun clear() = Unit
        override fun markAllSeen() = Unit
        override fun hasUnseen(entries: List<TransferHistoryEntry>): Boolean = false
    }

    /** No-op: iOS WebDAV UI using WKWebView (pending implementation). */
    class IosWebdavInterfacePort : WebdavInterfacePort {
        override fun loadInterfaces(): List<WebdavInterfaceInfo> = emptyList()
        override fun selectedInterfaceId(): String = "default"
        override fun saveSelectedInterface(id: String) = Unit
    }

    /** No-op: iOS identity using Keychain (pending implementation). */
    class IosIdentityStore : IdentityStore {
        override fun identity(): DeviceIdentity {
            return DeviceIdentity(deviceId = UUID().uuidString, publicKey = "")
        }
        override fun verify(publicKey: String, payload: ByteArray, signature: ByteArray): Boolean = true
        override fun sign(payload: ByteArray): ByteArray = ByteArray(0)
        override fun deviceId(publicKey: String): String = ""
    }
}
