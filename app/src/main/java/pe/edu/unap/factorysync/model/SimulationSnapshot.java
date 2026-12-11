package pe.edu.unap.factorysync.model;

import pe.edu.unap.factorysync.core.BoundedBuffer;

public record SimulationSnapshot(long generation, Phase phase, int producerDelay, int consumerDelay,
                                 BoundedBuffer.State buffer, Worker producer, Worker consumer) {
    public enum Phase { READY, RUNNING, PAUSING, PAUSED, RESETTING, CLOSED }

    public record Worker(WorkerState state, Thread.State threadState, long waitMillis) {}
}
