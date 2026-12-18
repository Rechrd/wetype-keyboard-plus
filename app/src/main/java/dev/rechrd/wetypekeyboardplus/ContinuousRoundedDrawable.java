package dev.rechrd.wetypekeyboardplus;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

final class ContinuousRoundedDrawable extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final float radius;
    private final int color;
    private int alpha = 255;
    private int cachedWidth;
    private int cachedHeight;
    private ColorFilter colorFilter;

    ContinuousRoundedDrawable(int color, float radius) {
        this.color = color;
        this.radius = radius;
        paint.setStyle(Paint.Style.FILL);
    }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        int width = bounds.width();
        int height = bounds.height();
        int effectiveAlpha = Color.alpha(color) * alpha / 255;
        if (width <= 0 || height <= 0 || effectiveAlpha == 0) {
            return;
        }
        if (width != cachedWidth || height != cachedHeight) {
            ContinuousCornerShape.build(path, width, height, radius);
            cachedWidth = width;
            cachedHeight = height;
        }
        paint.setColor(color);
        paint.setAlpha(effectiveAlpha);
        paint.setColorFilter(colorFilter);
        int save = canvas.save();
        canvas.translate(bounds.left, bounds.top);
        canvas.drawPath(path, paint);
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
