package app.localbridge.p2p

import app.localbridge.desktop.core.HistoryStore
import app.localbridge.shared.RemoteP2pHomeController
import app.localbridge.shared.RemoteP2pIncomingOfferUi
import app.localbridge.shared.RemoteP2pUiState
import app.localbridge.shared.UnavailableRemoteP2pHomeController
import java.io.File

/** Stub desktop Direct P2P Home controller for default builds. */
class DesktopRemoteP2pHomeController(
    @Suppress("UNUSED_PARAMETER") dataDir: File,
    @Suppress("UNUSED_PARAMETER") downloadRootProvider: () -> File,
    @Suppress("UNUSED_PARAMETER") historyStore: HistoryStore,
    @Suppress("UNUSED_PARAMETER") onHistoryUpdated: () -> Unit = {}
) : RemoteP2pHomeController {
    override val available: Boolean = false
    override val state: RemoteP2pUiState = UnavailableRemoteP2pHomeController.state

    override fun setInternetDiscovery(enabled: Boolean) = Unit
    override suspend fun toggleNode() = Unit
    override suspend fun ensureRunning() = Unit
    override suspend fun createInvitation(): String? = null
    override suspend fun acceptInvitation(rawTokenOrLink: String) = Unit
    override suspend fun refreshPeers() = Unit
    override suspend fun pingPeer(peerId: String) = Unit
    override suspend fun revokePeer(peerId: String) = Unit
    override suspend fun acceptIncomingOffer(offer: RemoteP2pIncomingOfferUi) = Unit
    override fun declineIncomingOffer(offer: RemoteP2pIncomingOfferUi) = Unit
    override fun previewManifest(rawTokenOrLink: String) = Unit
    override suspend fun downloadManifest(rawTokenOrLink: String) = Unit
    override fun togglePauseActiveTransfer() = Unit
    override fun cancelActiveTransfer() = Unit
    override fun clearPendingManifest() = Unit
    override fun clearRecentlyPaired() = Unit
    suspend fun sendFilesToPeer(
        @Suppress("UNUSED_PARAMETER") files: List<File>,
        @Suppress("UNUSED_PARAMETER") peerId: String
    ) = Unit
    override fun release() = Unit
}
