package pe.edu.unap.factorysync;

import org.junit.Test;

import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import pe.edu.unap.factorysync.core.SimulationController;
import pe.edu.unap.factorysync.model.SimulationSnapshot;
import pe.edu.unap.factorysync.model.SimulationSnapshot.Phase;
import pe.edu.unap.factorysync.model.WorkerState;

import static org.junit.Assert.*;

public class SimulationControllerTest {
    @Test(timeout = 7500)
    public void pauseReleasesReservationsAndResumePreservesTheFifoSession() throws Exception {
        try (SimulationController controller = new SimulationController()) {
            assertTrue(controller.configure(1, 100, 400));
            controller.startOrResume();
            SimulationSnapshot full = await(controller, s -> s.producer().state()
                    == WorkerState.WAITING_FOR_SPACE && s.buffer().occupancy() == 1, 2000);
            controller.pause();
            SimulationSnapshot paused = await(controller, s -> s.phase() == Phase.PAUSED, 1000);
            assertEquals(0, paused.buffer().reservedEmpty());
            assertEquals(0, paused.buffer().reservedFull());
            assertEquals(1, paused.buffer().mutex());
            Thread.sleep(250);
            assertEquals(paused.buffer().events(), controller.snapshot().buffer().events());
            assertEquals(paused.producer().waitMillis(), controller.snapshot().producer().waitMillis());
            controller.startOrResume();
            SimulationSnapshot running = await(controller,
                    s -> s.buffer().removed() > paused.buffer().removed(), 1800);
            assertEquals(full.generation(), running.generation());
            long nextId = 1;
            for (var event : running.buffer().events()) {
                if (event.operation().name().equals("DEPOSIT")) {
                    assertEquals(nextId++, event.product().id());
                }
            }
        }
    }

    @Test(timeout = 10000)
    public void resetsRetireThePreviousWorkersAndClearTheGeneration() throws Exception {
        try (SimulationController controller = new SimulationController()) {
            controller.setDelays(100, 300);
            for (int attempt = 0; attempt < 8; attempt++) {
                long generation = controller.snapshot().generation();
                controller.startOrResume();
                await(controller, s -> s.buffer().deposited() >= 1, 1200);
                assertFalse(controller.configure(12, 100, 100));
                controller.reset();
                controller.reset();
                SimulationSnapshot idle = await(controller, s -> s.phase() == Phase.READY, 1000);
                assertTrue(idle.generation() > generation);
                assertTrue(idle.buffer().events().isEmpty());
                assertEquals(0, idle.buffer().occupancy());
                assertEquals(Thread.State.NEW, idle.producer().threadState());
                assertEquals(Thread.State.NEW, idle.consumer().threadState());
                assertNoLiveWorkers();
            }
        }
    }

    @Test(timeout = 5000)
    public void changesSpeedsAndClosesAConsumerBlockedOnEmpty() throws Exception {
        SimulationController controller = new SimulationController();
        try {
            controller.setDelays(3000, 100);
            controller.startOrResume();
            await(controller, s -> s.consumer().state() == WorkerState.WAITING_FOR_PRODUCT, 1000);
            controller.setDelays(100, 300);
            SimulationSnapshot current = controller.snapshot();
            assertEquals(100, current.producerDelay());
            assertEquals(300, current.consumerDelay());
            await(controller, s -> s.buffer().removed() >= 3, 4400);
        } finally {
            controller.close();
        }
        SimulationSnapshot stopped = await(controller, s ->
                s.producer().threadState() == Thread.State.TERMINATED
                && s.consumer().threadState() == Thread.State.TERMINATED, 1000);
        assertEquals(Phase.CLOSED, stopped.phase());
        assertNoLiveWorkers();
    }

    @Test(timeout = 25000)
    public void recordsTheThreeScenariosAtTheirSpecifiedDelays() throws Exception {
        try (SimulationController controller = new SimulationController()) {
            runScenario(controller, "Productor rápido", 600, 2000,
                    s -> s.buffer().occupancy() == 6
                            && s.producer().state() == WorkerState.WAITING_FOR_SPACE, 13500);
            runScenario(controller, "Consumidor rápido", 2000, 600,
                    s -> s.buffer().removed() >= 2 && s.buffer().occupancy() == 0
                            && s.consumer().state() == WorkerState.WAITING_FOR_PRODUCT, 5600);
            runScenario(controller, "Producción equilibrada", 1000, 1000,
                    s -> s.buffer().removed() >= 4 && s.buffer().occupancy() <= 2, 5500);
        }
    }

    private static void runScenario(SimulationController controller, String name, int producer,
                                    int consumer, Predicate<SimulationSnapshot> condition, long timeout)
            throws InterruptedException {
        assertTrue(controller.configure(6, producer, consumer));
        await(controller, s -> s.phase() == Phase.READY, 1000);
        controller.startOrResume();
        SimulationSnapshot observed = await(controller, condition, timeout);
        BoundedBufferTest.assertInvariants(observed.buffer());
        for (var event : observed.buffer().events()) {
            System.out.printf("OCUPACION,%s,%d,%d%n", name, event.elapsedMillis(), event.occupancy());
        }
        System.out.printf("ESCENARIO,%s,%d,%d,%d,%s,%s%n", name, observed.buffer().deposited(),
                observed.buffer().removed(), observed.buffer().occupancy(),
                observed.producer().state(), observed.consumer().state());
        controller.pause();
        await(controller, s -> s.phase() == Phase.PAUSED, 1000);
    }

    private static SimulationSnapshot await(SimulationController controller,
                                            Predicate<SimulationSnapshot> condition, long timeout)
            throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeout);
        SimulationSnapshot snapshot = controller.snapshot();
        while (!condition.test(snapshot) && System.nanoTime() < deadline) {
            Thread.sleep(5);
            snapshot = controller.snapshot();
        }
        assertTrue("No se alcanzó el estado esperado: " + snapshot, condition.test(snapshot));
        return snapshot;
    }

    private static void assertNoLiveWorkers() {
        assertFalse(Thread.getAllStackTraces().keySet().stream()
                .anyMatch(t -> t.isAlive() && (t.getName().equals("FactorySync-Productor")
                        || t.getName().equals("FactorySync-Consumidor"))));
    }
}
