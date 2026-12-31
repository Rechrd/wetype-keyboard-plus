package dev.rechrd.wetypekeyboardplus;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.VectorDrawable;
import android.view.View;

final class ClipboardIconView extends View {
    static final int DELETE = 0;
    static final int ENTER = 1;

    private static final String DELETE_PATH =
            "M37.5,14.4L48,14.4L48,18.6L43.8,18.6L43.8,45.9C43.8,47.06 42.86,48 41.7,48"
                    + "L12.3,48C11.14,48 10.2,47.06 10.2,45.9L10.2,18.6L6,18.6L6,14.4L16.5,14.4"
                    + "L16.5,8.1C16.5,6.94 17.44,6 18.6,6L35.4,6C36.56,6 37.5,6.94 37.5,8.1"
                    + "L37.5,14.4ZM39.6,18.6L14.4,18.6L14.4,43.8L39.6,43.8L39.6,18.6Z"
                    + "M20.7,24.9L24.9,24.9L24.9,37.5L20.7,37.5L20.7,24.9Z"
                    + "M29.1,24.9L33.3,24.9L33.3,37.5L29.1,37.5L29.1,24.9Z"
                    + "M20.7,10.2L20.7,14.4L33.3,14.4L33.3,10.2L20.7,10.2Z";
    // WeType 4.0.2 native Return key icon. Use the installed host vector at
    // runtime; do not copy its proprietary path into the module APK.
    static final String HOST_ENTER_DRAWABLE = "icon_keys_return";
    // Compatibility fallback for a host that lacks the verified native resource.
    private static final String ENTER_PATH =
            "M42,12L42,24C42,32.284 35.284,39 27,39L14,39M25,27L13,39L25,51";

    private final int type;
    private final int color;
    private final float viewportWidth;
    private final float viewportHeight;
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path;
    private final Path macReturnGlyph;
    private Drawable nativeEnter;
    private boolean nativeEnterResolved;

    ClipboardIconView(Context context, int type, int color) {
        this(context, type, color, null);
    }

    ClipboardIconView(Context context, int type, int color, Path macReturnGlyph) {
        super(context);
        this.type = type;
        this.color = color;
        this.macReturnGlyph = type == ENTER ? macReturnGlyph : null;
        setWillNotDraw(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setColor(color);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setColor(color);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
        if (type == DELETE) {
            viewportWidth = 54f;
            viewportHeight = 54f;
            path = parsePath(DELETE_PATH);
            path.setFillType(Path.FillType.WINDING);
        } else {
            viewportWidth = 64f;
            viewportHeight = 64f;
            path = parsePath(ENTER_PATH);
            strokePaint.setStrokeWidth(6.5f);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        // The actual macOS list glyph already includes the desired 18-unit
        // viewport padding. Its view fills our existing badge, not a smaller
        // icon slot, so the source's 8x6 visible area stays 8/18 by 6/18.
        if (type == ENTER && macReturnGlyph != null) {
            float scale = MacReturnGlyph.scaleForBadge(width, height);
            canvas.save();
            canvas.translate((width - MacReturnGlyph.VIEWPORT * scale) / 2f,
                    (height - MacReturnGlyph.VIEWPORT * scale) / 2f);
            canvas.scale(scale, scale);
            canvas.drawPath(macReturnGlyph, fillPaint);
            canvas.restore();
            return;
        }
        // Compatibility path: first the installed Android resource (1.0.68),
        // then the older self-drawn fallback, both in the old 40-unit slot.
        if (type == ENTER && drawNativeEnter(canvas, width, height)) {
            return;
        }
        if (path == null) {
            return;
        }
        float scale = Math.min(width / viewportWidth, height / viewportHeight);
        float offsetX = (width - viewportWidth * scale) / 2f;
        float offsetY = (height - viewportHeight * scale) / 2f;
        canvas.save();
        canvas.translate(offsetX, offsetY);
        canvas.scale(scale, scale);
        if (type == ENTER) {
            canvas.drawPath(path, strokePaint);
        } else {
            fillPaint.setColor(color);
            canvas.drawPath(path, fillPaint);
        }
        canvas.restore();
    }

    @android.annotation.SuppressLint({"DiscouragedApi", "UseCompatLoadingForDrawables"})
    private Drawable resolveNativeEnter() {
        if (nativeEnterResolved) {
            return nativeEnter;
        }
        nativeEnterResolved = true;
        Context context = getContext();
        try {
            int id = context.getResources().getIdentifier(HOST_ENTER_DRAWABLE, "drawable",
                    WeTypeModule.TARGET);
            if (id != 0) {
                Drawable source = context.getResources().getDrawable(id, context.getTheme());
                // The verified host asset is a 64x64 vector. Do not stretch or
                // substitute a different kind of asset on unsupported versions.
                if (source instanceof VectorDrawable
                        && source.getIntrinsicWidth() > 0 && source.getIntrinsicHeight() > 0) {
                    nativeEnter = source.mutate();
                    nativeEnter.setTint(color);
                }
            }
        } catch (RuntimeException ignored) {
            nativeEnter = null;
        }
        return nativeEnter;
    }

    private boolean drawNativeEnter(Canvas canvas, int width, int height) {
        Drawable icon = resolveNativeEnter();
        if (icon == null) {
            return false;
        }
        IconFit.Bounds bounds = IconFit.centeredBounds(icon.getIntrinsicWidth(),
                icon.getIntrinsicHeight(), width, height);
        if (bounds == null) {
            return false;
        }
        try {
            icon.setBounds(bounds.left, bounds.top, bounds.right, bounds.bottom);
            icon.draw(canvas);
            return true;
        } catch (RuntimeException ignored) {
            nativeEnter = null;
            return false;
        }
    }

    static Path parsePath(String data) {
        Path result = new Path();
        int index = 0;
        int length = data.length();
        char command = 0;
        float startX = 0f;
        float startY = 0f;
        float currentX = 0f;
        float currentY = 0f;
        float[] values = new float[6];
        while (index < length) {
            while (index < length && isSeparator(data.charAt(index))) {
                index++;
            }
            if (index >= length) {
                break;
            }
            char next = data.charAt(index);
            if (Character.isLetter(next)) {
                command = next;
                index++;
                if (command == 'Z' || command == 'z') {
                    result.close();
                    currentX = startX;
                    currentY = startY;
                    command = 0;
                }
                continue;
            }
            if (command == 0) {
                break;
            }
            switch (command) {
                case 'M':
                case 'L': {
                    values[0] = readNumber(data, index);
                    index = skipAfterNumber(data, index);
                    values[1] = readNumber(data, index);
                    index = skipAfterNumber(data, index);
                    if (command == 'M') {
                        result.moveTo(values[0], values[1]);
                        startX = values[0];
                        startY = values[1];
                        command = 'L';
                    } else {
                        result.lineTo(values[0], values[1]);
                    }
                    currentX = values[0];
                    currentY = values[1];
                    break;
                }
                case 'H': {
                    values[0] = readNumber(data, index);
                    index = skipAfterNumber(data, index);
                    result.lineTo(values[0], currentY);
                    currentX = values[0];
                    break;
                }
                case 'V': {
                    values[0] = readNumber(data, index);
                    index = skipAfterNumber(data, index);
                    result.lineTo(currentX, values[0]);
                    currentY = values[0];
                    break;
                }
                case 'C': {
                    for (int i = 0; i < 6; i++) {
                        values[i] = readNumber(data, index);
                        index = skipAfterNumber(data, index);
                    }
                    result.cubicTo(values[0], values[1], values[2], values[3],
                            values[4], values[5]);
                    currentX = values[4];
                    currentY = values[5];
                    break;
                }
                default:
                    index++;
                    break;
            }
        }
        return result;
    }

    private static boolean isSeparator(char c) {
        return c == ' ' || c == ',' || c == '\n' || c == '\r' || c == '\t';
    }

    private static int skipAfterNumber(String data, int index) {
        int length = data.length();
        while (index < length && isSeparator(data.charAt(index))) {
            index++;
        }
        if (index < length && (data.charAt(index) == '-' || data.charAt(index) == '+')) {
            index++;
        }
        boolean dot = false;
        while (index < length) {
            char c = data.charAt(index);
            if (c >= '0' && c <= '9') {
                index++;
            } else if (c == '.' && !dot) {
                dot = true;
                index++;
            } else {
                break;
            }
        }
        return index;
    }

    private static float readNumber(String data, int index) {
        int length = data.length();
        while (index < length && isSeparator(data.charAt(index))) {
            index++;
        }
        int start = index;
        if (index < length && (data.charAt(index) == '-' || data.charAt(index) == '+')) {
            index++;
        }
        boolean dot = false;
        while (index < length) {
            char c = data.charAt(index);
            if (c >= '0' && c <= '9') {
                index++;
            } else if (c == '.' && !dot) {
                dot = true;
                index++;
            } else {
                break;
            }
        }
        try {
            return Float.parseFloat(data.substring(start, index));
        } catch (RuntimeException e) {
            return 0f;
        }
    }
}
