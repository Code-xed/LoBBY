package app.localbridge.shared.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URI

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
    val paused: Boolean = false,
    /** Sender ephemeral private key kept only until the receiver accepts and the session key is derived. */
    val pendingPrivateKeyBase64: String? = null
) {
    fun isPending(): Boolean = sessionKeyBase64.isBlank()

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
        .apply {
            pendingPrivateKeyBase64?.let { put("pendingPrivateKey", it) }
        }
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
            require(filesJson.length() in 1..LobbySessionCheckpoint.MAX_SESSION_FILES) {
                "Invalid file count in checkpoint"
            }
            val files = ArrayList<OutgoingFileCheckpoint>(filesJson.length())
            var summedBytes = 0L
            for (i in 0 until filesJson.length()) {
                val item = filesJson.getJSONObject(i)
                val name = item.getString("name")
                val size = item.getLong("size")
                val mime = item.optString("mime", "application/octet-stream")
                val sourceRef = item.getString("sourceRef")
                require(name.isNotBlank() && name.length <= 1024) { "Invalid file name in checkpoint" }
                require(name.none { it == '\u0000' || it == '/' || it == '\\' }) { "Unsafe file name in checkpoint" }
                require(size >= 0L) { "Invalid file size in checkpoint" }
                require(mime.isNotBlank() && mime.length <= 255) { "Invalid mime type in checkpoint" }
                require(sourceRef.isNotBlank() && sourceRef.length <= 8192 && '\u0000' !in sourceRef) {
                    "Invalid source reference in checkpoint"
                }
                require(summedBytes <= Long.MAX_VALUE - size) { "Checkpoint size overflow" }
                summedBytes += size
                files += OutgoingFileCheckpoint(
                    name = name,
                    size = size,
                    mimeType = mime,
                    sourceRef = sourceRef
                )
            }
            val createdAt = json.getLong("createdAt")
            val sessionKey = json.optString("sessionKey", "")
            val pendingPrivateKey = json.optString("pendingPrivateKey", "").takeIf { it.isNotBlank() }
            require(sessionKey.isNotBlank() || pendingPrivateKey != null) {
                "Checkpoint is missing transfer key material"
            }
            val checkpoint = OutgoingCheckpoint(
                transferId = transferId,
                baseUrl = json.getString("baseUrl"),
                receiverDeviceId = json.getString("receiverDeviceId"),
                receiverName = json.optString("receiverName", "LoBBY device"),
                receiverPublicKey = json.getString("receiverPublicKey"),
                chunkSize = json.getLong("chunkSize"),
                sessionKeyBase64 = sessionKey,
                totalBytes = json.optLong("totalBytes", summedBytes),
                files = files,
                createdAt = createdAt,
                updatedAt = json.optLong("updatedAt", createdAt),
                paused = json.optBoolean("paused", false),
                pendingPrivateKeyBase64 = pendingPrivateKey
            )
            validate(checkpoint)
            return checkpoint
        }

        fun validate(checkpoint: OutgoingCheckpoint) {
            require(LobbyRoutes.TRANSFER_ID.matches(checkpoint.transferId)) { "Invalid transferId in checkpoint" }
            val uri = runCatching { URI(checkpoint.baseUrl) }.getOrNull()
            require(
                uri != null &&
                    uri.scheme == "http" &&
                    !uri.host.isNullOrBlank() &&
                    uri.port in 1..65535 &&
                    uri.rawUserInfo == null &&
                    uri.rawQuery == null &&
                    uri.rawFragment == null &&
                    (uri.rawPath.isNullOrEmpty() || uri.rawPath == "/")
            ) { "Invalid receiver URL in checkpoint" }
            require(checkpoint.receiverDeviceId.isNotBlank() && checkpoint.receiverDeviceId.length <= 256) {
                "Invalid receiver id in checkpoint"
            }
            require(checkpoint.receiverName.length <= 256) { "Invalid receiver name in checkpoint" }
            require(checkpoint.receiverPublicKey.isNotBlank() && checkpoint.receiverPublicKey.length <= 8192) {
                "Invalid receiver public key in checkpoint"
            }
            require(LobbySessionCheckpoint.isValidChunkSize(checkpoint.chunkSize)) {
                "Invalid chunk size in checkpoint"
            }
            require(checkpoint.files.isNotEmpty() && checkpoint.files.size <= LobbySessionCheckpoint.MAX_SESSION_FILES) {
                "Invalid file list in checkpoint"
            }
            var summedBytes = 0L
            checkpoint.files.forEach { file ->
                require(file.name.isNotBlank() && file.name.length <= 1024) { "Invalid file name in checkpoint" }
                require(file.name.none { it == '\u0000' || it == '/' || it == '\\' }) { "Unsafe file name in checkpoint" }
                require(file.size >= 0L) { "Invalid file size in checkpoint" }
                require(file.mimeType.isNotBlank() && file.mimeType.length <= 255) { "Invalid mime type in checkpoint" }
                require(file.sourceRef.isNotBlank() && file.sourceRef.length <= 8192 && '\u0000' !in file.sourceRef) {
                    "Invalid source reference in checkpoint"
                }
                require(summedBytes <= Long.MAX_VALUE - file.size) { "Checkpoint size overflow" }
                summedBytes += file.size
            }
            require(checkpoint.totalBytes >= 0L && checkpoint.totalBytes == summedBytes) {
                "Checkpoint total size does not match files"
            }
            require(checkpoint.createdAt > 0L && checkpoint.updatedAt > 0L) { "Invalid checkpoint timestamps" }
            val sessionKey = checkpoint.sessionKeyBase64
            if (sessionKey.isNotBlank()) {
                require(sessionKey.length <= 1024) { "Invalid session key in checkpoint" }
                require(LobbyCrypto.decodeKey(sessionKey).encoded.size == 32) { "Invalid session key in checkpoint" }
            }
            val pendingKey = checkpoint.pendingPrivateKeyBase64
            require(sessionKey.isNotBlank() || !pendingKey.isNullOrBlank()) {
                "Checkpoint is missing transfer key material"
            }
            if (!pendingKey.isNullOrBlank()) {
                require(pendingKey.length <= 8192) { "Invalid pending key in checkpoint" }
                runCatching { LobbyCrypto.decodePrivateKey(pendingKey) }.getOrElse {
                    throw IllegalArgumentException("Invalid pending key in checkpoint", it)
                }
            }
        }
    }
}

/**
 * File-backed store of resumable outgoing transfer checkpoints shared by
 * Android and desktop senders.
 */
class LobbyOutgoingStore(private val rootDir: File) {
    private fun folder(transferId: String): File =
        LobbyFileSafety.directChild(rootDir, transferId)

    private fun manifest(transferId: String): File =
        LobbyFileSafety.directChild(folder(transferId), LobbySessionCheckpoint.OUTGOING_MANIFEST_FILE)

    @Synchronized
    fun save(checkpoint: OutgoingCheckpoint): Boolean {
        if (!LobbyRoutes.TRANSFER_ID.matches(checkpoint.transferId)) return false
        if (runCatching { OutgoingCheckpoint.validate(checkpoint) }.isFailure) return false
        val manifest = runCatching { manifest(checkpoint.transferId) }.getOrNull() ?: return false
        return LobbySessionCheckpoint.writeAtomic(
            manifest,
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
        val file = runCatching { manifest(transferId) }.getOrNull() ?: return null
        if (!file.isFile || LobbyFileSafety.isSymbolicLink(file)) return null
        if (file.length() > LobbySessionCheckpoint.MAX_MANIFEST_BYTES) {
            remove(transferId)
            return null
        }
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
