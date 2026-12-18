package app.localbridge.shared.core

import app.localbridge.shared.TransferTuning
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Benchmark matrix preparation and measurement shared by the Android and
 * desktop senders. Platform code still owns loopback server setup, peer
 * identity checks, signed transport callbacks and benchmark persistence.
 */
object LobbyBenchmarkFlow {
    data class Payload(
        val sizeBytes: Int,
        val fixedBytes: ByteArray?
    )

    data class Result(
        val bestMedianMBps: Double,
        val optimalConnections: Int,
        val optimalParallelFiles: Int,
        val chunkSizeMiB: Int
    )

    fun readSampleBytes(input: InputStream?, maxBytes: Int = 16 * 1024 * 1024): ByteArray? {
        if (input == null) return null
        return input.use { stream ->
            val buffer = ByteArrayOutputStream()
            val chunk = ByteArray(256 * 1024)
            while (buffer.size() < maxBytes) {
                val read = stream.read(chunk, 0, minOf(chunk.size, maxBytes - buffer.size()))
                if (read <= 0) break
                buffer.write(chunk, 0, read)
            }
            buffer.toByteArray()
        }
    }

    fun payload(sampleBytes: ByteArray?, requestedSizeBytes: Int): Payload {
        val size = when {
            sampleBytes != null -> sampleBytes.size.coerceIn(64 * 1024, 16 * 1024 * 1024)
            else -> requestedSizeBytes.coerceIn(64 * 1024, 16 * 1024 * 1024)
        }
        val fixed = if (sampleBytes != null && sampleBytes.size < size) {
            ByteArray(size) { index -> sampleBytes[index % sampleBytes.size] }
        } else {
            sampleBytes
        }
        return Payload(size, fixed)
    }

    // A focused matrix keeps the probe useful without needlessly writing gigabytes of test data.
    fun candidateConfigs(tuning: TransferTuning): List<Pair<Int, Int>> {
        val limits = tuning.normalized()
        return listOf(
            1 to 1, 1 to 2, 1 to 4,
            2 to 2, 2 to 4, 2 to 8,
            3 to 2, 3 to 3, 3 to 4,
            4 to 2, 4 to 3, 4 to 4,
            8 to 2
        ).filter {
            it.first <= limits.maxParallelFiles &&
                it.second <= limits.connectionsPerFile &&
                it.first * it.second <= limits.maxConnections
        }.ifEmpty { listOf(1 to 1) }
    }

    fun run(
        tuning: TransferTuning,
        payload: Payload,
        isCancelled: () -> Boolean,
        sendChunk: (
            testId: String,
            fileCount: Int,
            chunksPerFile: Int,
            fileIndex: Int,
            chunkIndex: Int,
            customBytes: ByteArray?
        ) -> Unit,
        cleanup: (testId: String) -> Unit,
        onProgress: (String) -> Unit
    ): Result {
        val configs = candidateConfigs(tuning)
        var bestMedian = 0.0
        var best = configs.first()

        configs.shuffled().forEach { (parallelFiles, perFile) ->
            if (isCancelled()) throw InterruptedException("Benchmark cancelled")
            val workers = parallelFiles * perFile
            val measurements = mutableListOf<Double>()
            repeat(3) { round ->
                if (isCancelled()) throw InterruptedException("Benchmark cancelled")
                onProgress(
                    "Testing $parallelFiles file(s) × $perFile chunk connection(s) " +
                        "(${payload.sizeBytes / 1024} KiB) · run ${round + 1}/3…"
                )
                val testId = UUID.randomUUID().toString().replace("-", "")
                val pool = Executors.newFixedThreadPool(workers) { runnable ->
                    Thread(runnable, "LoBBY-benchmark-worker").apply { isDaemon = true }
                }
                var measuredSeconds: Double? = null
                try {
                    val start = System.nanoTime()
                    val tasks = (0 until parallelFiles).flatMap { fileIndex ->
                        (0 until perFile).map { chunkIndex ->
                            pool.submit {
                                sendChunk(
                                    testId,
                                    parallelFiles,
                                    perFile,
                                    fileIndex,
                                    chunkIndex,
                                    payload.fixedBytes
                                )
                            }
                        }
                    }
                    tasks.forEach { future ->
                        try {
                            future.get()
                        } catch (error: ExecutionException) {
                            throw (error.cause as? Exception)
                                ?: IOException(error.message ?: "Benchmark run failed")
                        }
                    }
                    measuredSeconds = ((System.nanoTime() - start) / 1_000_000_000.0).coerceAtLeast(0.001)
                } finally {
                    pool.shutdownNow()
                    try {
                        pool.awaitTermination(10, TimeUnit.SECONDS)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                    }
                    cleanup(testId)
                }
                if (isCancelled()) throw InterruptedException("Benchmark cancelled")
                val seconds = measuredSeconds ?: throw IOException("Benchmark run did not complete")
                val medianSample = workers.toDouble() * payload.sizeBytes / seconds / 1_000_000.0
                measurements += medianSample
            }
            val median = measurements.sorted()[measurements.size / 2]
            onProgress(
                String.format(
                    Locale.ROOT,
                    "%d connections (%d files × %d chunks/file): median %.1f MB/s",
                    workers,
                    parallelFiles,
                    perFile,
                    median
                )
            )
            if (median > bestMedian) {
                bestMedian = median
                best = parallelFiles to perFile
            }
        }
        if (isCancelled()) throw InterruptedException("Benchmark cancelled")
        return Result(
            bestMedianMBps = bestMedian,
            optimalConnections = best.first * best.second,
            optimalParallelFiles = best.first,
            chunkSizeMiB = (payload.sizeBytes / (1024 * 1024)).coerceAtLeast(1)
        )
    }

    fun completeMessage(bestMedianMBps: Double): String =
        String.format(Locale.ROOT, "Benchmark complete · best measured median %.1f MB/s", bestMedianMBps)
}
