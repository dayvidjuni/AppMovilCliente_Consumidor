package pe.edu.unap.factorysync.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;

import androidx.core.content.res.ResourcesCompat;

import java.util.ArrayList;
import java.util.List;

import pe.edu.unap.factorysync.R;
import pe.edu.unap.factorysync.model.SimulationEvent;
import pe.edu.unap.factorysync.model.SimulationSnapshot;
import pe.edu.unap.factorysync.model.WorkerState;

public final class FactoryView extends View {
    private static final float WIDTH = 360;
    private static final float HEIGHT = 218;
    private static final long TRAVEL_MS = 380;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path shape = new Path();
    private final Palette palette;
    private final Typeface captions;
    private final Typeface serials;
    private final List<Motion> motions = new ArrayList<>();
    private final String producerLabel;
    private final String consumerLabel;
    private final String storeLabel;
    private SimulationSnapshot snapshot;
    private long lastSequence;

    public FactoryView(Context context) {
        super(context);
        palette = new Palette(context);
        captions = ResourcesCompat.getFont(context, R.font.space_grotesk_semibold);
        serials = ResourcesCompat.getFont(context, R.font.jetbrains_mono_regular);
        producerLabel = context.getString(R.string.producer);
        consumerLabel = context.getString(R.string.consumer);
        storeLabel = context.getString(R.string.stored);
        setContentDescription(context.getString(R.string.factory_accessible));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    }

    public void render(SimulationSnapshot next, boolean animate) {
        List<SimulationEvent> events = next.buffer().events();
        if (snapshot == null || snapshot.generation() != next.generation() || !animate) {
            motions.clear();
            lastSequence = events.isEmpty() ? 0 : events.get(events.size() - 1).sequence();
        } else {
            long now = SystemClock.uptimeMillis();
            for (SimulationEvent event : events) {
                if (event.sequence() > lastSequence) {
                    if (event.operation() == SimulationEvent.Operation.REMOVE) {
                        motions.removeIf(motion -> motion.event().product().id() == event.product().id());
                    }
                    motions.add(new Motion(event, now));
                    lastSequence = event.sequence();
                }
            }
        }
        snapshot = next;
        if (isShown()) {
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (snapshot == null) {
            return;
        }
        super.onDraw(canvas);
        float scale = Math.min(getWidth() / WIDTH, getHeight() / HEIGHT);
        canvas.save();
        canvas.translate((getWidth() - WIDTH * scale) / 2, (getHeight() - HEIGHT * scale) / 2);
        canvas.scale(scale, scale);
        long now = SystemClock.uptimeMillis();
        motions.removeIf(motion -> now - motion.start() >= TRAVEL_MS);
        drawFloor(canvas);
        drawBelt(canvas, 16, 344, 145);
        drawStorage(canvas);
        drawMachine(canvas, 17, producerLabel, snapshot.producer().state(), true);
        drawMachine(canvas, 269, consumerLabel, snapshot.consumer().state(), false);
        drawTransfers(canvas, now);
        canvas.restore();
    }

    private void drawFloor(Canvas canvas) {
        rect(canvas, 1, 1, 359, 217, 15, palette.outline);
        rect(canvas, 2, 2, 358, 216, 14, palette.softSurface);
        // Juntas de paneles de la nave y señalización junto al transportador.
        line(canvas, 13, 30, 347, 30, palette.outline, 1);
        for (int x = 32; x < 350; x += 59) {
            line(canvas, x, 12, x, 29, palette.outline, 1);
        }
        line(canvas, 13, 182, 347, 182, palette.metalLight, 1);
        rect(canvas, 13, 189, 347, 202, 4, palette.mustard);
        for (int x = 18; x <= 335; x += 11) {
            line(canvas, x, 199, x + 5, 192, palette.graphite, 2.5f);
        }
    }

    private void drawBelt(Canvas canvas, float left, float right, float top) {
        rect(canvas, left, top, right, top + 22, 9, palette.metal);
        rect(canvas, left + 3, top + 3, right - 3, top + 19, 7, palette.metalDark);
        for (float x = left + 9; x < right - 4; x += 10) {
            circle(canvas, x, top + 11, 3, palette.metalLight);
            circle(canvas, x, top + 11, 1.1f, palette.graphite);
        }
    }

    private void drawStorage(Canvas canvas) {
        rect(canvas, 112, 35, 248, 155, 8, palette.graphite);
        rect(canvas, 115, 38, 245, 151, 6, palette.surface);
        rect(canvas, 121, 45, 239, 66, 3, palette.orangeSurface);
        text(canvas, storeLabel, 180, 55, 12, palette.ink, captions);
        int capacity = snapshot.buffer().capacity();
        int cols = capacity <= 3 ? capacity : 4;
        int rows = (capacity + cols - 1) / cols;
        float pitch = 119f / cols;
        for (int position = 0; position < capacity; position++) {
            float x = 121 + (position % cols) * pitch;
            float y = 77 + (3 - rows) * 9 + (position / cols) * 22;
            rect(canvas, x, y, x + pitch - 3, y + 19, 3, palette.softSurface);
            if (position < snapshot.buffer().occupancy()) {
                long id = snapshot.buffer().products().get(position).id();
                boolean inTransit = false;
                for (Motion motion : motions) {
                    if (motion.event().product().id() == id) {
                        inTransit = true;
                        break;
                    }
                }
                if (!inTransit) {
                    box(canvas, id, x + (pitch - 3) / 2, y + 9, Math.min(27, pitch - 6));
                }
            } else {
                line(canvas, x + 4, y + 14, x + pitch - 7, y + 14, palette.metalLight, 1);
            }
        }
        rect(canvas, 118, 155, 124, 181, 2, palette.graphite);
        rect(canvas, 236, 155, 242, 181, 2, palette.graphite);
    }

    private void drawMachine(Canvas canvas, float x, String label, WorkerState state,
                             boolean producer) {
        boolean waiting = state == WorkerState.WAITING_FOR_SPACE
                || state == WorkerState.WAITING_FOR_PRODUCT;
        boolean working = state == WorkerState.PRODUCING || state == WorkerState.PROCESSING;
        int trim = producer ? palette.orange : palette.cardboard;
        text(canvas, label, x + 37, 55, 11, palette.ink, captions);
        rect(canvas, x + 12, 75, x + 25, 99, 3, palette.graphite);
        rect(canvas, x + 9, 69, x + 28, 76, 3, palette.metal);
        rect(canvas, x + 54, 80, x + 60, 99, 2, palette.graphite);
        polygon(canvas, palette.metalDark, x, 109, x + 11, 91, x + 63, 91, x + 74, 107,
                x + 74, 167, x, 167);
        polygon(canvas, palette.graphite, x + 3, 110, x + 13, 95, x + 60, 95, x + 71, 108,
                x + 71, 163, x + 3, 163);
        rect(canvas, x + 7, 104, x + 67, 114, 2, trim);
        circle(canvas, x + 11, 109, 1.4f, palette.metalDark);
        circle(canvas, x + 63, 109, 1.4f, palette.metalDark);
        float door = producer ? x + 32 : x + 8;
        rect(canvas, door, 122, door + 35, 162, 4, palette.ink);
        rect(canvas, door + 4, 125, door + 31, 145, 3, palette.metal);
        for (int n = 0; n < 3; n++) {
            float vent = producer ? x + 9 : x + 49;
            line(canvas, vent, 129 + 6 * n, vent + 13, 129 + 6 * n, palette.metalLight, 2);
        }
        rect(canvas, x + 3, 165, x + 71, 178, 4, palette.metal);
        circle(canvas, x + 57, 82, 7, palette.ink);
        if (waiting) {
            circle(canvas, x + 57, 82, 5, palette.mustard);
            line(canvas, x + 57, 79, x + 57, 83, palette.ink, 1.5f);
            circle(canvas, x + 57, 85, 0.8f, palette.ink);
        } else if (working) {
            circle(canvas, x + 57, 82, 5, palette.orange);
        } else {
            line(canvas, x + 54, 82, x + 60, 82, palette.metalLight, 2);
        }
    }

    private void drawTransfers(Canvas canvas, long now) {
        for (Motion motion : motions) {
            float progress = Math.min(1, (now - motion.start()) / (float) TRAVEL_MS);
            boolean deposit = motion.event().operation() == SimulationEvent.Operation.DEPOSIT;
            float x = (deposit ? 69 : 227) + (deposit ? 66 : 69) * progress;
            box(canvas, motion.event().product().id(), x, 137, 24);
        }
        if (!motions.isEmpty()) {
            postInvalidateOnAnimation();
        }
    }

    private void box(Canvas canvas, long id, float x, float y, float width) {
        float left = x - width / 2;
        rect(canvas, left, y - 8, left + width, y + 8, 2, palette.cardboard);
        rect(canvas, left, y - 8, left + width, y - 5, 2, palette.tape);
        line(canvas, x, y - 8, x, y - 4, palette.warningInk, 1.5f);
        String serial = "#" + id;
        float size = Math.min(8, (width - 2) / (serial.length() * 0.61f));
        text(canvas, serial, x, y + 1, size, palette.ink, serials);
    }

    private void rect(Canvas canvas, float x, float y, float right, float bottom,
                      float radius, int color) {
        paint.setColor(color);
        canvas.drawRoundRect(x, y, right, bottom, radius, radius, paint);
    }

    private void circle(Canvas canvas, float x, float y, float radius, int color) {
        paint.setColor(color);
        canvas.drawCircle(x, y, radius, paint);
    }

    private void line(Canvas canvas, float x, float y, float endX, float endY,
                      int color, float width) {
        paint.setColor(color);
        paint.setStrokeWidth(width);
        canvas.drawLine(x, y, endX, endY, paint);
    }

    private void polygon(Canvas canvas, int color, float... vertices) {
        shape.rewind();
        shape.moveTo(vertices[0], vertices[1]);
        for (int index = 2; index < vertices.length; index += 2) {
            shape.lineTo(vertices[index], vertices[index + 1]);
        }
        shape.close();
        paint.setColor(color);
        canvas.drawPath(shape, paint);
    }

    private void text(Canvas canvas, String value, float x, float y, float size, int color,
                      Typeface face) {
        paint.setColor(color);
        paint.setTypeface(face);
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(value, x, y - (paint.ascent() + paint.descent()) / 2, paint);
    }

    private record Motion(SimulationEvent event, long start) {}
}
