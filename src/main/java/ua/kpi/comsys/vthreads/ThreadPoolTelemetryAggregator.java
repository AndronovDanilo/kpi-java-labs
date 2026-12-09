package ua.kpi.comsys.vthreads;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Classic platform-thread implementation backed by a bounded {@link ThreadPoolExecutor}.
 */
public final class ThreadPoolTelemetryAggregator implements NetworkTelemetryAggregator, AutoCloseable {

    public static final int DEFAULT_POOL_SIZE = 10;

    private final int poolSize;
    private final ReplicaClient replicaClient;
    private final ThreadPoolExecutor executor;
    private final AtomicBoolean closed = new AtomicBoolean(false);

    public ThreadPoolTelemetryAggregator() {
        this(DEFAULT_POOL_SIZE, new SimulatedReplicaClient());
    }

    public ThreadPoolTelemetryAggregator(int poolSize) {
        this(poolSize, new SimulatedReplicaClient());
    }

    public ThreadPoolTelemetryAggregator(ReplicaClient replicaClient) {
        this(DEFAULT_POOL_SIZE, replicaClient);
    }

    public ThreadPoolTelemetryAggregator(int poolSize, ReplicaClient replicaClient) {
        if (poolSize <= 0) {
            throw new IllegalArgumentException("poolSize must be greater than 0");
        }
        this.poolSize = poolSize;
        this.replicaClient = TelemetrySupport.requireReplicaClient(replicaClient);
        this.executor = new ThreadPoolExecutor(
                poolSize,
                poolSize,
                60L,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(),
                Thread.ofPlatform().name("telemetry-pool-", 1).factory()
        );
    }

    @Override
    public TelemetryReport fetchFastestMetric(SensorQuery query) {
        TelemetrySupport.validateQuery(query);
        if (closed.get()) {
            throw new IllegalStateException("ThreadPoolTelemetryAggregator is already closed");
        }
        long startNanos = System.nanoTime();
        return TelemetrySupport.fetchWithCompletionService(executor, replicaClient, query, startNanos);
    }

    public int getPoolSize() {
        return poolSize;
    }

    public int getActiveThreadCount() {
        return executor.getActiveCount();
    }

    @Override
    public void close() {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
                executor.awaitTermination(5, TimeUnit.SECONDS);
            }
        } catch (InterruptedException ex) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
