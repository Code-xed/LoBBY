package app.localbridge.shared.core

import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.Locale

/**
 * Shared LoBBY identity primitives for Android and desktop.
 *
 * Wire compatibility with the original Android implementation: X.509 encoded
 * P-256 public keys, SHA-256 fingerprints truncated to 16 bytes (32 hex chars),
 * SHA256withECDSA signatures, and six-digit pairing codes derived from sorted
 * public keys plus the pairing nonce.
 *
 * Key storage stays platform-specific (Android Keystore vs. desktop key file).
 */
object LobbyIdentityCrypto {
    fun generateKeyPair(): KeyPair =
        KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()

    fun sign(privateKey: PrivateKey, payload: ByteArray): String {
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(privateKey)
        signer.update(payload)
        return encode(signer.sign())
    }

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
            ((digest[1].toInt() and 0xff) shl 8) or (digest[2].toInt() and 0xff)
        return String.format(Locale.ROOT, "%06d", value % 1_000_000)
    }

    fun fingerprint(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.copyOf(16).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
    }

    fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    fun decode(value: String): ByteArray = Base64.getMimeDecoder().decode(value.trim())
}
