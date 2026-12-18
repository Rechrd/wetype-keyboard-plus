package dev.rechrd.wetypekeyboardplus;

final class VoiceCapsuleMotion {
    // Values mirror the desktop VoiceRippleView: 1 desktop pt = 2 Android dp.
    static final float DESIGN_WIDTH_DP = 176f;
    static final float DESIGN_HEIGHT_DP = 72f;
    static final float FALLBACK_HEIGHT_DP = 29.5f;
    static final float MIN_EXPAND_SCALE = 0.55f;
    static final float SHADOW_PADDING_FACTOR = 28f / DESIGN_HEIGHT_DP;
    static final float SHADOW_RADIUS_FACTOR = 15f / DESIGN_HEIGHT_DP;
    static final float SHADOW_OFFSET_FACTOR = 4f / DESIGN_HEIGHT_DP;
    static final float MIC_BOX_FACTOR = 58f / DESIGN_HEIGHT_DP;
    static final float ICON_SIZE_DP = 48f;
    static final float ICON_BAR_GAP_DP = 3f;
    static final float DOT_SIZE_DP = 6f;
    static final float BAR_SPACING_DOT_DP = 4f;
    static final float BAR_SPACING_WAVE_DP = 6f;
    static final float BAR_WIDTH_WAVE_DP = 4f;
    static final float BAR_CORNER_DOT_DP = 3f;
    static final float BAR_CORNER_WAVE_DP = 2f;
    static final float WAVE_HEIGHT_DP_PER_UNIT = 2f;
    static final float[] BASE_OPACITY = {0.2f, 0.4f, 0.8f, 1.0f};

    private static final float[][] LEFT_KEYFRAMES = {
            {6f, 10f, 4f, 14f},
            {10f, 4f, 14f, 4f},
            {6f, 14f, 6f, 10f},
            {14f, 6f, 2f, 14f}
    };
    private static final float[][] RIGHT_KEYFRAMES = {
            {6f, 14f, 4f, 10f},
            {14f, 4f, 8f, 14f},
            {8f, 2f, 14f, 4f},
            {2f, 10f, 4f, 14f}
    };

    static final double TRANSITION_S = 1.0 / 4.8;
    static final double WAVE_CYCLE_S = 0.75;

    static final class Sample {
        final float transition;
        final float waveformProgress;

        Sample(float transition, float waveformProgress) {
            this.transition = transition;
            this.waveformProgress = waveformProgress;
        }
    }

    private VoiceCapsuleMotion() {
    }

    static int widthForHeight(float heightPx) {
        return Math.max(1, Math.round(heightPx * (DESIGN_WIDTH_DP / DESIGN_HEIGHT_DP)));
    }

    static float transitionStep(long elapsedMs) {
        return (float) (Math.max(0L, elapsedMs) / (TRANSITION_S * 1000.0));
    }

    static float expandEase(float progress) {
        float p = progress < 0f ? 0f : (progress > 1f ? 1f : progress);
        return (float) Math.sin(p * Math.PI / 2.0);
    }

    static float waveProgress(long activeMs) {
        double seconds = Math.max(0L, activeMs) / 1000.0;
        return (float) ((seconds / WAVE_CYCLE_S) % 1.0);
    }

    static float barSpacingDp(float transition) {
        return lerp(BAR_SPACING_DOT_DP, BAR_SPACING_WAVE_DP, transition);
    }

    static float barWidthDp(float transition) {
        return lerp(DOT_SIZE_DP, BAR_WIDTH_WAVE_DP, transition);
    }

    static float barCornerDp(float transition) {
        return lerp(BAR_CORNER_DOT_DP, BAR_CORNER_WAVE_DP, transition);
    }

    static float barHeightDp(boolean left, int barIndex, float waveformProgress, float transition) {
        double p = (waveformProgress * 4.0) % 4.0;
        int idx = (int) Math.floor(p);
        double frac = p - idx;
        int next = (idx + 1) % 4;
        float[] row = (left ? LEFT_KEYFRAMES : RIGHT_KEYFRAMES)[barIndex];
        double kv = row[idx] + frac * (row[next] - row[idx]);
        return lerp(DOT_SIZE_DP, (float) kv * WAVE_HEIGHT_DP_PER_UNIT, transition);
    }

    static float barAlpha(boolean left, int barIndex, float transition) {
        int opacityIndex = left ? barIndex : 3 - barIndex;
        float base = BASE_OPACITY[opacityIndex];
        return base + transition * (1f - base);
    }

    private static float lerp(float from, float to, float fraction) {
        return from + (to - from) * fraction;
    }
}
