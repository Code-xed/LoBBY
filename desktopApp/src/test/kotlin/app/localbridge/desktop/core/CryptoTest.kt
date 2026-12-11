package app.localbridge.desktop.core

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
        assertEquals(identity.deviceId, IdentityStore.deviceId(identity.publicKey))

        val payload = "PAIR|${identity.deviceId}|nonce|${identity.publicKey}".toByteArray(Charsets.UTF_8)
        val signature = first.sign(payload)
        assertTrue(IdentityStore.verify(identity.publicKey, payload, signature))
        assertFalse(IdentityStore.verify(identity.publicKey, payload + ' '.code.toByte(), signature))
    }

    @Test
    fun `pairing code is derived from sorted keys and nonce`() {
        val first = IdentityStore(temp.resolve("pair-a").toFile()).identity()
        val second = IdentityStore(temp.resolve("pair-b").toFile()).identity()

        val code = IdentityStore.pairingCode(first.publicKey, second.publicKey, "nonce-123")
        assertEquals(code, IdentityStore.pairingCode(second.publicKey, first.publicKey, "nonce-123"))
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
}
