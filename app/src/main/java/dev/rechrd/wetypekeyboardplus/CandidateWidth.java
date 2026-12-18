package dev.rechrd.wetypekeyboardplus;

import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;

final class CandidateWidth {
    private static final String TAG = "WeTypeDesktop";
    private static final int FALLBACK_SIDE_DP = 10;
    private static final int FALLBACK_ROOT_PADDING_DP = 7;
    private static final int FALLBACK_INNER_PADDING_DP = 20;
    private static final int SINGLE_MIN_WIDTH_DP = 56;
    private static final int ORDER_TEXT_PADDING_DP = 10;
    private static final int SOURCE_PADDING_DP = 10;
    private static final int BUDGET_PER_ITEM_DP = 44;
    private static final int MAX_CANDIDATES = 9;
    private static final float WIDTH_CAP = 0.96f;

    private final ClassLoader loader;
    private final Class<?> candidateClass;
    private final AtomicInteger widthLogs = new AtomicInteger();
    private final AtomicInteger candidateLogs = new AtomicInteger();
    private final AtomicInteger scaleLogs = new AtomicInteger();
    private boolean resolved;
    private Method designPixels;
    private Method sourcePixels;
    private Method rawText;
    private Method displayText;
    private Method orderHidden;
    private Method measureText;
    private Object measurer;
    private Method sidePadding;
    private Method textPadding;
    private Object paddingSource;
    private Method screenWidth;
    private Object screenSource;
    private Method orderStyle;
    private Object styleSource;
    private Method orderFont;

    private CandidateWidth(ClassLoader loader, Class<?> candidateClass) {
        this.loader = loader;
        this.candidateClass = candidateClass;
    }

    static CandidateWidth create(ClassLoader loader, Class<?> candidateClass) {
        return new CandidateWidth(loader, candidateClass);
    }

    private synchronized void resolve() {
        if (resolved) {
            return;
        }
        resolved = true;
        try {
            Class<?> unitsPx = Class.forName(WeTypeModule.TARGET + ".plugin.hld.utils.p1", false, loader);
            designPixels = unitsPx.getDeclaredMethod("m0", int.class);
            sourcePixels = unitsPx.getDeclaredMethod("e0", int.class);
            rawText = candidateClass.getDeclaredMethod("s");
            displayText = candidateClass.getDeclaredMethod("R");
            orderHidden = candidateClass.getDeclaredMethod("I");
        } catch (Throwable e) {
            Log.w(TAG, "Candidate width metrics unavailable", e);
        }
        try {
            Class<?> units = Class.forName(WeTypeModule.TARGET + ".plugin.hld.utils.l1", false, loader);
            measurer = units.getDeclaredField("a").get(null);
            screenSource = measurer;
            measureText = units.getDeclaredMethod("T0", float.class, String.class);
            screenWidth = units.getDeclaredMethod("m1", boolean.class);
        } catch (Throwable e) {
            Log.w(TAG, "Screen width metrics unavailable", e);
        }
        try {
            Class<?> padding = Class.forName("ya.a", false, loader);
            Field instance = padding.getDeclaredField("a");
            paddingSource = instance.get(null);
            sidePadding = padding.getDeclaredMethod("V0");
            textPadding = padding.getDeclaredMethod("W0");
        } catch (Throwable e) {
            Log.w(TAG, "Candidate padding metrics unavailable", e);
        }
        try {
            Class<?> style = Class.forName(WeTypeModule.TARGET + ".plugin.hld.utils.h1", false, loader);
            styleSource = style.getDeclaredField("a").get(null);
            orderStyle = style.getDeclaredMethod("H");
            Class<?> sizes = Class.forName(WeTypeModule.TARGET + ".plugin.hld.utils.R0", false, loader);
            orderFont = sizes.getDeclaredMethod("j", int.class, int.class);
        } catch (Throwable e) {
            Log.w(TAG, "Candidate order metrics unavailable", e);
        }
    }

    float actualWidth(Object candidate, float textSize, int source, float original) {
        resolve();
        if (designPixels == null || candidateClass == null
                || rawText == null || displayText == null || measureText == null || measurer == null) {
            return original;
        }
        try {
            String raw = (String) rawText.invoke(candidate);
            boolean single = raw != null && raw.length() == 1;
            String display = (String) displayText.invoke(candidate);
            if (display == null) {
                return original;
            }
            int measured = (int) Math.ceil(measureText(measurer,
                    textSize, display));
            int textWidth = Math.max(designPixels(SINGLE_MIN_WIDTH_DP), measured);

            int rootPadding = 2 * designPixels(sidePaddingDp(FALLBACK_ROOT_PADDING_DP));

            boolean flagged = false;
            if (orderHidden != null) {
                flagged = Boolean.TRUE.equals(orderHidden.invoke(candidate));
            }
            int innerPadDp = source == 2 ? 20 : textPaddingDp();
            int innerPadding = 2 * Math.round(designPixels(innerPadDp)
                    * CandidateLook.ITEM_PADDING_FACTOR);

            float orderSize = orderFontSize(source);
            int maxDigit = 0;
            for (char digit = '0'; digit <= '9'; digit++) {
                int digitWidth = (int) Math.ceil(measureText(measurer, orderSize,
                        String.valueOf(digit)));
                if (digitWidth > maxDigit) {
                    maxDigit = digitWidth;
                }
            }
            int orderPadding = designPixels(ORDER_TEXT_PADDING_DP);
            int orderWidth = flagged ? designPixels(8) : maxDigit + 2 * orderPadding;

            int sourceWidth = 0;
            if (source != 0) {
                int badge = (int) Math.ceil(measureText(measurer, orderSize, "9"));
                sourceWidth = Math.max(0, badge) + designPixels(SOURCE_PADDING_DP);
            }
            int width = rootPadding + innerPadding + orderWidth + textWidth + sourceWidth;
            if (candidateLogs.getAndIncrement() < 12) {
                Log.i(TAG, "Candidate width: source=" + source + "; root=" + rootPadding
                        + "; inner=" + innerPadding + "; order=" + orderWidth
                        + "; text=" + textWidth + "; badge=" + sourceWidth
                        + "; actual=" + width + "; original=" + Math.round(original));
            }
            return width;
        } catch (Throwable e) {
            Log.w(TAG, "Candidate width calculation unavailable", e);
            return original;
        }
    }

    int widen(int original) {
        resolve();
        if (designPixels == null || screenWidth == null || screenSource == null) {
            return original;
        }
        try {
            int screen = (Integer) screenWidth.invoke(screenSource, false);
            int extra = MAX_CANDIDATES * designPixels(BUDGET_PER_ITEM_DP);
            int cap = (int) Math.floor(screen * WIDTH_CAP);
            int adjusted = original + Math.max(0, Math.min(extra, cap - original));
            if (widthLogs.getAndIncrement() < 6) {
                Log.i(TAG, "Candidate width budget: original=" + original + "; adjusted=" + adjusted
                        + "; extra=" + extra + "; cap=" + cap + "; screen=" + screen);
            }
            return adjusted;
        } catch (Throwable e) {
            Log.w(TAG, "Candidate width budget unavailable", e);
            return original;
        }
    }

    float designScale(float fallback) {
        resolve();
        if (designPixels == null) {
            return fallback;
        }
        try {
            float scale = designPixels(1000) / 1000f;
            if (scale > 0.05f && scale < 20f) {
                return scale;
            }
            return fallback;
        } catch (ReflectiveOperationException | RuntimeException e) {
            if (scaleLogs.getAndIncrement() == 0) {
                Log.w(TAG, "Candidate design scale fallback", e);
            }
            return fallback;
        }
    }

    private float orderFontSize(int source) {
        if (orderFont != null && orderStyle != null && styleSource != null) {
            try {
                int style = (Integer) orderStyle.invoke(styleSource);
                Number value = (Number) orderFont.invoke(null, style, source);
                if (value != null && value.floatValue() > 0f) {
                    return value.floatValue();
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                Log.w(TAG, "Candidate order font fallback", e);
            }
        }
        if (sourcePixels != null) {
            try {
                return ((Integer) sourcePixels.invoke(null, 24)).floatValue();
            } catch (ReflectiveOperationException | RuntimeException e) {
                Log.w(TAG, "Candidate order font fallback", e);
            }
        }
        return 24f;
    }

    private int textPaddingDp() {
        if (textPadding != null && paddingSource != null) {
            try {
                return (Integer) textPadding.invoke(paddingSource);
            } catch (ReflectiveOperationException | RuntimeException e) {
                Log.w(TAG, "Candidate padding fallback", e);
            }
        }
        return FALLBACK_INNER_PADDING_DP;
    }

    private int sidePaddingDp(int fallback) {
        if (sidePadding != null && paddingSource != null) {
            try {
                return (Integer) sidePadding.invoke(paddingSource);
            } catch (ReflectiveOperationException | RuntimeException e) {
                Log.w(TAG, "Candidate padding fallback", e);
            }
        }
        return fallback;
    }

    private float measureText(Object paint, float size, String text) throws ReflectiveOperationException {
        return ((Number) measureText.invoke(paint, size, text)).floatValue();
    }

    private int designPixels(int dp) throws ReflectiveOperationException {
        return (Integer) designPixels.invoke(null, dp);
    }
}
