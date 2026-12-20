package app.localbridge.desktop.core

import app.localbridge.shared.core.LobbyCrypto
import app.localbridge.shared.core.LobbyRequestAuth
import app.localbridge.shared.core.LobbyWire
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.spec.SecretKeySpec

class RequestAuthTest {
    @TempDir
    lateinit var temp: Path

    @Test
    fun `parses benchmark headers with distinct wire errors`() {
        assertEquals(LobbyRequestAuth.BenchmarkHeaderResult.Missing, LobbyRequestAuth.parseBenchmarkHeader(null))
        assertEquals(LobbyRequestAuth.BenchmarkHeaderResult.Invalid, LobbyRequestAuth.parseBenchmarkHeader("one:two"))
        assertEquals(
            LobbyRequestAuth.BenchmarkHeaderResult.InvalidTimestamp,
            LobbyRequestAuth.parseBenchmarkHeader("device:not-a-number:nonce:signature")
        )
        assertEquals(
            LobbyRequestAuth.BenchmarkHeaderResult.Valid(
                LobbyRequestAuth.BenchmarkHeader("device", 123L, "nonce", "signature")
            ),
            LobbyRequestAuth.parseBenchmarkHeader("device:123:nonce:signature")
        )
    }

    @Test
    fun `session requests accept a nonce once per key prefix`() {
        val key = SecretKeySpec(ByteArray(32) { it.toByte() }, "AES")
        val path = "/api/lobby/v1/transfers/t1/files/0/chunks/0"
        val header = LobbyCrypto.createSessionAuthHeader(key, "PUT", path)
        val nonces = ConcurrentHashMap<String, Long>()

        assertFalse(LobbyRequestAuth.verifySessionRequest(key, null, "PUT", path, nonces, "t1:"))
        assertTrue(LobbyRequestAuth.verifySessionRequest(key, header, "PUT", path, nonces, "t1:"))
        assertFalse(LobbyRequestAuth.verifySessionRequest(key, header, "PUT", path, nonces, "t1:"))
        assertFalse(LobbyRequestAuth.verifySessionRequest(key, header, "PUT", "$path-x", nonces, "t1:"))
        assertTrue(LobbyRequestAuth.verifySessionRequest(key, header, "PUT", path, nonces, "t2:"))
    }

    @Test
    fun `nonce cache clears entries after replay window`() {
        val nonces = ConcurrentHashMap<String, Long>()
        assertTrue(LobbyRequestAuth.consumeNonce(nonces, "a", 1_000_000L))
        assertFalse(LobbyRequestAuth.consumeNonce(nonces, "a", 1_100_000L))
        assertTrue(LobbyRequestAuth.consumeNonce(nonces, "b", 200_000_000L))
        assertTrue(LobbyRequestAuth.consumeNonce(nonces, "a", 200_000_000L))
    }

    @Test
    fun `benchmark caller verifies trusted key timestamp and replay`() {
        val store = IdentityStore(temp.resolve("peer").toFile())
        val identity = store.identity()
        val now = 1_700_000_000_000L
        val nonce = "benchmarknonce123456"
        val canonical = LobbyWire.benchmarkCanonical(
            deviceId = identity.deviceId,
            timestamp = now,
            nonce = nonce,
            testId = "0123456789abcdef0123456789abcdef",
            fileCount = 2,
            chunksPerFile = 3,
            fileIndex = 1,
            chunkIndex = 2,
            payloadSize = 65_536
        )
        val header = LobbyRequestAuth.BenchmarkHeader(
            deviceId = identity.deviceId,
            timestamp = now,
            nonce = nonce,
            signature = store.sign(canonical.toByteArray(Charsets.UTF_8))
        )
        val trusted = { id: String -> identity.publicKey.takeIf { id == identity.deviceId } }
        val nonces = ConcurrentHashMap<String, Long>()

        assertEquals(
            identity.deviceId,
            LobbyRequestAuth.verifyBenchmarkCaller(header, canonical, trusted, nonces, nowMillis = now)
        )
        assertNull(LobbyRequestAuth.verifyBenchmarkCaller(header, canonical, trusted, nonces, nowMillis = now))

        val unknownNonce = header.copy(nonce = "unknownpeernonce1234")
        assertNull(LobbyRequestAuth.verifyBenchmarkCaller(unknownNonce, canonical, { null }, nonces, nowMillis = now))

        val badSignature = header.copy(nonce = "badsignaturenonce12", signature = store.sign("wrong".toByteArray()))
        assertNull(LobbyRequestAuth.verifyBenchmarkCaller(badSignature, canonical, trusted, nonces, nowMillis = now))

        val oldTime = now - 120_001L
        val oldCanonical = canonical.replace("|$now|", "|$oldTime|")
        val oldHeader = header.copy(
            timestamp = oldTime,
            nonce = "expirednonce123456",
            signature = store.sign(oldCanonical.toByteArray(Charsets.UTF_8))
        )
        assertNull(LobbyRequestAuth.verifyBenchmarkCaller(oldHeader, oldCanonical, trusted, nonces, nowMillis = now))
    }
}
