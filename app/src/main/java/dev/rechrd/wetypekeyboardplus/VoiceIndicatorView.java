package dev.rechrd.wetypekeyboardplus;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.Shader;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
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
    private final Paint voiceShadowPaint;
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
    private final TextPaint noticePaint;
    private final String noticeText;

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

    private final boolean languageIndicator;

    VoiceIndicatorView(Context context, Bitmap icon, int capsuleWidth, int capsuleHeight) {
        this(context, icon, capsuleWidth, capsuleHeight, false);
    }

    VoiceIndicatorView(Context context, Bitmap icon, int capsuleWidth, int capsuleHeight,
            boolean languageIndicator) {
        this(context, icon, capsuleWidth, capsuleHeight, languageIndicator, null);
    }

    static VoiceIndicatorView forNotice(Context context, String text, int height, int availableWidth) {
        return forNotice(context, text, null, height, availableWidth);
    }

    static VoiceIndicatorView forNotice(Context context, String text, Bitmap icon, int height,
            int availableWidth) {
        float padding = noticePadding(context, height);
        TextPaint paint = noticePaint(context, height);
        int maxWidth = Math.max(1, availableWidth
                - Math.round(2f * height * VoiceCapsuleMotion.SHADOW_PADDING_FACTOR) - 2);
        int width = Math.min(maxWidth, Math.max(height,
                (int) Math.ceil(paint.measureText(text) + 2f * padding + noticeIconSpace(icon, height))));
        return new VoiceIndicatorView(context, icon, width, height, true, text);
    }

    private static float noticeIconSpace(Bitmap icon, int height) {
        return icon == null ? 0f : height * 0.64f;
    }

    private static TextPaint noticePaint(Context context, int height) {
        TextPaint paint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        float scaled = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14,
                context.getResources().getDisplayMetrics());
        paint.setTextSize(Math.min(scaled, height * 0.55f));
        paint.setTextAlign(Paint.Align.CENTER);
        return paint;
    }

    private static float noticePadding(Context context, int height) {
        return Math.min(height * 0.5f, 14f * context.getResources().getDisplayMetrics().density);
    }

    private VoiceIndicatorView(Context context, Bitmap icon, int capsuleWidth, int capsuleHeight,
            boolean languageIndicator, String text) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        this.capsuleWidth = Math.max(1, capsuleWidth);
        this.capsuleHeight = Math.max(1, capsuleHeight);
        capsuleScale = this.capsuleHeight / (VoiceCapsuleMotion.DESIGN_HEIGHT_DP * density);
        micIcon = icon;
        noticePaint = text == null ? null : noticePaint(context, this.capsuleHeight);
        noticeText = text == null ? null : TextUtils.ellipsize(text, noticePaint,
                Math.max(0f, this.capsuleWidth - 2f * noticePadding(context, this.capsuleHeight)
                        - noticeIconSpace(icon, this.capsuleHeight)),
                TextUtils.TruncateAt.END).toString();
        this.languageIndicator = languageIndicator;
        if (icon != null) {
            micSrc.set(0, 0, icon.getWidth(), icon.getHeight());
        }
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        fillPaint.setStyle(Paint.Style.FILL);
        float shadowRadius = this.capsuleHeight * VoiceCapsuleMotion.SHADOW_RADIUS_FACTOR;
        if (languageIndicator) {
            voiceShadowPaint = null;
            fillPaint.setShadowLayer(shadowRadius, 0f,
                    this.capsuleHeight * VoiceCapsuleMotion.SHADOW_OFFSET_FACTOR, 0x26000000);
        } else {
            // A separate blurred mask keeps the shadow independent of the green gradient.
            voiceShadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            voiceShadowPaint.setColor(0x26000000);
            voiceShadowPaint.setMaskFilter(new BlurMaskFilter(shadowRadius, BlurMaskFilter.Blur.NORMAL));
        }
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(Math.max(1f,
                this.capsuleHeight * (2f / VoiceCapsuleMotion.DESIGN_HEIGHT_DP)));
        borderPaint.setColor(0x1A000000);
        barPaint.setStyle(Paint.Style.FILL);
        micPaint.setColorFilter(new PorterDuffColorFilter(!languageIndicator ? Color.WHITE : 0xFF23C891,
                PorterDuff.Mode.SRC_IN));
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

    void addTouchableRegion(Region region) {
        if (getWidth() == 0 || getHeight() == 0) {
            return;
        }
        int[] position = new int[2];
        getLocationInWindow(position);
        int left = position[0] + (getWidth() - capsuleWidth) / 2;
        int top = position[1] + (getHeight() - capsuleHeight) / 2;
        region.union(new Rect(left, top, left + capsuleWidth, top + capsuleHeight));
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
        if (languageIndicator) {
            return;
        }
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
        if (languageIndicator) {
            boolean night = CandidateLook.isDark(getContext());
            FloatingToolbarView.applyCapsuleColors(fillPaint, borderPaint, night, density);
        }
        if (voiceShadowPaint != null) {
            int saved = canvas.save();
            canvas.translate(0f, capsuleHeight * VoiceCapsuleMotion.SHADOW_OFFSET_FACTOR);
            canvas.drawRoundRect(capsuleRect, radius, radius, voiceShadowPaint);
            canvas.restoreToCount(saved);
        }
        canvas.drawRoundRect(capsuleRect, radius, radius, fillPaint);
        VoiceCapsuleMotion.Sample sample =
                new VoiceCapsuleMotion.Sample(transition, waveformProgress);
        capsuleClip.reset();
        capsuleClip.addRoundRect(capsuleRect, radius, radius, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(capsuleClip);
        if (!languageIndicator) {
            drawBars(canvas, centerX, centerY, true, sample);
            drawBars(canvas, centerX, centerY, false, sample);
        }
        if (noticeText == null) {
            drawMic(canvas, centerX, centerY);
        } else {
            int color = CandidateLook.isDark(getContext())
                    ? CandidateLook.DARK_MAIN_TEXT_COLOR : CandidateLook.MAIN_TEXT_COLOR;
            noticePaint.setColor(color);
            float baseline = centerY - (noticePaint.ascent() + noticePaint.descent()) / 2f;
            float iconSpace = noticeIconSpace(micIcon, capsuleHeight);
            float textX = centerX + iconSpace / 2f;
            if (micIcon != null) {
                if (micPaint.getColor() != color) {
                    micPaint.setColor(color);
                    micPaint.setColorFilter(new PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN));
                }
                float iconCenter = textX - noticePaint.measureText(noticeText) / 2f
                        - capsuleHeight * 0.4f;
                drawIcon(canvas, iconCenter, centerY, capsuleHeight * 0.48f);
            }
            canvas.drawText(noticeText, textX, baseline, noticePaint);
        }
        canvas.restore();
        float borderInset = languageIndicator ? borderPaint.getStrokeWidth() / 2f
                : Math.max(1f, capsuleHeight / VoiceCapsuleMotion.DESIGN_HEIGHT_DP);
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

    int capsuleWidth() {
        return capsuleWidth;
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
        drawIcon(canvas, centerX, centerY, capsuleHeight
                * (!languageIndicator ? VoiceCapsuleMotion.MIC_BOX_FACTOR : 0.8f));
    }

    private void drawIcon(Canvas canvas, float centerX, float centerY, float size) {
        if (micIcon == null || micIcon.isRecycled()) {
            return;
        }
        float scale = IconFit.scaleInSquare(micSrc.width(), micSrc.height(), size);
        float halfWidth = micSrc.width() * scale / 2f;
        float halfHeight = micSrc.height() * scale / 2f;
        micDst.set(centerX - halfWidth, centerY - halfHeight,
                centerX + halfWidth, centerY + halfHeight);
        canvas.drawBitmap(micIcon, micSrc, micDst, micPaint);
    }
}
