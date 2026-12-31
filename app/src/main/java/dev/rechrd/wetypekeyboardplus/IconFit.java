package dev.rechrd.wetypekeyboardplus;

import android.graphics.Bitmap;
import android.graphics.Rect;

final class IconFit {
    private IconFit() {}

    static float scaleInSquare(int width, int height, float size) {
        return size / Math.max(width, height);
    }

    static Rect visibleBounds(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) {
            return new Rect();
        }
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        int left = width;
        int top = height;
        int right = 0;
        int bottom = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if ((pixels[y * width + x] >>> 24) > 24) {
                    left = Math.min(left, x);
                    top = Math.min(top, y);
                    right = Math.max(right, x + 1);
                    bottom = Math.max(bottom, y + 1);
                }
            }
        }
        return right > left && bottom > top ? new Rect(left, top, right, bottom)
                : new Rect(0, 0, width, height);
    }

    /** Adjust only the edges of an existing monochrome glyph, in its original bitmap bounds. */
    static Bitmap adjustStrokeWeight(Bitmap source, Rect visible, float adjustment) {
        if (source == null || source.isRecycled() || adjustment == 0f || visible.isEmpty()) {
            return source;
        }
        int width = source.getWidth();
        int height = source.getHeight();
        int[] original = new int[width * height];
        int[] adjusted = new int[original.length];
        source.getPixels(original, 0, width, 0, 0, width, height);
        float radius = Math.abs(adjustment) * Math.max(visible.width(), visible.height());
        int reach = (int) Math.ceil(radius);
        boolean thicker = adjustment > 0f;
        float[][] weights = new float[2 * reach + 1][2 * reach + 1];
        for (int dy = -reach; dy <= reach; dy++) {
            for (int dx = -reach; dx <= reach; dx++) {
                weights[dy + reach][dx + reach] = (float) Math.max(0, Math.min(1,
                        radius + 1 - Math.hypot(dx, dy)));
            }
        }
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                int originalAlpha = original[index] >>> 24;
                int alpha = originalAlpha;
                int color = original[index];
                for (int dy = -reach; dy <= reach; dy++) {
                    for (int dx = -reach; dx <= reach; dx++) {
                        int sampleX = x + dx;
                        int sampleY = y + dy;
                        int sample = sampleX < 0 || sampleX >= width || sampleY < 0 || sampleY >= height
                                ? 0 : original[sampleY * width + sampleX];
                        int edge = Math.round(originalAlpha
                                + ((sample >>> 24) - originalAlpha) * weights[dy + reach][dx + reach]);
                        if (thicker ? edge > alpha : edge < alpha) {
                            alpha = edge;
                            if (thicker) {
                                color = sample;
                            }
                        }
                    }
                }
                adjusted[index] = (alpha << 24) | (color & 0x00FFFFFF);
            }
        }
        return Bitmap.createBitmap(adjusted, width, height, Bitmap.Config.ARGB_8888);
    }

    static final class Bounds {
        final int left, top, right, bottom;

        Bounds(int left, int top, int right, int bottom) {
            this.left = left;
            this.top = top;
            this.right = right;
            this.bottom = bottom;
        }
    }

    /** Fit an existing vector's full viewport without cropping or distortion. */
    static Bounds centeredBounds(int sourceWidth, int sourceHeight, int slotWidth, int slotHeight) {
        if (sourceWidth <= 0 || sourceHeight <= 0 || slotWidth <= 0 || slotHeight <= 0) {
            return null;
        }
        float scale = Math.min(slotWidth / (float) sourceWidth, slotHeight / (float) sourceHeight);
        int width = Math.max(1, Math.min(slotWidth, Math.round(sourceWidth * scale)));
        int height = Math.max(1, Math.min(slotHeight, Math.round(sourceHeight * scale)));
        int left = (slotWidth - width) / 2;
        int top = (slotHeight - height) / 2;
        return new Bounds(left, top, left + width, top + height);
    }
}
