package app.localbridge.shared

/** Platform-neutral contract for local-network mDNS discovery and advertisement. */
interface LobbyDiscoveryPort {
    fun advertise(
        port: Int,
        deviceName: String,
        sharePath: String = "/files",
        deviceId: String? = null,
        avatarId: String = ProfileAvatarPreset.SIGIL.id,
        avatarColorId: String = ProfileAvatarColorPreset.ACCENT.id
    )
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

/** Capability state for optional Phase 6 proximity initiation (S4). */
sealed interface ProximityCapability {
    data class Unsupported(val reason: String) : ProximityCapability
    data object PermissionNeeded : ProximityCapability
    data object Off : ProximityCapability
    data object Ready : ProximityCapability
}

/** Ephemeral hint exchanged by proximity hardware; never carries addresses or keys. */
data class ProximityHint(
    val deviceId: String,
    val nonce: String
)

/** Platform-neutral contract for optional proximity initiation hints (Phase 6). */
interface ProximityPort {
    fun currentCapability(): ProximityCapability
    fun start(
        onCapabilityChanged: (ProximityCapability) -> Unit = {},
        onHint: (ProximityHint) -> Unit
    )
    fun stop()
}

object NoOpProximityPort : ProximityPort {
    override fun currentCapability(): ProximityCapability =
        ProximityCapability.Unsupported("Proximity initiation is not enabled on this target")

    override fun start(onCapabilityChanged: (ProximityCapability) -> Unit, onHint: (ProximityHint) -> Unit) {
        onCapabilityChanged(currentCapability())
    }

    override fun stop() = Unit
}

data class StorageSpaceInfo(
    val freeBytes: Long,
    val totalBytes: Long
)

interface StorageInfoPort {
    fun queryStorageInfo(pathOrUri: String?): StorageSpaceInfo?
}

object NoOpStorageInfoPort : StorageInfoPort {
    override fun queryStorageInfo(pathOrUri: String?): StorageSpaceInfo? = null
}
