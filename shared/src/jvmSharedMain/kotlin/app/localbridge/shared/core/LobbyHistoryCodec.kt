package app.localbridge.shared.core

import app.localbridge.shared.TransferHistoryEntry
import org.json.JSONArray
import org.json.JSONObject

data class HistorySnapshot(
    val entries: List<TransferHistoryEntry>,
    val lastSeenAt: Long
)

/**
 * Shared JSON persistence for transfer history.
 *
 * Android stores the encoded entry array in SharedPreferences, while desktop
 * wraps the same array in a snapshot object alongside `lastSeenAt`.
 */
object LobbyHistoryCodec {
    fun entryJson(entry: TransferHistoryEntry): JSONObject = JSONObject()
        .put("id", entry.id)
        .put("name", entry.name)
        .put("sender", entry.sender)
        .put("size", entry.size)
        .put("mime", entry.mimeType)
        .put("time", entry.timestamp)
        .put("status", entry.status)
        .put("uri", entry.uri)
        .put("dir", entry.direction)

    fun entriesJsonArray(entries: List<TransferHistoryEntry>): JSONArray = JSONArray().apply {
        entries.forEach { put(entryJson(it)) }
    }

    fun encodeEntries(entries: List<TransferHistoryEntry>): String =
        entriesJsonArray(entries).toString()

    fun decodeEntry(item: JSONObject): TransferHistoryEntry = TransferHistoryEntry(
        id = item.optString("id"),
        name = item.optString("name"),
        sender = item.optString("sender"),
        size = item.optLong("size", 0L),
        mimeType = item.optString("mime", "application/octet-stream"),
        timestamp = item.optLong("time", 0L),
        status = item.optString("status", "completed"),
        uri = item.optString("uri", ""),
        direction = item.optString("dir", "in").ifBlank { "in" }
    )

    fun decodeEntries(raw: String?): List<TransferHistoryEntry> = try {
        val array = JSONArray(raw ?: "[]")
        (0 until array.length()).mapNotNull { index ->
            array.optJSONObject(index)?.let(::decodeEntry)
        }
    } catch (_: Exception) {
        emptyList()
    }

    fun encodeSnapshot(entries: List<TransferHistoryEntry>, lastSeenAt: Long): String =
        JSONObject()
            .put("lastSeenAt", lastSeenAt)
            .put("entries", entriesJsonArray(entries))
            .toString()

    fun decodeSnapshot(raw: String?): HistorySnapshot = try {
        val root = JSONObject(raw ?: "{}")
        val array = root.optJSONArray("entries") ?: JSONArray()
        HistorySnapshot(
            entries = (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.let(::decodeEntry)
            },
            lastSeenAt = root.optLong("lastSeenAt", 0L)
        )
    } catch (_: Exception) {
        HistorySnapshot(emptyList(), 0L)
    }

    fun addEntry(
        entries: List<TransferHistoryEntry>,
        entry: TransferHistoryEntry,
        limit: Int = 200
    ): List<TransferHistoryEntry> =
        (listOf(entry) + entries.filterNot { it.id == entry.id && it.name == entry.name }).take(limit)

    fun removeEntry(
        entries: List<TransferHistoryEntry>,
        id: String,
        name: String
    ): List<TransferHistoryEntry> =
        entries.filterNot { it.id == id && it.name == name }

    fun hasUnseen(
        entries: List<TransferHistoryEntry>,
        lastSeenAt: Long,
        completedOnly: Boolean = false
    ): Boolean =
        entries.any { (!completedOnly || it.status == "completed") && it.timestamp > lastSeenAt }
}
