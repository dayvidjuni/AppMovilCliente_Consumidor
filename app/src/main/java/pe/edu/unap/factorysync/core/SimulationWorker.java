package pe.edu.unap.factorysync.core;

import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;

import pe.edu.unap.factorysync.model.SimulationSnapshot.Worker;
import pe.edu.unap.factorysync.model.WorkerState;

abstract class SimulationWorker extends Thread implements BoundedBuffer.WaitObserver {
    final BoundedBuffer buffer;
    private final SimulationController controller;
    private final IntSupplier delay;
    private final WorkerState waitingState;
    private WorkerState state = WorkerState.READY;
    private long waitStarted;
    private long totalWait;
    boolean parked;

    SimulationWorker(String name, SimulationController controller, BoundedBuffer buffer,
                     IntSupplier delay, WorkerState waitingState) {
        super(name);
        this.controller = controller;
        this.buffer = buffer;
        this.delay = delay;
        this.waitingState = waitingState;
        setDaemon(true);
    }

    @Override
    public final void run() {
        try {
            while (controller.awaitRunning(this)) {
                try {
                    step();
                } catch (InterruptedException pausedOrStopped) {
                    // La siguiente llamada al controlador comprueba el motivo de la interrupción.
                }
            }
        } finally {
            setState(WorkerState.FINISHED);
        }
    }

    abstract void step() throws InterruptedException;

    final void work(WorkerState workState) throws InterruptedException {
        setState(workState);
        // El descanso solo representa el ritmo de la máquina y ocurre fuera del mutex.
        Thread.sleep(delay.getAsInt());
    }

    synchronized void setState(WorkerState next) {
        state = next;
    }

    @Override
    public synchronized void started() {
        state = waitingState;
        waitStarted = System.nanoTime();
    }

    @Override
    public synchronized void finished() {
        totalWait += System.nanoTime() - waitStarted;
        state = WorkerState.READY;
    }

    synchronized Worker snapshot() {
        long elapsed = totalWait;
        if (state == waitingState) {
            elapsed += System.nanoTime() - waitStarted;
        }
        return new Worker(state, getState(), TimeUnit.NANOSECONDS.toMillis(elapsed));
    }
}
