package app.localbridge.shared.core

import app.localbridge.shared.PairBenchmark
import org.json.JSONArray
import org.json.JSONObject

/**
 * Shared JSON persistence for stored link-speed benchmark results.
 *
 * Android stores the encoded array in SharedPreferences and desktop stores the
 * same array in `benchmarks.json`, so both platforms use identical fields.
 */
object LobbyBenchmarkCodec {
    fun entryJson(result: PairBenchmark): JSONObject = JSONObject()
        .put("peer", result.peerId)
        .put("direction", result.direction)
        .put("MBps", result.bestMedianMBps)
        .put("connections", result.optimalConnections)
        .put("files", result.optimalParallelFiles)
        .put("chunk", result.chunkSizeMiB)
        .put("tested", result.testedAt)

    fun decode(raw: String?): List<PairBenchmark> = try {
        val array = JSONArray(raw ?: "[]")
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val peer = item.optString("peer")
            if (peer.isBlank()) return@mapNotNull null
            PairBenchmark(
                peerId = peer,
                direction = item.optString("direction", "send"),
                bestMedianMBps = item.optDouble("MBps", 0.0),
                optimalConnections = item.optInt("connections", 1).coerceIn(1, 24),
                optimalParallelFiles = item.optInt("files", 1).coerceIn(1, 8),
                chunkSizeMiB = item.optInt("chunk", 8).coerceIn(1, 32),
                testedAt = item.optLong("tested", 0L)
            )
        }
    } catch (_: Exception) {
        emptyList()
    }

    fun encode(results: List<PairBenchmark>): String = JSONArray().apply {
        results.forEach { put(entryJson(it)) }
    }.toString()
}
