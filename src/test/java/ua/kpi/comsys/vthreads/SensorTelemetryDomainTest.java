package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Lab 4 Domain Contracts & SimulatedReplicaClient Tests")
class SensorTelemetryDomainTest {

    @Nested
    @DisplayName("SensorQuery Validation Tests")
    class SensorQueryValidationTests {

        @ParameterizedTest(name = "Valid deviceId: \"{0}\"")
        @ValueSource(strings = {"DEV-IOT01", "DEV-SENSOR99", "DEV-ABCD", "DEV-12345678"})
        void acceptsValidDeviceIds(String deviceId) {
            SensorQuery query = new SensorQuery(deviceId, "TEMPERATURE");
            assertEquals(deviceId, query.deviceId());
            assertEquals("TEMPERATURE", query.metricType());
        }

        @ParameterizedTest(name = "Valid metricType: \"{0}\"")
        @ValueSource(strings = {"TEMPERATURE", "HUMIDITY", "PRESSURE", "VOLTAGE"})
        void acceptsAllowedMetricTypes(String metricType) {
            SensorQuery query = new SensorQuery("DEV-IOT01", metricType);
            assertEquals(metricType, query.metricType());
        }

        @ParameterizedTest(name = "Invalid deviceId: \"{0}\"")
        @NullAndEmptySource
        @ValueSource(strings = {
                " ", "DEV-123", "DEV-123456789", "dev-IOT01",
                "DEV-iot01", "IOT-0001", "DEV-IO_1", "DEV_IOT01"
        })
        void rejectsInvalidDeviceIds(String invalidDeviceId) {
            assertThrows(IllegalArgumentException.class, () ->
                    new SensorQuery(invalidDeviceId, "TEMPERATURE")
            );
        }

        @ParameterizedTest(name = "Invalid metricType: \"{0}\"")
        @NullAndEmptySource
        @ValueSource(strings = {" ", "temperature", "TEMP", "SPEED", "Humidity"})
        void rejectsInvalidMetricTypes(String invalidMetricType) {
            assertThrows(IllegalArgumentException.class, () ->
                    new SensorQuery("DEV-IOT01", invalidMetricType)
            );
        }
    }

    @Nested
    @DisplayName("SensorPing & TelemetryReport Validation Tests")
    class PingAndReportTests {

        @Test
        @DisplayName("SensorPing rejects invalid fields")
        void rejectsInvalidSensorPingFields() {
            Instant now = Instant.now();
            assertThrows(IllegalArgumentException.class, () -> new SensorPing(null, "Replica-A", 10.0, now));
            assertThrows(IllegalArgumentException.class, () -> new SensorPing("DEV-IOT01", " ", 10.0, now));
            assertThrows(IllegalArgumentException.class, () -> new SensorPing("DEV-IOT01", "Replica-A", Double.NaN, now));
            assertThrows(IllegalArgumentException.class, () -> new SensorPing("DEV-IOT01", "Replica-A", Double.POSITIVE_INFINITY, now));
            assertThrows(IllegalArgumentException.class, () -> new SensorPing("DEV-IOT01", "Replica-A", 10.0, null));
        }

        @Test
        @DisplayName("TelemetryReport rejects invalid fields and checks TRACE-IOT-UUID format")
        void validatesTelemetryReportAndTraceFormat() {
            SensorQuery query = new SensorQuery("DEV-IOT01", "VOLTAGE");
            SensorPing ping = new SensorPing("DEV-IOT01", "Replica-A", 12.4, Instant.now());

            assertThrows(IllegalArgumentException.class, () -> new TelemetryReport(" ", query, ping, 10));
            assertThrows(IllegalArgumentException.class, () -> new TelemetryReport("TRACE-IOT-1", null, ping, 10));
            assertThrows(IllegalArgumentException.class, () -> new TelemetryReport("TRACE-IOT-1", query, null, 10));
            assertThrows(IllegalArgumentException.class, () -> new TelemetryReport("TRACE-IOT-1", query, ping, -1));

            TelemetryReport report = TelemetrySupport.createReport(query, ping, System.nanoTime() - 10_000_000L);
            assertTrue(report.traceId().startsWith("TRACE-IOT-"));
            UUID parsedUuid = UUID.fromString(report.traceId().substring("TRACE-IOT-".length()));
            assertNotNull(parsedUuid);
            assertTrue(report.totalLatencyMs() >= 0);
        }
    }

    @Nested
    @DisplayName("SimulatedReplicaClient Tests")
    class SimulatedReplicaClientTests {

        @Test
        @DisplayName("Default constructor uses [100, 600] ms delay and 0.0 failure probability")
        void defaultConfigurationMatchesSpec() {
            SimulatedReplicaClient client = new SimulatedReplicaClient();
            assertEquals(100L, client.getMinDelayMs());
            assertEquals(600L, client.getMaxDelayMs());
            assertEquals(0.0, client.getFailureProbability());
        }

        @Test
        @DisplayName("Rejects invalid delay and failureProbability arguments")
        void rejectsInvalidConstructorParameters() {
            assertThrows(IllegalArgumentException.class, () -> new SimulatedReplicaClient(-1, 10, 0.0));
            assertThrows(IllegalArgumentException.class, () -> new SimulatedReplicaClient(20, 10, 0.0));
            assertThrows(IllegalArgumentException.class, () -> new SimulatedReplicaClient(0, 10, -0.01));
            assertThrows(IllegalArgumentException.class, () -> new SimulatedReplicaClient(0, 10, 1.01));
            assertThrows(IllegalArgumentException.class, () -> new SimulatedReplicaClient(0, 10, Double.NaN));
        }

        @Test
        @DisplayName("Generated metric values stay within exact specification bounds")
        void metricValuesStayWithinBounds() throws InterruptedException {
            SimulatedReplicaClient client = new SimulatedReplicaClient(0, 0, 0.0);
            for (int i = 0; i < 200; i++) {
                double temp = client.queryReplica("Replica-A", new SensorQuery("DEV-IOT01", "TEMPERATURE")).metricValue();
                assertTrue(temp >= -40.0 && temp <= 85.0, "Temperature out of range: " + temp);

                double hum = client.queryReplica("Replica-B", new SensorQuery("DEV-IOT01", "HUMIDITY")).metricValue();
                assertTrue(hum >= 0.0 && hum <= 100.0, "Humidity out of range: " + hum);

                double press = client.queryReplica("Replica-C", new SensorQuery("DEV-IOT01", "PRESSURE")).metricValue();
                assertTrue(press >= 900.0 && press <= 1100.0, "Pressure out of range: " + press);

                double volt = client.queryReplica("Replica-A", new SensorQuery("DEV-IOT01", "VOLTAGE")).metricValue();
                assertTrue(volt >= 3.0 && volt <= 24.0, "Voltage out of range: " + volt);
            }
        }

        @Test
        @DisplayName("Failure probability 1.0 throws UncheckedIOException")
        void failureProbabilityOneThrowsIOFailure() {
            SimulatedReplicaClient client = new SimulatedReplicaClient(0, 1, 1.0);
            SensorQuery query = new SensorQuery("DEV-SENSOR99", "PRESSURE");
            assertThrows(UncheckedIOException.class, () -> client.queryReplica("Replica-A", query));
        }
    }
}
