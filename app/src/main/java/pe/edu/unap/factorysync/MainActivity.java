package pe.edu.unap.factorysync;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import java.util.List;

import pe.edu.unap.factorysync.core.SimulationController;
import pe.edu.unap.factorysync.model.SimulationEvent;
import pe.edu.unap.factorysync.model.SimulationSnapshot;
import pe.edu.unap.factorysync.model.SimulationSnapshot.Phase;
import pe.edu.unap.factorysync.model.WorkerState;
import pe.edu.unap.factorysync.ui.FactoryView;
import pe.edu.unap.factorysync.ui.OccupancyChartView;
import pe.edu.unap.factorysync.ui.Palette;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

public final class MainActivity extends AppCompatActivity {
    private static final int FACTORY = 0;
    private static final int ANALYSIS = 1;
    private static final int SCENARIOS = 2;
    private static final int REFRESH_MS = 90;
    private static final int[] TAB_LABELS = {
            R.string.tab_factory, R.string.tab_analysis, R.string.tab_scenarios
    };
    private static final int[] TAB_ICONS = {
            R.drawable.ic_tab_factory, R.drawable.ic_tab_analysis, R.drawable.ic_tab_scenarios
    };
    private static final int[] TAB_IDS = {R.id.tab_factory, R.id.tab_analysis, R.id.tab_scenarios};
    private final ScrollView[] pages = new ScrollView[3];
    private final Button[] tabs = new Button[3];
    private final Button[] scenarioActions = new Button[3];
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            render();
            ui.postDelayed(this, REFRESH_MS);
        }
    };
    private SimulationController controller;
    private Palette palette;
    private Typeface headingFace, bodyFace, actionFace, technicalFace;
    private int tab;
    private boolean autoStartScenario;
    private long displayedGeneration = -1;
    private long historySequence = -1;
    private TextView phaseText, deposited, removed, occupied, percent, producerStatus, consumerStatus;
    private TextView mutex, empty, full, reservations, producerThread, consumerThread;
    private TextView producerTime, consumerTime, capacityValue, scenarioHint;
    private Button toggle, restart, applyCapacity;
    private SeekBar producerSeek, consumerSeek, capacitySeek;
    private LinearLayout historyRows;
    private FactoryView factory;
    private OccupancyChartView chart;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        palette = new Palette(this);
        headingFace = ResourcesCompat.getFont(this, R.font.space_grotesk_semibold);
        bodyFace = ResourcesCompat.getFont(this, R.font.inter_regular);
        actionFace = ResourcesCompat.getFont(this, R.font.inter_semibold);
        technicalFace = ResourcesCompat.getFont(this, R.font.jetbrains_mono_regular);
        EdgeToEdge.enable(this, SystemBarStyle.light(palette.background, palette.graphite),
                SystemBarStyle.light(palette.background, palette.graphite));
        setContentView(R.layout.activity_main);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        controller = new ViewModelProvider(this).get(SimulationModel.class).controller;
        phaseText = findViewById(R.id.phase);
        phaseText.setTypeface(actionFace);
        stylePhase(false);
        phaseText.setPadding(dp(8), dp(5), dp(8), dp(5));

        FrameLayout host = findViewById(R.id.tab_host);
        LinearLayout nav = findViewById(R.id.tabs);
        for (int index = 0; index < pages.length; index++) {
            pages[index] = new ScrollView(this);
            pages[index].setFillViewport(true);
            host.addView(pages[index], new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));

            final int destination = index;
            Button entry = button(TAB_LABELS[index], false, () -> show(destination));
            entry.setId(TAB_IDS[index]);
            entry.setStateListAnimator(null);
            entry.setTextSize(12);
            entry.setPadding(dp(3), dp(5), dp(3), dp(5));
            entry.setCompoundDrawablePadding(dp(3));
            LinearLayout.LayoutParams navParams = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
            navParams.setMarginStart(dp(3));
            navParams.setMarginEnd(dp(3));
            nav.addView(entry, navParams);
            tabs[index] = entry;
        }

        buildFactory(pageContent(FACTORY));
        buildAnalysis(pageContent(ANALYSIS));
        buildScenarios(pageContent(SCENARIOS));
        show(state == null ? FACTORY : state.getInt("tab"));
    }

    @Override
    protected void onResume() {
        super.onResume();
        ui.post(refresh);
    }

    @Override
    protected void onPause() {
        autoStartScenario = false;
        controller.pause();
        ui.removeCallbacks(refresh);
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putInt("tab", tab);
        super.onSaveInstanceState(state);
    }

    SimulationSnapshot currentSnapshot() {
        return controller.snapshot();
    }

    private void show(int destination) {
        tab = destination;
        for (int index = 0; index < pages.length; index++) {
            boolean active = index == destination;
            pages[index].setVisibility(active ? View.VISIBLE : View.GONE);
            tabs[index].setSelected(active);
            int tint = active ? palette.terracotta : palette.muted;
            tabs[index].setTextColor(tint);
            tabs[index].setBackground(withRipple(surface(active ? palette.orangeSurface : palette.surface, 12, 0)));
            Drawable icon = AppCompatResources.getDrawable(this, TAB_ICONS[index]).mutate();
            icon.setTint(tint);
            tabs[index].setCompoundDrawablesRelativeWithIntrinsicBounds(null, icon, null, null);
        }
        render();
    }

    private void buildFactory(LinearLayout page) {
        heading(page, R.string.line_title);
        factory = new FactoryView(this);
        page.addView(factory, new LinearLayout.LayoutParams(MATCH_PARENT, dp(222)));

        LinearLayout statusRow = row(page);
        producerStatus = workerLabel(statusRow);
        producerStatus.setId(R.id.producer_status);
        consumerStatus = workerLabel(statusRow);
        consumerStatus.setId(R.id.consumer_status);

        LinearLayout counts = row(page);
        deposited = metric(counts, R.string.deposited, palette.terracotta);
        deposited.setId(R.id.deposited_count);
        removed = metric(counts, R.string.removed, palette.graphite);
        removed.setId(R.id.removed_count);
        occupied = metric(counts, R.string.stored, palette.terracotta);
        occupied.setId(R.id.occupancy_count);
        percent = text(12, palette.muted);
        percent.setGravity(Gravity.END);
        append(page, percent, 6);

        LinearLayout controls = row(page);
        toggle = button(R.string.start, true, () -> {
            if (currentSnapshot().phase() == Phase.RUNNING) {
                controller.pause();
            } else {
                controller.startOrResume();
            }
            render();
        });
        toggle.setId(R.id.simulation_toggle);
        restart = button(R.string.reset, false, () -> {
            controller.reset();
            render();
        });
        restart.setId(R.id.simulation_reset);
        addWeighted(controls, toggle);
        addWeighted(controls, restart);

        LinearLayout pace = panel(page, View.NO_ID);
        heading(pace, R.string.pace);
        producerTime = text(14, palette.terracotta);
        consumerTime = text(14, palette.graphite);
        append(pace, producerTime, 5);
        producerSeek = seek(pace, R.id.producer_pace, R.string.producer, 29, palette.terracotta);
        append(pace, consumerTime, 5);
        consumerSeek = seek(pace, R.id.consumer_pace, R.string.consumer, 29, palette.graphite);
        listen(producerSeek, () -> changeSpeeds());
        listen(consumerSeek, () -> changeSpeeds());
    }

    private void buildAnalysis(LinearLayout page) {
        LinearLayout permits = panel(page, R.id.analysis_semaphores);
        heading(permits, R.string.semaphores);
        LinearLayout gauges = row(permits);
        mutex = metric(gauges, R.string.mutex, palette.graphite);
        mutex.setTypeface(technicalFace);
        empty = metric(gauges, R.string.empty, palette.terracotta);
        empty.setTypeface(technicalFace);
        full = metric(gauges, R.string.full, palette.warningInk);
        full.setTypeface(technicalFace);
        reservations = text(12, palette.ink);
        reservations.setTypeface(technicalFace);
        append(permits, reservations, 10);
        append(permits, label(R.string.semaphore_help, 12, palette.muted), 6);

        LinearLayout graph = panel(page, R.id.analysis_chart);
        heading(graph, R.string.chart);
        chart = new OccupancyChartView(this);
        graph.addView(chart, new LinearLayout.LayoutParams(MATCH_PARENT, dp(172)));
        append(graph, label(R.string.chart_help, 12, palette.muted), 2);

        LinearLayout threads = panel(page, View.NO_ID);
        heading(threads, R.string.workers);
        append(threads, label(R.string.producer, 13, palette.terracotta), 8);
        producerThread = text(12, palette.ink);
        producerThread.setTypeface(technicalFace);
        append(threads, producerThread, 4);
        append(threads, label(R.string.consumer, 13, palette.graphite), 10);
        consumerThread = text(12, palette.ink);
        consumerThread.setTypeface(technicalFace);
        append(threads, consumerThread, 4);

        LinearLayout history = panel(page, R.id.analysis_history);
        heading(history, R.string.history);
        historyRows = column();
        append(history, historyRows, 6);
    }

    private void buildScenarios(LinearLayout page) {
        LinearLayout capacityPanel = panel(page, View.NO_ID);
        heading(capacityPanel, R.string.capacity);
        capacityValue = text(17, palette.terracotta);
        append(capacityPanel, capacityValue, 5);
        capacitySeek = seek(capacityPanel, R.id.capacity_slider, R.string.capacity, 11, palette.terracotta);
        listen(capacitySeek, this::showCapacity);
        applyCapacity = button(R.string.capacity_apply, false, () -> {
            SimulationSnapshot state = currentSnapshot();
            controller.configure(capacitySeek.getProgress() + 1, state.producerDelay(),
                    state.consumerDelay());
            render();
        });
        applyCapacity.setId(R.id.apply_capacity);
        append(capacityPanel, applyCapacity, 3);
        append(capacityPanel, label(R.string.capacity_hint, 12, palette.muted), 6);

        scenarioHint = label(R.string.scenario_hint, 13, palette.warningInk);
        append(page, scenarioHint, 11);
        addScenario(page, 0, R.string.scenario_producer, R.string.scenario_producer_body,
                R.id.run_producer, 600, 2000, palette.terracotta);
        addScenario(page, 1, R.string.scenario_consumer, R.string.scenario_consumer_body,
                R.id.run_consumer, 2000, 600, palette.graphite);
        addScenario(page, 2, R.string.scenario_balanced, R.string.scenario_balanced_body,
                R.id.run_balanced, 1000, 1000, palette.terracotta);
    }

    private void addScenario(LinearLayout page, int index, @StringRes int title, @StringRes int body,
                             int id, int producer, int consumer, int color) {
        LinearLayout card = panel(page, View.NO_ID);
        TextView name = label(title, 18, color);
        name.setTypeface(headingFace);
        append(card, name, 0);
        append(card, textWithValue(getString(R.string.scenario_rates, producer, consumer), 13, palette.ink), 6);
        append(card, label(body, 13, palette.muted), 6);
        Button run = button(R.string.run_scenario, false, () -> {
            if (controller.configure(6, producer, consumer)) {
                autoStartScenario = true;
                show(FACTORY);
            }
        });
        run.setId(id);
        run.setContentDescription(getString(R.string.run_named_scenario, getString(title)));
        append(card, run, 9);
        scenarioActions[index] = run;
    }

    private void render() {
        SimulationSnapshot state = currentSnapshot();
        if (autoStartScenario && state.phase() == Phase.READY) {
            autoStartScenario = false;
            controller.startOrResume();
            state = currentSnapshot();
        }
        if (displayedGeneration != state.generation()) {
            displayedGeneration = state.generation();
            historySequence = -1;
            capacitySeek.setProgress(state.buffer().capacity() - 1);
            showCapacity();
        }
        int phaseLabel = switch (state.phase()) {
            case READY -> R.string.phase_ready;
            case RUNNING -> R.string.phase_running;
            case PAUSING -> R.string.phase_pausing;
            case PAUSED -> R.string.phase_paused;
            case RESETTING -> R.string.phase_resetting;
            case CLOSED -> R.string.phase_closed;
        };
        if (!phaseText.getText().toString().contentEquals(getText(phaseLabel))) {
            phaseText.setText(phaseLabel);
            stylePhase(state.phase() == Phase.RUNNING);
        }
        renderFactory(state);
        renderScenarios(state);
        if (tab == ANALYSIS) {
            renderAnalysis(state);
        }
    }

    private void renderFactory(SimulationSnapshot state) {
        var buffer = state.buffer();
        factory.render(state, tab == FACTORY && state.phase() == Phase.RUNNING);
        set(deposited, getString(R.string.counter_value, buffer.deposited()));
        set(removed, getString(R.string.counter_value, buffer.removed()));
        set(occupied, getString(R.string.occupancy_value, buffer.occupancy(), buffer.capacity()));
        set(percent, getString(R.string.percent_value, Math.round(100f * buffer.occupancy()
                / buffer.capacity())));
        showWorker(producerStatus, R.string.producer, state.producer().state(), palette.terracotta);
        showWorker(consumerStatus, R.string.consumer, state.consumer().state(), palette.graphite);

        Phase phase = state.phase();
        int action = phase == Phase.RUNNING ? R.string.pause
                : phase == Phase.PAUSED ? R.string.resume : R.string.start;
        set(toggle, getString(action));
        toggle.setEnabled(phase == Phase.RUNNING || phase == Phase.PAUSED || phase == Phase.READY);
        restart.setEnabled(phase == Phase.RUNNING || phase == Phase.PAUSED);
        if (!producerSeek.isPressed()) {
            producerSeek.setProgress((state.producerDelay() - 100) / 100);
        }
        if (!consumerSeek.isPressed()) {
            consumerSeek.setProgress((state.consumerDelay() - 100) / 100);
        }
        set(producerTime, getString(R.string.time_value, getString(R.string.producer), state.producerDelay()));
        set(consumerTime, getString(R.string.time_value, getString(R.string.consumer), state.consumerDelay()));
    }

    private void renderAnalysis(SimulationSnapshot state) {
        var buffer = state.buffer();
        set(mutex, getString(R.string.counter_value, buffer.mutex()));
        set(empty, getString(R.string.counter_value, buffer.empty()));
        set(full, getString(R.string.counter_value, buffer.full()));
        set(reservations, getString(R.string.reservations, buffer.reservedEmpty(), buffer.reservedFull()));
        showThread(producerThread, state.producer());
        showThread(consumerThread, state.consumer());

        List<SimulationEvent> events = buffer.events();
        long last = events.isEmpty() ? 0 : events.get(events.size() - 1).sequence();
        if (last == historySequence) {
            return;
        }
        historySequence = last;
        chart.render(buffer);
        historyRows.removeAllViews();
        if (events.isEmpty()) {
            append(historyRows, label(R.string.history_empty, 13, palette.muted), 2);
        }
        for (int i = events.size() - 1; i >= Math.max(0, events.size() - 12); i--) {
            SimulationEvent event = events.get(i);
            boolean isDeposit = event.operation() == SimulationEvent.Operation.DEPOSIT;
            int name = isDeposit ? R.string.event_deposit : R.string.event_remove;
            String description = getString(R.string.event_format, event.sequence(),
                    event.elapsedMillis() / 1000d, getString(name), event.product().id(),
                    event.occupancy(), buffer.capacity());
            TextView item = textWithValue(description, 12, palette.ink);
            item.setTypeface(technicalFace);
            item.setBackground(surface(palette.background, 9, palette.outline));
            item.setPadding(dp(10), dp(8), dp(10), dp(8));
            append(historyRows, item, 6);
        }
    }

    private void renderScenarios(SimulationSnapshot state) {
        boolean editable = state.phase() == Phase.READY || state.phase() == Phase.PAUSED;
        scenarioHint.setVisibility(editable ? View.GONE : View.VISIBLE);
        capacitySeek.setEnabled(editable);
        applyCapacity.setEnabled(editable);
        for (Button run : scenarioActions) {
            run.setEnabled(editable);
        }
    }

    private void showThread(TextView target, SimulationSnapshot.Worker worker) {
        set(target, getString(R.string.thread_state, worker.threadState().name(),
                getString(workerLabel(worker.state())), worker.waitMillis() / 1000d));
    }

    private void showWorker(TextView target, @StringRes int name, WorkerState state, int tint) {
        String description = getString(R.string.worker_status, getString(name),
                getString(workerLabel(state)));
        if (!description.contentEquals(target.getText())) {
            boolean waiting = state == WorkerState.WAITING_FOR_PRODUCT
                    || state == WorkerState.WAITING_FOR_SPACE;
            target.setTextColor(waiting ? palette.warningInk : tint);
            target.setBackground(surface(waiting ? palette.warningSurface : palette.surface, 10,
                    palette.outline));
            target.setText(description);
        }
    }

    @StringRes
    private int workerLabel(WorkerState state) {
        return switch (state) {
            case READY -> R.string.worker_ready;
            case PRODUCING -> R.string.worker_producing;
            case PROCESSING -> R.string.worker_processing;
            case WAITING_FOR_SPACE -> R.string.worker_wait_space;
            case WAITING_FOR_PRODUCT -> R.string.worker_wait_product;
            case PAUSED -> R.string.worker_paused;
            case FINISHED -> R.string.worker_finished;
        };
    }

    private void changeSpeeds() {
        controller.setDelays(100 + 100 * producerSeek.getProgress(), 100 + 100 * consumerSeek.getProgress());
        render();
    }

    private void showCapacity() {
        int slots = capacitySeek.getProgress() + 1;
        set(capacityValue, getResources().getQuantityString(R.plurals.capacity_value, slots, slots));
    }

    private void stylePhase(boolean running) {
        phaseText.setBackground(surface(running ? palette.orangeSurface : palette.softSurface, 12, 0));
        phaseText.setTextColor(running ? palette.terracotta : palette.graphite);
    }

    private LinearLayout pageContent(int destination) {
        LinearLayout body = column();
        body.setPadding(dp(16), dp(4), dp(16), dp(18));
        pages[destination].addView(body, new ScrollView.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        return body;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout row = new LinearLayout(this);
        row.setBaselineAligned(false);
        append(parent, row, 8);
        return row;
    }

    private LinearLayout panel(LinearLayout parent, int id) {
        LinearLayout block = column();
        block.setId(id);
        block.setBackground(surface(palette.surface, 15, palette.outline));
        block.setElevation(dp(1));
        block.setPadding(dp(12), dp(11), dp(12), dp(11));
        append(parent, block, 10);
        return block;
    }

    private void heading(LinearLayout parent, @StringRes int label) {
        TextView title = label(label, 17, palette.ink);
        title.setTypeface(headingFace);
        ViewCompat.setAccessibilityHeading(title, true);
        append(parent, title, 4);
    }

    private TextView workerLabel(LinearLayout row) {
        TextView state = text(13, palette.muted);
        state.setGravity(Gravity.CENTER);
        state.setMinHeight(dp(42));
        state.setPadding(dp(5), dp(5), dp(5), dp(5));
        state.setBackground(surface(palette.surface, 10, palette.outline));
        addWeighted(row, state);
        return state;
    }

    private TextView metric(LinearLayout row, @StringRes int title, int tint) {
        LinearLayout tile = column();
        tile.setBackground(surface(palette.surface, 10, palette.outline));
        tile.setPadding(dp(6), dp(8), dp(6), dp(8));
        TextView value = text(22, tint);
        value.setTypeface(headingFace);
        value.setGravity(Gravity.CENTER);
        append(tile, value, 0);
        TextView description = label(title, 12, palette.muted);
        description.setGravity(Gravity.CENTER);
        append(tile, description, 0);
        addWeighted(row, tile);
        return value;
    }

    private void addWeighted(LinearLayout row, View child) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
        if (row.getChildCount() > 0) {
            params.setMarginStart(dp(6));
        }
        row.addView(child, params);
    }

    private void append(LinearLayout parent, View child, int margin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        params.topMargin = dp(margin);
        parent.addView(child, params);
    }

    private Button button(@StringRes int title, boolean primary, Runnable action) {
        Button button = new Button(this);
        button.setText(title);
        button.setAllCaps(false);
        button.setTypeface(actionFace);
        button.setTextSize(14);
        button.setMinHeight(dp(48));
        button.setPadding(dp(8), dp(8), dp(8), dp(8));
        StateListDrawable background = new StateListDrawable();
        background.addState(new int[]{-android.R.attr.state_enabled},
                surface(palette.softSurface, 11, palette.outline));
        background.addState(new int[0], surface(primary ? palette.orange : palette.surface,
                11, primary ? 0 : palette.outline));
        button.setBackground(withRipple(background));
        button.setTextColor(new ColorStateList(new int[][]{
                new int[]{-android.R.attr.state_enabled}, new int[0]
        }, new int[]{palette.muted, palette.ink}));
        button.setOnClickListener(view -> action.run());
        return button;
    }

    private SeekBar seek(LinearLayout block, int id, @StringRes int name, int maximum, int color) {
        SeekBar seek = new SeekBar(this);
        seek.setId(id);
        seek.setSaveEnabled(false);
        seek.setContentDescription(getString(name));
        seek.setMax(maximum);
        seek.setThumbTintList(ColorStateList.valueOf(color));
        seek.setProgressTintList(ColorStateList.valueOf(color));
        seek.setProgressBackgroundTintList(ColorStateList.valueOf(palette.outline));
        seek.setMinimumHeight(dp(48));
        append(block, seek, 0);
        return seek;
    }

    private void listen(SeekBar seek, Runnable changed) {
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) {
                    changed.run();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {}

            @Override
            public void onStopTrackingTouch(SeekBar bar) {}
        });
    }

    private RippleDrawable withRipple(Drawable background) {
        return new RippleDrawable(ColorStateList.valueOf(palette.ripple), background, null);
    }

    private GradientDrawable surface(int fill, int radius, int border) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        if (border != 0) {
            shape.setStroke(dp(1), border);
        }
        return shape;
    }

    private TextView label(@StringRes int value, float size, int color) {
        return textWithValue(getString(value), size, color);
    }

    private TextView textWithValue(String value, float size, int color) {
        TextView view = text(size, color);
        view.setText(value);
        return view;
    }

    private TextView text(float size, int color) {
        TextView view = new TextView(this);
        view.setTypeface(bodyFace);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private static void set(TextView target, String value) {
        if (!value.contentEquals(target.getText())) {
            target.setText(value);
        }
    }

    private int dp(int size) {
        return Math.round(size * getResources().getDisplayMetrics().density);
    }

    public static final class SimulationModel extends ViewModel {
        final SimulationController controller = new SimulationController();

        @Override
        protected void onCleared() {
            controller.close();
        }
    }
}
