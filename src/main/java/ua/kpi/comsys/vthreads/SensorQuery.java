package ua.kpi.comsys.vthreads;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validated telemetry query for an IoT device.
 *
 * @param deviceId   identifier matching {@code DEV-[A-Z0-9]{4,8}}
 * @param metricType one of {@code TEMPERATURE}, {@code HUMIDITY}, {@code PRESSURE}, {@code VOLTAGE}
 */
public record SensorQuery(String deviceId, String metricType) {

    public static final Pattern DEVICE_ID_PATTERN = Pattern.compile("DEV-[A-Z0-9]{4,8}");
    public static final Set<String> ALLOWED_METRIC_TYPES =
            Set.of("TEMPERATURE", "HUMIDITY", "PRESSURE", "VOLTAGE");

    public SensorQuery {
        if (deviceId == null || !DEVICE_ID_PATTERN.matcher(deviceId).matches()) {
            throw new IllegalArgumentException(
                    "deviceId must be non-null and match pattern DEV-[A-Z0-9]{4,8}"
            );
        }
        if (metricType == null || !ALLOWED_METRIC_TYPES.contains(metricType)) {
            throw new IllegalArgumentException(
                    "metricType must be one of " + ALLOWED_METRIC_TYPES
            );
        }
    }
}
