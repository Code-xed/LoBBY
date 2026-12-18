package app.localbridge.desktop.core

import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.core.LobbyIdentityCrypto
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.spec.PKCS8EncodedKeySpec

/** Public half of a LoBBY installation identity. */
data class LocalIdentity(
    val deviceId: String,
    val publicKey: String
)

/** A peer the user explicitly paired with. */
data class TrustedPeer(
    val deviceId: String,
    val name: String,
    val publicKey: String,
    val addedAt: Long,
    val avatarId: String = ProfileAvatarPreset.SIGIL.id,
    val avatarColorId: String = ProfileAvatarColorPreset.ACCENT.id
)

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
    private val identity: LocalIdentity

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
            identity = LocalIdentity(LobbyIdentityCrypto.fingerprint(publicBytes), LobbyIdentityCrypto.encode(publicBytes))
        }
    }

    fun identity(): LocalIdentity = identity

    fun sign(payload: ByteArray): String = LobbyIdentityCrypto.sign(privateKey, payload)

    fun peers(): List<TrustedPeer> = synchronized(lock) {
        if (!peersFile.isFile) return emptyList()
        runCatching {
            val array = JSONArray(peersFile.readText(Charsets.UTF_8))
            (0 until array.length()).map { index ->
                val item = array.getJSONObject(index)
                TrustedPeer(
                    deviceId = item.getString("id"),
                    name = item.optString("name", "LoBBY device"),
                    publicKey = item.getString("key"),
                    addedAt = item.optLong("added", 0L),
                    avatarId = ProfileAvatarPreset.fromId(item.optString("avatar", "")).id,
                    avatarColorId = ProfileAvatarColorPreset.fromId(item.optString("avatarColor", "")).id
                )
            }
        }.getOrDefault(emptyList())
    }

    fun findPeer(deviceId: String): TrustedPeer? = peers().firstOrNull { it.deviceId == deviceId }

    fun trust(peer: TrustedPeer) = synchronized(lock) {
        val updated = peers().filterNot { it.deviceId == peer.deviceId } + peer
        val array = JSONArray()
        updated.forEach {
            array.put(
                JSONObject()
                    .put("id", it.deviceId)
                    .put("name", it.name)
                    .put("key", it.publicKey)
                    .put("added", it.addedAt)
                    .put("avatar", it.avatarId)
                    .put("avatarColor", it.avatarColorId)
            )
        }
        peersFile.writeText(array.toString(), Charsets.UTF_8)
    }

    fun forget(deviceId: String) = synchronized(lock) {
        val updated = peers().filterNot { it.deviceId == deviceId }
        val array = JSONArray()
        updated.forEach {
            array.put(
                JSONObject()
                    .put("id", it.deviceId)
                    .put("name", it.name)
                    .put("key", it.publicKey)
                    .put("added", it.addedAt)
                    .put("avatar", it.avatarId)
                    .put("avatarColor", it.avatarColorId)
            )
        }
        peersFile.writeText(array.toString(), Charsets.UTF_8)
    }

    fun rename(deviceId: String, name: String) = synchronized(lock) {
        val clean = name.trim().ifBlank { "LoBBY device" }.take(80)
        val updated = peers().map { if (it.deviceId == deviceId) it.copy(name = clean) else it }
        val array = JSONArray()
        updated.forEach {
            array.put(
                JSONObject()
                    .put("id", it.deviceId)
                    .put("name", it.name)
                    .put("key", it.publicKey)
                    .put("added", it.addedAt)
                    .put("avatar", it.avatarId)
                    .put("avatarColor", it.avatarColorId)
            )
        }
        peersFile.writeText(array.toString(), Charsets.UTF_8)
    }

    companion object {
        fun verify(publicKeyBase64: String, payload: ByteArray, signatureBase64: String): Boolean =
            LobbyIdentityCrypto.verify(publicKeyBase64, payload, signatureBase64)

        fun deviceId(publicKeyBase64: String): String = LobbyIdentityCrypto.deviceId(publicKeyBase64)

        fun pairingCode(firstPublicKey: String, secondPublicKey: String, nonce: String): String =
            LobbyIdentityCrypto.pairingCode(firstPublicKey, secondPublicKey, nonce)
    }
}
