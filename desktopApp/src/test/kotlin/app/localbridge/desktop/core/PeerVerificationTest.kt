package app.localbridge.desktop.core

import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.core.LobbyIdentityCrypto
import app.localbridge.shared.core.LobbyTransferFlow
import org.json.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.io.IOException

class PeerVerificationTest {
    private fun peerKeyPair(): Pair<String, String> {
        val publicKey = LobbyIdentityCrypto.encode(LobbyIdentityCrypto.generateKeyPair().public.encoded)
        return publicKey to LobbyIdentityCrypto.deviceId(publicKey)
    }

    private fun identityJson(publicKey: String, deviceId: String): JSONObject =
        JSONObject().put("deviceId", deviceId).put("publicKey", publicKey)

    private fun trusted(publicKey: String, deviceId: String) =
        TrustedPeerInfo(deviceId, "LoBBY-Peer", publicKey, 1L)

    @Test
    fun `send peer verification accepts matching identity and trust`() {
        val (publicKey, deviceId) = peerKeyPair()
        val verified = LobbyTransferFlow.verifySendPeer(
            identityJson = identityJson(publicKey, deviceId),
            discoveredDeviceId = deviceId,
            findTrustedPeer = { trusted(publicKey, deviceId) }
        )
        assertEquals(deviceId, verified.deviceId)
        assertEquals(publicKey, verified.publicKey)

        val unpaired = LobbyTransferFlow.verifySendPeer(
            identityJson = identityJson(publicKey, deviceId),
            discoveredDeviceId = null,
            findTrustedPeer = { null }
        )
        assertEquals(deviceId, unpaired.deviceId)
    }

    @Test
    fun `send peer verification rejects changed identities and keys`() {
        val (publicKey, deviceId) = peerKeyPair()
        val (otherKey, otherId) = peerKeyPair()

        val changedDiscovered = assertThrows(IOException::class.java) {
            LobbyTransferFlow.verifySendPeer(
                identityJson = identityJson(publicKey, deviceId),
                discoveredDeviceId = otherId,
                findTrustedPeer = { null }
            )
        }
        assertEquals("Discovered device identity changed. Pair it again.", changedDiscovered.message)

        val changedSelf = assertThrows(IOException::class.java) {
            LobbyTransferFlow.verifySendPeer(
                identityJson = identityJson(publicKey, otherId),
                discoveredDeviceId = null,
                findTrustedPeer = { null }
            )
        }
        assertEquals("Discovered device identity changed. Pair it again.", changedSelf.message)

        val keyMismatch = assertThrows(IOException::class.java) {
            LobbyTransferFlow.verifySendPeer(
                identityJson = identityJson(publicKey, deviceId),
                discoveredDeviceId = deviceId,
                findTrustedPeer = { trusted(otherKey, deviceId) }
            )
        }
        assertEquals("Trusted identity mismatch. Revoke and pair this device again.", keyMismatch.message)
    }

    @Test
    fun `benchmark peer verification enforces trust and optional discovered match`() {
        val (publicKey, deviceId) = peerKeyPair()
        val (otherKey, otherId) = peerKeyPair()
        val peers = listOf(trusted(publicKey, deviceId))

        val withoutDeviceId = JSONObject().put("publicKey", publicKey)
        val verified = LobbyTransferFlow.verifyBenchmarkPeer(
            identityJson = withoutDeviceId,
            fallbackDeviceId = deviceId,
            findTrustedPeer = { id -> peers.firstOrNull { it.deviceId == id } }
        )
        assertEquals(deviceId, verified.deviceId)

        val changedDiscovered = assertThrows(IOException::class.java) {
            LobbyTransferFlow.verifyBenchmarkPeer(
                identityJson = identityJson(publicKey, deviceId),
                fallbackDeviceId = deviceId,
                discoveredDeviceId = otherId,
                checkDiscoveredDeviceId = true,
                findTrustedPeer = { id -> peers.firstOrNull { it.deviceId == id } }
            )
        }
        assertEquals("Benchmark peer identity changed", changedDiscovered.message)

        val invalid = assertThrows(IOException::class.java) {
            LobbyTransferFlow.verifyBenchmarkPeer(
                identityJson = identityJson(publicKey, otherId),
                fallbackDeviceId = otherId,
                findTrustedPeer = { null }
            )
        }
        assertEquals("Benchmark peer identity is invalid", invalid.message)

        val untrusted = assertThrows(IOException::class.java) {
            LobbyTransferFlow.verifyBenchmarkPeer(
                identityJson = identityJson(publicKey, deviceId),
                fallbackDeviceId = deviceId,
                findTrustedPeer = { null }
            )
        }
        assertEquals("Pair with this device before benchmarking", untrusted.message)

        val keyMismatch = assertThrows(IOException::class.java) {
            LobbyTransferFlow.verifyBenchmarkPeer(
                identityJson = identityJson(publicKey, deviceId),
                fallbackDeviceId = deviceId,
                findTrustedPeer = { trusted(otherKey, deviceId) }
            )
        }
        assertEquals("Trusted identity mismatch", keyMismatch.message)
    }
}
