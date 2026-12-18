package dev.rechrd.wetypekeyboardplus;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.View;

final class VoiceIndicatorView extends View {
    private static final long ENTER_MS = 250L;
    private static final long EXIT_MS = 250L;
    private static final long WAVE_TRANSITION_MS =
            Math.round(VoiceCapsuleMotion.TRANSITION_S * 1000.0);

    private static final int STATE_IDLE = 0;
    private static final int STATE_ENTERING = 1;
    private static final int STATE_VISIBLE = 2;
    private static final int STATE_EXITING = 3;

    private final float density;
    private final int capsuleWidth;
    private final int capsuleHeight;
    private final float capsuleScale;
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint micPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF capsuleRect = new RectF();
    private final Path capsuleClip = new Path();
    private final RectF borderRect = new RectF();
    private final RectF barRect = new RectF();
    private final RectF micDst = new RectF();
    private final Rect micSrc = new Rect();
    private final Bitmap micIcon;

    private int state = STATE_IDLE;
    private long enterStartMs;
    private long exitStartMs;
    private long waveStartMs;
    private long lastTickMs;
    private float enterFromAlpha;
    private float exitFromAlpha;
    private float alpha;
    private float widthScale = VoiceCapsuleMotion.MIN_EXPAND_SCALE;
    private float enterFromScale = VoiceCapsuleMotion.MIN_EXPAND_SCALE;
    private float exitFromScale = 1f;
    private float transition;
    private float waveformProgress;
    private boolean waveActive;
    private Runnable exitDone;
    private boolean attached;
    private boolean frameScheduled;

    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            frameScheduled = false;
            if (attached) {
                tick();
            }
        }
    };

    VoiceIndicatorView(Context context, Bitmap icon, int capsuleWidth, int capsuleHeight) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        this.capsuleWidth = Math.max(1, capsuleWidth);
        this.capsuleHeight = Math.max(1, capsuleHeight);
        capsuleScale = this.capsuleHeight / (VoiceCapsuleMotion.DESIGN_HEIGHT_DP * density);
        micIcon = icon;
        if (icon != null) {
            micSrc.set(0, 0, icon.getWidth(), icon.getHeight());
        }
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        fillPaint.setStyle(Paint.Style.FILL);
        fillPaint.setShadowLayer(
                this.capsuleHeight * VoiceCapsuleMotion.SHADOW_RADIUS_FACTOR,
                0f,
                this.capsuleHeight * VoiceCapsuleMotion.SHADOW_OFFSET_FACTOR,
                0x33000000);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(Math.max(1f,
                this.capsuleHeight * (2f / VoiceCapsuleMotion.DESIGN_HEIGHT_DP)));
        borderPaint.setColor(0x1A000000);
        barPaint.setStyle(Paint.Style.FILL);
        micPaint.setColorFilter(new PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN));
        setClickable(false);
        setFocusable(false);
        setFocusableInTouchMode(false);
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        setVisibility(INVISIBLE);
    }

    void reveal() {
        if (state == STATE_ENTERING || state == STATE_VISIBLE) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        if (state == STATE_EXITING) {
            enterFromAlpha = alpha;
            enterFromScale = widthScale;
        } else {
            alpha = 0f;
            enterFromAlpha = 0f;
            widthScale = VoiceCapsuleMotion.MIN_EXPAND_SCALE;
            enterFromScale = widthScale;
        }
        waveActive = false;
        waveStartMs = now;
        lastTickMs = now;
        transition = 0f;
        waveformProgress = 0f;
        enterStartMs = now;
        exitDone = null;
        state = STATE_ENTERING;
        setVisibility(VISIBLE);
        scheduleFrame();
    }

    void setWaveActive(boolean active) {
        if (waveActive == active) {
            return;
        }
        waveActive = active;
        long now = SystemClock.uptimeMillis();
        if (active) {
            waveStartMs = now;
        }
        lastTickMs = now;
        scheduleFrame();
    }

    void dismiss(Runnable onComplete) {
        if (state == STATE_EXITING) {
            return;
        }
        if (state == STATE_IDLE) {
            if (onComplete != null) {
                onComplete.run();
            }
            return;
        }
        long now = SystemClock.uptimeMillis();
        exitFromAlpha = alpha;
        exitFromScale = widthScale;
        exitStartMs = now;
        lastTickMs = now;
        exitDone = onComplete;
        state = STATE_EXITING;
        scheduleFrame();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        attached = true;
        scheduleFrame();
    }

    @Override
    protected void onDetachedFromWindow() {
        attached = false;
        state = STATE_IDLE;
        waveActive = false;
        transition = 0f;
        waveformProgress = 0f;
        widthScale = VoiceCapsuleMotion.MIN_EXPAND_SCALE;
        enterFromScale = widthScale;
        exitFromScale = 1f;
        exitDone = null;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        float centerX = w / 2f;
        float centerY = h / 2f;
        float top = centerY - capsuleHeight / 2f;
        float bottom = centerY + capsuleHeight / 2f;
        fillPaint.setShader(new LinearGradient(centerX, top, centerX, bottom,
                0xFF00D48E, 0xFF23C891, Shader.TileMode.CLAMP));
    }

    private void scheduleFrame() {
        if (!attached || frameScheduled || state == STATE_IDLE) {
            return;
        }
        frameScheduled = true;
        Choreographer.getInstance().postFrameCallback(frameCallback);
    }

    private void tick() {
        long now = SystemClock.uptimeMillis();
        long delta = lastTickMs > 0L ? Math.max(0L, now - lastTickMs) : 0L;
        lastTickMs = now;
        float target = waveActive ? 1f : 0f;
        if (transition != target) {
            float step = delta / (float) WAVE_TRANSITION_MS;
            if (transition < target) {
                transition = Math.min(target, transition + step);
            } else {
                transition = Math.max(target, transition - step);
            }
        }
        if (waveActive) {
            waveformProgress = VoiceCapsuleMotion.waveProgress(now - waveStartMs);
        }
        if (state == STATE_ENTERING) {
            float p = clamp01((now - enterStartMs) / (float) ENTER_MS);
            alpha = enterFromAlpha + (1f - enterFromAlpha) * p;
            widthScale = enterFromScale
                    + (1f - enterFromScale) * VoiceCapsuleMotion.expandEase(p);
            if (p >= 1f) {
                state = STATE_VISIBLE;
                alpha = 1f;
                widthScale = 1f;
            }
        } else if (state == STATE_VISIBLE) {
            alpha = 1f;
            widthScale = 1f;
        } else if (state == STATE_EXITING) {
            float p = clamp01((now - exitStartMs) / (float) EXIT_MS);
            alpha = exitFromAlpha * (1f - p);
            widthScale = exitFromScale
                    + (VoiceCapsuleMotion.MIN_EXPAND_SCALE - exitFromScale) * p;
            if (p >= 1f) {
                state = STATE_IDLE;
                alpha = 0f;
                widthScale = VoiceCapsuleMotion.MIN_EXPAND_SCALE;
                Runnable done = exitDone;
                exitDone = null;
                invalidate();
                if (done != null) {
                    done.run();
                }
                return;
            }
        }
        invalidate();
        if (state == STATE_ENTERING || state == STATE_EXITING
                || waveActive || transition > 0f) {
            scheduleFrame();
        }
    }

    private static float clamp01(float value) {
        return value < 0f ? 0f : (value > 1f ? 1f : value);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float width = getWidth();
        float height = getHeight();
        if (width <= 0f || height <= 0f) {
            return;
        }
        int alphaByte = Math.round(clamp01(alpha) * 255f);
        if (alphaByte <= 0) {
            return;
        }
        float centerX = width / 2f;
        float centerY = height / 2f;
        float radius = capsuleHeight / 2f;
        int layer = alphaByte < 255
                ? canvas.saveLayerAlpha(0f, 0f, width, height, alphaByte)
                : -1;
        float pillWidth = capsuleWidth * widthScale;
        capsuleRect.set(
                centerX - pillWidth / 2f,
                centerY - radius,
                centerX + pillWidth / 2f,
                centerY + radius);
        canvas.drawRoundRect(capsuleRect, radius, radius, fillPaint);
        VoiceCapsuleMotion.Sample sample =
                new VoiceCapsuleMotion.Sample(transition, waveformProgress);
        capsuleClip.reset();
        capsuleClip.addRoundRect(capsuleRect, radius, radius, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(capsuleClip);
        drawBars(canvas, centerX, centerY, true, sample);
        drawMic(canvas, centerX, centerY);
        drawBars(canvas, centerX, centerY, false, sample);
        canvas.restore();
        float borderInset = Math.max(1f,
                capsuleHeight / VoiceCapsuleMotion.DESIGN_HEIGHT_DP);
        borderRect.set(
                capsuleRect.left + borderInset,
                capsuleRect.top + borderInset,
                capsuleRect.right - borderInset,
                capsuleRect.bottom - borderInset);
        canvas.drawRoundRect(borderRect, radius, radius, borderPaint);
        if (layer >= 0) {
            canvas.restoreToCount(layer);
        }
    }

    private void drawBars(Canvas canvas, float centerX, float centerY, boolean left,
                          VoiceCapsuleMotion.Sample sample) {
        float transition = sample.transition;
        float spacing = VoiceCapsuleMotion.barSpacingDp(transition) * density * capsuleScale;
        float barWidth = VoiceCapsuleMotion.barWidthDp(transition) * density * capsuleScale;
        float corner = VoiceCapsuleMotion.barCornerDp(transition) * density * capsuleScale;
        float step = spacing + barWidth;
        float origin;
        if (left) {
            origin = centerX
                    - (VoiceCapsuleMotion.ICON_SIZE_DP / 2f + VoiceCapsuleMotion.ICON_BAR_GAP_DP)
                    * density * capsuleScale
                    - (4f * barWidth + 3f * spacing);
        } else {
            origin = centerX
                    + (VoiceCapsuleMotion.ICON_SIZE_DP / 2f + VoiceCapsuleMotion.ICON_BAR_GAP_DP)
                    * density * capsuleScale;
        }
        for (int i = 0; i < 4; i++) {
            float barHeight = VoiceCapsuleMotion.barHeightDp(left, i, sample.waveformProgress, transition)
                    * density * capsuleScale;
            float x = origin + i * step;
            float top = centerY - barHeight / 2f;
            barRect.set(x, top, x + barWidth, top + barHeight);
            barPaint.setColor(Color.WHITE);
            barPaint.setAlpha(Math.round(clamp01(VoiceCapsuleMotion.barAlpha(left, i, transition)) * 255f));
            canvas.drawRoundRect(barRect, corner, corner, barPaint);
        }
    }

    private void drawMic(Canvas canvas, float centerX, float centerY) {
        if (micIcon == null || micIcon.isRecycled()) {
            return;
        }
        float half = capsuleHeight * VoiceCapsuleMotion.MIC_BOX_FACTOR / 2f;
        micDst.set(centerX - half, centerY - half, centerX + half, centerY + half);
        canvas.drawBitmap(micIcon, micSrc, micDst, micPaint);
    }
}
