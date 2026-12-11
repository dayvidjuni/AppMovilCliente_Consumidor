package pe.edu.unap.factorysync.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import pe.edu.unap.factorysync.model.Product;
import pe.edu.unap.factorysync.model.SimulationEvent;
import pe.edu.unap.factorysync.model.SimulationEvent.Operation;

public final class BoundedBuffer {
    private static final int EVENT_LIMIT = 120;
    private final int capacity;
    private final Semaphore mutex = new Semaphore(1);
    private final Semaphore empty;
    private final Semaphore full = new Semaphore(0);
    private final Object stateLock = new Object();
    private final ArrayDeque<Product> products = new ArrayDeque<>();
    private final ArrayDeque<SimulationEvent> events = new ArrayDeque<>();
    private final long startedAt = System.nanoTime();
    private long deposited;
    private long removed;

    public BoundedBuffer(int capacity) {
        if (capacity < 1 || capacity > 12) {
            throw new IllegalArgumentException("La capacidad debe estar entre 1 y 12");
        }
        this.capacity = capacity;
        empty = new Semaphore(capacity);
    }

    public void put(Product product) throws InterruptedException {
        put(product, null);
    }

    void put(Product product, WaitObserver observer) throws InterruptedException {
        transfer(Objects.requireNonNull(product), Operation.DEPOSIT, empty, full, observer);
    }

    public Product take() throws InterruptedException {
        return take(null);
    }

    Product take(WaitObserver observer) throws InterruptedException {
        return transfer(null, Operation.REMOVE, full, empty, observer);
    }

    private Product transfer(Product product, Operation operation, Semaphore source,
                             Semaphore destination, WaitObserver observer)
            throws InterruptedException {
        acquire(source, observer);
        boolean committed = false;
        try {
            // P(mutex) protege la cola FIFO y el orden global de las operaciones.
            mutex.acquire();
            synchronized (stateLock) {
                try {
                    if (operation == Operation.DEPOSIT) {
                        products.addLast(product);
                        deposited++;
                    } else {
                        product = products.removeFirst();
                        removed++;
                    }
                    committed = true;
                    record(operation, product);
                    return product;
                } finally {
                    // V(mutex) precede a V(full) o V(empty). La lectura conserva la misma ocupación.
                    mutex.release();
                    if (committed) {
                        destination.release();
                    }
                }
            }
        } finally {
            // P(empty/full) pudo completarse antes de una interrupción durante P(mutex).
            if (!committed) {
                source.release();
            }
        }
    }

    private static void acquire(Semaphore semaphore, WaitObserver observer)
            throws InterruptedException {
        // P(empty/full) reserva espacio o producto. La vía rápida evita contar espera sin bloqueo.
        if (observer == null) {
            semaphore.acquire();
        } else if (!semaphore.tryAcquire()) {
            observer.started();
            try {
                semaphore.acquire();
            } finally {
                observer.finished();
            }
        }
    }

    private void record(Operation operation, Product product) {
        long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
        if (events.size() == EVENT_LIMIT) {
            events.removeFirst();
        }
        events.addLast(new SimulationEvent(deposited + removed, elapsed, operation,
                product, products.size()));
    }

    public State snapshot() {
        // stateLock permite leer sin adquirir mutex y observar incluso un permiso de mutex tomado.
        synchronized (stateLock) {
            int freePermits = empty.availablePermits();
            int productPermits = full.availablePermits();
            return new State(capacity, deposited, removed, mutex.availablePermits(),
                    freePermits, productPermits, capacity - products.size() - freePermits,
                    products.size() - productPermits, copy(products), copy(events));
        }
    }

    private static <T> List<T> copy(ArrayDeque<T> values) {
        return Collections.unmodifiableList(new ArrayList<>(values));
    }

    interface WaitObserver {
        void started();
        void finished();
    }

    public record State(int capacity, long deposited, long removed, int mutex, int empty, int full,
                        int reservedEmpty, int reservedFull, List<Product> products,
                        List<SimulationEvent> events) {
        public int occupancy() {
            return products.size();
        }
    }
}
