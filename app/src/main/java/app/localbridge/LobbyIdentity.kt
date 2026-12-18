package app.localbridge

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import app.localbridge.shared.DeviceIdentity
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.core.LobbyIdentityCrypto
import app.localbridge.shared.core.LobbyTrustedPeersCodec
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.spec.ECGenParameterSpec

/** Persistent per-installation EC identity and explicitly paired peer store. */
object LobbyIdentity {
    private const val KEY_ALIAS = "lobby.installation.identity.v1"
    private const val PREFS = "lobby_security"
    private const val PEERS_KEY = "trusted_peers"

    @Synchronized
    fun get(context: Context): DeviceIdentity {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!keyStore.containsAlias(KEY_ALIAS)) {
            val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
            generator.initialize(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                    .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .build()
            )
            generator.generateKeyPair()
        }
        val publicBytes = keyStore.getCertificate(KEY_ALIAS).publicKey.encoded
        val publicKey = LobbyIdentityCrypto.encode(publicBytes)
        return DeviceIdentity(LobbyIdentityCrypto.fingerprint(publicBytes), publicKey)
    }

    fun sign(context: Context, payload: ByteArray): String {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val privateKey = keyStore.getKey(KEY_ALIAS, null) as? java.security.PrivateKey
            ?: throw IllegalStateException("LoBBY device identity is unavailable")
        return LobbyIdentityCrypto.sign(privateKey, payload)
    }

    fun verify(publicKeyBase64: String, payload: ByteArray, signatureBase64: String): Boolean =
        LobbyIdentityCrypto.verify(publicKeyBase64, payload, signatureBase64)

    fun deviceId(publicKeyBase64: String): String = LobbyIdentityCrypto.deviceId(publicKeyBase64)

    fun pairingCode(firstPublicKey: String, secondPublicKey: String, nonce: String): String =
        LobbyIdentityCrypto.pairingCode(firstPublicKey, secondPublicKey, nonce)

    fun trustedPeers(context: Context): List<TrustedPeerInfo> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PEERS_KEY, "[]") ?: "[]"
        return LobbyTrustedPeersCodec.decode(raw)
    }

    private fun writePeers(context: Context, peers: List<TrustedPeerInfo>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(PEERS_KEY, LobbyTrustedPeersCodec.encode(peers))
            .apply()
    }

    @Synchronized
    fun trustPeer(context: Context, peer: TrustedPeerInfo) {
        writePeers(context, trustedPeers(context).filterNot { it.deviceId == peer.deviceId } + peer)
    }

    fun findTrustedPeer(context: Context, deviceId: String): TrustedPeerInfo? =
        trustedPeers(context).firstOrNull { it.deviceId == deviceId }

    @Synchronized
    fun renameTrustedPeer(context: Context, deviceId: String, name: String) {
        val cleanName = name.trim().take(48).ifBlank { "LoBBY device" }
        writePeers(
            context,
            trustedPeers(context).map { peer ->
                if (peer.deviceId == deviceId) peer.copy(name = cleanName) else peer
            }
        )
    }

    @Synchronized
    fun removeAllTrustedPeers(context: Context) {
        writePeers(context, emptyList())
    }

    @Synchronized
    fun removeTrustedPeer(context: Context, deviceId: String) {
        writePeers(context, trustedPeers(context).filterNot { it.deviceId == deviceId })
    }
}
