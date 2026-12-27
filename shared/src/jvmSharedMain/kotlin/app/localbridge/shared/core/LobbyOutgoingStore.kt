package app.localbridge.shared.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Metadata for one file in a resumable outgoing transfer checkpoint. */
data class OutgoingFileCheckpoint(
    val name: String,
    val size: Long,
    val mimeType: String,
    val sourceRef: String
)

/**
 * Durable sender-side transfer checkpoint allowing an interrupted or paused
 * send to resume missing chunks across app restart, crash, or reboot.
 */
data class OutgoingCheckpoint(
    val transferId: String,
    val baseUrl: String,
    val receiverDeviceId: String,
    val receiverName: String,
    val receiverPublicKey: String,
    val chunkSize: Long,
    val sessionKeyBase64: String,
    val totalBytes: Long,
    val files: List<OutgoingFileCheckpoint>,
    val createdAt: Long,
    val updatedAt: Long = createdAt,
    val paused: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject()
        .put("transferId", transferId)
        .put("baseUrl", baseUrl)
        .put("receiverDeviceId", receiverDeviceId)
        .put("receiverName", receiverName)
        .put("receiverPublicKey", receiverPublicKey)
        .put("chunkSize", chunkSize)
        .put("sessionKey", sessionKeyBase64)
        .put("totalBytes", totalBytes)
        .put("createdAt", createdAt)
        .put("updatedAt", updatedAt)
        .put("paused", paused)
        .put("files", JSONArray().apply {
            files.forEach { file ->
                put(
                    JSONObject()
                        .put("name", file.name)
                        .put("size", file.size)
                        .put("mime", file.mimeType)
                        .put("sourceRef", file.sourceRef)
                )
            }
        })

    companion object {
        fun fromJson(json: JSONObject): OutgoingCheckpoint {
            val transferId = json.getString("transferId")
            require(LobbyRoutes.TRANSFER_ID.matches(transferId)) { "Invalid transferId in checkpoint" }
            val filesJson = json.getJSONArray("files")
            val files = ArrayList<OutgoingFileCheckpoint>(filesJson.length())
            for (i in 0 until filesJson.length()) {
                val item = filesJson.getJSONObject(i)
                files += OutgoingFileCheckpoint(
                    name = item.getString("name"),
                    size = item.getLong("size"),
                    mimeType = item.optString("mime", "application/octet-stream"),
                    sourceRef = item.getString("sourceRef")
                )
            }
            val createdAt = json.getLong("createdAt")
            return OutgoingCheckpoint(
                transferId = transferId,
                baseUrl = json.getString("baseUrl"),
                receiverDeviceId = json.getString("receiverDeviceId"),
                receiverName = json.optString("receiverName", "LoBBY device"),
                receiverPublicKey = json.getString("receiverPublicKey"),
                chunkSize = json.getLong("chunkSize"),
                sessionKeyBase64 = json.getString("sessionKey"),
                totalBytes = json.optLong("totalBytes", files.sumOf { it.size }),
                files = files,
                createdAt = createdAt,
                updatedAt = json.optLong("updatedAt", createdAt),
                paused = json.optBoolean("paused", false)
            )
        }
    }
}

/**
 * File-backed store of resumable outgoing transfer checkpoints shared by
 * Android and desktop senders.
 */
class LobbyOutgoingStore(private val rootDir: File) {
    private fun folder(transferId: String): File = File(rootDir, transferId)

    private fun manifest(transferId: String): File =
        File(folder(transferId), LobbySessionCheckpoint.OUTGOING_MANIFEST_FILE)

    @Synchronized
    fun save(checkpoint: OutgoingCheckpoint): Boolean {
        if (!LobbyRoutes.TRANSFER_ID.matches(checkpoint.transferId)) return false
        return LobbySessionCheckpoint.writeAtomic(
            manifest(checkpoint.transferId),
            checkpoint.toJson().toString()
        )
    }

    @Synchronized
    fun load(
        transferId: String,
        nowMs: Long = System.currentTimeMillis(),
        ttlMs: Long = LobbySessionCheckpoint.DEFAULT_SESSION_TTL_MS
    ): OutgoingCheckpoint? {
        if (!LobbyRoutes.TRANSFER_ID.matches(transferId)) return null
        val file = manifest(transferId)
        if (!file.isFile) return null
        return try {
            val checkpoint = OutgoingCheckpoint.fromJson(JSONObject(file.readText(Charsets.UTF_8)))
            if (LobbySessionCheckpoint.isExpired(checkpoint.createdAt, checkpoint.updatedAt, nowMs, ttlMs)) {
                remove(transferId)
                null
            } else {
                checkpoint
            }
        } catch (_: Exception) {
            remove(transferId)
            null
        }
    }

    @Synchronized
    fun loadAll(
        nowMs: Long = System.currentTimeMillis(),
        ttlMs: Long = LobbySessionCheckpoint.DEFAULT_SESSION_TTL_MS
    ): List<OutgoingCheckpoint> {
        cleanupExpired(nowMs = nowMs, ttlMs = ttlMs)
        if (!rootDir.exists() || !rootDir.isDirectory) return emptyList()
        return rootDir.listFiles()
            ?.filter { it.isDirectory && LobbyRoutes.TRANSFER_ID.matches(it.name) }
            ?.mapNotNull { load(it.name, nowMs = nowMs, ttlMs = ttlMs) }
            ?.sortedBy { it.createdAt }
            .orEmpty()
    }

    @Synchronized
    fun remove(transferId: String) {
        if (!LobbyRoutes.TRANSFER_ID.matches(transferId)) return
        val folder = runCatching { LobbyFileSafety.directChild(rootDir, transferId) }.getOrNull()
        if (folder != null) {
            LobbyFileSafety.deleteRecursivelyNoFollow(folder)
        }
        if (rootDir.exists() && rootDir.listFiles()?.isEmpty() == true) {
            rootDir.delete()
        }
    }

    @Synchronized
    fun cleanupExpired(
        nowMs: Long = System.currentTimeMillis(),
        ttlMs: Long = LobbySessionCheckpoint.DEFAULT_SESSION_TTL_MS
    ): Int = LobbySessionCheckpoint.cleanupOrphanedSessions(
        rootDir = rootDir,
        manifestFileName = LobbySessionCheckpoint.OUTGOING_MANIFEST_FILE,
        nowMs = nowMs,
        ttlMs = ttlMs
    )
}
