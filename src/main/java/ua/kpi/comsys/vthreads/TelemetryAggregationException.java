package ua.kpi.comsys.vthreads;

/**
 * Unchecked exception thrown when telemetry aggregation fails across all replicas or is interrupted.
 */
public class TelemetryAggregationException extends RuntimeException {

    public TelemetryAggregationException(String message) {
        super(message);
    }

    public TelemetryAggregationException(String message, Throwable cause) {
        super(message, cause);
    }
}
