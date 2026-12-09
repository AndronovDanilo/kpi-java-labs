package ua.kpi.comsys.vthreads;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Simulated IoT replica client introducing blocking I/O latency in {@code [minDelayMs, maxDelayMs]}
 * and optional probabilistic I/O failures.
 */
public final class SimulatedReplicaClient implements ReplicaClient {

    public static final long DEFAULT_MIN_DELAY_MS = 100L;
    public static final long DEFAULT_MAX_DELAY_MS = 600L;
    public static final double DEFAULT_FAILURE_PROBABILITY = 0.0;

    private final long minDelayMs;
    private final long maxDelayMs;
    private final double failureProbability;

    public SimulatedReplicaClient() {
        this(DEFAULT_MIN_DELAY_MS, DEFAULT_MAX_DELAY_MS, DEFAULT_FAILURE_PROBABILITY);
    }

    public SimulatedReplicaClient(double failureProbability) {
        this(DEFAULT_MIN_DELAY_MS, DEFAULT_MAX_DELAY_MS, failureProbability);
    }

    public SimulatedReplicaClient(long minDelayMs, long maxDelayMs, double failureProbability) {
        if (minDelayMs < 0) {
            throw new IllegalArgumentException("minDelayMs cannot be negative");
        }
        if (maxDelayMs < minDelayMs) {
            throw new IllegalArgumentException("maxDelayMs must be >= minDelayMs");
        }
        if (!Double.isFinite(failureProbability) || failureProbability < 0.0 || failureProbability > 1.0) {
            throw new IllegalArgumentException("failureProbability must be in [0.0, 1.0]");
        }
        this.minDelayMs = minDelayMs;
        this.maxDelayMs = maxDelayMs;
        this.failureProbability = failureProbability;
    }

    @Override
    public SensorPing queryReplica(String replicaNode, SensorQuery query) throws InterruptedException {
        if (replicaNode == null || replicaNode.isBlank()) {
            throw new IllegalArgumentException("replicaNode cannot be null or blank");
        }
        if (query == null) {
            throw new IllegalArgumentException("query cannot be null");
        }

        long delayMs = (minDelayMs == maxDelayMs)
                ? minDelayMs
                : ThreadLocalRandom.current().nextLong(minDelayMs, maxDelayMs + 1);
        if (delayMs > 0) {
            Thread.sleep(delayMs);
        }

        if (shouldFail()) {
            throw new UncheckedIOException(
                    new IOException("Simulated I/O failure on " + replicaNode + " for " + query.deviceId())
            );
        }

        double metricValue = generateMetricValue(query.metricType());
        return new SensorPing(query.deviceId(), replicaNode, metricValue, Instant.now());
    }

    private boolean shouldFail() {
        if (failureProbability <= 0.0) {
            return false;
        }
        if (failureProbability >= 1.0) {
            return true;
        }
        return ThreadLocalRandom.current().nextDouble() < failureProbability;
    }

    /**
     * Generates a synthetic reading within the specification bounds for the given metric type.
     */
    public static double generateMetricValue(String metricType) {
        if (metricType == null) {
            throw new IllegalArgumentException("metricType cannot be null");
        }
        return switch (metricType) {
            case "TEMPERATURE" -> randomInRange(-40.0, 85.0);
            case "HUMIDITY" -> randomInRange(0.0, 100.0);
            case "PRESSURE" -> randomInRange(900.0, 1100.0);
            case "VOLTAGE" -> randomInRange(3.0, 24.0);
            default -> throw new IllegalArgumentException("Unsupported metricType: " + metricType);
        };
    }

    private static double randomInRange(double minInclusive, double maxInclusive) {
        return minInclusive + ThreadLocalRandom.current().nextDouble() * (maxInclusive - minInclusive);
    }

    public long getMinDelayMs() {
        return minDelayMs;
    }

    public long getMaxDelayMs() {
        return maxDelayMs;
    }

    public double getFailureProbability() {
        return failureProbability;
    }
}
