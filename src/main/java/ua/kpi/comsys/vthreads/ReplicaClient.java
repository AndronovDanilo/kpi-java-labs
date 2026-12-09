package ua.kpi.comsys.vthreads;

/**
 * Abstraction over a single telemetry replica query operation.
 */
@FunctionalInterface
public interface ReplicaClient {

    /**
     * Queries the given replica node for the requested device metric.
     *
     * @param replicaNode replica identifier (e.g. {@code Replica-A})
     * @param query       validated telemetry query
     * @return telemetry ping returned by the replica
     * @throws InterruptedException if the blocking call is cancelled while waiting
     */
    SensorPing queryReplica(String replicaNode, SensorQuery query) throws InterruptedException;
}
