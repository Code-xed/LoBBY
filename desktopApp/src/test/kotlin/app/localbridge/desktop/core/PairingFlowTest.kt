package app.localbridge.desktop.core

import app.localbridge.shared.core.LobbyIdentityCrypto
import app.localbridge.shared.core.LobbyPairingFlow
import app.localbridge.shared.core.LobbyProtocolJson
import app.localbridge.shared.core.LobbyWire
import org.json.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Path

class PairingFlowTest {
    @TempDir
    lateinit var temp: Path

    private data class Fixture(
        val local: IdentityStore,
        val remote: IdentityStore,
        val nonce: String
    )

    private fun fixture(): Fixture = Fixture(
        local = IdentityStore(temp.resolve("local").toFile()),
        remote = IdentityStore(temp.resolve("remote").toFile()),
        nonce = "0123456789abcdef0123456789abcdef"
    )

    private fun expectedCode(fixture: Fixture): String =
        LobbyIdentityCrypto.pairingCode(
            fixture.local.identity().publicKey,
            fixture.remote.identity().publicKey,
            fixture.nonce
        )

    private fun exchange(
        fixture: Fixture,
        active: Boolean = true,
        startedStatus: String = "pending",
        code: String = expectedCode(fixture),
        remoteIdentity: app.localbridge.shared.DeviceIdentity = fixture.remote.identity()
    ): Pair<JSONObject, JSONObject> {
        val start = JSONObject()
            .put("status", startedStatus)
            .put("nonce", fixture.nonce)
            .put("code", code)
            .put(
                "identity",
                LobbyProtocolJson.identityJson(remoteIdentity, "LoBBY-Remote", protocol = 1)
            )
        val finalStatus = JSONObject()
            .put("status", if (active) "accepted" else "declined")
            .put("identity", LobbyProtocolJson.identityJson(fixture.local.identity(), "LoBBY-Local", protocol = 1))
        return start to finalStatus
    }

    @Test
    fun `verified pairing request polls until accepted and returns peer`() {
        val fixture = fixture()
        val symbol = fixture.local.identity()
        var signedPayload: String? = null
        var requestBody: JSONObject? = null
        var waits = 0
        val (start, finalStatus) = exchange(fixture)
        val result = LobbyPairingFlow.requestPairing(
            fallbackPeerName = "fallback",
            localIdentity = symbol,
            senderName = "LoBBY-Local",
            avatarId = "sigil",
            avatarColorId = "accent",
            nonce = fixture.nonce,
            sign = {
                signedPayload = String(it, Charsets.UTF_8)
                fixture.local.sign(it)
            },
            sendRequest = {
                requestBody = JSONObject(it)
                start
            },
            fetchStatus = { finalStatus },
            isCancelled = { false },
            sleep = { waits++ }
        )
        assertEquals(1, waits)
        assertEquals("PAIR|${symbol.deviceId}|${fixture.nonce}|${symbol.publicKey}", signedPayload)
        val sent = requestBody!!
        assertEquals(symbol.deviceId, sent.getString("deviceId"))
        assertEquals(symbol.publicKey, sent.getString("publicKey"))
        assertEquals("LoBBY-Local", sent.getString("name"))
        assertEquals("sigil", sent.getString("avatarId"))
        assertEquals("accent", sent.getString("avatarColorId"))
        assertEquals(fixture.nonce, sent.getString("nonce"))
        val remote = fixture.remote.identity()
        assertEquals(remote.deviceId, result.deviceId)
        assertEquals("LoBBY-Remote", result.name)
        assertEquals(remote.publicKey, result.publicKey)
        assertEquals("sigil", result.avatarId)
        assertEquals("accent", result.avatarColorId)
        assertEquals(expectedCode(fixture), result.code)
    }

    @Test
    fun `mismatched verification code fails before status polling`() {
        val fixture = fixture()
        val (start, _) = exchange(fixture, code = "000000")
        val error = assertThrows(IOException::class.java) {
            LobbyPairingFlow.requestPairing(
                fallbackPeerName = "fallback",
                localIdentity = fixture.local.identity(),
                senderName = "LoBBY-Local",
                avatarId = "sigil",
                avatarColorId = "accent",
                nonce = fixture.nonce,
                sign = fixture.local::sign,
                sendRequest = { start },
                fetchStatus = { error("must not poll") },
                isCancelled = { false },
                sleep = { error("must not sleep") }
            )
        }
        assertEquals("Pairing verification code mismatch", error.message)
    }

    @Test
    fun `mismatched remote fingerprint fails before code check`() {
        val fixture = fixture()
        val remote = fixture.remote.identity()
        val badIdentity = remote.copy(deviceId = "wrong-device-id")
        val (start, _) = exchange(fixture, remoteIdentity = badIdentity)
        val error = assertThrows(IOException::class.java) {
            LobbyPairingFlow.requestPairing(
                fallbackPeerName = "fallback",
                localIdentity = fixture.local.identity(),
                senderName = "LoBBY-Local",
                avatarId = "sigil",
                avatarColorId = "accent",
                nonce = fixture.nonce,
                sign = fixture.local::sign,
                sendRequest = { start },
                fetchStatus = { error("must not poll") },
                isCancelled = { false },
                sleep = { error("must not sleep") }
            )
        }
        assertEquals("Remote identity fingerprint is invalid", error.message)
    }

    @Test
    fun `declined and timeout statuses map to pairing errors`() {
        val fixture = fixture()
        val declined = assertThrows(IOException::class.java) {
            LobbyPairingFlow.requestPairing(
                fallbackPeerName = "fallback",
                localIdentity = fixture.local.identity(),
                senderName = "LoBBY-Local",
                avatarId = "sigil",
                avatarColorId = "accent",
                nonce = fixture.nonce,
                sign = fixture.local::sign,
                sendRequest = { exchange(fixture, startedStatus = "declined").first },
                fetchStatus = { error("must not poll") },
                isCancelled = { false },
                sleep = { error("must not sleep") }
            )
        }
        assertEquals("Pairing was declined", declined.message)

        val timeout = assertThrows(IOException::class.java) {
            LobbyPairingFlow.requestPairing(
                fallbackPeerName = "fallback",
                localIdentity = fixture.local.identity(),
                senderName = "LoBBY-Local",
                avatarId = "sigil",
                avatarColorId = "accent",
                nonce = fixture.nonce,
                sign = fixture.local::sign,
                sendRequest = { exchange(fixture, startedStatus = "expired").first },
                fetchStatus = { error("must not poll") },
                isCancelled = { false },
                sleep = { error("must not sleep") }
            )
        }
        assertEquals("Pairing timed out", timeout.message)
    }

    @Test
    fun `accepted pairing flow polls pending states and cancellation wins`() {
        var polls = 0
        val status = LobbyPairingFlow.awaitAcceptedPairing(
            initialStatus = "pending",
            fetchStatus = {
                polls++
                JSONObject().put("status", if (polls >= 2) "accepted" else "pending")
            },
            isCancelled = { false },
            sleep = {}
        )
        assertEquals("accepted", status)
        assertEquals(2, polls)

        var timedOutPolls = 0
        val error = assertThrows(IOException::class.java) {
            LobbyPairingFlow.awaitAcceptedPairing(
                initialStatus = "pending",
                fetchStatus = {
                    timedOutPolls++
                    JSONObject().put("status", "pending")
                },
                isCancelled = { false },
                sleep = {}
            )
        }
        assertEquals("Pairing timed out", error.message)
        assertEquals(180, timedOutPolls)

        assertThrows(InterruptedException::class.java) {
            LobbyPairingFlow.awaitAcceptedPairing(
                initialStatus = "pending",
                fetchStatus = { error("must not poll") },
                isCancelled = { true },
                sleep = { error("must not sleep") }
            )
        }
    }

    @Test
    fun `basic auth accepts matching credentials and rejects malformed headers`() {
        val encoded = java.util.Base64.getEncoder().encodeToString("lobby:secret".toByteArray())
        assertTrue(
            app.localbridge.shared.core.LobbyWebdavAuth.allowsBasic("Basic $encoded", "lobby", "secret")
        )
        assertTrue(
            app.localbridge.shared.core.LobbyWebdavAuth.allowsBasic("basic  $encoded ", "lobby", "secret")
        )
        assertFalse(
            app.localbridge.shared.core.LobbyWebdavAuth.allowsBasic("Basic $encoded", "lobby", "wrong")
        )
        assertFalse(
            app.localbridge.shared.core.LobbyWebdavAuth.allowsBasic("Bearer $encoded", "lobby", "secret")
        )
        assertFalse(
            app.localbridge.shared.core.LobbyWebdavAuth.allowsBasic("Basic !!!", "lobby", "secret")
        )
        val noColon = java.util.Base64.getEncoder().encodeToString("lobby".toByteArray())
        assertFalse(
            app.localbridge.shared.core.LobbyWebdavAuth.allowsBasic("Basic $noColon", "lobby", "secret")
        )
    }
}
