package pe.edu.unap.factorysync;

import org.junit.Test;

import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import pe.edu.unap.factorysync.core.BoundedBuffer;
import pe.edu.unap.factorysync.model.Product;

import static org.junit.Assert.*;

public class BoundedBufferTest {
    @Test(timeout = 3000)
    public void initialAndFullStatesAtRequiredCapacities() throws Exception {
        for (int capacity : new int[]{1, 6, 12}) {
            BoundedBuffer buffer = new BoundedBuffer(capacity);
            assertStable(buffer, 0, 0);
            for (int id = 1; id <= capacity; id++) {
                buffer.put(new Product(id));
            }
            assertStable(buffer, capacity, 0);
            for (int id = 1; id <= capacity; id++) {
                assertEquals(id, buffer.take().id());
            }
            assertStable(buffer, capacity, capacity);
        }
    }

    @Test(timeout = 3000)
    public void fullQueueBlocksProducerUntilTheConsumerFreesASlot() throws Exception {
        BoundedBuffer buffer = new BoundedBuffer(1);
        buffer.put(new Product(1));
        FutureTask<Void> second = new FutureTask<>(() -> {
            buffer.put(new Product(2));
            return null;
        });
        Thread producer = start(second);
        try {
            awaitBlocked(producer);
            assertFalse(second.isDone());
            assertEquals(1, buffer.take().id());
            second.get(1, TimeUnit.SECONDS);
            assertEquals(2, buffer.take().id());
            assertStable(buffer, 2, 2);
        } finally {
            producer.interrupt();
        }
    }

    @Test(timeout = 3000)
    public void emptyQueueBlocksConsumerUntilTheProducerDeposits() throws Exception {
        BoundedBuffer buffer = new BoundedBuffer(6);
        FutureTask<Product> first = new FutureTask<>(buffer::take);
        Thread consumer = start(first);
        try {
            awaitBlocked(consumer);
            assertFalse(first.isDone());
            buffer.put(new Product(1));
            assertEquals(1, first.get(1, TimeUnit.SECONDS).id());
            assertStable(buffer, 1, 1);
        } finally {
            consumer.interrupt();
        }
    }

    @Test(timeout = 3000)
    public void interruptingWorkersBeforeAReservationKeepsPermits() throws Exception {
        BoundedBuffer empty = new BoundedBuffer(1);
        assertCancelled(() -> empty.take(), null);
        assertStable(empty, 0, 0);
        BoundedBuffer full = new BoundedBuffer(1);
        full.put(new Product(1));
        assertCancelled(() -> full.put(new Product(2)), null);
        assertStable(full, 1, 0);
    }

    @Test(timeout = 3000)
    public void interruptionsReturnBothKindsOfReservedPermits() throws Exception {
        BoundedBuffer buffer = new BoundedBuffer(6);
        buffer.put(new Product(1));
        // Se controla el mutex interno solo para reproducir la interrupción exacta entre las dos P.
        Field field = BoundedBuffer.class.getDeclaredField("mutex");
        field.setAccessible(true);
        Semaphore mutex = (Semaphore) field.get(buffer);
        mutex.acquire();
        try {
            assertCancelled(() -> buffer.put(new Product(2)), () -> {
                BoundedBuffer.State state = buffer.snapshot();
                assertEquals(1, state.reservedEmpty());
                assertEquals(0, state.mutex());
                assertEquals(1, state.occupancy());
                assertEquals(1, state.deposited());
            });
            assertCancelled(() -> buffer.take(), () -> {
                BoundedBuffer.State state = buffer.snapshot();
                assertEquals(1, state.reservedFull());
                assertEquals(1, state.occupancy());
                assertEquals(0, state.removed());
            });
        } finally {
            mutex.release();
        }
        assertStable(buffer, 1, 0);
        assertEquals(1, buffer.take().id());
        assertStable(buffer, 1, 1);
    }

    @Test(timeout = 30000)
    public void stressFifoAndAccountingAcross45000Products() throws Exception {
        final int count = 15000;
        for (int capacity : new int[]{1, 6, 12}) {
            BoundedBuffer buffer = new BoundedBuffer(capacity);
            CountDownLatch startSignal = new CountDownLatch(1);
            FutureTask<Void> deposits = new FutureTask<>(() -> {
                startSignal.await();
                for (int id = 1; id <= count; id++) {
                    buffer.put(new Product(id));
                    if (id % 211 == 0) {
                        assertInvariants(buffer.snapshot());
                    }
                }
                return null;
            });
            FutureTask<Void> removals = new FutureTask<>(() -> {
                startSignal.await();
                for (int id = 1; id <= count; id++) {
                    assertEquals(id, buffer.take().id());
                    if (id % 233 == 0) {
                        assertInvariants(buffer.snapshot());
                    }
                }
                return null;
            });
            Thread producer = start(deposits);
            Thread consumer = start(removals);
            long startNanos = System.nanoTime();
            try {
                startSignal.countDown();
                deposits.get(8, TimeUnit.SECONDS);
                removals.get(8, TimeUnit.SECONDS);
                assertStable(buffer, count, count);
                BoundedBuffer.State completed = buffer.snapshot();
                assertEquals(120, completed.events().size());
                long sequence = 2L * count - completed.events().size();
                for (var event : completed.events()) {
                    assertEquals(++sequence, event.sequence());
                }
                long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
                System.out.printf("ESTRES,%d,%d,%d,%d%n", capacity, count, 2 * count, elapsed);
            } finally {
                producer.interrupt();
                consumer.interrupt();
            }
        }
    }

    static void assertInvariants(BoundedBuffer.State state) {
        assertTrue(state.occupancy() >= 0 && state.occupancy() <= state.capacity());
        assertEquals(state.deposited() - state.removed(), state.occupancy());
        assertTrue(state.reservedEmpty() >= 0);
        assertTrue(state.reservedFull() >= 0);
        assertEquals(state.capacity(), state.empty() + state.full()
                + state.reservedEmpty() + state.reservedFull());
    }

    static void assertStable(BoundedBuffer buffer, long deposited, long removed) {
        BoundedBuffer.State state = buffer.snapshot();
        assertInvariants(state);
        assertEquals(deposited, state.deposited());
        assertEquals(removed, state.removed());
        assertEquals(state.capacity() - state.occupancy(), state.empty());
        assertEquals(state.occupancy(), state.full());
        assertEquals(1, state.mutex());
    }

    private static void assertCancelled(Interruptible operation, Runnable whileBlocked)
            throws Exception {
        FutureTask<Boolean> task = new FutureTask<>(() -> {
            try {
                operation.run();
                return false;
            } catch (InterruptedException expected) {
                return true;
            }
        });
        Thread worker = start(task);
        try {
            awaitBlocked(worker);
            if (whileBlocked != null) {
                whileBlocked.run();
            }
            worker.interrupt();
            assertTrue(task.get(1, TimeUnit.SECONDS));
        } finally {
            worker.interrupt();
        }
    }

    private static void awaitBlocked(Thread thread) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
        while (thread.getState() != Thread.State.WAITING && System.nanoTime() < deadline) {
            Thread.sleep(1);
        }
        assertEquals(Thread.State.WAITING, thread.getState());
    }

    private static Thread start(Runnable task) {
        Thread thread = new Thread(task);
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    private interface Interruptible {
        void run() throws InterruptedException;
    }
}
