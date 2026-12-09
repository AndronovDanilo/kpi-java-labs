package ua.kpi.comsys.vthreads;

import java.time.Instant;

/**
 * Single telemetry measurement returned by one replica node.
 */
public record SensorPing(
        String deviceId,
        String replicaNode,
        double metricValue,
        Instant timestamp
) {
    public SensorPing {
        if (deviceId == null || deviceId.isBlank()) {
            throw new IllegalArgumentException("deviceId cannot be null or blank");
        }
        if (replicaNode == null || replicaNode.isBlank()) {
            throw new IllegalArgumentException("replicaNode cannot be null or blank");
        }
        if (!Double.isFinite(metricValue)) {
            throw new IllegalArgumentException("metricValue must be a finite number");
        }
        if (timestamp == null) {
            throw new IllegalArgumentException("timestamp cannot be null");
        }
    }
}
