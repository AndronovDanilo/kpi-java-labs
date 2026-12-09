package ua.kpi.comsys.java;

import ua.kpi.comsys.polyglot.java.JavaServerLogRepository;
import ua.kpi.comsys.polyglot.java.LogAnalysisReport;
import ua.kpi.comsys.polyglot.kotlin.LogRepositoryExtensionsKt;
import ua.kpi.comsys.polyglot.kotlin.ServerTelemetryProcessor;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;

/**
 * Java 25 client entry point demonstrating bidirectional Java-Kotlin ABI interoperability,
 * JSpecify null-safety guarantees, extension function static calls, and virtual-thread coroutines.
 */
public class HybridApp {

    public static void main(String[] args) {
        System.out.println("=== Java 25 - Kotlin Polyglot Interop Application ===");

        var repo = new JavaServerLogRepository();

        // Static invocation of Kotlin extension function via generated *Kt class
        String badge = LogRepositoryExtensionsKt.clusterBadge(repo);
        System.out.println("Extension Result: " + badge);

        // Static factory via @JvmStatic without .Companion + @JvmOverloads + @Throws(IOException)
        try (var service = ServerTelemetryProcessor.create(repo)) {
            CompletableFuture<LogAnalysisReport> primaryFuture = service.analyzeLogsAsync("node-eu-01");
            CompletableFuture<LogAnalysisReport> secondaryFuture = service.analyzeLogsAsync("node-eu-02", 0);

            LogAnalysisReport result = primaryFuture.join();
            System.out.println("Processed result: " + result);
            System.out.println("Secondary node result: " + secondaryFuture.join());
        } catch (IOException e) {
            System.err.println("Failed to schedule log analysis: " + e.getMessage());
        }
    }
}
