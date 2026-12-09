package ua.kpi.comsys.vthreads;

/**
 * Aggregated telemetry response containing the fastest replica ping and total wait time.
 */
public record TelemetryReport(
        String traceId,
        SensorQuery query,
        SensorPing fastestPing,
        long totalLatencyMs
) {
    public TelemetryReport {
        if (traceId == null || traceId.isBlank()) {
            throw new IllegalArgumentException("traceId cannot be null or blank");
        }
        if (query == null) {
            throw new IllegalArgumentException("query cannot be null");
        }
        if (fastestPing == null) {
            throw new IllegalArgumentException("fastestPing cannot be null");
        }
        if (totalLatencyMs < 0) {
            throw new IllegalArgumentException("totalLatencyMs cannot be negative");
        }
    }
}
