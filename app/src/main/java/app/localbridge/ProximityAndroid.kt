package app.localbridge

import android.content.Context
import app.localbridge.shared.ProximityCapability
import app.localbridge.shared.ProximityHint
import app.localbridge.shared.ProximityPort

/**
 * Android Phase 6 proximity initiation stub (NFC/BLE transport intentionally unimplemented).
 */
class AndroidProximityStub(@Suppress("UNUSED_PARAMETER") context: Context) : ProximityPort {
    override fun currentCapability(): ProximityCapability = ProximityCapability.Off

    override fun start(
        onCapabilityChanged: (ProximityCapability) -> Unit,
        onHint: (ProximityHint) -> Unit
    ) {
        onCapabilityChanged(currentCapability())
    }

    override fun stop() = Unit
}
