package pe.edu.unap.factorysync.ui;

import android.content.Context;

import pe.edu.unap.factorysync.R;

/** Colores de recursos, resueltos una sola vez por vista. */
public final class Palette {
    public final int background;
    public final int surface;
    public final int softSurface;
    public final int outline;
    public final int ink;
    public final int muted;
    public final int orange;
    public final int terracotta;
    public final int orangeSurface;
    public final int cardboard;
    public final int tape;
    public final int mustard;
    public final int warningInk;
    public final int warningSurface;
    public final int graphite;
    public final int metal;
    public final int metalLight;
    public final int metalDark;
    public final int ripple;
    public final int chartFill;

    public Palette(Context context) {
        background = context.getColor(R.color.background);
        surface = context.getColor(R.color.panel);
        softSurface = context.getColor(R.color.panel_secondary);
        outline = context.getColor(R.color.outline);
        ink = context.getColor(R.color.ink);
        muted = context.getColor(R.color.muted);
        orange = context.getColor(R.color.orange);
        terracotta = context.getColor(R.color.orange_dark);
        orangeSurface = context.getColor(R.color.orange_surface);
        cardboard = context.getColor(R.color.cardboard);
        tape = context.getColor(R.color.packing_tape);
        mustard = context.getColor(R.color.mustard);
        warningInk = context.getColor(R.color.warning_ink);
        warningSurface = context.getColor(R.color.warning_surface);
        graphite = context.getColor(R.color.graphite);
        metal = context.getColor(R.color.metal);
        metalLight = context.getColor(R.color.metal_light);
        metalDark = context.getColor(R.color.metal_dark);
        ripple = context.getColor(R.color.ripple);
        chartFill = context.getColor(R.color.chart_fill);
    }
}
