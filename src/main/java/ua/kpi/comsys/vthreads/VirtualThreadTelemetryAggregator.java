package ua.kpi.comsys.vthreads;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Virtual-threads implementation backed by {@link Executors#newVirtualThreadPerTaskExecutor()}
 * inside {@code try-with-resources} so every slower replica is cancelled and awaited without leaks.
 */
public final class VirtualThreadTelemetryAggregator implements NetworkTelemetryAggregator {

    private final ReplicaClient replicaClient;

    public VirtualThreadTelemetryAggregator() {
        this(new SimulatedReplicaClient());
    }

    public VirtualThreadTelemetryAggregator(ReplicaClient replicaClient) {
        this.replicaClient = TelemetrySupport.requireReplicaClient(replicaClient);
    }

    @Override
    public TelemetryReport fetchFastestMetric(SensorQuery query) {
        TelemetrySupport.validateQuery(query);
        long startNanos = System.nanoTime();
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            return TelemetrySupport.fetchWithCompletionService(executor, replicaClient, query, startNanos);
        }
    }
}
