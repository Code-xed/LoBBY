package app.localbridge.shared.core

import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.util.concurrent.ConcurrentHashMap

/**
 * Shared benchmark request validation and staging store for the native
 * receivers. Platform handlers keep their HTTP plumbing and trusted-peer
 * lookup, then delegate route/header/signature checks and chunk storage here.
 */
object LobbyBenchmarkProtocol {
    sealed class ChunkAuth {
        data class Authorized(
            val id: String,
            val senderId: String,
            val fileCount: Int,
            val chunksPerFile: Int,
            val fileIndex: Int,
            val chunkIndex: Int,
            val payloadSize: Int
        ) : ChunkAuth()

        data class Rejected(
            val statusCode: Int,
            val message: String
        ) : ChunkAuth()
    }

    sealed class CleanupAuth {
        data class Authorized(
            val id: String,
            val senderId: String
        ) : CleanupAuth()

        data class Rejected(
            val statusCode: Int,
            val message: String
        ) : CleanupAuth()
    }

    fun authorizeChunk(
        path: String,
        contentLength: Long?,
        benchmarkHeader: String?,
        trustedPublicKey: (String) -> String?,
        usedNonces: MutableMap<String, Long>,
        now: Long = System.currentTimeMillis()
    ): ChunkAuth {
        val match = LobbyRoutes.BENCHMARK_CHUNK.matchEntire(path)
            ?: return ChunkAuth.Rejected(400, "Invalid benchmark route")
        val id = match.groupValues[1]
        val fileCount = match.groupValues[2].toIntOrNull()
            ?: return ChunkAuth.Rejected(400, "Invalid benchmark file count")
        val chunksPerFile = match.groupValues[3].toIntOrNull()
            ?: return ChunkAuth.Rejected(400, "Invalid benchmark chunk count")
        val fileIndex = match.groupValues[4].toIntOrNull()
            ?: return ChunkAuth.Rejected(400, "Invalid benchmark file index")
        val chunkIndex = match.groupValues[5].toIntOrNull()
            ?: return ChunkAuth.Rejected(400, "Invalid benchmark chunk index")
        if (contentLength == null) {
            return ChunkAuth.Rejected(411, "Benchmark content length is required")
        }
        if (!LobbyWire.validBenchmarkPayloadSize(contentLength)) {
            return ChunkAuth.Rejected(400, "Benchmark payload size is out of range")
        }
        val payloadSize = contentLength.toInt()
        if (!LobbyWire.validBenchmarkChunkConfig(fileCount, chunksPerFile, fileIndex, chunkIndex)) {
            return ChunkAuth.Rejected(400, "Benchmark configuration is out of range")
        }
        val header = when (val parsed = LobbyRequestAuth.parseBenchmarkHeader(benchmarkHeader)) {
            LobbyRequestAuth.BenchmarkHeaderResult.Missing ->
                return ChunkAuth.Rejected(403, "Benchmark identity is required")
            LobbyRequestAuth.BenchmarkHeaderResult.Invalid ->
                return ChunkAuth.Rejected(403, "Invalid benchmark identity")
            LobbyRequestAuth.BenchmarkHeaderResult.InvalidTimestamp ->
                return ChunkAuth.Rejected(403, "Invalid benchmark timestamp")
            is LobbyRequestAuth.BenchmarkHeaderResult.Valid -> parsed.header
        }
        val canonical = LobbyWire.benchmarkCanonical(
            deviceId = header.deviceId,
            timestamp = header.timestamp,
            nonce = header.nonce,
            testId = id,
            fileCount = fileCount,
            chunksPerFile = chunksPerFile,
            fileIndex = fileIndex,
            chunkIndex = chunkIndex,
            payloadSize = payloadSize
        )
        val senderId = LobbyRequestAuth.verifyBenchmarkCaller(
            header = header,
            canonical = canonical,
            trustedPublicKey = trustedPublicKey,
            usedNonces = usedNonces,
            nowMillis = now
        ) ?: return ChunkAuth.Rejected(403, "Benchmark identity or signature is invalid")
        return ChunkAuth.Authorized(
            id = id,
            senderId = senderId,
            fileCount = fileCount,
            chunksPerFile = chunksPerFile,
            fileIndex = fileIndex,
            chunkIndex = chunkIndex,
            payloadSize = payloadSize
        )
    }

    fun authorizeCleanup(
        path: String,
        benchmarkHeader: String?,
        trustedPublicKey: (String) -> String?,
        usedNonces: MutableMap<String, Long>,
        now: Long = System.currentTimeMillis()
    ): CleanupAuth {
        val match = LobbyRoutes.BENCHMARK_CLEANUP.matchEntire(path)
            ?: return CleanupAuth.Rejected(400, "Invalid benchmark cleanup route")
        val id = match.groupValues[1]
        val header = when (val parsed = LobbyRequestAuth.parseBenchmarkHeader(benchmarkHeader)) {
            LobbyRequestAuth.BenchmarkHeaderResult.Missing ->
                return CleanupAuth.Rejected(403, "Benchmark identity is required")
            LobbyRequestAuth.BenchmarkHeaderResult.Invalid ->
                return CleanupAuth.Rejected(403, "Invalid benchmark identity")
            LobbyRequestAuth.BenchmarkHeaderResult.InvalidTimestamp ->
                return CleanupAuth.Rejected(403, "Invalid benchmark timestamp")
            is LobbyRequestAuth.BenchmarkHeaderResult.Valid -> parsed.header
        }
        val canonical = LobbyWire.benchmarkCleanupCanonical(
            deviceId = header.deviceId,
            timestamp = header.timestamp,
            nonce = header.nonce,
            testId = id
        )
        val senderId = LobbyRequestAuth.verifyBenchmarkCaller(
            header = header,
            canonical = canonical,
            trustedPublicKey = trustedPublicKey,
            usedNonces = usedNonces,
            nowMillis = now
        ) ?: return CleanupAuth.Rejected(403, "Benchmark cleanup authentication failed")
        return CleanupAuth.Authorized(id = id, senderId = senderId)
    }
}

class LobbyBenchmarkStore(private val root: File) {
    private class Session(
        val id: String,
        val senderId: String,
        val fileCount: Int,
        val chunksPerFile: Int,
        val directory: File,
        val files: ConcurrentHashMap<Int, File> = ConcurrentHashMap(),
        val completed: ConcurrentHashMap<Int, MutableSet<Int>> = ConcurrentHashMap(),
        val inFlight: ConcurrentHashMap<Int, MutableSet<Int>> = ConcurrentHashMap(),
        val createdAt: Long = System.currentTimeMillis()
    )

    sealed class ChunkResult {
        object Duplicate : ChunkResult()
        data class Stored(val receivedBytes: Int) : ChunkResult()
        data class Rejected(
            val statusCode: Int,
            val message: String
        ) : ChunkResult()
    }

    sealed class CleanupResult {
        object Cleared : CleanupResult()
        data class Rejected(
            val statusCode: Int,
            val message: String
        ) : CleanupResult()
    }

    private sealed class SessionOutcome {
        data class Ready(val session: Session) : SessionOutcome()
        data class Rejected(
            val statusCode: Int,
            val message: String
        ) : SessionOutcome()
    }

    private val sessions = ConcurrentHashMap<String, Session>()

    /** Validates/creates the staging session before the handler reads a body. */
    fun prepare(auth: LobbyBenchmarkProtocol.ChunkAuth.Authorized): ChunkResult.Rejected? =
        when (val outcome = sessionFor(auth)) {
            is SessionOutcome.Rejected -> ChunkResult.Rejected(outcome.statusCode, outcome.message)
            is SessionOutcome.Ready -> null
        }

    fun storeChunk(
        auth: LobbyBenchmarkProtocol.ChunkAuth.Authorized,
        payload: File
    ): ChunkResult {
        val session = when (val outcome = sessionFor(auth)) {
            is SessionOutcome.Rejected -> return ChunkResult.Rejected(outcome.statusCode, outcome.message)
            is SessionOutcome.Ready -> outcome.session
        }
        val completed = session.completed.computeIfAbsent(auth.fileIndex) {
            ConcurrentHashMap.newKeySet()
        }
        val inFlight = session.inFlight.computeIfAbsent(auth.fileIndex) {
            ConcurrentHashMap.newKeySet()
        }
        if (auth.chunkIndex in completed) return ChunkResult.Duplicate
        if (!inFlight.add(auth.chunkIndex)) {
            return ChunkResult.Rejected(409, "Benchmark chunk is already in progress")
        }
        return try {
            val target = session.files.computeIfAbsent(auth.fileIndex) {
                File(session.directory, "file-${auth.fileIndex}.part").also { file ->
                    RandomAccessFile(file, "rw").use {
                        it.setLength(auth.chunksPerFile.toLong() * auth.payloadSize)
                    }
                }
            }
            RandomAccessFile(target, "rw").use { output ->
                output.seek(auth.chunkIndex.toLong() * auth.payloadSize)
                FileInputStream(payload).use { input ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                }
                output.fd.sync()
            }
            completed.add(auth.chunkIndex)
            ChunkResult.Stored(auth.payloadSize)
        } catch (error: Exception) {
            ChunkResult.Rejected(500, error.message ?: "Benchmark write failed")
        } finally {
            inFlight.remove(auth.chunkIndex)
        }
    }

    fun cleanup(auth: LobbyBenchmarkProtocol.CleanupAuth.Authorized): CleanupResult {
        val session = sessions[auth.id]
        if (session != null && session.senderId != auth.senderId) {
            return CleanupResult.Rejected(403, "Benchmark owner mismatch")
        }
        sessions.remove(auth.id)?.let { runCatching { it.directory.deleteRecursively() } }
        return CleanupResult.Cleared
    }

    fun clear() {
        sessions.values.forEach { runCatching { it.directory.deleteRecursively() } }
        sessions.clear()
    }

    private fun sessionFor(auth: LobbyBenchmarkProtocol.ChunkAuth.Authorized): SessionOutcome {
        cleanupExpired()
        val session = try {
            sessions.computeIfAbsent(auth.id) {
                val directory = File(root, "lobby-bench-${auth.id}")
                if (directory.exists()) directory.deleteRecursively()
                if (!directory.mkdirs()) throw IllegalStateException("Could not create benchmark staging folder")
                Session(
                    id = auth.id,
                    senderId = auth.senderId,
                    fileCount = auth.fileCount,
                    chunksPerFile = auth.chunksPerFile,
                    directory = directory
                )
            }
        } catch (error: Exception) {
            return SessionOutcome.Rejected(500, error.message ?: "Could not prepare benchmark")
        }
        if (session.senderId != auth.senderId ||
            session.fileCount != auth.fileCount ||
            session.chunksPerFile != auth.chunksPerFile
        ) {
            return SessionOutcome.Rejected(409, "Benchmark session configuration changed")
        }
        return SessionOutcome.Ready(session)
    }

    private fun cleanupExpired() {
        val now = System.currentTimeMillis()
        sessions.entries.removeIf { entry ->
            val expired = now - entry.value.createdAt > 15L * 60L * 1000L
            if (expired) runCatching { entry.value.directory.deleteRecursively() }
            expired
        }
    }

    companion object {
        fun cleanupStaleDirectories(root: File, now: Long = System.currentTimeMillis()) {
            val cutoff = now - 15L * 60L * 1000L
            root.listFiles()
                ?.filter { it.isDirectory && it.name.startsWith("lobby-bench-") && it.lastModified() < cutoff }
                ?.forEach { it.deleteRecursively() }
        }
    }
}
