package ua.kpi.comsys.polyglot;

import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import ua.kpi.comsys.java.HybridApp;
import ua.kpi.comsys.polyglot.java.JavaServerLogRepository;
import ua.kpi.comsys.polyglot.java.LogAnalysisReport;
import ua.kpi.comsys.polyglot.java.LogChunkRequest;
import ua.kpi.comsys.polyglot.kotlin.LogRepositoryExtensionsKt;
import ua.kpi.comsys.polyglot.kotlin.ServerTelemetryProcessor;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Lab 5 Java-Kotlin Polyglot ABI & Interop Tests")
class JavaPolyglotContractsTest {

    @Nested
    @DisplayName("Java Record Contracts & JSpecify Annotations")
    class DomainContractsTests {

        @Test
        @DisplayName("LogChunkRequest accepts valid serverId and inclusive chunk boundaries")
        void acceptsValidLogChunkRequest() {
            var request = new LogChunkRequest("node-eu-01", 0, 5);
            assertEquals("node-eu-01", request.serverId());
            assertEquals(0, request.startChunk());
            assertEquals(5, request.endChunk());

            var singleChunk = new LogChunkRequest("node-eu-01", 2, 2);
            assertEquals(2, singleChunk.startChunk());
            assertEquals(2, singleChunk.endChunk());
        }

        @Test
        @DisplayName("LogChunkRequest rejects null serverId with exact message")
        void rejectsNullServerId() {
            NullPointerException ex = assertThrows(
                    NullPointerException.class,
                    () -> new LogChunkRequest(null, 0, 1)
            );
            assertEquals("Server ID required", ex.getMessage());
        }

        @Test
        @DisplayName("LogChunkRequest rejects negative startChunk or inverted range")
        void rejectsInvalidChunkBoundaries() {
            IllegalArgumentException negativeStart = assertThrows(
                    IllegalArgumentException.class,
                    () -> new LogChunkRequest("node-eu-01", -1, 2)
            );
            assertEquals("Invalid chunk boundaries", negativeStart.getMessage());

            IllegalArgumentException invertedRange = assertThrows(
                    IllegalArgumentException.class,
                    () -> new LogChunkRequest("node-eu-01", 4, 2)
            );
            assertEquals("Invalid chunk boundaries", invertedRange.getMessage());
        }

        @Test
        @DisplayName("LogAnalysisReport stores values and rejects negative counters")
        void validatesLogAnalysisReport() {
            var report = new LogAnalysisReport("node-eu-01", 4, 3, 180L);
            assertEquals("node-eu-01", report.serverId());
            assertEquals(4, report.totalErrors());
            assertEquals(3, report.totalWarnings());
            assertEquals(180L, report.durationMs());

            assertThrows(NullPointerException.class, () -> new LogAnalysisReport(null, 0, 0, 0L));
            assertThrows(IllegalArgumentException.class, () -> new LogAnalysisReport("node-eu-01", -1, 0, 0L));
            assertThrows(IllegalArgumentException.class, () -> new LogAnalysisReport("node-eu-01", 0, -1, 0L));
            assertThrows(IllegalArgumentException.class, () -> new LogAnalysisReport("node-eu-01", 0, 0, -1L));
        }

        @Test
        @DisplayName("Package has @NullMarked and fetchLogChunk is @Nullable returning null for missing chunks")
        void verifiesJSpecifyContractAndNullableFetch() throws NoSuchMethodException {
            Package javaPkg = JavaServerLogRepository.class.getPackage();
            assertNotNull(javaPkg.getAnnotation(NullMarked.class), "Package must be annotated with @NullMarked");

            Method fetchMethod = JavaServerLogRepository.class.getMethod("fetchLogChunk", String.class, int.class);
            assertNotNull(
                    fetchMethod.getAnnotatedReturnType().getAnnotation(Nullable.class),
                    "fetchLogChunk return type must carry JSpecify @Nullable"
            );

            var repo = new JavaServerLogRepository(0);
            assertEquals("EU-WEST-COMSYS", repo.getClusterRegion());
            assertNotNull(repo.fetchLogChunk("node-eu-01", 0));
            assertNull(repo.fetchLogChunk("node-eu-01", 3), "Missing chunk must return null");
            assertNull(repo.fetchLogChunk("node-eu-01", -1), "Negative chunk index must return null");
            assertNull(repo.fetchLogChunk("unknown-node", 0), "Unknown server must return null");
            assertThrows(NullPointerException.class, () -> repo.fetchLogChunk(null, 0));
        }

        @Test
        @DisplayName("Default JavaServerLogRepository configures 150-250 ms I/O delay bounds")
        void defaultRepositoryDelayBounds() {
            var defaultRepo = new JavaServerLogRepository();
            assertEquals(150L, defaultRepo.getMinDelayMs());
            assertEquals(250L, defaultRepo.getMaxDelayMs());
            assertThrows(IllegalArgumentException.class, () -> new JavaServerLogRepository(-1));
            assertThrows(IllegalArgumentException.class, () -> new JavaServerLogRepository(200, 100));
        }
    }

    @Nested
    @DisplayName("Java-to-Kotlin ABI Interop (@JvmStatic, @JvmOverloads, @Throws, *Kt)")
    class AbiInteropTests {

        @Test
        @DisplayName("Extension function compiles to static method on *Kt class")
        void invokesKotlinExtensionViaStaticKtClass() throws NoSuchMethodException {
            var repo = new JavaServerLogRepository(0);
            String badge = LogRepositoryExtensionsKt.clusterBadge(repo);
            assertEquals("=== CLUSTER: EU-WEST-COMSYS ===", badge);

            Method staticMethod = LogRepositoryExtensionsKt.class
                    .getMethod("clusterBadge", JavaServerLogRepository.class);
            assertTrue(Modifier.isStatic(staticMethod.getModifiers()));
        }

        @Test
        @DisplayName("@JvmStatic factory and @JvmOverloads methods work idiomatically from Java")
        @Timeout(value = 5, unit = TimeUnit.SECONDS)
        void invokesJvmStaticFactoryAndOverloads() throws Exception {
            Method createMethod = ServerTelemetryProcessor.class.getMethod("create", JavaServerLogRepository.class);
            assertTrue(Modifier.isStatic(createMethod.getModifiers()));

            // Verify all three @JvmOverloads signatures exist and declare checked IOException
            for (Class<?>[] params : new Class<?>[][]{
                    {String.class},
                    {String.class, int.class},
                    {String.class, int.class, int.class}
            }) {
                Method overload = ServerTelemetryProcessor.class.getMethod("analyzeLogsAsync", params);
                assertTrue(
                        Set.of(overload.getExceptionTypes()).contains(IOException.class),
                        "Expected checked IOException on overload with " + params.length + " params"
                );
            }

            var repo = new JavaServerLogRepository(0);
            try (var processor = ServerTelemetryProcessor.create(repo)) {
                // 1-arg overload -> defaults startChunk=0, endChunk=5 (includes null chunks 3 & 5)
                LogAnalysisReport defaultRange = processor.analyzeLogsAsync("node-eu-01").join();
                assertEquals("node-eu-01", defaultRange.serverId());
                assertEquals(4, defaultRange.totalErrors());
                assertEquals(3, defaultRange.totalWarnings());

                // 2-arg overload -> startChunk=1, default endChunk=5
                LogAnalysisReport fromChunk1 = processor.analyzeLogsAsync("node-eu-01", 1).join();
                assertEquals(3, fromChunk1.totalErrors());
                assertEquals(2, fromChunk1.totalWarnings());

                // 3-arg overload -> exact slice 0..2 on node-eu-02
                LogAnalysisReport explicitSlice = processor.analyzeLogsAsync("node-eu-02", 0, 2).join();
                assertEquals("node-eu-02", explicitSlice.serverId());
                assertEquals(1, explicitSlice.totalErrors());
                assertEquals(2, explicitSlice.totalWarnings());

                // Unknown node -> all chunks null -> safely summed as 0 errors, 0 warnings
                LogAnalysisReport unknownNode = processor.analyzeLogsAsync("node-unknown", 0, 3).join();
                assertEquals(0, unknownNode.totalErrors());
                assertEquals(0, unknownNode.totalWarnings());
            }
        }

        @ParameterizedTest(name = "Blank serverId \"{0}\" throws checked IOException")
        @ValueSource(strings = {"", "   ", "\t\n"})
        @DisplayName("@Throws(IOException) enforces checked exception contract for blank serverId")
        void throwsCheckedIoExceptionForBlankServerId(String blankServerId) {
            var repo = new JavaServerLogRepository(0);
            try (var processor = ServerTelemetryProcessor.create(repo)) {
                assertThrows(IOException.class, () -> processor.analyzeLogsAsync(blankServerId));
            }
        }

        @Test
        @DisplayName("Passing null serverId from Java triggers Kotlin runtime Intrinsics NPE")
        void rejectsNullServerIdAtKotlinAbiBoundary() {
            var repo = new JavaServerLogRepository(0);
            try (var processor = ServerTelemetryProcessor.create(repo)) {
                assertThrows(NullPointerException.class, () -> processor.analyzeLogsAsync(null));
            }
        }

        @Test
        @DisplayName("Parallel execution on Virtual Threads is faster than sequential delay sum")
        @Timeout(value = 5, unit = TimeUnit.SECONDS)
        void executesChunksInParallelOnVirtualThreads() throws IOException {
            Set<Boolean> virtualThreadFlags = ConcurrentHashMap.newKeySet();
            Set<String> observedThreads = ConcurrentHashMap.newKeySet();

            var spyRepo = new JavaServerLogRepository(150L) {
                @Override
                public @Nullable String fetchLogChunk(String serverId, int chunkIndex) {
                    Thread current = Thread.currentThread();
                    virtualThreadFlags.add(current.isVirtual());
                    observedThreads.add(current.toString());
                    return super.fetchLogChunk(serverId, chunkIndex);
                }
            };

            try (var processor = ServerTelemetryProcessor.create(spyRepo)) {
                long startedNs = System.nanoTime();
                LogAnalysisReport report = processor.analyzeLogsAsync("node-eu-01", 0, 5).join();
                long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNs);

                assertEquals(4, report.totalErrors());
                assertEquals(3, report.totalWarnings());
                assertEquals(Set.of(true), virtualThreadFlags, "All chunk tasks must execute on virtual threads");
                assertEquals(6, observedThreads.size(), "Each chunk should run on its own virtual thread");
                // Sequential 6 * 150ms = 900ms; parallel execution should finish well under 700ms
                assertTrue(elapsedMs < 700L, "Expected parallel duration < 700 ms, actual: " + elapsedMs + " ms");
            }
        }

        @Test
        @DisplayName("HybridApp main executes end-to-end with expected output")
        @Timeout(value = 5, unit = TimeUnit.SECONDS)
        void hybridAppMainRunsCleanly() {
            PrintStream originalOut = System.out;
            var captured = new ByteArrayOutputStream();
            try {
                System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8));
                HybridApp.main(new String[0]);
            } finally {
                System.setOut(originalOut);
            }

            String output = captured.toString(StandardCharsets.UTF_8);
            assertTrue(output.contains("Extension Result: === CLUSTER: EU-WEST-COMSYS ==="));
            assertTrue(output.contains("Processed result: LogAnalysisReport[serverId=node-eu-01, totalErrors=4, totalWarnings=3"));
            assertTrue(output.contains("Secondary node result: LogAnalysisReport[serverId=node-eu-02, totalErrors=1, totalWarnings=2"));
        }
    }
}
