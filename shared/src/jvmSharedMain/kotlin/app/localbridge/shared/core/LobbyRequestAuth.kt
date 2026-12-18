package app.localbridge.shared.core

import javax.crypto.spec.SecretKeySpec

/**
 * Request authentication and replay protection shared by the native receivers.
 *
 * Session-authenticated chunk/complete/cancel requests and benchmark requests
 * use the same signed-header format on Android and desktop. Callers keep their
 * platform-specific HTTP error responses and trusted-peer storage.
 */
object LobbyRequestAuth {
    data class BenchmarkHeader(
        val deviceId: String,
        val timestamp: Long,
        val nonce: String,
        val signature: String
    )

    sealed class BenchmarkHeaderResult {
        object Missing : BenchmarkHeaderResult()
        object Invalid : BenchmarkHeaderResult()
        object InvalidTimestamp : BenchmarkHeaderResult()
        data class Valid(val header: BenchmarkHeader) : BenchmarkHeaderResult()
    }

    private val SENDER_ID_PATTERN = Regex("[a-fA-F0-9]{32}")
    private val NONCE_PATTERN = Regex("[A-Za-z0-9]{16,64}")

    fun verifySessionRequest(
        sessionKey: SecretKeySpec,
        header: String?,
        method: String,
        path: String,
        usedNonces: MutableMap<String, Long>,
        nonceKeyPrefix: String = ""
    ): Boolean {
        val nonce = LobbyCrypto.verifySessionAuthHeader(sessionKey, header, method, path) ?: return false
        return consumeNonce(usedNonces, "$nonceKeyPrefix$nonce")
    }

    fun parseBenchmarkHeader(raw: String?): BenchmarkHeaderResult {
        val parts = raw?.split(':') ?: return BenchmarkHeaderResult.Missing
        if (parts.size != 4) return BenchmarkHeaderResult.Invalid
        val timestamp = parts[1].toLongOrNull() ?: return BenchmarkHeaderResult.InvalidTimestamp
        return BenchmarkHeaderResult.Valid(
            BenchmarkHeader(
                deviceId = parts[0],
                timestamp = timestamp,
                nonce = parts[2],
                signature = parts[3]
            )
        )
    }

    fun verifyBenchmarkCaller(
        header: BenchmarkHeader,
        canonical: String,
        trustedPublicKey: (String) -> String?,
        usedNonces: MutableMap<String, Long>,
        nowMillis: Long = System.currentTimeMillis()
    ): String? {
        if (!SENDER_ID_PATTERN.matches(header.deviceId) ||
            !NONCE_PATTERN.matches(header.nonce) ||
            kotlin.math.abs(nowMillis - header.timestamp) > 120_000L
        ) return null
        val publicKey = trustedPublicKey(header.deviceId) ?: return null
        if (!LobbyIdentityCrypto.verify(publicKey, canonical.toByteArray(Charsets.UTF_8), header.signature)) return null
        if (!consumeNonce(usedNonces, "bench:${header.deviceId}:${header.nonce}", nowMillis)) return null
        return header.deviceId
    }

    /** Records a nonce after clearing entries older than the 180s replay window. */
    fun consumeNonce(
        usedNonces: MutableMap<String, Long>,
        key: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        usedNonces.entries.removeIf { nowMillis - it.value > 180_000L }
        return usedNonces.putIfAbsent(key, nowMillis) == null
    }
}
