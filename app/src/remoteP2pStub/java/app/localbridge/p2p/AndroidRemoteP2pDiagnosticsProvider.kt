package app.localbridge.p2p

import android.content.Context
import app.localbridge.shared.RemoteP2pDiagnosticsProvider
import app.localbridge.shared.RemoteP2pSelfTestResult
import app.localbridge.shared.UnavailableRemoteP2pDiagnosticsProvider

/**
 * Stub diagnostics provider used by default Android builds where the
 * experimental direct P2P native integration is not enabled.
 */
class AndroidRemoteP2pDiagnosticsProvider(
    @Suppress("UNUSED_PARAMETER") context: Context
) : RemoteP2pDiagnosticsProvider {
    override val available: Boolean = false

    override suspend fun runDirectLoopbackSelfTest(
        onStep: (String) -> Unit
    ): RemoteP2pSelfTestResult =
        UnavailableRemoteP2pDiagnosticsProvider.runDirectLoopbackSelfTest(onStep)
}
