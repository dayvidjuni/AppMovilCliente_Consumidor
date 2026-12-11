package pe.edu.unap.factorysync.model;

public record SimulationEvent(long sequence, long elapsedMillis, Operation operation,
                              Product product, int occupancy) {
    public enum Operation { DEPOSIT, REMOVE }
}
