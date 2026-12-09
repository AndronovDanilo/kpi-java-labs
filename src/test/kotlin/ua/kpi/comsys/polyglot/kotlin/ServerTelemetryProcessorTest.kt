package ua.kpi.comsys.polyglot.kotlin

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import ua.kpi.comsys.polyglot.java.JavaServerLogRepository
import ua.kpi.comsys.polyglot.java.LogChunkRequest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@DisplayName("Lab 5 Kotlin Coroutines & LoomDispatcher Tests")
class ServerTelemetryProcessorTest {

    @Test
    @DisplayName("Extension clusterBadge returns formatted cluster region in Kotlin")
    fun extensionClusterBadgeFormatsRegion() {
        val repo = JavaServerLogRepository(0)
        assertEquals("=== CLUSTER: EU-WEST-COMSYS ===", repo.clusterBadge())
    }

    @Test
    @DisplayName("analyzeServerLogs handles nullable chunks safely and counts ERROR/WARN case-insensitively")
    @Timeout(value = 5, unit = TimeUnit.SECONDS)
    fun analyzeServerLogsHandlesNullableChunksAndCountsTokens() = runBlocking {
        val repo = JavaServerLogRepository(0)
        ServerTelemetryProcessor(repo).use { processor ->
            val report = processor.analyzeServerLogs(LogChunkRequest("node-eu-01", 0, 5))
            assertEquals("node-eu-01", report.serverId())
            assertEquals(4, report.totalErrors())
            assertEquals(3, report.totalWarnings())
            assertTrue(report.durationMs() >= 0L)
        }
    }

    @Test
    @DisplayName("analyzeServerLogs executes parallel async tasks on Java 25 virtual threads")
    @Timeout(value = 5, unit = TimeUnit.SECONDS)
    fun analyzeServerLogsRunsInParallelOnVirtualThreads() = runBlocking {
        val virtualFlags = ConcurrentHashMap.newKeySet<Boolean>()
        val spyRepo = object : JavaServerLogRepository(150L) {
            override fun fetchLogChunk(serverId: String, chunkIndex: Int): String? {
                virtualFlags.add(Thread.currentThread().isVirtual)
                return super.fetchLogChunk(serverId, chunkIndex)
            }
        }

        ServerTelemetryProcessor(spyRepo).use { processor ->
            val startedNs = System.nanoTime()
            val report = processor.analyzeServerLogs(LogChunkRequest("node-eu-02", 0, 4))
            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNs)

            assertEquals(1, report.totalErrors())
            assertEquals(2, report.totalWarnings())
            assertEquals(setOf(true), virtualFlags)
            // 5 chunks * 150ms = 750ms sequentially; parallel execution must be clearly faster
            assertTrue(elapsedMs < 600L, "Expected parallel execution < 600 ms, actual: $elapsedMs ms")
        }
    }

    @Test
    @DisplayName("Cancelling CompletableFuture propagates structured cancellation to child coroutines")
    @Timeout(value = 5, unit = TimeUnit.SECONDS)
    fun cancellingFuturePropagatesStructuredCancellation() {
        val startedLatch = CountDownLatch(1)
        val interruptedLatch = CountDownLatch(1)

        val blockingRepo = object : JavaServerLogRepository(0L) {
            override fun fetchLogChunk(serverId: String, chunkIndex: Int): String? {
                startedLatch.countDown()
                try {
                    Thread.sleep(5_000L)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    interruptedLatch.countDown()
                }
                return null
            }
        }

        ServerTelemetryProcessor.create(blockingRepo).use { processor ->
            val future = processor.analyzeLogsAsync("node-eu-01", 0, 1)
            assertTrue(startedLatch.await(2, TimeUnit.SECONDS))
            assertTrue(future.cancel(true))
            assertTrue(interruptedLatch.await(2, TimeUnit.SECONDS), "Child virtual thread should be interrupted")
            assertThrows(CancellationException::class.java) { future.join() }
        }
    }
}
