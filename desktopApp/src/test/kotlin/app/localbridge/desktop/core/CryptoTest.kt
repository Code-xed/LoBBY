package app.localbridge.desktop.core

import app.localbridge.shared.core.LobbyCrypto
import app.localbridge.shared.core.LobbyIdentityCrypto
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Path
import java.security.KeyFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Base64
import javax.crypto.spec.SecretKeySpec

class CryptoTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun `identity persists and signs verifiable payloads`() {
        val root = temp.resolve("identity").toFile()
        val first = IdentityStore(root)
        val second = IdentityStore(root)

        val identity = first.identity()
        assertEquals(32, identity.deviceId.length)
        assertTrue(identity.deviceId.matches(Regex("[0-9a-f]{32}")))
        assertEquals(identity, second.identity())
        assertEquals(identity.deviceId, LobbyIdentityCrypto.deviceId(identity.publicKey))

        val payload = "PAIR|${identity.deviceId}|nonce|${identity.publicKey}".toByteArray(Charsets.UTF_8)
        val signature = first.sign(payload)
        assertTrue(LobbyIdentityCrypto.verify(identity.publicKey, payload, signature))
        assertFalse(LobbyIdentityCrypto.verify(identity.publicKey, payload + ' '.code.toByte(), signature))
    }

    @Test
    fun `pairing code is derived from sorted keys and nonce`() {
        val first = IdentityStore(temp.resolve("pair-a").toFile()).identity()
        val second = IdentityStore(temp.resolve("pair-b").toFile()).identity()

        val code = LobbyIdentityCrypto.pairingCode(first.publicKey, second.publicKey, "nonce-123")
        assertEquals(code, LobbyIdentityCrypto.pairingCode(second.publicKey, first.publicKey, "nonce-123"))
        assertTrue(code.matches(Regex("\\d{6}")))
    }

    @Test
    fun `ECDH and HKDF produce the same session key on both sides`() {
        val sender = LobbyCrypto.createEphemeralKeyPair()
        val receiver = LobbyCrypto.createEphemeralKeyPair()
        val transferId = "abc123"

        val senderKey = LobbyCrypto.deriveSessionKey(
            sender.private,
            LobbyCrypto.encodePublicKey(receiver),
            transferId,
            "sender",
            "receiver"
        )
        val receiverKey = LobbyCrypto.deriveSessionKey(
            receiver.private,
            LobbyCrypto.encodePublicKey(sender),
            transferId,
            "sender",
            "receiver"
        )

        assertArrayEquals(senderKey.encoded, receiverKey.encoded)
        assertEquals(32, senderKey.encoded.size)
    }

    @Test
    fun `AES GCM chunk round trips and rejects tampering`() {
        val sender = LobbyCrypto.createEphemeralKeyPair()
        val receiver = LobbyCrypto.createEphemeralKeyPair()
        val key = LobbyCrypto.deriveSessionKey(
            sender.private,
            LobbyCrypto.encodePublicKey(receiver),
            "transfer",
            "sender",
            "receiver"
        )
        val plain = ByteArray(300_000) { (it % 251).toByte() }
        val encrypted = ByteArrayOutputStream()
        LobbyCrypto.encryptRange(
            input = ByteArrayInputStream(plain),
            output = encrypted,
            length = plain.size.toLong(),
            key = key,
            transferId = "transfer",
            fileIndex = 0,
            chunkIndex = 0,
            offset = 0L,
            bufferSize = 64 * 1024,
            cancelled = { false },
            onPlainBytes = { }
        )

        assertEquals(LobbyCrypto.encryptedLength(plain.size.toLong()), encrypted.size().toLong())

        val target = File(temp.toFile(), "chunk.bin")
        LobbyCrypto.decryptStreamToFile(
            ByteArrayInputStream(encrypted.toByteArray()),
            target,
            plain.size.toLong(),
            key,
            "transfer",
            0,
            0,
            0L
        )
        assertArrayEquals(plain, target.readBytes())

        val tampered = encrypted.toByteArray().apply { this[this.size - 1] = (this[this.size - 1].toInt() xor 1).toByte() }
        assertThrows(IOException::class.java) {
            LobbyCrypto.decryptStreamToFile(
                ByteArrayInputStream(tampered),
                File(temp.toFile(), "tampered.bin"),
                plain.size.toLong(),
                key,
                "transfer",
                0,
                0,
                0L
            )
        }
    }

    @Test
    fun `session header verifies method path and nonce`() {
        val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
        val header = LobbyCrypto.createSessionAuthHeader(key, "put", "/api/lobby/v1/transfers/t/files/0/chunks/0")

        val nonce = LobbyCrypto.verifySessionAuthHeader(
            key,
            header,
            "PUT",
            "/api/lobby/v1/transfers/t/files/0/chunks/0"
        )
        assertTrue(nonce != null && nonce.isNotBlank())

        assertNull(
            LobbyCrypto.verifySessionAuthHeader(
                key,
                header,
                "PUT",
                "/api/lobby/v1/transfers/t/files/0/chunks/1"
            )
        )
        assertNull(
            LobbyCrypto.verifySessionAuthHeader(
                key,
                header,
                "GET",
                "/api/lobby/v1/transfers/t/files/0/chunks/0"
            )
        )
    }

    @Test
    fun `shared crypto matches fixed OpenSSL ECDH vector`() {
        val privateKey = KeyFactory.getInstance("EC").generatePrivate(
            PKCS8EncodedKeySpec(Base64.getMimeDecoder().decode(GOLDEN_PRIVATE_KEY))
        )

        val key = LobbyCrypto.deriveSessionKey(
            localPrivateKey = privateKey,
            remotePublicKeyBase64 = GOLDEN_PUBLIC_KEY,
            transferId = "golden-transfer",
            senderId = "sender-id",
            receiverId = "receiver-id"
        )

        assertArrayEquals(Base64.getDecoder().decode(GOLDEN_SESSION_KEY), key.encoded)
    }

    @Test
    fun `session keys survive the shared manifest encoding`() {
        val key = SecretKeySpec(ByteArray(32) { (it * 7).toByte() }, "AES")
        val encoded = LobbyCrypto.encodeKey(key)
        assertArrayEquals(key.encoded, LobbyCrypto.decodeKey(encoded).encoded)
    }

    private companion object {
        // Generated with OpenSSL 3.6.5: P-256 ECDH + HKDF-SHA256 over
        // "LoBBY-Transfer-v1|golden-transfer|sender-id|receiver-id".
        const val GOLDEN_PRIVATE_KEY =
            "MIGHAgEAMBMGByqGSM49AgEGCCqGSM49AwEHBG0wawIBAQQgQWz1x7lHdgKIRnC4EZ4IxgxZA73plDGhPnfB2+BIocahRANCAAQtBiM3Bk2VTRvyxUT+y0rxnWiHdFV/8A18WFS63YP78xFhfU41iBf0QCykYDpokA8+Eg0PEaKmLhzIJ482/xnG"
        const val GOLDEN_PUBLIC_KEY =
            "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE2DMsXLnBMqGzRsP1wGMO5J51lz7C3ufjWRlqUW+XspVg2ePIWXLNVh1swcoCfYv/7iy8MfnGRMI/ROwumv6oSQ=="
        const val GOLDEN_SESSION_KEY = "jaSMUP+cUoFusunXNl160T0o8CuWIpvoPCCzkrzGXsU="
    }
}
