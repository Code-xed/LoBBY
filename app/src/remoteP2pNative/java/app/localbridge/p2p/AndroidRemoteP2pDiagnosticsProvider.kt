package app.localbridge.p2p

import android.content.Context
import app.localbridge.p2p.ffi.P2pNode
import app.localbridge.p2p.ffi.PeerConnection
import app.localbridge.shared.RemoteP2pDiagnosticsProvider
import app.localbridge.shared.RemoteP2pSelfTestResult
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Android diagnostics provider backed by the bundled Rust `lobby_p2p_ffi`
 * native libraries. Discovery, relays, and external network access stay off;
 * the self-test only binds two nodes on loopback.
 */
class AndroidRemoteP2pDiagnosticsProvider(
    @Suppress("UNUSED_PARAMETER") context: Context
) : RemoteP2pDiagnosticsProvider {
    override val available: Boolean = true

    override suspend fun runDirectLoopbackSelfTest(
        onStep: (String) -> Unit
    ): RemoteP2pSelfTestResult = withContext(Dispatchers.IO) {
        val steps = mutableListOf<String>()
        var allPassed = true
        fun check(ok: Boolean, message: String): Boolean {
            val line = if (ok) "✓ $message" else "✗ $message"
            steps += line
            onStep(line)
            if (!ok) allPassed = false
            return ok
        }

        var nodeA: P2pNode? = null
        var nodeB: P2pNode? = null
        var connectionA: PeerConnection? = null
        var connectionB: PeerConnection? = null

        val result = try {
            val a = P2pNode.bindDirect(null, emptyList(), listOf(LOOPBACK_BIND))
            nodeA = a
            val b = P2pNode.bindDirect(null, emptyList(), listOf(LOOPBACK_BIND))
            nodeB = b
            val aId = a.peerId()
            val bId = b.peerId()
            val aAddress = a.localAddress()
            val bAddress = b.localAddress()
            check(
                aId.isNotBlank() && bId.isNotBlank() && aId != bId,
                "Bound two local nodes on $LOOPBACK_BIND with distinct identities (discovery disabled)"
            )
            check(
                aAddress.socketAddrs.isNotEmpty() && bAddress.socketAddrs.isNotEmpty(),
                "Both nodes reported loopback listen addresses"
            )
            if (aAddress.socketAddrs.isEmpty() || bAddress.socketAddrs.isEmpty()) {
                throw IllegalStateException("missing loopback addresses")
            }

            a.trustPeer(bId)
            b.trustPeer(aId)
            check(true, "Trusted each other's Ed25519 identities")

            val connA = a.connect(bId, bAddress.socketAddrs)
            connectionA = connA
            val directA = connA.isDirect() && connA.remotePeerId() == bId
            check(directA, "A→B authenticated direct QUIC path (isDirect=${connA.isDirect()})")

            val connB = b.connect(aId, aAddress.socketAddrs)
            connectionB = connB
            val directB = connB.isDirect() && connB.remotePeerId() == aId
            check(directB, "B→A authenticated direct QUIC path (isDirect=${connB.isDirect()})")

            val payload = "lobby-p2p-ping".encodeToByteArray()
            val replyA = connA.ping(payload)
            check(
                replyA.payload.contentEquals(payload),
                "Authenticated ping A→B echoed ${replyA.payload.size} bytes in ${replyA.roundTripMicros} µs"
            )
            val replyB = connB.ping(payload)
            check(
                replyB.payload.contentEquals(payload),
                "Authenticated ping B→A echoed ${replyB.payload.size} bytes in ${replyB.roundTripMicros} µs"
            )

            var closed = closeConnection(connA) and closeConnection(connB)
            connectionA = null
            connectionB = null
            closed = closeNode(a) and closed
            nodeA = null
            closed = closeNode(b) and closed
            nodeB = null
            check(closed, "Closed both QUIC connections and nodes cleanly")

            RemoteP2pSelfTestResult(
                success = allPassed,
                summary = if (allPassed) {
                    "Direct P2P loopback self-test passed"
                } else {
                    "Direct P2P loopback self-test failed"
                },
                steps = steps.toList()
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            allPassed = false
            val detail = failure.message ?: failure::class.simpleName ?: "unknown error"
            check(false, "Failure: $detail")
            RemoteP2pSelfTestResult(
                success = false,
                summary = "Direct P2P loopback self-test failed: $detail",
                steps = steps.toList()
            )
        } finally {
            withContext(NonCancellable) {
                closeConnection(connectionA)
                closeConnection(connectionB)
                closeNode(nodeA)
                closeNode(nodeB)
            }
        }
        result
    }

    private fun closeConnection(connection: PeerConnection?): Boolean {
        if (connection == null) return true
        return try {
            connection.closeConnection()
            true
        } catch (_: Throwable) {
            false
        }
    }

    private suspend fun closeNode(node: P2pNode?): Boolean {
        if (node == null) return true
        return try {
            node.shutdown()
            true
        } catch (_: Throwable) {
            false
        }
    }

    private companion object {
        const val LOOPBACK_BIND = "127.0.0.1:0"
    }
}
