package dev.rechrd.wetypekeyboardplus;

import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.util.Log;
import android.view.View;
import android.view.ViewOutlineProvider;

import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

final class CandidateStyle {
    // Design pixels follow WeType's hardware bar scale (screenWidth / design base), not Android DPI.
    static final float CORNER_DESIGN_DP = 31f;
    static final float STROKE_DESIGN_DP = 2.3f;
    static final float ELEVATION_DESIGN_DP = 7.7f;
    static final float PILL_RADIUS_DESIGN_DP = 18.5f;
    static final int STROKE_COLOR = 0xFFADADAD;

    private static final Map<View, Metrics> APPLIED = new WeakHashMap<>();

    private CandidateStyle() {}

    static int radius(float scale) {
        return Math.round(CORNER_DESIGN_DP * scale);
    }

    static int stroke(float scale) {
        return Math.max(1, Math.round(STROKE_DESIGN_DP * scale));
    }

    static int elevation(float scale) {
        return Math.round(ELEVATION_DESIGN_DP * scale);
    }

    static int pillRadius(float scale) {
        return Math.round(PILL_RADIUS_DESIGN_DP * scale);
    }

    static int panelFooterColor(boolean dark) {
        return dark ? 0x0CFFFFFF : 0x05000000;
    }

    static int panelFooterDividerColor(boolean dark) {
        return dark ? 0x1AFFFFFF : 0x14000000;
    }

    static Drawable background(float scale, float density, int color) {
        int strokeColor = CandidateLook.isLight(color) ? 0x14000000 : CandidateLook.DARK_STROKE_COLOR;
        float strokeWidth = Math.max(1f, density / CandidateScale.FACTOR);
        return new ContinuousRoundedDrawable(color, radius(scale), strokeColor, strokeWidth);
    }

    static Drawable gridItemBackground(float scale) {
        int pillRadius = pillRadius(scale);
        StateListDrawable background = new StateListDrawable();
        background.addState(new int[]{android.R.attr.state_selected},
                new ContinuousRoundedDrawable(CandidateLook.PILL_COLOR, pillRadius));
        background.addState(new int[]{android.R.attr.state_pressed},
                new ContinuousRoundedDrawable(CandidateLook.PILL_COLOR, pillRadius));
        background.addState(new int[0],
                new ContinuousRoundedDrawable(Color.TRANSPARENT, pillRadius));
        return background;
    }

    static void applyIfChanged(View candidate, float scale) {
        int background = CandidateLook.resolveBackgroundColor(candidate.getContext());
        float density = candidate.getResources().getDisplayMetrics().density;
        Metrics next = new Metrics(radius(scale), stroke(scale), elevation(scale), background);
        synchronized (APPLIED) {
            if (next.equals(APPLIED.get(candidate))) {
                return;
            }
            APPLIED.put(candidate, next);
        }
        candidate.setBackground(background(scale, density, next.background));
        candidate.setOutlineProvider(new ContinuousOutline(next.radius, CandidateLook.luminance(background) < 0.5f));
        candidate.setElevation(next.elevation);
        candidate.invalidateOutline();
        Log.i("WeTypeDesktop", "Candidate style: radius=" + next.radius
                + "px; stroke=" + String.format(Locale.US, "%.2f",
                Math.max(1f, density / CandidateScale.FACTOR) * CandidateScale.FACTOR)
                + "px; elevation=" + next.elevation + "px; background=#"
                + String.format(Locale.US, "%08X", next.background) + "; scale="
                + String.format(Locale.US, "%.3f", scale));
    }

    private static final class Metrics {
        final int radius;
        final int stroke;
        final int elevation;
        final int background;

        Metrics(int radius, int stroke, int elevation, int background) {
            this.radius = radius;
            this.stroke = stroke;
            this.elevation = elevation;
            this.background = background;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Metrics metrics)) {
                return false;
            }
            return radius == metrics.radius && stroke == metrics.stroke
                    && elevation == metrics.elevation
                    && background == metrics.background;
        }

        @Override
        public int hashCode() {
            return ((radius * 31 + stroke) * 31 + elevation) * 31 + background;
        }
    }

    static final class ContinuousOutline extends ViewOutlineProvider {
        private final float radius;
        private final float shadowAlpha;
        private final Path path = new Path();
        private int cachedWidth = -1;
        private int cachedHeight = -1;

        ContinuousOutline(float radius, boolean dark) {
            this.radius = radius;
            shadowAlpha = dark ? 0.82f : 0.65f;
        }

        @Override
        public void getOutline(View view, Outline outline) {
            int width = view.getWidth();
            int height = view.getHeight();
            if (width <= 0 || height <= 0) {
                outline.setEmpty();
                return;
            }
            if (width != cachedWidth || height != cachedHeight) {
                ContinuousCornerShape.build(path, width, height, radius);
                cachedWidth = width;
                cachedHeight = height;
            }
            try {
                outline.setConvexPath(path);
            } catch (RuntimeException e) {
                outline.setRoundRect(0, 0, width, height, radius);
            }
            outline.setAlpha(shadowAlpha);
        }
    }
}
