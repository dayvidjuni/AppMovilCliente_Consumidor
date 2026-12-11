package pe.edu.unap.factorysync.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import androidx.core.content.res.ResourcesCompat;

import java.util.Collections;
import java.util.List;

import pe.edu.unap.factorysync.R;
import pe.edu.unap.factorysync.core.BoundedBuffer;
import pe.edu.unap.factorysync.model.SimulationEvent;

public final class OccupancyChartView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path stepLine = new Path();
    private final Path area = new Path();
    private final float density;
    private final Palette palette;
    private List<SimulationEvent> events = Collections.emptyList();
    private int capacity = 6;

    public OccupancyChartView(Context context) {
        super(context);
        density = getResources().getDisplayMetrics().density;
        palette = new Palette(context);
        paint.setTypeface(ResourcesCompat.getFont(context, R.font.jetbrains_mono_regular));
        setContentDescription(context.getString(R.string.chart_accessible));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    public void render(BoundedBuffer.State state) {
        capacity = state.capacity();
        events = state.events();
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float left = 31 * density;
        float top = 15 * density;
        float right = getWidth() - 15 * density;
        float bottom = getHeight() - 27 * density;
        int tickStep = Math.max(1, (capacity + 3) / 4);
        for (int tick = 0; tick < capacity; tick += tickStep) {
            gridLine(canvas, left, right, y(tick, top, bottom), tick);
        }
        gridLine(canvas, left, right, top, capacity);
        if (events.isEmpty()) {
            paint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText(getContext().getString(R.string.chart_no_data),
                    (left + right) / 2, (top + bottom) / 2, paint);
            return;
        }

        SimulationEvent first = events.get(0);
        SimulationEvent last = events.get(events.size() - 1);
        long start = first.sequence() == 1 ? 0 : first.elapsedMillis();
        long span = Math.max(1, last.elapsedMillis() - start);
        int initial = first.sequence() == 1 ? 0 : first.occupancy();
        stepLine.rewind();
        float previousY = y(initial, top, bottom);
        stepLine.moveTo(left, previousY);
        for (SimulationEvent event : events) {
            float x = left + (right - left) * (event.elapsedMillis() - start) / span;
            stepLine.lineTo(x, previousY);
            previousY = y(event.occupancy(), top, bottom);
            stepLine.lineTo(x, previousY);
        }
        stepLine.lineTo(right, previousY);
        area.set(stepLine);
        area.lineTo(right, bottom);
        area.lineTo(left, bottom);
        area.close();
        paint.setColor(palette.chartFill);
        canvas.drawPath(area, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2 * density);
        paint.setColor(palette.terracotta);
        canvas.drawPath(stepLine, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(right, previousY, 3 * density, paint);
        paint.setColor(palette.muted);
        paint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(getContext().getString(R.string.chart_time, start / 1000d),
                left, bottom + 18 * density, paint);
        paint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(getContext().getString(R.string.chart_time, last.elapsedMillis() / 1000d),
                right, bottom + 18 * density, paint);
    }

    private float y(int value, float top, float bottom) {
        return bottom - (bottom - top) * value / capacity;
    }

    private void gridLine(Canvas canvas, float left, float right, float y, int value) {
        paint.setColor(palette.outline);
        paint.setStrokeWidth(density);
        canvas.drawLine(left, y, right, y, paint);
        paint.setColor(palette.muted);
        paint.setTextSize(11 * density);
        paint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(Integer.toString(value), left - 7 * density, y + 4 * density, paint);
    }
}
