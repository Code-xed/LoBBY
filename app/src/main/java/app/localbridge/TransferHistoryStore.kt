package app.localbridge

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object TransferHistoryStore {
    private const val PREFS = "lobby_transfer_history"
    private const val KEY = "entries"
    private const val LAST_SEEN_KEY = "last_seen_at"

    @Synchronized
    internal fun add(context: Context, entry: TransferHistoryEntry) {
        val current = load(context).filterNot { it.id == entry.id && it.name == entry.name }
        val updated = (listOf(entry) + current).take(200)
        val array = JSONArray()
        updated.forEach { row ->
            array.put(JSONObject()
                .put("id", row.id).put("name", row.name).put("sender", row.sender)
                .put("size", row.size).put("mime", row.mimeType).put("time", row.timestamp)
                .put("status", row.status).put("uri", row.uri).put("dir", row.direction))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
    }

    internal fun load(context: Context): List<TransferHistoryEntry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val row = array.optJSONObject(index) ?: return@mapNotNull null
                TransferHistoryEntry(
                    row.optString("id"), row.optString("name"), row.optString("sender"),
                    row.optLong("size", -1L), row.optString("mime", "application/octet-stream"),
                    row.optLong("time"), row.optString("status"), row.optString("uri"),
                    row.optString("dir", "in").ifBlank { "in" }
                )
            }
        } catch (_: Exception) { emptyList() }
    }

    @Synchronized
    internal fun remove(context: Context, id: String, name: String) {
        val updated = load(context).filterNot { it.id == id && it.name == name }
        val array = JSONArray()
        updated.forEach { row ->
            array.put(JSONObject()
                .put("id", row.id).put("name", row.name).put("sender", row.sender)
                .put("size", row.size).put("mime", row.mimeType).put("time", row.timestamp)
                .put("status", row.status).put("uri", row.uri).put("dir", row.direction))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
    }

    @Synchronized
    internal fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, "[]")
            .putLong(LAST_SEEN_KEY, System.currentTimeMillis())
            .apply()
    }

    internal fun markAllSeen(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(LAST_SEEN_KEY, System.currentTimeMillis())
            .apply()
    }

    internal fun hasUnseen(context: Context, entries: List<TransferHistoryEntry> = load(context)): Boolean {
        val lastSeen = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(LAST_SEEN_KEY, 0L)
        return entries.any { it.status == "completed" && it.timestamp > lastSeen }
    }
}

internal class AndroidHistoryStore(context: Context) : app.localbridge.shared.HistoryStorePort {
    private val appContext = context.applicationContext

    override fun load(): List<TransferHistoryEntry> = TransferHistoryStore.load(appContext)
    override fun remove(id: String, name: String) = TransferHistoryStore.remove(appContext, id, name)
    override fun clear() = TransferHistoryStore.clear(appContext)
    override fun markAllSeen() = TransferHistoryStore.markAllSeen(appContext)
    override fun hasUnseen(entries: List<TransferHistoryEntry>): Boolean =
        TransferHistoryStore.hasUnseen(appContext, entries)
}
