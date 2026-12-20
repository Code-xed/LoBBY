package app.localbridge

import android.content.Context
import app.localbridge.shared.core.LobbyHistoryCodec

object TransferHistoryStore {
    private const val PREFS = "lobby_transfer_history"
    private const val KEY = "entries"
    private const val LAST_SEEN_KEY = "last_seen_at"

    @Synchronized
    internal fun add(context: Context, entry: TransferHistoryEntry) {
        val updated = LobbyHistoryCodec.addEntry(load(context), entry)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, LobbyHistoryCodec.encodeEntries(updated))
            .apply()
    }

    internal fun load(context: Context): List<TransferHistoryEntry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]")
        return LobbyHistoryCodec.decodeEntries(raw)
    }

    @Synchronized
    internal fun remove(context: Context, id: String, name: String) {
        val updated = LobbyHistoryCodec.removeEntry(load(context), id, name)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, LobbyHistoryCodec.encodeEntries(updated))
            .apply()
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
        return LobbyHistoryCodec.hasUnseen(entries, lastSeen, completedOnly = true)
    }
}
