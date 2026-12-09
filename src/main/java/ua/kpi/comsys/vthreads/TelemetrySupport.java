package ua.kpi.comsys.vthreads;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * Shared validation, report creation, and completion-service racing helpers for telemetry aggregators.
 */
final class TelemetrySupport {

    static final List<String> REPLICA_NODES = List.of("Replica-A", "Replica-B", "Replica-C");
    static final String TRACE_PREFIX = "TRACE-IOT-";

    private TelemetrySupport() {
    }

    static void validateQuery(SensorQuery query) {
        if (query == null) {
            throw new IllegalArgumentException("query cannot be null");
        }
    }

    static ReplicaClient requireReplicaClient(ReplicaClient replicaClient) {
        if (replicaClient == null) {
            throw new IllegalArgumentException("replicaClient cannot be null");
        }
        return replicaClient;
    }

    static TelemetryReport createReport(SensorQuery query, SensorPing fastestPing, long startNanos) {
        long elapsedMs = Math.max(0L, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos));
        String traceId = TRACE_PREFIX + UUID.randomUUID();
        return new TelemetryReport(traceId, query, fastestPing, elapsedMs);
    }

    static TelemetryReport fetchWithCompletionService(
            Executor executor,
            ReplicaClient replicaClient,
            SensorQuery query,
            long startNanos
    ) {
        CompletionService<SensorPing> completionService = new ExecutorCompletionService<>(executor);
        List<Future<SensorPing>> futures = new ArrayList<>(REPLICA_NODES.size());
        List<Throwable> failures = new ArrayList<>();

        try {
            for (String replicaNode : REPLICA_NODES) {
                futures.add(completionService.submit(() -> replicaClient.queryReplica(replicaNode, query)));
            }

            for (int completed = 0; completed < futures.size(); completed++) {
                Future<SensorPing> finished = completionService.take();
                try {
                    SensorPing ping = finished.get();
                    if (ping == null) {
                        failures.add(new IllegalStateException("Replica returned null SensorPing"));
                        continue;
                    }
                    cancelRemaining(futures, finished);
                    return createReport(query, ping, startNanos);
                } catch (ExecutionException ex) {
                    failures.add(unwrapCause(ex));
                }
            }
            throw allReplicasFailed(query, failures);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            cancelAll(futures);
            throw interruptedException(query, ex);
        } finally {
            cancelAll(futures);
        }
    }

    static void cancelRemaining(List<Future<SensorPing>> futures, Future<SensorPing> winner) {
        for (Future<SensorPing> future : futures) {
            if (future != winner) {
                future.cancel(true);
            }
        }
    }

    static void cancelAll(List<? extends Future<?>> futures) {
        for (Future<?> future : futures) {
            if (!future.isDone()) {
                future.cancel(true);
            }
        }
    }

    static Throwable unwrapCause(Throwable error) {
        Throwable current = error;
        while ((current instanceof ExecutionException || current instanceof CompletionException)
                && current.getCause() != null) {
            current = current.getCause();
        }
        return current;
    }

    static TelemetryAggregationException allReplicasFailed(SensorQuery query, List<Throwable> failures) {
        Throwable primary = failures.isEmpty() ? null : failures.getFirst();
        TelemetryAggregationException exception = new TelemetryAggregationException(
                "All replicas failed for device " + query.deviceId() + " (" + query.metricType() + ")",
                primary
        );
        for (int i = 1; i < failures.size(); i++) {
            exception.addSuppressed(failures.get(i));
        }
        return exception;
    }

    static TelemetryAggregationException interruptedException(SensorQuery query, InterruptedException cause) {
        return new TelemetryAggregationException(
                "Telemetry query interrupted for device " + query.deviceId(),
                cause
        );
    }
}
