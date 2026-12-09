package ua.kpi.comsys.polyglot.java;

import java.util.Objects;

/**
 * Validated request specifying an inclusive range of log chunks to analyze for a server node.
 *
 * @param serverId   unique server identifier (must not be {@code null})
 * @param startChunk zero-based starting chunk index (inclusive, {@code >= 0})
 * @param endChunk   zero-based ending chunk index (inclusive, {@code >= startChunk})
 */
public record LogChunkRequest(String serverId, int startChunk, int endChunk) {

    public LogChunkRequest {
        Objects.requireNonNull(serverId, "Server ID required");
        if (startChunk < 0 || endChunk < startChunk) {
            throw new IllegalArgumentException("Invalid chunk boundaries");
        }
    }
}
