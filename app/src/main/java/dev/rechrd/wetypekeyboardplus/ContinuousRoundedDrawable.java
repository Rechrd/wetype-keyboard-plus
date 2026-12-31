package dev.rechrd.wetypekeyboardplus;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

final class ContinuousRoundedDrawable extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final Path strokePath = new Path();
    private final float radius;
    private final int color;
    private final int gradientStartColor;
    private final int gradientEndColor;
    private final boolean gradient;
    private final int strokeColor;
    private final float strokeWidth;
    private LinearGradient shader;
    private int alpha = 255;
    private int cachedWidth;
    private int cachedHeight;
    private boolean cachedSmooth;
    private ColorFilter colorFilter;

    ContinuousRoundedDrawable(int color, float radius) {
        this(color, radius, Color.TRANSPARENT, 0f);
    }

    ContinuousRoundedDrawable(int color, float radius, int strokeColor, float strokeWidth) {
        this.color = color;
        this.gradientStartColor = 0;
        this.gradientEndColor = 0;
        this.gradient = false;
        this.radius = radius;
        this.strokeColor = strokeColor;
        this.strokeWidth = Math.max(0f, strokeWidth);
        paint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(this.strokeWidth);
    }

    ContinuousRoundedDrawable(int startColor, int endColor, float radius,
            int strokeColor, float strokeWidth) {
        this.color = Color.WHITE;
        this.gradientStartColor = startColor;
        this.gradientEndColor = endColor;
        this.gradient = true;
        this.radius = radius;
        this.strokeColor = strokeColor;
        this.strokeWidth = Math.max(0f, strokeWidth);
        paint.setStyle(Paint.Style.FILL);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(this.strokeWidth);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        int width = bounds.width();
        int height = bounds.height();
        int baseAlpha = gradient
                ? Math.min(Color.alpha(gradientStartColor), Color.alpha(gradientEndColor))
                : Color.alpha(color);
        int effectiveAlpha = baseAlpha * alpha / 255;
        int effectiveStrokeAlpha = Color.alpha(strokeColor) * alpha / 255;
        boolean drawFill = effectiveAlpha > 0;
        boolean drawStroke = strokeWidth > 0f && effectiveStrokeAlpha > 0;
        if (width <= 0 || height <= 0 || (!drawFill && !drawStroke)) {
            return;
        }
        boolean smooth = ModuleSettings.current().smoothCorners();
        if (width != cachedWidth || height != cachedHeight || smooth != cachedSmooth) {
            cachedSmooth = smooth;
            ContinuousCornerShape.build(path, width, height, radius);
            if (strokeWidth > 0f) {
                int innerWidth = Math.max(1, Math.round(width - strokeWidth));
                int innerHeight = Math.max(1, Math.round(height - strokeWidth));
                ContinuousCornerShape.build(strokePath, innerWidth, innerHeight,
                        Math.max(0f, radius - strokeWidth / 2f));
            }
            if (gradient) {
                shader = new LinearGradient(0, 0, 0, height,
                        gradientStartColor, gradientEndColor, Shader.TileMode.CLAMP);
            }
            cachedWidth = width;
            cachedHeight = height;
        }
        int save = canvas.save();
        canvas.translate(bounds.left, bounds.top);
        if (drawFill) {
            if (gradient) {
                paint.setShader(shader);
                paint.setColor(Color.WHITE);
            } else {
                paint.setShader(null);
                paint.setColor(color);
            }
            paint.setAlpha(effectiveAlpha);
            paint.setColorFilter(colorFilter);
            canvas.drawPath(path, paint);
        }
        if (drawStroke) {
            strokePaint.setColor(strokeColor);
            strokePaint.setAlpha(effectiveStrokeAlpha);
            strokePaint.setColorFilter(colorFilter);
            canvas.translate(strokeWidth / 2f, strokeWidth / 2f);
            canvas.drawPath(strokePath, strokePaint);
        }
        canvas.restoreToCount(save);
    }

    @Override
    public void setAlpha(int alpha) {
        if (this.alpha != alpha) {
            this.alpha = alpha;
            invalidateSelf();
        }
    }

    @Override
    public int getAlpha() {
        return alpha;
    }

    @Override
    public void setColorFilter(ColorFilter colorFilter) {
        if (this.colorFilter != colorFilter) {
            this.colorFilter = colorFilter;
            invalidateSelf();
        }
    }

    @Override
    public ColorFilter getColorFilter() {
        return colorFilter;
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
