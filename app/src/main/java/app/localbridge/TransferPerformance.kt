package app.localbridge

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

typealias TransferProfile = app.localbridge.shared.TransferProfile
typealias TransferTuning = app.localbridge.shared.TransferTuning
typealias PairBenchmark = app.localbridge.shared.PairBenchmark

object TransferPerformance {
    private const val PREFS = "lobby_performance"
    private const val PROFILE = "profile"
    private const val TUNING = "tuning"
    private const val CUSTOM_TUNING = "custom_tuning"

    fun loadProfile(context: Context): TransferProfile = try {
        TransferProfile.valueOf(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(PROFILE, TransferProfile.MAXIMUM_THROUGHPUT.name)!!)
    } catch (_: Exception) { TransferProfile.MAXIMUM_THROUGHPUT }

    fun loadTuning(context: Context): TransferTuning {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val profile = loadProfile(context)
        val preset = TransferTuning.preset(profile)
        if (profile != TransferProfile.CUSTOM) return preset
        return try {
            val raw = prefs.getString(CUSTOM_TUNING, null) ?: prefs.getString(TUNING, "{}") ?: "{}"
            val json = JSONObject(raw)
            preset.copy(
                maxParallelFiles = json.optInt("files", preset.maxParallelFiles),
                connectionsPerFile = json.optInt("perFile", preset.connectionsPerFile),
                maxConnections = json.optInt("total", preset.maxConnections),
                chunkSizeMiB = json.optInt("chunk", preset.chunkSizeMiB),
                bufferKiB = json.optInt("buffer", preset.bufferKiB),
                adaptive = json.optBoolean("adaptive", preset.adaptive),
                automaticBenchmark = json.optBoolean("autoBenchmark", preset.automaticBenchmark)
            ).normalized()
        } catch (_: Exception) { preset }
    }

    fun save(context: Context, profile: TransferProfile, tuning: TransferTuning) {
        val value = tuning.normalized()
        val editor = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(PROFILE, profile.name)
        if (profile == TransferProfile.CUSTOM) {
            val json = JSONObject()
                .put("files", value.maxParallelFiles)
                .put("perFile", value.connectionsPerFile)
                .put("total", value.maxConnections)
                .put("chunk", value.chunkSizeMiB)
                .put("buffer", value.bufferKiB)
                .put("adaptive", value.adaptive)
                .put("autoBenchmark", value.automaticBenchmark)
            editor.putString(CUSTOM_TUNING, json.toString())
        }
        editor.apply()
    }

    fun saveBenchmark(context: Context, result: PairBenchmark) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val all = try { JSONArray(prefs.getString("benchmarks", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        val filtered = JSONArray()
        for (i in 0 until all.length()) {
            val item = all.optJSONObject(i) ?: continue
            if (item.optString("peer") != result.peerId || item.optString("direction") != result.direction) filtered.put(item)
        }
        filtered.put(JSONObject()
            .put("peer", result.peerId)
            .put("direction", result.direction)
            .put("MBps", result.bestMedianMBps)
            .put("connections", result.optimalConnections)
            .put("files", result.optimalParallelFiles)
            .put("chunk", result.chunkSizeMiB)
            .put("tested", result.testedAt))
        prefs.edit().putString("benchmarks", filtered.toString()).apply()
    }

    fun loadBenchmarks(context: Context): List<PairBenchmark> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("benchmarks", "[]") ?: "[]"
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val item = array.optJSONObject(i) ?: return@mapNotNull null
                PairBenchmark(item.getString("peer"), item.optString("direction", "send"), item.optDouble("MBps", 0.0), item.optInt("connections", 1), item.optInt("files", 1), item.optInt("chunk", 8), item.optLong("tested", 0L))
            }
        } catch (_: Exception) { emptyList() }
    }
}
