package dev.rechrd.wetypekeyboardplus;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

final class HandwritingPanel extends FrameLayout {
    private static final int CAPSULE_SIDE_MARGIN_DP = 12;

    private final HandwritingEngine engine;
    private final Predicate<String> commit;
    private final Consumer<RectF> onCandidateDocked;
    private final Consumer<Boolean> onDraftChanged;
    private final ClipboardPanelView.Palette palette;
    private final LinearLayout candidates;
    private final CandidateCapsule candidateCapsule;
    private final HorizontalScrollView strip;
    private final Pad pad;
    private final int dockInset;
    private int revision;
    private float capsuleHorizontal = 0.5f;
    private float capsuleVertical = 1f;

    HandwritingPanel(Context context, HandwritingEngine engine, Predicate<String> commit,
            Consumer<RectF> onCandidateDocked, Consumer<Boolean> onDraftChanged) {
        super(context);
        this.engine = engine;
        this.commit = commit;
        this.onCandidateDocked = onCandidateDocked;
        this.onDraftChanged = onDraftChanged;
        dockInset = dp(FloatingToolbarView.HANDWRITING_DOCK_INSET_DP);
        boolean dark = CandidateLook.isDark(context);
        palette = ClipboardPanelView.Palette.of(dark);
        setClipChildren(false);
        setBackgroundColor(0x40FFFFFF);
        pad = new Pad(context);
        addView(pad, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        candidateCapsule = new CandidateCapsule(context);
        strip = new HorizontalScrollView(context);
        strip.setHorizontalScrollBarEnabled(false);
        strip.setHorizontalFadingEdgeEnabled(true);
        strip.setFadingEdgeLength(dp(16));
        strip.setPadding(dp(12), 0, dp(12), 0);
        candidates = new LinearLayout(context);
        candidates.setGravity(Gravity.CENTER_VERTICAL);
        strip.addView(candidates);
        LayoutParams scrollBounds = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        candidateCapsule.addView(strip, scrollBounds);
        LayoutParams bounds = new LayoutParams(LayoutParams.WRAP_CONTENT,
                FloatingToolbarView.collapsedSizePx(getResources().getDisplayMetrics().density),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        bounds.setMargins(dp(CAPSULE_SIDE_MARGIN_DP), 0, dp(CAPSULE_SIDE_MARGIN_DP), dockInset);
        addView(candidateCapsule, bounds);
        candidateCapsule.setVisibility(GONE);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        RectF dock = candidateDockBounds();
        if (dock != null) {
            candidateCapsule.animate().cancel();
            candidateCapsule.setX(dock.left - candidateCapsule.shadowPad);
            candidateCapsule.setY(dock.top - candidateCapsule.shadowPad);
            onCandidateDocked.accept(dock);
        }
    }

    private int capsuleTravelX() {
        return Math.max(0, getWidth() - candidateCapsule.getWidth() - 2 * dp(CAPSULE_SIDE_MARGIN_DP));
    }

    private int capsuleTravelY() {
        return Math.max(0, getHeight() - candidateCapsule.getHeight() - 2 * dockInset);
    }

    RectF candidateDockBounds() {
        if (candidateCapsule.getVisibility() != VISIBLE
                || candidateCapsule.getWidth() == 0 || candidateCapsule.dragging) {
            return null;
        }
        float x = dp(CAPSULE_SIDE_MARGIN_DP) + capsuleHorizontal * capsuleTravelX();
        float y = dockInset + capsuleVertical * capsuleTravelY();
        int pad = candidateCapsule.shadowPad;
        return new RectF(x + pad, y + pad,
                x + candidateCapsule.getWidth() - pad, y + candidateCapsule.getHeight() - pad);
    }

    private void snapCapsule() {
        float y = candidateCapsule.getY() - dockInset;
        int travelX = capsuleTravelX();
        int travelY = capsuleTravelY();
        capsuleVertical = y < travelY / 2f ? 0f : 1f;
        candidateCapsule.animate()
                .x(dp(CAPSULE_SIDE_MARGIN_DP) + capsuleHorizontal * travelX)
                .y(dockInset + capsuleVertical * travelY)
                .setDuration(FloatingToolbarView.SNAP_DURATION_MS)
                .setInterpolator(new DecelerateInterpolator())
                .start();
        onCandidateDocked.accept(candidateDockBounds());
    }

    int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void recognize() {
        // WeType accumulates strokes in the handwriting session, so submit each stroke once.
        List<HandwritingEngine.Point> stroke = List.copyOf(pad.points);
        pad.points.clear();
        if (stroke.isEmpty()) {
            return;
        }
        int request = ++revision;
        engine.recognize(stroke, request, (received, words) -> {
            if (isAttachedToWindow() && received == revision) {
                showCandidates(words);
            }
        });
    }

    private void showCandidates(List<String> words) {
        candidates.removeAllViews();
        strip.scrollTo(0, 0);
        candidateCapsule.setVisibility(words == null || !words.isEmpty() ? VISIBLE : GONE);
        if (words == null) {
            TextView unavailable = new TextView(getContext());
            unavailable.setText("手写识别暂不可用");
            unavailable.setTextColor(palette.textSecondary);
            unavailable.setPadding(dp(12), 0, dp(12), 0);
            candidates.addView(unavailable);
            return;
        }
        for (String word : words) {
            TextView chip = new TextView(getContext());
            chip.setText(word);
            chip.setTextSize(19);
            chip.setTextColor(palette.textPrimary);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dp(12), 0, dp(12), 0);
            chip.setMinWidth(dp(42));
            GradientDrawable pressMask = new GradientDrawable();
            pressMask.setColor(0xFFFFFFFF);
            pressMask.setCornerRadius(dp(15));
            chip.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.pressedControlBg),
                    null, pressMask));
            chip.setOnClickListener(view -> {
                if (commit.test(word)) {
                    clearDraft();
                }
            });
            candidates.addView(chip, new LinearLayout.LayoutParams(
                    LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
        }
    }

    boolean clearDraft() {
        if (pad.ink.isEmpty() && candidateCapsule.getVisibility() != VISIBLE) {
            return false;
        }
        revision++;
        showCandidates(List.of());
        pad.clear();
        engine.clear();
        onDraftChanged.accept(false);
        return true;
    }

    void dispose() {
        revision++;
        engine.clear();
    }

    private final class CandidateCapsule extends FrameLayout {
        private final int touchSlop;
        private final int shadowPad = dp(FloatingToolbarView.SHADOW_PAD_DP);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF body = new RectF();
        private float downX;
        private float downY;
        private float startX;
        private float startY;
        private boolean dragging;
        private boolean scrolling;

        CandidateCapsule(Context context) {
            super(context);
            touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
            setPadding(shadowPad, shadowPad, shadowPad, shadowPad);
            setWillNotDraw(false);
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            border.setStyle(Paint.Style.STROKE);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int available = MeasureSpec.getSize(widthMeasureSpec);
            int sideMargin = dp(CAPSULE_SIDE_MARGIN_DP);
            int screenWidth = available + 2 * sideMargin;
            int halfScreenWithShadow = Math.round(screenWidth * 0.5f) + 2 * shadowPad;
            float density = getResources().getDisplayMetrics().density;
            int reserve = FloatingToolbarView.handwritingExitSideSpacePx(density) - sideMargin - shadowPad;
            // Leave room for the exit button on at least one side even when centered.
            int widthWithClearance = Math.max(dp(80), available - 2 * reserve);
            int width = Math.min(available, Math.min(halfScreenWithShadow, widthWithClearance));
            super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightMeasureSpec);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            body.set(shadowPad, shadowPad, getWidth() - shadowPad, getHeight() - shadowPad);
            float density = getResources().getDisplayMetrics().density;
            FloatingToolbarView.drawCapsuleSurface(canvas, body, fill, border,
                    CandidateLook.isDark(getContext()), density);
            float inset = border.getStrokeWidth() / 2f;
            body.inset(inset, inset);
            float radius = Math.min(body.width(), body.height()) / 2f + inset;
            canvas.drawRoundRect(body, radius, radius, border);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                if (!FloatingToolbarView.insideCapsule(event.getX() - shadowPad, event.getY() - shadowPad,
                        getWidth() - 2f * shadowPad, getHeight() - 2f * shadowPad)) {
                    return false;
                }
                downX = event.getRawX();
                downY = event.getRawY();
                startX = getX();
                startY = getY();
                dragging = false;
                scrolling = false;
                super.dispatchTouchEvent(event);
                return true;
            }
            if (action == MotionEvent.ACTION_MOVE && !scrolling) {
                float dx = event.getRawX() - downX;
                float dy = event.getRawY() - downY;
                if (!dragging && Math.hypot(dx, dy) > touchSlop) {
                    boolean held = event.getEventTime() - event.getDownTime() >= ViewConfiguration.getLongPressTimeout();
                    boolean overflow = strip.canScrollHorizontally(-1) || strip.canScrollHorizontally(1);
                    scrolling = !held && overflow && Math.abs(dx) >= 3f * Math.abs(dy);
                    if (!scrolling) {
                        animate().cancel();
                        startX = getX();
                        startY = getY();
                        dragging = true;
                        MotionEvent cancel = MotionEvent.obtain(event);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(cancel);
                        cancel.recycle();
                    }
                }
                if (dragging) {
                    int travelX = capsuleTravelX();
                    int travelY = capsuleTravelY();
                    int sideMargin = dp(CAPSULE_SIDE_MARGIN_DP);
                    float x = Math.max(0f, Math.min(travelX, startX + dx - sideMargin));
                    float y = Math.max(0f, Math.min(travelY, startY + dy - dockInset));
                    capsuleHorizontal = travelX == 0 ? 0.5f : x / travelX;
                    capsuleVertical = travelY == 0 ? 1f : y / travelY;
                    setX(sideMargin + x);
                    setY(dockInset + y);
                    return true;
                }
            }
            if (dragging) {
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    dragging = false;
                    snapCapsule();
                }
                return true;
            }
            return super.dispatchTouchEvent(event);
        }
    }

    private final class Pad extends View {
        private final ArrayList<HandwritingEngine.Point> points = new ArrayList<>();
        private final Path ink = new Path();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int stroke = -1;
        private int pointer = -1;
        private long start;

        Pad(Context context) {
            super(context);
            setContentDescription("手写区");
            paint.setColor(palette.textPrimary);
            paint.setShadowLayer(dp(1), 0, 0, CandidateLook.isDark(context) ? 0xCC000000 : 0xCCFFFFFF);
            paint.setStrokeWidth(dp(3));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawPath(ink, paint);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                pointer = event.getPointerId(0);
                if (stroke == -1) {
                    start = event.getEventTime();
                }
                stroke++;
                add(event.getX(), event.getY(), event.getEventTime(), true);
                if (stroke == 0) {
                    onDraftChanged.accept(true);
                }
            } else if (action == MotionEvent.ACTION_MOVE) {
                int index = event.findPointerIndex(pointer);
                if (index >= 0) {
                    for (int i = 0; i < event.getHistorySize(); i++) {
                        add(event.getHistoricalX(index, i), event.getHistoricalY(index, i),
                                event.getHistoricalEventTime(i), false);
                    }
                    add(event.getX(index), event.getY(index), event.getEventTime(), false);
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
                int index = event.getActionIndex();
                if (event.getPointerId(index) == pointer) {
                    add(event.getX(index), event.getY(index), event.getEventTime(), false);
                    pointer = -1;
                    performClick();
                    recognize();
                }
            } else if (action == MotionEvent.ACTION_CANCEL) {
                points.clear();
                pointer = -1;
            }
            return true;
        }

        @Override
        public boolean performClick() {
            return super.performClick();
        }

        private void add(float x, float y, long at, boolean first) {
            if (points.size() >= 8192) {
                return;
            }
            x = Math.max(0, Math.min(x, getWidth()));
            y = Math.max(0, Math.min(y, getHeight()));
            points.add(new HandwritingEngine.Point(x, y, stroke, (int) (at - start)));
            if (first) {
                ink.moveTo(x, y);
                ink.lineTo(x + 0.1f, y);
            } else {
                ink.lineTo(x, y);
            }
            invalidate();
        }

        void clear() {
            points.clear();
            ink.reset();
            stroke = -1;
            pointer = -1;
            invalidate();
        }
    }
}
