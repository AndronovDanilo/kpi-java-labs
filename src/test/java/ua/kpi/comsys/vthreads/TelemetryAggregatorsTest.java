package ua.kpi.comsys.vthreads;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("NetworkTelemetryAggregator Implementations Test Suite")
class TelemetryAggregatorsTest {

    record AggregatorFactory(String name, Function<ReplicaClient, NetworkTelemetryAggregator> factory) {
        @Override
        public String toString() {
            return name;
        }
    }

    static Stream<AggregatorFactory> allAggregatorFactories() {
        return Stream.of(
                new AggregatorFactory("ThreadPoolTelemetryAggregator", ThreadPoolTelemetryAggregator::new),
                new AggregatorFactory("CompletableFutureTelemetryAggregator", CompletableFutureTelemetryAggregator::new),
                new AggregatorFactory("VirtualThreadTelemetryAggregator", VirtualThreadTelemetryAggregator::new)
        );
    }

    private static void closeIfAutoCloseable(NetworkTelemetryAggregator aggregator) throws Exception {
        if (aggregator instanceof AutoCloseable closeable) {
            closeable.close();
        }
    }

    @ParameterizedTest(name = "{0} rejects null query")
    @MethodSource("allAggregatorFactories")
    void rejectsNullQuery(AggregatorFactory spec) throws Exception {
        NetworkTelemetryAggregator aggregator = spec.factory().apply(new SimulatedReplicaClient(0, 0, 0.0));
        try {
            assertThrows(IllegalArgumentException.class, () -> aggregator.fetchFastestMetric(null));
        } finally {
            closeIfAutoCloseable(aggregator);
        }
    }

    @ParameterizedTest(name = "{0} queries Replica-A/B/C and selects fastest response while cancelling slower ones")
    @MethodSource("allAggregatorFactories")
    @Timeout(value = 3, unit = TimeUnit.SECONDS)
    void selectsFastestAndCancelsSlowerReplicas(AggregatorFactory spec) throws Exception {
        Set<String> queriedReplicas = new CopyOnWriteArraySet<>();
        CountDownLatch slowStarted = new CountDownLatch(2);
        CountDownLatch slowInterrupted = new CountDownLatch(2);
        AtomicInteger interruptedCount = new AtomicInteger();

        ReplicaClient client = (replicaNode, query) -> {
            queriedReplicas.add(replicaNode);
            if ("Replica-B".equals(replicaNode)) {
                Thread.sleep(20);
                return new SensorPing(query.deviceId(), replicaNode, 42.5, Instant.now());
            }
            slowStarted.countDown();
            try {
                Thread.sleep(5_000);
                return new SensorPing(query.deviceId(), replicaNode, 99.9, Instant.now());
            } catch (InterruptedException ex) {
                interruptedCount.incrementAndGet();
                slowInterrupted.countDown();
                throw ex;
            }
        };

        NetworkTelemetryAggregator aggregator = spec.factory().apply(client);
        try {
            SensorQuery query = new SensorQuery("DEV-IOT01", "TEMPERATURE");
            TelemetryReport report = aggregator.fetchFastestMetric(query);

            assertEquals("Replica-B", report.fastestPing().replicaNode());
            assertEquals(42.5, report.fastestPing().metricValue(), 1e-6);
            assertEquals(query, report.query());
            assertTrue(report.traceId().startsWith("TRACE-IOT-"));
            assertTrue(report.totalLatencyMs() < 1_000, "Should not wait for 5000ms replicas");
            assertEquals(Set.of("Replica-A", "Replica-B", "Replica-C"), queriedReplicas);

            assertTrue(slowStarted.await(1, TimeUnit.SECONDS), "Both slow replicas should have started");
            assertTrue(slowInterrupted.await(1, TimeUnit.SECONDS), "Both slow replicas should be interrupted");
            assertEquals(2, interruptedCount.get());
        } finally {
            closeIfAutoCloseable(aggregator);
        }
    }

    @ParameterizedTest(name = "{0} survives failure of 2 replicas and returns remaining healthy replica")
    @MethodSource("allAggregatorFactories")
    @Timeout(value = 2, unit = TimeUnit.SECONDS)
    void survivesTwoReplicaFailures(AggregatorFactory spec) throws Exception {
        ReplicaClient client = (replicaNode, query) -> {
            if ("Replica-A".equals(replicaNode) || "Replica-B".equals(replicaNode)) {
                Thread.sleep(5);
                throw new UncheckedIOException(new IOException("Connection reset on " + replicaNode));
            }
            Thread.sleep(30);
            return new SensorPing(query.deviceId(), replicaNode, 55.0, Instant.now());
        };

        NetworkTelemetryAggregator aggregator = spec.factory().apply(client);
        try {
            TelemetryReport report = aggregator.fetchFastestMetric(new SensorQuery("DEV-IOT02", "HUMIDITY"));
            assertEquals("Replica-C", report.fastestPing().replicaNode());
            assertEquals(55.0, report.fastestPing().metricValue(), 1e-6);
        } finally {
            closeIfAutoCloseable(aggregator);
        }
    }

    @ParameterizedTest(name = "{0} throws TelemetryAggregationException when all 3 replicas fail")
    @MethodSource("allAggregatorFactories")
    @Timeout(value = 2, unit = TimeUnit.SECONDS)
    void throwsControlledExceptionWhenAllReplicasFail(AggregatorFactory spec) throws Exception {
        ReplicaClient failingClient = new SimulatedReplicaClient(5, 15, 1.0);
        NetworkTelemetryAggregator aggregator = spec.factory().apply(failingClient);
        try {
            TelemetryAggregationException ex = assertThrows(
                    TelemetryAggregationException.class,
                    () -> aggregator.fetchFastestMetric(new SensorQuery("DEV-SENSOR99", "PRESSURE"))
            );
            assertNotNull(ex.getCause());
            assertEquals(2, ex.getSuppressed().length, "Should retain all 3 replica failures");
        } finally {
            closeIfAutoCloseable(aggregator);
        }
    }

    @ParameterizedTest(name = "{0} handles calling-thread interruption cleanly without leaking tasks")
    @MethodSource("allAggregatorFactories")
    @Timeout(value = 3, unit = TimeUnit.SECONDS)
    void handlesCallerInterruptionCleanly(AggregatorFactory spec) throws Exception {
        CountDownLatch started = new CountDownLatch(3);
        CountDownLatch interrupted = new CountDownLatch(3);
        ReplicaClient slowClient = (replicaNode, query) -> {
            started.countDown();
            try {
                Thread.sleep(5_000);
                return new SensorPing(query.deviceId(), replicaNode, 10.0, Instant.now());
            } catch (InterruptedException ex) {
                interrupted.countDown();
                throw ex;
            }
        };

        NetworkTelemetryAggregator aggregator = spec.factory().apply(slowClient);
        Thread callerThread = Thread.currentThread();
        Thread interrupter = new Thread(() -> {
            try {
                started.await(1, TimeUnit.SECONDS);
                Thread.sleep(30);
                callerThread.interrupt();
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        });
        interrupter.start();

        try {
            assertThrows(
                    TelemetryAggregationException.class,
                    () -> aggregator.fetchFastestMetric(new SensorQuery("DEV-INTR01", "TEMPERATURE"))
            );
            assertTrue(Thread.interrupted(), "Interrupt status must be restored and then cleared in test");
            assertTrue(interrupted.await(1, TimeUnit.SECONDS), "All 3 replica tasks should be interrupted");
        } finally {
            Thread.interrupted();
            interrupter.join(1_000);
            closeIfAutoCloseable(aggregator);
        }
    }

    @ParameterizedTest(name = "{0} works end-to-end with default SimulatedReplicaClient [100, 600] ms")
    @MethodSource("allAggregatorFactories")
    @Timeout(value = 3, unit = TimeUnit.SECONDS)
    void endToEndWithDefaultSimulatedReplicaClient(AggregatorFactory spec) throws Exception {
        NetworkTelemetryAggregator aggregator = spec.factory().apply(new SimulatedReplicaClient());
        try {
            SensorQuery query = new SensorQuery("DEV-UNIT01", "VOLTAGE");
            TelemetryReport report = aggregator.fetchFastestMetric(query);

            assertTrue(report.traceId().startsWith("TRACE-IOT-"));
            assertEquals(query, report.query());
            assertTrue(Set.of("Replica-A", "Replica-B", "Replica-C").contains(report.fastestPing().replicaNode()));
            assertTrue(report.fastestPing().metricValue() >= 3.0 && report.fastestPing().metricValue() <= 24.0);
            assertTrue(report.totalLatencyMs() >= 85, "Expected simulated blocking delay >= ~100ms");
        } finally {
            closeIfAutoCloseable(aggregator);
        }
    }

    @Test
    @DisplayName("ThreadPoolTelemetryAggregator uses platform threads, defaults to 10, and closes cleanly")
    void threadPoolSpecificBehavior() {
        assertThrows(IllegalArgumentException.class, () -> new ThreadPoolTelemetryAggregator(0));
        assertThrows(IllegalArgumentException.class, () -> new ThreadPoolTelemetryAggregator(-3));

        AtomicBoolean sawVirtual = new AtomicBoolean(false);
        AtomicBoolean sawPlatform = new AtomicBoolean(false);

        ThreadPoolTelemetryAggregator aggregator = new ThreadPoolTelemetryAggregator(
                (node, query) -> {
                    if (Thread.currentThread().isVirtual()) {
                        sawVirtual.set(true);
                    } else {
                        sawPlatform.set(true);
                    }
                    return new SensorPing(query.deviceId(), node, 21.0, Instant.now());
                }
        );

        assertEquals(10, aggregator.getPoolSize());
        TelemetryReport report = aggregator.fetchFastestMetric(new SensorQuery("DEV-POOL1", "TEMPERATURE"));
        assertNotNull(report);
        assertFalse(sawVirtual.get());
        assertTrue(sawPlatform.get());

        aggregator.close();
        assertEquals(0, aggregator.getActiveThreadCount());
        assertThrows(IllegalStateException.class, () ->
                aggregator.fetchFastestMetric(new SensorQuery("DEV-POOL1", "TEMPERATURE"))
        );
    }

    @Test
    @DisplayName("CompletableFutureTelemetryAggregator uses custom executor and rejects null dependencies")
    void completableFutureSpecificBehavior() {
        assertThrows(IllegalArgumentException.class, () -> new CompletableFutureTelemetryAggregator((ExecutorService) null));
        assertThrows(IllegalArgumentException.class, () -> new CompletableFutureTelemetryAggregator((ReplicaClient) null));

        AtomicInteger customExecutions = new AtomicInteger();
        try (ExecutorService customPool = Executors.newFixedThreadPool(3)) {
            CompletableFutureTelemetryAggregator aggregator = new CompletableFutureTelemetryAggregator(
                    command -> {
                        customExecutions.incrementAndGet();
                        customPool.execute(command);
                    },
                    new SimulatedReplicaClient(0, 5, 0.0)
            );
            TelemetryReport report = aggregator.fetchFastestMetric(new SensorQuery("DEV-CF001", "PRESSURE"));
            assertNotNull(report);
            assertEquals(3, customExecutions.get());
        }
    }

    @Test
    @DisplayName("VirtualThreadTelemetryAggregator executes replica queries on virtual threads without leaks")
    @Timeout(value = 5, unit = TimeUnit.SECONDS)
    void virtualThreadSpecificBehavior() throws InterruptedException {
        AtomicInteger virtualCalls = new AtomicInteger();
        AtomicInteger platformCalls = new AtomicInteger();

        VirtualThreadTelemetryAggregator aggregator = new VirtualThreadTelemetryAggregator(
                (node, query) -> {
                    if (Thread.currentThread().isVirtual()) {
                        virtualCalls.incrementAndGet();
                    } else {
                        platformCalls.incrementAndGet();
                    }
                    Thread.sleep(10);
                    return new SensorPing(query.deviceId(), node, 50.0, Instant.now());
                }
        );

        try (ExecutorService callers = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 100; i++) {
                final int idx = i;
                callers.submit(() -> aggregator.fetchFastestMetric(
                        new SensorQuery("DEV-VT" + String.format("%04d", idx), "HUMIDITY")
                ));
            }
        }

        assertTrue(virtualCalls.get() >= 100);
        assertEquals(0, platformCalls.get());
    }
}
