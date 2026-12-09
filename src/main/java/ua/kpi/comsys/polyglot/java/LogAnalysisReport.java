package ua.kpi.comsys.polyglot.java;

import java.util.Objects;

/**
 * Immutable summary of distributed log analysis across a chunk range.
 *
 * @param serverId      analyzed server identifier
 * @param totalErrors   total count of {@code ERROR} tokens across analyzed chunks
 * @param totalWarnings total count of {@code WARN} tokens across analyzed chunks
 * @param durationMs    wall-clock execution duration in milliseconds
 */
public record LogAnalysisReport(String serverId, int totalErrors, int totalWarnings, long durationMs) {

    public LogAnalysisReport {
        Objects.requireNonNull(serverId, "Server ID required");
        if (totalErrors < 0 || totalWarnings < 0 || durationMs < 0) {
            throw new IllegalArgumentException("Report metrics and duration must be non-negative");
        }
    }
}
