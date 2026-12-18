package app.localbridge

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import app.localbridge.shared.core.LobbyIdentityCrypto
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.spec.ECGenParameterSpec

/** Persistent per-installation EC identity and explicitly paired peer store. */
object LobbyIdentity {
    private const val KEY_ALIAS = "lobby.installation.identity.v1"
    private const val PREFS = "lobby_security"
    private const val PEERS_KEY = "trusted_peers"

    data class Identity(val deviceId: String, val publicKey: String)
    data class TrustedPeer(
        val deviceId: String,
        val name: String,
        val publicKey: String,
        val addedAt: Long,
        val avatarId: String = "sigil",
        val avatarColorId: String = "accent"
    )

    @Synchronized
    fun get(context: Context): Identity {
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
        return Identity(LobbyIdentityCrypto.fingerprint(publicBytes), publicKey)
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

    fun trustedPeers(context: Context): List<TrustedPeer> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PEERS_KEY, "[]") ?: "[]"
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                TrustedPeer(
                    deviceId = item.getString("id"),
                    name = item.optString("name", "LoBBY device"),
                    publicKey = item.getString("key"),
                    addedAt = item.optLong("added", 0L),
                    avatarId = item.optString("avatar", "sigil"),
                    avatarColorId = item.optString("avatarColor", "accent")
                )
            }
        } catch (_: Exception) { emptyList() }
    }

    private fun peerJson(peer: TrustedPeer): JSONObject = JSONObject()
        .put("id", peer.deviceId)
        .put("name", peer.name)
        .put("key", peer.publicKey)
        .put("added", peer.addedAt)
        .put("avatar", peer.avatarId)
        .put("avatarColor", peer.avatarColorId)

    @Synchronized
    fun trustPeer(context: Context, peer: TrustedPeer) {
        val peers = trustedPeers(context).filterNot { it.deviceId == peer.deviceId } + peer
        val array = JSONArray()
        peers.forEach { array.put(peerJson(it)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(PEERS_KEY, array.toString()).apply()
    }

    fun findTrustedPeer(context: Context, deviceId: String): TrustedPeer? = trustedPeers(context).firstOrNull { it.deviceId == deviceId }

    @Synchronized
    fun renameTrustedPeer(context: Context, deviceId: String, name: String) {
        val cleanName = name.trim().take(48).ifBlank { "LoBBY device" }
        val peers = trustedPeers(context).map { peer ->
            if (peer.deviceId == deviceId) peer.copy(name = cleanName) else peer
        }
        val array = JSONArray()
        peers.forEach { array.put(peerJson(it)) }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(PEERS_KEY, array.toString()).apply()
    }

    @Synchronized
    fun removeAllTrustedPeers(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(PEERS_KEY, "[]").apply()
    }

    @Synchronized
    fun removeTrustedPeer(context: Context, deviceId: String) {
        val array = JSONArray()
        trustedPeers(context).filterNot { it.deviceId == deviceId }.forEach {
            array.put(peerJson(it))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(PEERS_KEY, array.toString()).apply()
    }
}
