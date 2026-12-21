package app.localbridge.p2p

import android.content.Context
import android.net.Uri
import app.localbridge.shared.RemoteP2pHomeController
import app.localbridge.shared.RemoteP2pUiState
import app.localbridge.shared.UnavailableRemoteP2pHomeController

/** Stub Home controller compiled into default / F-Droid Android builds. */
class AndroidRemoteP2pHomeController(
    @Suppress("UNUSED_PARAMETER") context: Context
) : RemoteP2pHomeController {
    override val available: Boolean = false
    override val state: RemoteP2pUiState = UnavailableRemoteP2pHomeController.state

    override fun setInternetDiscovery(enabled: Boolean) = Unit
    override suspend fun toggleNode() = Unit
    override suspend fun createInvitation(): String? = null
    override suspend fun acceptInvitation(token: String) = Unit
    override suspend fun pingPeer(peerId: String) = Unit
    override suspend fun revokePeer(peerId: String) = Unit
    override fun previewManifest(token: String) = Unit
    override suspend fun downloadManifest(token: String) = Unit
    override fun clearPendingManifest() = Unit
    suspend fun sharePickedUri(@Suppress("UNUSED_PARAMETER") uri: Uri) = Unit
    override fun release() = Unit
}
