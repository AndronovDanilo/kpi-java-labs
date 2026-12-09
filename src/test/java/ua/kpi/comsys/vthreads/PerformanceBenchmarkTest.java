package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("PerformanceBenchmarkMain Metrics & Stability Test Suite")
class PerformanceBenchmarkTest {

    @Test
    @DisplayName("Calculates nearest-rank p50, p95, p99 percentiles accurately")
    void calculatesNearestRankPercentiles() {
        long[] sortedNanos = new long[100];
        for (int i = 0; i < 100; i++) {
            sortedNanos[i] = (i + 1) * 1_000_000L; // 1 ms .. 100 ms
        }

        assertEquals(50.0, PerformanceBenchmarkMain.percentileMs(sortedNanos, 0.50), 1e-6);
        assertEquals(95.0, PerformanceBenchmarkMain.percentileMs(sortedNanos, 0.95), 1e-6);
        assertEquals(99.0, PerformanceBenchmarkMain.percentileMs(sortedNanos, 0.99), 1e-6);
        assertEquals(1.0, PerformanceBenchmarkMain.percentileMs(new long[]{1_000_000L}, 0.99), 1e-6);
    }

    @Test
    @DisplayName("Rejects invalid arguments in percentileMs and computeMetrics")
    void validatesMetricsInputs() {
        assertThrows(IllegalArgumentException.class, () -> PerformanceBenchmarkMain.percentileMs(null, 0.50));
        assertThrows(IllegalArgumentException.class, () -> PerformanceBenchmarkMain.percentileMs(new long[0], 0.50));
        assertThrows(IllegalArgumentException.class, () -> PerformanceBenchmarkMain.percentileMs(new long[]{1_000L}, 0.0));
        assertThrows(IllegalArgumentException.class, () -> PerformanceBenchmarkMain.percentileMs(new long[]{1_000L}, 1.5));

        assertThrows(IllegalArgumentException.class, () ->
                PerformanceBenchmarkMain.computeMetrics(" ", new long[]{1_000L}, 1_000_000L, 4, 10.0)
        );
        assertThrows(IllegalArgumentException.class, () ->
                PerformanceBenchmarkMain.computeMetrics("VT", new long[0], 1_000_000L, 4, 10.0)
        );
        assertThrows(IllegalArgumentException.class, () ->
                PerformanceBenchmarkMain.computeMetrics("VT", new long[]{1_000L}, 0L, 4, 10.0)
        );
    }

    @Test
    @DisplayName("computeMetrics produces consistent throughput, percentiles, and formatted table")
    void computesMetricsAndFormatsTable() {
        long[] latencies = {
                100_000_000L, 200_000_000L, 300_000_000L, 400_000_000L,
                500_000_000L, 600_000_000L, 700_000_000L, 800_000_000L,
                900_000_000L, 1_000_000_000L
        };
        PerformanceBenchmarkMain.BenchmarkResult result = PerformanceBenchmarkMain.computeMetrics(
                "Virtual Threads",
                latencies,
                2_000_000_000L, // 2s total -> 5.00 ops/sec
                14,
                32.5
        );

        assertEquals(10, result.requestCount());
        assertEquals(2000L, result.totalTimeMs());
        assertEquals(5.0, result.throughputOpsPerSec(), 1e-6);
        assertEquals(500.0, result.p50LatencyMs(), 1e-6);
        assertEquals(1000.0, result.p95LatencyMs(), 1e-6);
        assertEquals(1000.0, result.p99LatencyMs(), 1e-6);
        assertEquals(14, result.peakThreadCount());
        assertEquals(32.5, result.heapUsageMb(), 1e-6);

        String table = PerformanceBenchmarkMain.formatReportTable(List.of(result));
        assertTrue(table.contains("Virtual Threads"));
        assertTrue(table.contains("5.00"));
        assertTrue(table.contains("500.00"));
        assertTrue(table.contains("1000.00"));
        assertTrue(table.contains("14"));
        assertTrue(table.contains("32.50"));
    }

    @Test
    @DisplayName("Mini benchmark validates all 3 approaches end-to-end")
    @Timeout(value = 10, unit = TimeUnit.SECONDS)
    void miniBenchmarkRunsAllThreeApproaches() {
        ReplicaClient fastClient = new SimulatedReplicaClient(5, 15, 0.0);

        PerformanceBenchmarkMain.BenchmarkResult pool = PerformanceBenchmarkMain.measureApproach(
                "ThreadPool(10)",
                () -> new ThreadPoolTelemetryAggregator(10, fastClient),
                10,
                40,
                false
        );
        PerformanceBenchmarkMain.BenchmarkResult vt = PerformanceBenchmarkMain.measureApproach(
                "Virtual Threads",
                () -> new VirtualThreadTelemetryAggregator(fastClient),
                10,
                40,
                false
        );
        PerformanceBenchmarkMain.BenchmarkResult cf = PerformanceBenchmarkMain.measureApproach(
                "CompletableFuture",
                () -> new CompletableFutureTelemetryAggregator(fastClient),
                10,
                40,
                false
        );

        for (PerformanceBenchmarkMain.BenchmarkResult r : List.of(pool, cf, vt)) {
            assertEquals(40, r.requestCount());
            assertTrue(r.totalTimeMs() > 0);
            assertTrue(r.throughputOpsPerSec() > 0);
            assertTrue(r.p50LatencyMs() <= r.p95LatencyMs());
            assertTrue(r.p95LatencyMs() <= r.p99LatencyMs());
            assertTrue(r.peakThreadCount() > 0);
            assertTrue(r.heapUsageMb() >= 0.0);
        }
    }

    @Test
    @DisplayName("Stability check: ThreadPool(50) achieves higher throughput than ThreadPool(10) on I/O workload")
    @Timeout(value = 15, unit = TimeUnit.SECONDS)
    void threadPoolSizeImpactsThroughput() {
        ReplicaClient fixedDelayClient = new SimulatedReplicaClient(35, 35, 0.0);

        PerformanceBenchmarkMain.BenchmarkResult pool10 = PerformanceBenchmarkMain.measureApproach(
                "ThreadPool(10)",
                () -> new ThreadPoolTelemetryAggregator(10, fixedDelayClient),
                10,
                120,
                false
        );
        PerformanceBenchmarkMain.BenchmarkResult pool50 = PerformanceBenchmarkMain.measureApproach(
                "ThreadPool(50)",
                () -> new ThreadPoolTelemetryAggregator(50, fixedDelayClient),
                10,
                120,
                false
        );

        System.out.printf(
                Locale.US,
                "Pool size sensitivity check: Pool(10)=%.2f ops/sec (%d ms), Pool(50)=%.2f ops/sec (%d ms)%n",
                pool10.throughputOpsPerSec(),
                pool10.totalTimeMs(),
                pool50.throughputOpsPerSec(),
                pool50.totalTimeMs()
        );

        assertTrue(
                pool50.throughputOpsPerSec() > pool10.throughputOpsPerSec() * 1.5,
                () -> String.format(
                        Locale.US,
                        "Expected ThreadPool(50) [%.2f ops/s] to outperform ThreadPool(10) [%.2f ops/s]",
                        pool50.throughputOpsPerSec(),
                        pool10.throughputOpsPerSec()
                )
        );
    }
}
