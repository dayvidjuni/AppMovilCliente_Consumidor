package pe.edu.unap.factorysync;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.PixelCopy;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.RequiresApi;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

import pe.edu.unap.factorysync.model.SimulationSnapshot;
import pe.edu.unap.factorysync.model.SimulationSnapshot.Phase;
import pe.edu.unap.factorysync.model.WorkerState;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.isEnabled;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.CoreMatchers.not;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class FactorySyncInstrumentedTest {
    @Test
    public void controlsPauseResumeNavigateAndRestoreAfterRecreation() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.id.phase)).check(matches(withText(R.string.phase_ready)));
            onView(withId(R.id.simulation_toggle)).perform(click());
            SnapshotProbe probe = new SnapshotProbe(scenario);
            SimulationSnapshot running = probe.await(s -> s.buffer().deposited() > 0, 4500);
            onView(withId(R.id.simulation_toggle)).perform(click());
            SimulationSnapshot paused = probe.await(s -> s.phase() == Phase.PAUSED, 2000);
            onView(withId(R.id.simulation_toggle)).check(matches(withText(R.string.resume)));
            assertEquals(running.generation(), paused.generation());

            onView(withId(R.id.tab_analysis)).perform(click());
            onView(withId(R.id.analysis_semaphores)).check(matches(isDisplayed()));
            scenario.recreate();
            onView(withId(R.id.analysis_semaphores)).check(matches(isDisplayed()));
            assertEquals(paused.buffer().events(), probe.snapshot().buffer().events());

            onView(withId(R.id.tab_factory)).perform(click());
            onView(withId(R.id.simulation_toggle)).perform(click());
            probe.await(s -> s.buffer().deposited() > paused.buffer().deposited(), 3500);
            onView(withId(R.id.tab_scenarios)).perform(click());
            onView(withId(R.id.apply_capacity)).check(matches(not(isEnabled())));
            onView(withId(R.id.tab_factory)).perform(click());
            onView(withId(R.id.simulation_reset)).perform(click());
            SimulationSnapshot ready = probe.await(s -> s.phase() == Phase.READY, 2000);
            assertTrue(ready.buffer().events().isEmpty());
            assertEquals(0, ready.buffer().occupancy());
            assertTrue(ready.generation() > paused.generation());
        }
    }

    @Test
    public void backgroundingPausesAndRetainsTheSession() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.id.simulation_toggle)).perform(click());
            SnapshotProbe probe = new SnapshotProbe(scenario);
            probe.await(s -> s.phase() == Phase.RUNNING, 1500);
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED);
            SimulationSnapshot paused = probe.await(s -> s.phase() == Phase.PAUSED, 2500);
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED);
            assertEquals(paused.generation(), probe.snapshot().generation());
            onView(withId(R.id.simulation_toggle)).check(matches(withText(R.string.resume)));
        }
    }

    @Test
    public void capacityOneCanBeAppliedThroughTheSettingsScreen() {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.id.tab_scenarios)).perform(click());
            onView(withId(R.id.capacity_slider)).perform(
                    new androidx.test.espresso.action.GeneralClickAction(
                            androidx.test.espresso.action.Tap.SINGLE,
                            view -> {
                                int[] position = new int[2];
                                view.getLocationOnScreen(position);
                                return new float[]{position[0] + view.getPaddingLeft(),
                                        position[1] + view.getHeight() / 2f};
                            },
                            androidx.test.espresso.action.Press.FINGER, 0, 0));
            onView(withId(R.id.apply_capacity)).perform(scrollTo(), click());
            onView(withId(R.id.tab_factory)).perform(click());
            onView(withId(R.id.occupancy_count)).check(matches(withText("0 / 1")));
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 26)
    public void scenariosProduceTheTenPhysicalDeviceScreenshots() throws Exception {
        try (ActivityScenario<MainActivity> scenario = ActivityScenario.launch(MainActivity.class)) {
            SnapshotProbe probe = new SnapshotProbe(scenario);
            capture(scenario, "01_pantalla_principal");
            onView(withId(R.id.tab_scenarios)).perform(click());
            onView(withId(R.id.run_balanced)).perform(scrollTo());
            capture(scenario, "10_escenarios");
            runPreset(R.id.run_producer);
            probe.awaitRendered(s -> s.buffer().deposited() >= 1, 5000);
            capture(scenario, "02_produccion");
            probe.awaitRendered(s -> s.buffer().occupancy() >= 2 && s.buffer().occupancy() < 6, 6500);
            // Permite que la caja visible en tránsito alcance su posición antes de copiar la ventana.
            SystemClock.sleep(420);
            probe.awaitRendered(s -> s.buffer().occupancy() >= 2 && s.buffer().occupancy() < 6, 1200);
            capture(scenario, "03_almacen_parcial");
            probe.awaitRendered(s -> s.buffer().occupancy() == 6
                    && s.producer().state() == WorkerState.WAITING_FOR_SPACE, 14500);
            onView(withId(R.id.occupancy_count)).check(matches(withText("6 / 6")));
            capture(scenario, "04_almacen_lleno");
            onView(withId(R.id.simulation_toggle)).perform(click());
            probe.await(s -> s.phase() == Phase.PAUSED, 2000);
            onView(withId(R.id.tab_analysis)).perform(click());
            focusPanel(scenario, R.id.analysis_semaphores);
            capture(scenario, "07_semaforos");
            focusPanel(scenario, R.id.analysis_chart);
            capture(scenario, "08_grafico_ocupacion");
            focusPanel(scenario, R.id.analysis_history);
            capture(scenario, "09_historial_eventos");

            onView(withId(R.id.tab_scenarios)).perform(click());
            runPreset(R.id.run_consumer);
            probe.awaitRendered(s -> s.buffer().removed() >= 2 && s.buffer().occupancy() == 0
                    && s.consumer().state() == WorkerState.WAITING_FOR_PRODUCT, 7200);
            onView(withId(R.id.occupancy_count)).check(matches(withText("0 / 6")));
            capture(scenario, "05_almacen_vacio");
            onView(withId(R.id.simulation_toggle)).perform(click());
            probe.await(s -> s.phase() == Phase.PAUSED, 2000);

            onView(withId(R.id.tab_scenarios)).perform(click());
            runPreset(R.id.run_balanced);
            probe.awaitRendered(s -> s.buffer().deposited() >= 4 && s.buffer().removed() >= 3
                    && s.buffer().occupancy() <= 2, 6900);
            capture(scenario, "06_produccion_equilibrada");
        }
    }

    private static void runPreset(int button) {
        onView(withId(button)).perform(scrollTo(), click());
        onView(withId(R.id.phase)).check(matches(isDisplayed()));
    }

    private static void focusPanel(ActivityScenario<MainActivity> scenario, int id) {
        scenario.onActivity(activity -> {
            View target = activity.findViewById(id);
            ScrollView page = (ScrollView) target.getParent().getParent();
            page.scrollTo(0, target.getTop());
        });
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
    }

    @RequiresApi(26)
    private static void capture(ActivityScenario<MainActivity> scenario, String name)
            throws IOException, InterruptedException {
        // Copia únicamente la ventana real de FactorySync, dentro de los insets del sistema.
        CountDownLatch rendered = new CountDownLatch(1);
        scenario.onActivity(activity -> {
            View root = activity.findViewById(R.id.main);
            root.postOnAnimation(() -> root.postOnAnimation(rendered::countDown));
        });
        assertTrue("La ventana no produjo el siguiente fotograma", rendered.await(3, TimeUnit.SECONDS));
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        AtomicInteger status = new AtomicInteger(-1);
        CountDownLatch completed = new CountDownLatch(1);
        AtomicReference<Bitmap> bitmap = new AtomicReference<>();
        scenario.onActivity(activity -> {
            View content = activity.findViewById(R.id.main);
            assertTrue("FactorySync debe estar al frente", content.hasWindowFocus());
            int[] origin = new int[2];
            content.getLocationInWindow(origin);
            Rect region = new Rect(origin[0] + content.getPaddingLeft(),
                    origin[1] + content.getPaddingTop(),
                    origin[0] + content.getWidth() - content.getPaddingRight(),
                    origin[1] + content.getHeight() - content.getPaddingBottom());
            bitmap.set(Bitmap.createBitmap(region.width(), region.height(), Bitmap.Config.ARGB_8888));
            PixelCopy.request(activity.getWindow(), region, bitmap.get(), result -> {
                status.set(result);
                completed.countDown();
            }, new Handler(Looper.getMainLooper()));
        });
        assertTrue("PixelCopy no respondió", completed.await(4, TimeUnit.SECONDS));
        assertEquals("La ventana no pudo copiarse", PixelCopy.SUCCESS, status.get());
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File directory = new File(app.getCacheDir(), "factorysync-capturas");
        assertTrue(directory.isDirectory() || directory.mkdirs());
        try (FileOutputStream file = new FileOutputStream(new File(directory, name + ".png"))) {
            assertTrue(bitmap.get().compress(Bitmap.CompressFormat.PNG, 100, file));
        } finally {
            bitmap.get().recycle();
        }
        System.out.printf(Locale.ROOT, "CAPTURA %s.png%n", name);
    }

    private record SnapshotProbe(ActivityScenario<MainActivity> activity) {
        SimulationSnapshot snapshot() {
            AtomicReference<SimulationSnapshot> result = new AtomicReference<>();
            activity.onActivity(current -> result.set(current.currentSnapshot()));
            return result.get();
        }

        SimulationSnapshot await(Predicate<SimulationSnapshot> condition, long limitMillis) {
            long deadline = SystemClock.uptimeMillis() + limitMillis;
            SimulationSnapshot state = snapshot();
            while (!condition.test(state) && SystemClock.uptimeMillis() < deadline) {
                SystemClock.sleep(30);
                state = snapshot();
            }
            assertTrue("Estado esperado no observado: " + state, condition.test(state));
            return state;
        }

        void awaitRendered(Predicate<SimulationSnapshot> condition, long limitMillis) {
            long deadline = SystemClock.uptimeMillis() + limitMillis;
            AtomicReference<SimulationSnapshot> observed = new AtomicReference<>();
            while (SystemClock.uptimeMillis() < deadline) {
                activity.onActivity(screen -> {
                    SimulationSnapshot state = screen.currentSnapshot();
                    if (condition.test(state) && matchesUi(screen, state)) {
                        observed.set(state);
                    }
                });
                if (observed.get() != null) {
                    return;
                }
                SystemClock.sleep(30);
            }
            fail("El estado requerido no llegó a la interfaz: " + snapshot());
        }

        private static boolean matchesUi(MainActivity screen, SimulationSnapshot state) {
            var buffer = state.buffer();
            boolean counts = textMatches(screen, R.id.deposited_count,
                    screen.getString(R.string.counter_value, buffer.deposited()))
                    && textMatches(screen, R.id.removed_count,
                    screen.getString(R.string.counter_value, buffer.removed()))
                    && textMatches(screen, R.id.occupancy_count,
                    screen.getString(R.string.occupancy_value, buffer.occupancy(), buffer.capacity()));
            if (state.producer().state() == WorkerState.WAITING_FOR_SPACE) {
                counts &= textMatches(screen, R.id.producer_status, screen.getString(R.string.worker_status,
                        screen.getString(R.string.producer), screen.getString(R.string.worker_wait_space)));
            }
            if (state.consumer().state() == WorkerState.WAITING_FOR_PRODUCT) {
                counts &= textMatches(screen, R.id.consumer_status, screen.getString(R.string.worker_status,
                        screen.getString(R.string.consumer), screen.getString(R.string.worker_wait_product)));
            }
            return counts;
        }

        private static boolean textMatches(MainActivity screen, int id, String expected) {
            TextView view = screen.findViewById(id);
            return expected.contentEquals(view.getText());
        }
    }
}
