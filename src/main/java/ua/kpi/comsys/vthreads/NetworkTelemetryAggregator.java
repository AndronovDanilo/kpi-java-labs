package ua.kpi.comsys.vthreads;

/**
 * Service contract for querying redundant telemetry replicas and returning the fastest response.
 */
public interface NetworkTelemetryAggregator {

    /**
     * Queries all configured replicas in parallel and returns the first successful {@link SensorPing}.
     *
     * @param query validated device and metric query
     * @return telemetry report containing trace ID, query, fastest ping, and total latency in ms
     * @throws IllegalArgumentException      if {@code query} is {@code null}
     * @throws TelemetryAggregationException if all replicas fail or the calling thread is interrupted
     */
    TelemetryReport fetchFastestMetric(SensorQuery query);
}
