package ua.kpi.comsys.polyglot.java;

import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Blocking Java repository providing raw server log chunks with explicit JSpecify nullability.
 */
public class JavaServerLogRepository {

    public static final long DEFAULT_MIN_DELAY_MS = 150L;
    public static final long DEFAULT_MAX_DELAY_MS = 250L;
    private static final String CLUSTER_REGION = "EU-WEST-COMSYS";

    private static final Map<String, Map<Integer, String>> LOG_STORE = Map.of(
            "node-eu-01", Map.of(
                    0, """
                            2026-12-07T10:00:00Z INFO gateway Listener bound on :8443
                            2026-12-07T10:00:01Z WARN gateway Upstream latency exceeded 200ms
                            2026-12-07T10:00:02Z ERROR gateway Connection refused to backend-2""",
                    1, """
                            2026-12-07T10:01:00Z ERROR auth Token signature verification failed
                            2026-12-07T10:01:05Z ERROR auth Key rotation endpoint timeout""",
                    2, """
                            2026-12-07T10:02:00Z INFO storage Snapshot flushed to disk
                            2026-12-07T10:02:10Z WARN storage Disk utilization reached 82%
                            2026-12-07T10:02:11Z warn storage Retrying background compaction""",
                    4, """
                            2026-12-07T10:04:00Z ERROR metrics Ring buffer overflow detected"""
            ),
            "node-eu-02", Map.of(
                    0, """
                            2026-12-07T11:00:00Z INFO health Readiness probe ok""",
                    1, """
                            2026-12-07T11:01:00Z WARN proxy Slow TLS handshake observed
                            2026-12-07T11:01:02Z ERROR proxy Upstream socket reset""",
                    2, """
                            2026-12-07T11:02:00Z WARN proxy Connection pool near saturation"""
            )
    );

    private final long minDelayMs;
    private final long maxDelayMs;

    /**
     * Creates a repository simulating blocking I/O delays in {@code [150, 250]} ms.
     */
    public JavaServerLogRepository() {
        this(DEFAULT_MIN_DELAY_MS, DEFAULT_MAX_DELAY_MS);
    }

    /**
     * Creates a repository with a fixed blocking I/O delay (useful for deterministic tests).
     *
     * @param fixedDelayMs fixed simulated delay in milliseconds ({@code >= 0})
     */
    public JavaServerLogRepository(long fixedDelayMs) {
        this(fixedDelayMs, fixedDelayMs);
    }

    /**
     * Creates a repository simulating blocking I/O delays in {@code [minDelayMs, maxDelayMs]} ms.
     *
     * @param minDelayMs minimum delay in milliseconds ({@code >= 0})
     * @param maxDelayMs maximum delay in milliseconds ({@code >= minDelayMs})
     */
    public JavaServerLogRepository(long minDelayMs, long maxDelayMs) {
        if (minDelayMs < 0 || maxDelayMs < minDelayMs) {
            throw new IllegalArgumentException("Invalid delay bounds: [" + minDelayMs + ", " + maxDelayMs + "]");
        }
        this.minDelayMs = minDelayMs;
        this.maxDelayMs = maxDelayMs;
    }

    public long getMinDelayMs() {
        return minDelayMs;
    }

    public long getMaxDelayMs() {
        return maxDelayMs;
    }

    /**
     * Fetches a raw log chunk for the specified server and chunk index.
     *
     * @param serverId   non-null server identifier
     * @param chunkIndex zero-based chunk index
     * @return raw log payload if present, or {@code null} when server or chunk is unknown
     */
    public @Nullable String fetchLogChunk(String serverId, int chunkIndex) {
        Objects.requireNonNull(serverId, "Server ID required");
        simulateIoDelay();
        Map<Integer, String> serverChunks = LOG_STORE.get(serverId);
        if (serverChunks == null) {
            return null;
        }
        return serverChunks.get(chunkIndex);
    }

    /**
     * Returns the fixed cluster region identifier (guaranteed non-null via {@code @NullMarked}).
     */
    public String getClusterRegion() {
        return CLUSTER_REGION;
    }

    private void simulateIoDelay() {
        long delayMs = minDelayMs == maxDelayMs
                ? minDelayMs
                : ThreadLocalRandom.current().nextLong(minDelayMs, maxDelayMs + 1);
        if (delayMs > 0) {
            try {
                Thread.sleep(delayMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
