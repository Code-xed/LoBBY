package app.localbridge.p2p

import android.content.Context
import android.net.Uri
import app.localbridge.shared.RemoteP2pHomeController
import app.localbridge.shared.RemoteP2pIncomingOfferUi
import app.localbridge.shared.RemoteP2pUiState
import app.localbridge.shared.UnavailableRemoteP2pHomeController

/** Stub Home controller compiled into default / F-Droid Android builds. */
class AndroidRemoteP2pHomeController(
    @Suppress("UNUSED_PARAMETER") context: Context,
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
    suspend fun sharePickedUri(@Suppress("UNUSED_PARAMETER") uri: Uri) = Unit
    suspend fun sendPickedUriToPeer(
        @Suppress("UNUSED_PARAMETER") uri: Uri,
        @Suppress("UNUSED_PARAMETER") peerId: String
    ) = Unit
    override fun release() = Unit
}
