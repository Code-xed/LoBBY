package app.localbridge.shared.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * Shared checkpoint persistence, resume math, and orphan-session cleanup for
 * both Android and desktop transfer engines.
 */
object LobbySessionCheckpoint {
    const val DEFAULT_SESSION_TTL_MS: Long = 24L * 60L * 60L * 1000L
    const val INCOMING_MANIFEST_FILE: String = "session.json"
    const val OUTGOING_MANIFEST_FILE: String = "outgoing.json"
    const val MAX_MANIFEST_BYTES: Long = 2L * 1024L * 1024L
    const val MIN_CHUNK_SIZE: Long = 1L * 1024L * 1024L
    const val MAX_CHUNK_SIZE: Long = 32L * 1024L * 1024L
    const val MAX_SESSION_FILES: Int = 2048
    private const val STALE_TEMP_AGE_MS: Long = 60L * 1000L

    private val activeOrPausedStates = setOf("pending", "accepted", "receiving", "paused", "finalizing")
    private val acceptingChunksStates = setOf("accepted", "receiving")

    fun isActiveOrPausedState(state: String): Boolean = state in activeOrPausedStates

    fun isAcceptingChunksState(state: String): Boolean = state in acceptingChunksStates

    fun isValidChunkSize(chunkSize: Long): Boolean =
        chunkSize in MIN_CHUNK_SIZE..MAX_CHUNK_SIZE

    /** Drops corrupt or out-of-range chunk indices when restoring a manifest. */
    fun validatedCompletedChunks(fileSize: Long, chunkSize: Long, raw: Collection<Int>): MutableSet<Int> {
        val result = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()
        if (fileSize <= 0L || !isValidChunkSize(chunkSize)) return result
        val count = LobbyWire.chunkCount(fileSize, chunkSize)
        raw.forEach { index ->
            if (index in 0 until count) result.add(index)
        }
        return result
    }

    fun isExpired(
        createdAt: Long,
        updatedAt: Long,
        nowMs: Long = System.currentTimeMillis(),
        ttlMs: Long = DEFAULT_SESSION_TTL_MS
    ): Boolean {
        val reference = maxOf(createdAt, updatedAt)
        if (reference <= 0L) return true
        return nowMs - reference > ttlMs
    }

    /** Returns chunk indices still missing for one file, ignoring out-of-range indices. */
    fun missingChunkIndices(
        fileSize: Long,
        chunkSize: Long,
        completedChunks: Set<Int>
    ): List<Int> {
        if (fileSize <= 0L || chunkSize <= 0L) return emptyList()
        val total = LobbyWire.chunkCount(fileSize, chunkSize)
        val missing = ArrayList<Int>(total)
        for (index in 0 until total) {
            if (index !in completedChunks) missing += index
        }
        return missing
    }

    /** Encodes per-file completed chunk index sets for the transfer status response. */
    fun encodeCompletedChunks(fileChunks: List<Collection<Int>>): JSONArray =
        JSONArray().apply {
            fileChunks.forEach { chunks ->
                put(JSONArray().apply {
                    chunks.filter { it >= 0 }.sorted().forEach { put(it) }
                })
            }
        }

    /** Parses the optional `completedChunks` matrix from a transfer status JSON body. */
    fun parseCompletedChunks(json: JSONObject?): Map<Int, Set<Int>> {
        val array = json?.optJSONArray("completedChunks") ?: return emptyMap()
        val result = LinkedHashMap<Int, Set<Int>>(array.length())
        for (fileIndex in 0 until array.length()) {
            val row = array.optJSONArray(fileIndex) ?: continue
            val set = LinkedHashSet<Int>(row.length())
            for (i in 0 until row.length()) {
                val chunkIndex = row.optInt(i, -1)
                if (chunkIndex >= 0) set.add(chunkIndex)
            }
            result[fileIndex] = set
        }
        return result
    }

    /** Writes [content] via a synced sibling `.tmp` file so crashes never truncate manifests. */
    fun writeAtomic(target: File, content: String): Boolean {
        val parent = target.parentFile ?: return false
        if (!parent.exists() && !parent.mkdirs()) return false
        if (LobbyFileSafety.isSymbolicLink(target) || LobbyFileSafety.isSymbolicLink(parent)) return false
        val temp = File(parent, "${target.name}.tmp")
        return try {
            if (LobbyFileSafety.isSymbolicLink(temp)) return false
            val bytes = content.toByteArray(Charsets.UTF_8)
            FileOutputStream(temp).use { output ->
                output.write(bytes)
                output.flush()
                output.fd.sync()
            }
            if (!temp.renameTo(target)) {
                target.delete()
                if (!temp.renameTo(target)) {
                    temp.delete()
                    false
                } else {
                    true
                }
            } else {
                true
            }
        } catch (_: Exception) {
            temp.delete()
            false
        }
    }

    /**
     * Deletes orphaned, corrupt, terminal, or expired transfer checkpoint folders
     * under [rootDir], returning the number of entries removed.
     */
    fun cleanupOrphanedSessions(
        rootDir: File,
        manifestFileName: String = INCOMING_MANIFEST_FILE,
        activeIds: Set<String> = emptySet(),
        nowMs: Long = System.currentTimeMillis(),
        ttlMs: Long = DEFAULT_SESSION_TTL_MS
    ): Int {
        if (!rootDir.exists() || !rootDir.isDirectory) return 0
        val children = rootDir.listFiles() ?: return 0
        var removed = 0
        for (entry in children) {
            if (LobbyFileSafety.isSymbolicLink(entry)) {
                if (entry.delete()) removed++
                continue
            }
            if (!entry.isDirectory) {
                if (entry.name.endsWith(".tmp") && nowMs - entry.lastModified() > STALE_TEMP_AGE_MS) {
                    if (entry.delete()) removed++
                }
                continue
            }
            val id = entry.name
            if (id in activeIds) continue
            val manifestFile = runCatching {
                LobbyFileSafety.directChild(entry, manifestFileName)
            }.getOrNull()
            val manifestIsSafe = manifestFile != null &&
                manifestFile.isFile &&
                !LobbyFileSafety.isSymbolicLink(manifestFile) &&
                manifestFile.length() <= MAX_MANIFEST_BYTES
            val shouldDelete = if (!LobbyRoutes.TRANSFER_ID.matches(id) || !manifestIsSafe) {
                true
            } else {
                try {
                    val json = JSONObject(manifestFile!!.readText(Charsets.UTF_8))
                    val state = json.optString("state", "pending")
                    val createdAt = json.optLong("createdAt", 0L)
                    val updatedAt = json.optLong("updatedAt", createdAt)
                    val hasState = json.has("state")
                    (hasState && !isActiveOrPausedState(state)) ||
                        isExpired(createdAt = createdAt, updatedAt = updatedAt, nowMs = nowMs, ttlMs = ttlMs)
                } catch (_: Exception) {
                    true
                }
            }
            if (shouldDelete && LobbyFileSafety.deleteRecursivelyNoFollow(entry)) {
                removed++
            }
        }
        return removed
    }
}
