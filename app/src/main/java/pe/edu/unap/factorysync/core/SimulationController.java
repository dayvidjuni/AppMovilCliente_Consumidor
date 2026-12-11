package pe.edu.unap.factorysync.core;

import pe.edu.unap.factorysync.model.SimulationSnapshot;
import pe.edu.unap.factorysync.model.SimulationSnapshot.Phase;
import pe.edu.unap.factorysync.model.WorkerState;

public final class SimulationController implements AutoCloseable {
    public static final int MIN_DELAY = 100;
    public static final int MAX_DELAY = 3000;
    private Phase phase = Phase.READY;
    private long generation;
    private volatile int producerDelay = 1000;
    private volatile int consumerDelay = 1000;
    private BoundedBuffer buffer;
    private ProducerThread producer;
    private ConsumerThread consumer;

    public SimulationController() {
        prepare(6);
    }

    public synchronized void startOrResume() {
        if (phase == Phase.READY) {
            phase = Phase.RUNNING;
            producer.start();
            consumer.start();
        } else if (phase == Phase.PAUSED) {
            producer.parked = false;
            consumer.parked = false;
            phase = Phase.RUNNING;
            notifyAll();
        }
    }

    public synchronized void pause() {
        if (phase == Phase.RUNNING) {
            phase = Phase.PAUSING;
            producer.interrupt();
            consumer.interrupt();
        }
    }

    synchronized boolean awaitRunning(SimulationWorker worker) {
        while (phase == Phase.PAUSING || phase == Phase.PAUSED) {
            worker.parked = true;
            worker.setState(WorkerState.PAUSED);
            if (producer.parked && consumer.parked) {
                phase = Phase.PAUSED;
            }
            try {
                wait();
            } catch (InterruptedException command) {
                // Una cancelación vuelve a comprobar la fase bajo este mismo monitor.
            }
        }
        return phase == Phase.RUNNING;
    }

    public synchronized void setDelays(int producerMillis, int consumerMillis) {
        if (producerMillis < MIN_DELAY || producerMillis > MAX_DELAY
                || consumerMillis < MIN_DELAY || consumerMillis > MAX_DELAY) {
            throw new IllegalArgumentException("Demoras fuera del intervalo permitido");
        }
        producerDelay = producerMillis;
        consumerDelay = consumerMillis;
    }

    public synchronized void reset() {
        if (phase != Phase.RESETTING && phase != Phase.CLOSED) {
            replace(buffer.snapshot().capacity());
        }
    }

    public synchronized boolean configure(int capacity, int producerMillis, int consumerMillis) {
        if (phase != Phase.READY && phase != Phase.PAUSED) {
            return false;
        }
        if (capacity < 1 || capacity > 12) {
            throw new IllegalArgumentException("Capacidad fuera del intervalo permitido");
        }
        setDelays(producerMillis, consumerMillis);
        replace(capacity);
        return true;
    }

    private void replace(int capacity) {
        if (phase == Phase.READY) {
            prepare(capacity);
            return;
        }
        phase = Phase.RESETTING;
        ProducerThread previousProducer = producer;
        ConsumerThread previousConsumer = consumer;
        wakeForTermination();
        // La actividad observa RESETTING mientras otro hilo espera la terminación.
        new Thread(() -> {
            try {
                previousProducer.join();
                previousConsumer.join();
            } catch (InterruptedException unexpected) {
                Thread.currentThread().interrupt();
                close();
                return;
            }
            synchronized (SimulationController.this) {
                if (phase == Phase.RESETTING) {
                    prepare(capacity);
                }
            }
        }, "FactorySync-Reinicio").start();
    }

    private void prepare(int capacity) {
        buffer = new BoundedBuffer(capacity);
        producer = new ProducerThread(this, buffer, () -> producerDelay);
        consumer = new ConsumerThread(this, buffer, () -> consumerDelay);
        generation++;
        phase = Phase.READY;
    }

    public synchronized SimulationSnapshot snapshot() {
        return new SimulationSnapshot(generation, phase, producerDelay, consumerDelay,
                buffer.snapshot(), producer.snapshot(), consumer.snapshot());
    }

    @Override
    public synchronized void close() {
        phase = Phase.CLOSED;
        wakeForTermination();
    }

    private void wakeForTermination() {
        producer.interrupt();
        consumer.interrupt();
        notifyAll();
    }
}
