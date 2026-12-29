package app.localbridge.shared.core

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Wire-compatible LoBBY transfer crypto shared by Android and desktop:
 * ephemeral ECDH P-256, HKDF-SHA256, AES-256-GCM per chunk and
 * HMAC-SHA256 session authentication.
 *
 * This lives in a JVM source set because both platforms use JCA. Identity
 * storage and keystore concerns remain platform-specific.
 */
object LobbyCrypto {
    private const val NONCE_BYTES = 12
    private const val TAG_BYTES = 16
    private val random = SecureRandom()

    fun encryptedLength(plainLength: Long): Long = plainLength + NONCE_BYTES + TAG_BYTES

    fun createEphemeralKeyPair(): KeyPair =
        KeyPairGenerator.getInstance("EC").apply {
            initialize(ECGenParameterSpec("secp256r1"))
        }.generateKeyPair()

    fun encodePublicKey(pair: KeyPair): String =
        Base64.getEncoder().encodeToString(pair.public.encoded)

    fun deriveSessionKey(
        localPrivateKey: java.security.PrivateKey,
        remotePublicKeyBase64: String,
        transferId: String,
        senderId: String,
        receiverId: String
    ): SecretKeySpec {
        val remotePublic = KeyFactory.getInstance("EC").generatePublic(
            X509EncodedKeySpec(Base64.getMimeDecoder().decode(remotePublicKeyBase64))
        )
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(localPrivateKey)
        agreement.doPhase(remotePublic, true)
        val sharedSecret = agreement.generateSecret()
        val info = "LoBBY-Transfer-v1|$transferId|$senderId|$receiverId".toByteArray(Charsets.UTF_8)
        val salt = MessageDigest.getInstance("SHA-256").digest(info)
        val extract = Mac.getInstance("HmacSHA256")
        extract.init(SecretKeySpec(salt, "HmacSHA256"))
        val pseudoRandomKey = extract.doFinal(sharedSecret)
        val expand = Mac.getInstance("HmacSHA256")
        expand.init(SecretKeySpec(pseudoRandomKey, "HmacSHA256"))
        expand.update(info)
        expand.update(1.toByte())
        val key = expand.doFinal().copyOf(32)
        sharedSecret.fill(0)
        pseudoRandomKey.fill(0)
        return SecretKeySpec(key, "AES")
    }

    fun encodeKey(key: SecretKeySpec): String = Base64.getEncoder().encodeToString(key.encoded)

    fun decodeKey(value: String): SecretKeySpec =
        SecretKeySpec(Base64.getMimeDecoder().decode(value), "AES")

    fun encodePrivateKey(key: java.security.PrivateKey): String =
        Base64.getEncoder().encodeToString(key.encoded)

    fun decodePrivateKey(value: String): java.security.PrivateKey =
        KeyFactory.getInstance("EC").generatePrivate(
            PKCS8EncodedKeySpec(Base64.getMimeDecoder().decode(value))
        )

    fun createSessionAuthHeader(key: SecretKeySpec, method: String, path: String): String {
        val timestamp = System.currentTimeMillis()
        val nonce = UUID.randomUUID().toString().replace("-", "")
        val canonical = "${method.uppercase()}|$path|$timestamp|$nonce".toByteArray(Charsets.UTF_8)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key.encoded, "HmacSHA256"))
        val signature = Base64.getEncoder().encodeToString(mac.doFinal(canonical))
        return "$timestamp:$nonce:$signature"
    }

    fun verifySessionAuthHeader(key: SecretKeySpec, header: String?, method: String, path: String): String? {
        val parts = header?.split(':') ?: return null
        if (parts.size != 3) return null
        val timestamp = parts[0].toLongOrNull() ?: return null
        if (kotlin.math.abs(System.currentTimeMillis() - timestamp) > 120_000L) return null
        val nonce = parts[1]
        if (!nonce.matches(Regex("[A-Za-z0-9]{16,64}"))) return null
        return try {
            val canonical = "${method.uppercase()}|$path|$timestamp|$nonce".toByteArray(Charsets.UTF_8)
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(key.encoded, "HmacSHA256"))
            val expected = mac.doFinal(canonical)
            val actual = Base64.getMimeDecoder().decode(parts[2])
            if (MessageDigest.isEqual(expected, actual)) nonce else null
        } catch (_: Exception) {
            null
        }
    }

    fun aad(transferId: String, fileIndex: Int, chunkIndex: Int, offset: Long, length: Long): ByteArray =
        "$transferId|$fileIndex|$chunkIndex|$offset|$length".toByteArray(Charsets.UTF_8)

    /** Streams a file range through AES-GCM without buffering an entire chunk in RAM. */
    fun encryptRange(
        input: InputStream,
        output: OutputStream,
        length: Long,
        key: SecretKeySpec,
        transferId: String,
        fileIndex: Int,
        chunkIndex: Int,
        offset: Long,
        bufferSize: Int,
        cancelled: () -> Boolean,
        onPlainBytes: (Int) -> Unit
    ) {
        val nonce = ByteArray(NONCE_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BYTES * 8, nonce))
        cipher.updateAAD(aad(transferId, fileIndex, chunkIndex, offset, length))
        output.write(nonce)
        val buffer = ByteArray(bufferSize.coerceIn(64 * 1024, 1024 * 1024))
        var remaining = length
        while (remaining > 0L) {
            if (cancelled()) throw InterruptedException("Transfer cancelled")
            val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (count < 0) throw IOException("File ended before the requested chunk was read")
            val encrypted = cipher.update(buffer, 0, count)
            if (encrypted != null && encrypted.isNotEmpty()) output.write(encrypted)
            onPlainBytes(count)
            remaining -= count
        }
        val finalBytes = cipher.doFinal()
        if (finalBytes.isNotEmpty()) output.write(finalBytes)
        output.flush()
    }

    /** Streams an encrypted chunk directly from the socket into the target staging file at [offset], verifying the GCM tag. */
    fun decryptStreamToFile(
        input: InputStream,
        targetFile: File,
        expectedPlainLength: Long,
        key: SecretKeySpec,
        transferId: String,
        fileIndex: Int,
        chunkIndex: Int,
        offset: Long
    ) {
        try {
            val nonce = ByteArray(NONCE_BYTES)
            readFully(input, nonce)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BYTES * 8, nonce))
            cipher.updateAAD(aad(transferId, fileIndex, chunkIndex, offset, expectedPlainLength))
            val encryptedRemaining = expectedPlainLength + TAG_BYTES
            var remaining = encryptedRemaining
            var writtenPlain = 0L
            val buffer = ByteArray(256 * 1024)
            RandomAccessFile(targetFile, "rw").use { target ->
                target.seek(offset)
                while (remaining > 0L) {
                    val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                    if (count < 0) throw IOException("Encrypted chunk is truncated")
                    remaining -= count
                    val decoded = cipher.update(buffer, 0, count)
                    if (decoded != null && decoded.isNotEmpty()) {
                        target.write(decoded)
                        writtenPlain += decoded.size
                    }
                }
                val finalBytes = cipher.doFinal()
                if (finalBytes.isNotEmpty()) {
                    target.write(finalBytes)
                    writtenPlain += finalBytes.size
                }
            }
            if (writtenPlain != expectedPlainLength) throw IOException("Decrypted chunk length mismatch")
        } catch (error: Exception) {
            throw IOException("Chunk authentication failed", error)
        }
    }

    private fun readFully(input: InputStream, target: ByteArray) {
        var offset = 0
        while (offset < target.size) {
            val count = input.read(target, offset, target.size - offset)
            if (count < 0) throw IOException("Encrypted chunk is truncated")
            offset += count
        }
    }
}
