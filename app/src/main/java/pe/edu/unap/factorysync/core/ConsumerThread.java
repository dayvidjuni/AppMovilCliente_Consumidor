package pe.edu.unap.factorysync.core;

import java.util.function.IntSupplier;

import pe.edu.unap.factorysync.model.WorkerState;

final class ConsumerThread extends SimulationWorker {
    ConsumerThread(SimulationController controller, BoundedBuffer buffer, IntSupplier delay) {
        super("FactorySync-Consumidor", controller, buffer, delay, WorkerState.WAITING_FOR_PRODUCT);
    }

    @Override
    void step() throws InterruptedException {
        buffer.take(this);
        work(WorkerState.PROCESSING);
    }
}
