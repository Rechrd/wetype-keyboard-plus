package dev.rechrd.wetypekeyboardplus;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.util.Log;
import android.util.TypedValue;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

final class CandidateLook {
    private static final String TAG = "WeTypeDesktop";
    private static final String ATTRS_CLASS = "com.tencent.wetype.plugin.hld.o";
    private static final String THEME_CLASS = "com.tencent.wetype.plugin.hld.utils.p1";

    static final float ITEM_PADDING_FACTOR = 0.85f;
    static final float ITEM_PADDING_LEFT_FACTOR = 0.73f;
    static final float TEXT_SCALE = 1.2f;
    static final int PILL_COLOR = 0xFF23C891;
    static final int MAIN_TEXT_COLOR = 0xFF444444;
    static final int ORDER_TEXT_COLOR = 0xFF888888;
    static final int SELECTED_TEXT_COLOR = 0xFFFFFFFF;
    static final int LIGHT_BACKGROUND_COLOR = 0xFFFFFFFF;
    static final int DARK_BACKGROUND_COLOR = 0xFF242424;
    static final int DARK_STROKE_COLOR = 0x1FFFFFFF;
    static final int DARK_MAIN_TEXT_COLOR = 0xFFFFFFFF;
    static final int DARK_ORDER_TEXT_COLOR = 0x99FFFFFF;

    private static final Paint PILL_PAINT = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path PILL_PATH = new Path();
    private static final Typeface PENDING_INPUT_FONT = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static boolean themeResolved;
    private static boolean themeAvailable;
    private static Field containerBgAttr;
    private static Method themeColor;

    static {
        PILL_PAINT.setStyle(Paint.Style.FILL);
        PILL_PAINT.setColor(PILL_COLOR);
    }

    private CandidateLook() {}

    static float scaledFontSize(float size) {
        return size * TEXT_SCALE;
    }

    static int candidateTextColor(boolean dark, boolean order, boolean selected) {
        if (dark) {
            return order ? DARK_ORDER_TEXT_COLOR : DARK_MAIN_TEXT_COLOR;
        }
        if (selected) {
            return SELECTED_TEXT_COLOR;
        }
        return order ? ORDER_TEXT_COLOR : MAIN_TEXT_COLOR;
    }

    static void stylePendingInput(TextView text, int rowHeight) {
        float size = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13,
                text.getResources().getDisplayMetrics()) / CandidateScale.FACTOR;
        if (rowHeight > 0) {
            size = Math.min(size, rowHeight * 0.68f);
        }
        if (Math.abs(text.getTextSize() - size) > 0.25f) {
            text.setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
        }
        if (text.getTypeface() != PENDING_INPUT_FONT) {
            text.setTypeface(PENDING_INPUT_FONT);
        }
        if (text.getIncludeFontPadding()) {
            text.setIncludeFontPadding(false);
        }
        if (text.getLetterSpacing() != 0.04f) {
            text.setLetterSpacing(0.04f);
        }
        if (rowHeight > 0) {
            Paint.FontMetricsInt metrics = text.getPaint().getFontMetricsInt();
            int freeHeight = Math.max(0, rowHeight - (metrics.descent - metrics.ascent)
                    - text.getPaddingBottom());
            // Center the text a little lower inside the native row, without moving either row.
            float density = text.getResources().getDisplayMetrics().density;
            int topInset = Math.min(freeHeight, Math.round(6f * density / CandidateScale.FACTOR));
            if (text.getPaddingTop() != topInset) {
                text.setPaddingRelative(text.getPaddingStart(), topInset,
                        text.getPaddingEnd(), text.getPaddingBottom());
            }
        }
        int color = isDark(text.getContext()) ? 0xFFCCCCCC : 0xFF555555;
        if (text.getCurrentTextColor() != color) {
            text.setTextColor(color);
        }
    }

    static void drawPill(Canvas canvas, Rect bounds, int radius) {
        int width = bounds.width();
        int height = bounds.height();
        if (width <= 0 || height <= 0) {
            return;
        }
        synchronized (PILL_PATH) {
            ContinuousCornerShape.build(PILL_PATH, width, height, radius);
            int save = canvas.save();
            canvas.translate(bounds.left, bounds.top);
            canvas.drawPath(PILL_PATH, PILL_PAINT);
            canvas.restoreToCount(save);
        }
    }

    static boolean isLight(int color) {
        return Color.red(color) > 0xE0 && Color.green(color) > 0xE0
                && Color.blue(color) > 0xE0;
    }

    static boolean isDark(Context context) {
        return luminance(resolveBackgroundColor(context)) < 0.5f;
    }

    static float luminance(int color) {
        return (0.299f * Color.red(color) + 0.587f * Color.green(color)
                + 0.114f * Color.blue(color)) / 255f;
    }

    static int resolveBackgroundColor(Context context) {
        if (context == null) {
            return LIGHT_BACKGROUND_COLOR;
        }
        int resolved = resolveThemeColor(context);
        if (Color.alpha(resolved) >= 0x80) {
            return luminance(resolved) < 0.5f ? DARK_BACKGROUND_COLOR : resolved;
        }
        int night = context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES
                ? DARK_BACKGROUND_COLOR : LIGHT_BACKGROUND_COLOR;
    }

    private static synchronized int resolveThemeColor(Context context) {
        if (!themeResolved) {
            themeResolved = true;
            try {
                ClassLoader loader = context.getClassLoader();
                Class<?> attrs = Class.forName(ATTRS_CLASS, false, loader);
                containerBgAttr = attrs.getDeclaredField(
                        "ime_hardware_candidate_container_bg_color");
                containerBgAttr.setAccessible(true);
                Class<?> theme = Class.forName(THEME_CLASS, false, loader);
                themeColor = theme.getDeclaredMethod("m", Context.class, int.class);
                themeAvailable = containerBgAttr != null && themeColor != null;
            } catch (Throwable e) {
                Log.w(TAG, "WeType theme colors unavailable", e);
            }
        }
        if (!themeAvailable) {
            return 0;
        }
        try {
            int attr = containerBgAttr.getInt(null);
            return ((Number) themeColor.invoke(null, context, attr)).intValue();
        } catch (Throwable e) {
            return 0;
        }
    }
}
