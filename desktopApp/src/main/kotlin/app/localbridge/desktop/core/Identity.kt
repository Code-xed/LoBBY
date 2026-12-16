package app.localbridge.desktop.core

import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.Locale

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
                val generated = KeyPairGenerator.getInstance("EC").apply {
                    initialize(ECGenParameterSpec("secp256r1"))
                }.generateKeyPair()
                privateKeyFile.writeText(encode(generated.private.encoded))
                publicKeyFile.writeText(encode(generated.public.encoded))
            }
            val publicBytes = decode(publicKeyFile.readText())
            privateKey = KeyFactory.getInstance("EC")
                .generatePrivate(PKCS8EncodedKeySpec(decode(privateKeyFile.readText())))
            identity = LocalIdentity(fingerprint(publicBytes), encode(publicBytes))
        }
    }

    fun identity(): LocalIdentity = identity

    fun sign(payload: ByteArray): String {
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(privateKey)
        signer.update(payload)
        return encode(signer.sign())
    }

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
        fun verify(publicKeyBase64: String, payload: ByteArray, signatureBase64: String): Boolean = try {
            val key = KeyFactory.getInstance("EC")
                .generatePublic(X509EncodedKeySpec(decode(publicKeyBase64)))
            val verifier = Signature.getInstance("SHA256withECDSA")
            verifier.initVerify(key)
            verifier.update(payload)
            verifier.verify(decode(signatureBase64))
        } catch (_: Exception) {
            false
        }

        fun deviceId(publicKeyBase64: String): String = try {
            fingerprint(decode(publicKeyBase64))
        } catch (_: Exception) {
            ""
        }

        fun pairingCode(firstPublicKey: String, secondPublicKey: String, nonce: String): String {
            val keys = listOf(firstPublicKey, secondPublicKey).sorted()
            val digest = MessageDigest.getInstance("SHA-256")
                .digest("${keys[0]}|${keys[1]}|$nonce".toByteArray(Charsets.UTF_8))
            val value = ((digest[0].toInt() and 0xff) shl 16) or
                ((digest[1].toInt() and 0xff) shl 8) or
                (digest[2].toInt() and 0xff)
            return String.format(Locale.ROOT, "%06d", value % 1_000_000)
        }

        private fun fingerprint(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.copyOf(16).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        }

        private fun encode(bytes: ByteArray): String =
            Base64.getEncoder().encodeToString(bytes)

        private fun decode(value: String): ByteArray =
            Base64.getMimeDecoder().decode(value.trim())
    }
}
