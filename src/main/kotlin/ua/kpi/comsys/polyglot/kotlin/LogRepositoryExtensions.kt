package ua.kpi.comsys.polyglot.kotlin

import ua.kpi.comsys.polyglot.java.JavaServerLogRepository

/**
 * Formats a cluster display badge for the Java repository.
 * Compiles to {@code LogRepositoryExtensionsKt.clusterBadge(JavaServerLogRepository)} for Java callers.
 */
fun JavaServerLogRepository.clusterBadge(): String =
    "=== CLUSTER: ${getClusterRegion()} ==="
