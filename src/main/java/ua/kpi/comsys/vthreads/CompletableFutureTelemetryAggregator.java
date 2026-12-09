package ua.kpi.comsys.vthreads;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Asynchronous implementation using {@link CompletableFuture#supplyAsync} and racing replicas
 * for the first successful {@link SensorPing} with immediate cancellation of remaining subtasks.
 */
public final class CompletableFutureTelemetryAggregator implements NetworkTelemetryAggregator {

    private final Executor executor;
    private final ReplicaClient replicaClient;

    public CompletableFutureTelemetryAggregator() {
        this(ForkJoinPool.commonPool(), new SimulatedReplicaClient());
    }

    public CompletableFutureTelemetryAggregator(ReplicaClient replicaClient) {
        this(ForkJoinPool.commonPool(), replicaClient);
    }

    public CompletableFutureTelemetryAggregator(Executor executor) {
        this(executor, new SimulatedReplicaClient());
    }

    public CompletableFutureTelemetryAggregator(Executor executor, ReplicaClient replicaClient) {
        if (executor == null) {
            throw new IllegalArgumentException("executor cannot be null");
        }
        this.executor = executor;
        this.replicaClient = TelemetrySupport.requireReplicaClient(replicaClient);
    }

    @Override
    public TelemetryReport fetchFastestMetric(SensorQuery query) {
        TelemetrySupport.validateQuery(query);
        long startNanos = System.nanoTime();

        List<CancellableReplicaCall> tasks = TelemetrySupport.REPLICA_NODES.stream()
                .map(node -> new CancellableReplicaCall(node, query, replicaClient))
                .toList();

        CompletableFuture<SensorPing> winner = new CompletableFuture<>();
        AtomicInteger remaining = new AtomicInteger(tasks.size());
        ConcurrentLinkedQueue<Throwable> failures = new ConcurrentLinkedQueue<>();
        List<CompletableFuture<SensorPing>> futures = new ArrayList<>(tasks.size());

        try {
            for (CancellableReplicaCall task : tasks) {
                CompletableFuture<SensorPing> future = CompletableFuture.supplyAsync(task::execute, executor);
                futures.add(future);
                future.whenComplete((ping, error) -> {
                    if (error == null && ping != null) {
                        if (winner.complete(ping)) {
                            cancelOtherTasks(tasks, task);
                        }
                    } else {
                        Throwable cause = (error == null)
                                ? new IllegalStateException("Replica returned null SensorPing")
                                : TelemetrySupport.unwrapCause(error);
                        if (!(cause instanceof CancellationException)) {
                            failures.add(cause);
                        }
                        if (remaining.decrementAndGet() == 0 && !winner.isDone()) {
                            winner.completeExceptionally(
                                    TelemetrySupport.allReplicasFailed(query, new ArrayList<>(failures))
                            );
                        }
                    }
                });
            }

            SensorPing fastestPing = winner.get();
            cancelAll(futures, tasks);
            return TelemetrySupport.createReport(query, fastestPing, startNanos);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            cancelAll(futures, tasks);
            throw TelemetrySupport.interruptedException(query, ex);
        } catch (ExecutionException ex) {
            cancelAll(futures, tasks);
            Throwable cause = TelemetrySupport.unwrapCause(ex);
            if (cause instanceof TelemetryAggregationException aggregationEx) {
                throw aggregationEx;
            }
            throw new TelemetryAggregationException(
                    "Telemetry aggregation failed for device " + query.deviceId(),
                    cause
            );
        } finally {
            cancelAll(futures, tasks);
        }
    }

    private static void cancelOtherTasks(List<CancellableReplicaCall> tasks, CancellableReplicaCall winner) {
        for (CancellableReplicaCall task : tasks) {
            if (task != winner) {
                task.cancel();
            }
        }
    }

    private static void cancelAll(
            List<CompletableFuture<SensorPing>> futures,
            List<CancellableReplicaCall> tasks
    ) {
        for (CancellableReplicaCall task : tasks) {
            task.cancel();
        }
        TelemetrySupport.cancelAll(futures);
    }

    /**
     * Bridges {@link CompletableFuture#cancel(boolean)} (which does not interrupt worker threads)
     * with cooperative thread interruption without using {@code synchronized} (avoiding pinning).
     */
    private static final class CancellableReplicaCall {

        private final String replicaNode;
        private final SensorQuery query;
        private final ReplicaClient replicaClient;
        private final ReentrantLock stateLock = new ReentrantLock();
        private boolean cancelled;
        private Thread executingThread;

        private CancellableReplicaCall(String replicaNode, SensorQuery query, ReplicaClient replicaClient) {
            this.replicaNode = replicaNode;
            this.query = query;
            this.replicaClient = replicaClient;
        }

        private SensorPing execute() {
            stateLock.lock();
            try {
                if (cancelled) {
                    throw new CancellationException("Replica task cancelled before start: " + replicaNode);
                }
                executingThread = Thread.currentThread();
            } finally {
                stateLock.unlock();
            }

            try {
                return replicaClient.queryReplica(replicaNode, query);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new CancellationException("Replica task interrupted: " + replicaNode);
            } finally {
                stateLock.lock();
                try {
                    executingThread = null;
                    // Clear any late cancellation interrupt before returning worker thread to shared pool.
                    Thread.interrupted();
                } finally {
                    stateLock.unlock();
                }
            }
        }

        private void cancel() {
            stateLock.lock();
            try {
                cancelled = true;
                if (executingThread != null) {
                    executingThread.interrupt();
                }
            } finally {
                stateLock.unlock();
            }
        }
    }
}
