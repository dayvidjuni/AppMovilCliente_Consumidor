package pe.edu.unap.factorysync.core;

import java.util.function.IntSupplier;

import pe.edu.unap.factorysync.model.Product;
import pe.edu.unap.factorysync.model.WorkerState;

final class ProducerThread extends SimulationWorker {
    private long nextId = 1;

    ProducerThread(SimulationController controller, BoundedBuffer buffer, IntSupplier delay) {
        super("FactorySync-Productor", controller, buffer, delay, WorkerState.WAITING_FOR_SPACE);
    }

    @Override
    void step() throws InterruptedException {
        work(WorkerState.PRODUCING);
        buffer.put(new Product(nextId), this);
        nextId++;
    }
}
