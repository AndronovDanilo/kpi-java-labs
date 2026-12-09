package ua.kpi.comsys.vthreads;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

/**
 * Load benchmark comparing {@link ThreadPoolTelemetryAggregator},
 * {@link CompletableFutureTelemetryAggregator}, and {@link VirtualThreadTelemetryAggregator}
 * across warm-up and concurrent execution phases.
 */
public final class PerformanceBenchmarkMain {

    public static final int DEFAULT_WARMUP_REQUESTS = 1_000;
    public static final int DEFAULT_EXECUTION_REQUESTS = 10_000;

    private static final String[] METRIC_TYPES = {"TEMPERATURE", "HUMIDITY", "PRESSURE", "VOLTAGE"};

    private PerformanceBenchmarkMain() {
    }

    public record BenchmarkResult(
            String approachName,
            int requestCount,
            long totalTimeMs,
            double throughputOpsPerSec,
            double p50LatencyMs,
            double p95LatencyMs,
            double p99LatencyMs,
            int peakThreadCount,
            double heapUsageMb
    ) {
    }

    public static void main(String[] args) {
        int warmupRequests = args.length >= 1 ? Integer.parseInt(args[0]) : DEFAULT_WARMUP_REQUESTS;
        int executionRequests = args.length >= 2 ? Integer.parseInt(args[1]) : DEFAULT_EXECUTION_REQUESTS;

        ReplicaClient replicaClient = new SimulatedReplicaClient();
        System.out.printf(
                Locale.US,
                "Starting Lab 4 Telemetry Benchmark (JDK %s, processors=%d, warmup=%d, requests=%d, replicaDelay=[%d,%d]ms)%n",
                Runtime.version(),
                Runtime.getRuntime().availableProcessors(),
                warmupRequests,
                executionRequests,
                SimulatedReplicaClient.DEFAULT_MIN_DELAY_MS,
                SimulatedReplicaClient.DEFAULT_MAX_DELAY_MS
        );

        // Execute ThreadPool (closed after run), then VirtualThreads (before commonPool threads spawn),
        // then CompletableFuture (commonPool), and print the comparison in canonical order.
        BenchmarkResult threadPoolResult = measureApproach(
                "ThreadPoolExecutor (10)",
                () -> new ThreadPoolTelemetryAggregator(ThreadPoolTelemetryAggregator.DEFAULT_POOL_SIZE, replicaClient),
                warmupRequests,
                executionRequests,
                true
        );

        BenchmarkResult virtualThreadsResult = measureApproach(
                "Virtual Threads",
                () -> new VirtualThreadTelemetryAggregator(replicaClient),
                warmupRequests,
                executionRequests,
                true
        );

        BenchmarkResult completableFutureResult = measureApproach(
                "CompletableFuture (commonPool)",
                () -> new CompletableFutureTelemetryAggregator(replicaClient),
                warmupRequests,
                executionRequests,
                true
        );

        List<BenchmarkResult> results = List.of(
                threadPoolResult,
                completableFutureResult,
                virtualThreadsResult
        );

        System.out.println();
        System.out.println(formatReportTable(results));
    }

    static BenchmarkResult measureApproach(
            String approachName,
            Supplier<NetworkTelemetryAggregator> aggregatorSupplier,
            int warmupRequests,
            int executionRequests,
            boolean logProgress
    ) {
        if (warmupRequests < 0) {
            throw new IllegalArgumentException("warmupRequests cannot be negative");
        }
        if (executionRequests <= 0) {
            throw new IllegalArgumentException("executionRequests must be greater than 0");
        }

        List<SensorQuery> warmupQueries = buildQueries(warmupRequests);
        List<SensorQuery> executionQueries = buildQueries(executionRequests);

        NetworkTelemetryAggregator aggregator = aggregatorSupplier.get();
        try {
            if (warmupRequests > 0) {
                if (logProgress) {
                    System.out.printf(Locale.US, "[%s] Warm-up (%d requests)...%n", approachName, warmupRequests);
                }
                executeConcurrentBatch(aggregator, warmupQueries);
            }

            System.gc();
            ThreadMXBean threadMXBean = ManagementFactory.getThreadMXBean();
            threadMXBean.resetPeakThreadCount();

            if (logProgress) {
                System.out.printf(Locale.US, "[%s] Execution (%d requests)...%n", approachName, executionRequests);
            }
            long startNanos = System.nanoTime();
            long[] latenciesNanos = executeConcurrentBatch(aggregator, executionQueries);
            long totalNanos = Math.max(1L, System.nanoTime() - startNanos);

            int peakThreads = threadMXBean.getPeakThreadCount();
            Runtime runtime = Runtime.getRuntime();
            double heapUsageMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024.0 * 1024.0);

            BenchmarkResult result = computeMetrics(
                    approachName,
                    latenciesNanos,
                    totalNanos,
                    peakThreads,
                    heapUsageMb
            );

            if (logProgress) {
                System.out.printf(
                        Locale.US,
                        "[%s] Done in %d ms (%.2f ops/sec, p50=%.2f ms, p95=%.2f ms, p99=%.2f ms, peakThreads=%d, heap=%.2f MB)%n",
                        approachName,
                        result.totalTimeMs(),
                        result.throughputOpsPerSec(),
                        result.p50LatencyMs(),
                        result.p95LatencyMs(),
                        result.p99LatencyMs(),
                        result.peakThreadCount(),
                        result.heapUsageMb()
                );
            }
            return result;
        } finally {
            if (aggregator instanceof AutoCloseable closeable) {
                try {
                    closeable.close();
                } catch (Exception ex) {
                    throw new IllegalStateException("Failed to close aggregator: " + approachName, ex);
                }
            }
        }
    }

    private static long[] executeConcurrentBatch(
            NetworkTelemetryAggregator aggregator,
            List<SensorQuery> queries
    ) {
        long[] latenciesNanos = new long[queries.size()];
        List<Future<?>> futures = new ArrayList<>(queries.size());

        // Separate virtual-thread benchmark driver prevents thread-starvation deadlock with ThreadPool(10)
        // and does not inflate platform OS thread counts.
        try (ExecutorService driver = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < queries.size(); i++) {
                final int index = i;
                final SensorQuery query = queries.get(i);
                futures.add(driver.submit(() -> {
                    long reqStart = System.nanoTime();
                    TelemetryReport report = aggregator.fetchFastestMetric(query);
                    if (report == null || report.fastestPing() == null) {
                        throw new IllegalStateException("Null TelemetryReport for query " + query);
                    }
                    latenciesNanos[index] = Math.max(0L, System.nanoTime() - reqStart);
                }));
            }

            for (Future<?> future : futures) {
                try {
                    future.get();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Benchmark execution interrupted", ex);
                } catch (ExecutionException ex) {
                    throw new IllegalStateException("Benchmark request failed", ex.getCause());
                }
            }
        }
        return latenciesNanos;
    }

    static List<SensorQuery> buildQueries(int count) {
        List<SensorQuery> queries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String deviceId = String.format(Locale.ROOT, "DEV-IOT%04d", i % 10_000);
            String metricType = METRIC_TYPES[i % METRIC_TYPES.length];
            queries.add(new SensorQuery(deviceId, metricType));
        }
        return queries;
    }

    public static BenchmarkResult computeMetrics(
            String approachName,
            long[] latenciesNanos,
            long totalNanos,
            int peakThreadCount,
            double heapUsageMb
    ) {
        if (approachName == null || approachName.isBlank()) {
            throw new IllegalArgumentException("approachName cannot be null or blank");
        }
        if (latenciesNanos == null || latenciesNanos.length == 0) {
            throw new IllegalArgumentException("latenciesNanos cannot be null or empty");
        }
        if (totalNanos <= 0) {
            throw new IllegalArgumentException("totalNanos must be positive");
        }

        long[] sorted = Arrays.copyOf(latenciesNanos, latenciesNanos.length);
        Arrays.sort(sorted);

        long totalTimeMs = Math.max(1L, totalNanos / 1_000_000L);
        double totalSeconds = totalNanos / 1_000_000_000.0;
        double throughput = latenciesNanos.length / totalSeconds;

        return new BenchmarkResult(
                approachName,
                latenciesNanos.length,
                totalTimeMs,
                throughput,
                percentileMs(sorted, 0.50),
                percentileMs(sorted, 0.95),
                percentileMs(sorted, 0.99),
                peakThreadCount,
                heapUsageMb
        );
    }

    public static double percentileMs(long[] sortedNanos, double percentile) {
        if (sortedNanos == null || sortedNanos.length == 0) {
            throw new IllegalArgumentException("sortedNanos cannot be null or empty");
        }
        if (!Double.isFinite(percentile) || percentile <= 0.0 || percentile > 1.0) {
            throw new IllegalArgumentException("percentile must be in (0.0, 1.0]");
        }
        int index = Math.min(sortedNanos.length - 1, (int) Math.ceil(percentile * sortedNanos.length) - 1);
        return sortedNanos[Math.max(0, index)] / 1_000_000.0;
    }

    public static String formatReportTable(List<BenchmarkResult> results) {
        StringBuilder sb = new StringBuilder();
        String border = "+--------------------------------+----------+--------------+------------+------------+------------+--------------+-----------+";
        sb.append("=== Lab 4 Performance Benchmark Summary ===").append(System.lineSeparator());
        sb.append(border).append(System.lineSeparator());
        sb.append(String.format(
                Locale.US,
                "| %-30s | %8s | %12s | %10s | %10s | %10s | %12s | %9s |%n",
                "Approach", "Time(ms)", "Ops/sec", "p50 (ms)", "p95 (ms)", "p99 (ms)", "Peak Threads", "Heap (MB)"
        ));
        sb.append(border).append(System.lineSeparator());
        for (BenchmarkResult r : results) {
            sb.append(String.format(
                    Locale.US,
                    "| %-30s | %8d | %12.2f | %10.2f | %10.2f | %10.2f | %12d | %9.2f |%n",
                    r.approachName(),
                    r.totalTimeMs(),
                    r.throughputOpsPerSec(),
                    r.p50LatencyMs(),
                    r.p95LatencyMs(),
                    r.p99LatencyMs(),
                    r.peakThreadCount(),
                    r.heapUsageMb()
            ));
        }
        sb.append(border);
        return sb.toString();
    }
}
