package app.localbridge.plugins.remote

import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Metadata describing a remote connectivity plugin implementation. */
data class RemoteP2pPluginMetadata(
    val id: String,
    val displayName: String,
    val version: String,
    val apiVersion: Int = RemoteP2pApi.VERSION,
    val supportsSwarm: Boolean = false,
    val supportsDhtDiscovery: Boolean = false
) {
    init {
        require(id.isNotBlank()) { "Plugin id must not be blank" }
        require(displayName.isNotBlank()) { "Plugin displayName must not be blank" }
        require(version.isNotBlank()) { "Plugin version must not be blank" }
    }
}

/** Factory contract implemented by optional remote connectivity backends. */
interface RemoteP2pPlugin {
    val metadata: RemoteP2pPluginMetadata

    /** False when native libraries or runtime prerequisites are absent. */
    val isAvailable: Boolean

    fun createTransport(config: RemoteP2pConfig = RemoteP2pConfig()): RemoteP2P
}

/** Fail-closed [RemoteP2P] implementation used when no plugin is available. */
object UnavailableRemoteP2P : RemoteP2P {
    private fun unavailable(): Nothing =
        throw RemoteP2pException(
            RemoteP2pErrorKind.UNAVAILABLE,
            "No direct P2P plugin is available in this build"
        )

    override suspend fun initialize(): Unit = unavailable()

    override suspend fun localAddress(): DirectEndpointAddress = unavailable()

    override suspend fun createInvitation(): Invitation = unavailable()

    override suspend fun acceptInvitation(invitation: Invitation): TrustedPeer = unavailable()

    override suspend fun connect(
        peerId: PeerId,
        directAddrs: List<String>
    ): RemotePeerConnection = unavailable()

    override suspend fun share(files: List<File>): List<ShareManifest> = unavailable()

    override suspend fun download(
        manifest: ShareManifest,
        outputPath: File,
        sources: List<RemotePeerConnection>,
        seedAfterDownload: Boolean
    ): Transfer = unavailable()

    override suspend fun revoke(peerId: PeerId): Unit = unavailable()

    override suspend fun trustedPeers(): List<PeerId> = unavailable()

    override fun close() = Unit
}

/**
 * Thread-safe registry for optional [RemoteP2pPlugin] implementations.
 *
 * Only plugins matching [RemoteP2pApi.VERSION] can be registered, and
 * [selectDefault] returns `null` rather than falling back to any relay or
 * unverified transport.
 */
class RemoteP2pPluginRegistry {
    private val plugins = ConcurrentHashMap<String, RemoteP2pPlugin>()

    fun register(plugin: RemoteP2pPlugin) {
        val meta = plugin.metadata
        if (meta.apiVersion != RemoteP2pApi.VERSION) {
            throw RemoteP2pException(
                RemoteP2pErrorKind.INVALID_INPUT,
                "Plugin '${meta.id}' targets API v${meta.apiVersion}, expected v${RemoteP2pApi.VERSION}"
            )
        }
        val existing = plugins.putIfAbsent(meta.id, plugin)
        if (existing != null) {
            throw RemoteP2pException(
                RemoteP2pErrorKind.INVALID_INPUT,
                "Plugin '${meta.id}' is already registered"
            )
        }
    }

    fun unregister(id: String): Boolean = plugins.remove(id) != null

    fun find(id: String): RemoteP2pPlugin? = plugins[id]

    fun list(): List<RemoteP2pPlugin> = plugins.values.sortedBy { it.metadata.id }

    fun availablePlugins(): List<RemoteP2pPlugin> = list().filter { it.isAvailable }

    fun selectDefault(): RemoteP2pPlugin? = availablePlugins().firstOrNull()
}
