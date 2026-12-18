package app.localbridge.desktop.core

import app.localbridge.shared.DeviceIdentity
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.core.LobbyIdentityCrypto
import app.localbridge.shared.core.LobbyTrustedPeersCodec
import java.io.File
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.spec.PKCS8EncodedKeySpec

/**
 * Persistent EC P-256 identity and trusted-peer store for the desktop client.
 *
 * The wire format matches the Android implementation: X.509 encoded public key,
 * SHA-256 fingerprint truncated to 16 bytes, SHA256withECDSA signatures.
 * Android keeps its private key in AndroidKeyStore; the desktop keeps a PKCS#8
 * key in the per-user LoBBY data directory.
 */
class IdentityStore(root: File) {
    private val dir = root.apply { mkdirs() }
    private val privateKeyFile = File(dir, "identity.private")
    private val publicKeyFile = File(dir, "identity.public")
    private val peersFile = File(dir, "trusted_peers.json")
    private val lock = Any()

    private val privateKey: PrivateKey
    private val identity: DeviceIdentity

    init {
        synchronized(lock) {
            if (!privateKeyFile.isFile || !publicKeyFile.isFile) {
                val generated = LobbyIdentityCrypto.generateKeyPair()
                privateKeyFile.writeText(LobbyIdentityCrypto.encode(generated.private.encoded))
                publicKeyFile.writeText(LobbyIdentityCrypto.encode(generated.public.encoded))
            }
            val publicBytes = LobbyIdentityCrypto.decode(publicKeyFile.readText())
            privateKey = KeyFactory.getInstance("EC")
                .generatePrivate(PKCS8EncodedKeySpec(LobbyIdentityCrypto.decode(privateKeyFile.readText())))
            identity = DeviceIdentity(LobbyIdentityCrypto.fingerprint(publicBytes), LobbyIdentityCrypto.encode(publicBytes))
        }
    }

    fun identity(): DeviceIdentity = identity

    fun sign(payload: ByteArray): String = LobbyIdentityCrypto.sign(privateKey, payload)

    fun peers(): List<TrustedPeerInfo> = synchronized(lock) {
        if (!peersFile.isFile) return emptyList()
        LobbyTrustedPeersCodec.decode(peersFile.readText(Charsets.UTF_8))
    }

    fun findPeer(deviceId: String): TrustedPeerInfo? = peers().firstOrNull { it.deviceId == deviceId }

    fun trust(peer: TrustedPeerInfo) = synchronized(lock) {
        val updated = peers().filterNot { it.deviceId == peer.deviceId } + peer
        peersFile.writeText(LobbyTrustedPeersCodec.encode(updated), Charsets.UTF_8)
    }

    fun forget(deviceId: String) = synchronized(lock) {
        val updated = peers().filterNot { it.deviceId == deviceId }
        peersFile.writeText(LobbyTrustedPeersCodec.encode(updated), Charsets.UTF_8)
    }

    fun rename(deviceId: String, name: String) = synchronized(lock) {
        val clean = name.trim().ifBlank { "LoBBY device" }.take(80)
        val updated = peers().map { if (it.deviceId == deviceId) it.copy(name = clean) else it }
        peersFile.writeText(LobbyTrustedPeersCodec.encode(updated), Charsets.UTF_8)
    }

    companion object {
        fun verify(publicKeyBase64: String, payload: ByteArray, signatureBase64: String): Boolean =
            LobbyIdentityCrypto.verify(publicKeyBase64, payload, signatureBase64)

        fun deviceId(publicKeyBase64: String): String = LobbyIdentityCrypto.deviceId(publicKeyBase64)

        fun pairingCode(firstPublicKey: String, secondPublicKey: String, nonce: String): String =
            LobbyIdentityCrypto.pairingCode(firstPublicKey, secondPublicKey, nonce)
    }
}
