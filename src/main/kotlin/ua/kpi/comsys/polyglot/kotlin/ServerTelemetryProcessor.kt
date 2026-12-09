package ua.kpi.comsys.polyglot.kotlin

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.future.future
import kotlinx.coroutines.runInterruptible
import ua.kpi.comsys.polyglot.java.JavaServerLogRepository
import ua.kpi.comsys.polyglot.java.LogAnalysisReport
import ua.kpi.comsys.polyglot.java.LogChunkRequest
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors

/**
 * Parallel log telemetry analyzer executing coroutines over Java 25 virtual threads
 * and exposing a Java-friendly {@link CompletableFuture} ABI facade.
 */
class ServerTelemetryProcessor(
    private val repository: JavaServerLogRepository
) : AutoCloseable {

    private val LoomDispatcher: ExecutorCoroutineDispatcher =
        Executors.newVirtualThreadPerTaskExecutor().asCoroutineDispatcher()

    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + LoomDispatcher)

    /**
     * Analyzes log chunks in {@code request.startChunk()..request.endChunk()} concurrently on virtual threads.
     * Missing ({@code null}) chunks from JSpecify-annotated Java repository safely fall back to empty strings.
     */
    suspend fun analyzeServerLogs(request: LogChunkRequest): LogAnalysisReport = coroutineScope {
        val startTime = System.currentTimeMillis()
        val chunkCounts = (request.startChunk()..request.endChunk()).map { index ->
            async(LoomDispatcher) {
                val rawChunk: String = runInterruptible {
                    repository.fetchLogChunk(request.serverId(), index)
                } ?: ""
                val errorsCount = countOccurrences(rawChunk, "ERROR")
                val warningsCount = countOccurrences(rawChunk, "WARN")
                Pair(errorsCount, warningsCount)
            }
        }.awaitAll()

        val totalErrors = chunkCounts.sumOf { it.first }
        val totalWarnings = chunkCounts.sumOf { it.second }
        val durationMs = (System.currentTimeMillis() - startTime).coerceAtLeast(0L)
        LogAnalysisReport(request.serverId(), totalErrors, totalWarnings, durationMs)
    }

    /**
     * Java-friendly asynchronous facade over {@link #analyzeServerLogs(LogChunkRequest)}.
     * Generates overloaded variants via {@code @JvmOverloads} and declares checked {@code IOException}.
     *
     * @throws IOException if {@code serverId} is blank
     */
    @JvmOverloads
    @Throws(IOException::class)
    fun analyzeLogsAsync(
        serverId: String,
        startChunk: Int = 0,
        endChunk: Int = 5
    ): CompletableFuture<LogAnalysisReport> {
        if (serverId.isBlank()) {
            throw IOException("Server ID must not be blank")
        }
        val request = LogChunkRequest(serverId, startChunk, endChunk)
        return scope.future(LoomDispatcher) {
            analyzeServerLogs(request)
        }
    }

    override fun close() {
        scope.cancel()
        LoomDispatcher.close()
    }

    private fun countOccurrences(text: String, word: String): Int {
        if (text.isBlank()) {
            return 0
        }
        return text.trim().split(WHITESPACE_REGEX).count { it.equals(word, ignoreCase = true) }
    }

    companion object {
        private val WHITESPACE_REGEX = Regex("\\s+")

        /**
         * Static factory callable directly from Java without accessing {@code .Companion}.
         */
        @JvmStatic
        fun create(repository: JavaServerLogRepository): ServerTelemetryProcessor =
            ServerTelemetryProcessor(repository)
    }
}
