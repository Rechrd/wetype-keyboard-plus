package dev.rechrd.wetypekeyboardplus;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.Interpolator;

final class FloatingToolbarView extends View {
    static final float BAR_HEIGHT_DP = 56f;
    static final float SHADOW_PAD_DP = 14f;
    static final int EDGE_LEFT = 0;
    static final int EDGE_TOP = 1;
    static final int EDGE_RIGHT = 2;
    static final int EDGE_BOTTOM = 3;
    static final int DEFAULT_EDGE = EDGE_BOTTOM;
    static final float DEFAULT_OFFSET = 1f;
    private static final float ICON_SIZE_DP = 28f;
    // Match visible silhouettes and stroke weight to the unscaled phrase cube,
    // not bitmap dimensions or identical width/height. The green keyboard and
    // the already comparable symbol and phrase icons keep their original size.
    static final float LANGUAGE_FALLBACK_SCALE = 1.20f;
    private static final float LANGUAGE_CHINESE_SCALE = 1.15f;
    private static final float LANGUAGE_ENGLISH_SCALE = 1.10f;
    private static final float MIC_FILE_TRANSFER_SCALE = 1.17f;
    private static final float CLIPBOARD_OPTICAL_SCALE = 1.20f;
    private static final float PRESS_HALO_MARGIN_DP = 6f;
    private static final float PRESS_LOGO_INSET_DP = 1f;
    private static final long PRESS_FADE_IN_MS = 90L;
    private static final long PRESS_FADE_OUT_MS = 150L;
    private static final float ICON_GAP_DP = 16f;
    private static final float KEYBOARD_EXPAND_LEAD = 0.30f;
    private static final float EXPAND_ANCHOR_LEADING_SLOTS = 0.65f;
    private static final float MIN_ICON_GAP_DP = 6f;
    private static final float LOGO_COLLAPSED_SCALE = 2f;
    private static final float EDGE_INSET_DP = 4f;
    static final float HANDWRITING_DOCK_INSET_DP = 24f;
    private static final float HANDWRITING_EXIT_GAP_DP = 8f;
    private static final float EXPAND_SLACK_DP = 8f;
    static final long SNAP_DURATION_MS = 280L;
    private static final long COLLAPSE_DURATION_MS = 220L;
    private static final long EXPAND_DURATION_MS = 300L;
    private static final long IDLE_COLLAPSE_MS = 5000L;
    static final int KEYBOARD_INDEX = 0;
    static final int LANGUAGE_INDEX = 1;
    static final int SYMBOL_INDEX = 2;
    static final int EMOJI_INDEX = 3;
    static final int MICROPHONE_INDEX = 4;
    static final int HANDWRITING_INDEX = 5;
    static final int FILE_TRANSFER_INDEX = 6;
    static final int PHRASE_INDEX = 7;
    static final int CLIPBOARD_INDEX = 8;
    static final int SETTINGS_INDEX = 9;
    private static final int ICON_COUNT = SETTINGS_INDEX + 1;
    private static final String NUMBER_SHORTCUTS = "1234567890";
    private static final Interpolator COLLAPSE_EASING = t -> {
        float x = clamp01(t);
        if (x < 0.5f) {
            return 4f * x * x * x;
        }
        float rest = 2f - 2f * x;
        return 1f - rest * rest * rest * 0.5f;
    };
    private static final Interpolator EXPAND_EASING = t -> {
        float rest = 1f - clamp01(t);
        return 1f - rest * rest * rest;
    };
    private static final Interpolator PRESS_FADE_EASING = t -> {
        float rest = 1f - clamp01(t);
        return 1f - rest * rest;
    };

    interface Listener {
        void onSnapStateChanged(int edge, float offset);

        void onSnapAnimationFrame();

        void onWindowLayout(float x, float y, int width, int height);

        void onConfigurationChanged();

        void onIconClick(int index);
    }

    private final float density;
    private final Bitmap[] icons;
    private final Bitmap logoIcon;
    private final ToolbarGear gear = new ToolbarGear();
    private final Rect[] iconContentBounds;
    private final Rect logoContentBounds;
    private final Listener listener;
    private final int touchSlop;
    private final Paint backgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG
            | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint hintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint exitPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final ToolbarPressFeedback pressFeedback = new ToolbarPressFeedback();
    private final RectF barRect = new RectF();
    private final Path capsuleClip = new Path();
    private final RectF borderRect = new RectF();
    private final RectF iconDst = new RectF();
    private final Rect iconSrc = new Rect();
    // Dominant opaque green from ic_toolbar_logo.png.
    private final PorterDuffColorFilter keyboardIconFilter =
            new PorterDuffColorFilter(0xFF1AC785, PorterDuff.Mode.SRC_IN);
    private final PorterDuffColorFilter darkIconFilter =
            new PorterDuffColorFilter(CandidateLook.DARK_MAIN_TEXT_COLOR, PorterDuff.Mode.SRC_IN);

    private boolean vertical;
    private int edge = DEFAULT_EDGE;
    private float offset = DEFAULT_OFFSET;
    private int boundsWidthPx;
    private int boundsHeightPx;
    private int currentWidthPx;
    private int currentHeightPx;
    private float posX;
    private float posY;
    private boolean collapsed;
    private float collapseFraction;
    private float iconExpandLead;
    private boolean reopenedOnDown;
    private ValueAnimator collapseAnimator;
    private ValueAnimator pressAnimator;
    private boolean collapseAnimating;
    private boolean collapseTargetCollapsed;
    private float collapseStartFraction;
    private float collapseStartX;
    private float collapseStartY;
    private float collapseTargetX;
    private float collapseTargetY;
    private int collapseStartWidthPx;
    private int collapseStartHeightPx;
    private int collapseTargetWidthPx;
    private int collapseTargetHeightPx;
    private final Runnable idleCollapseTask = () -> setCollapsed(true);
    private float downRawX;
    private float downRawY;
    private float downLocalX;
    private float downLocalY;
    private float dragGrabOffsetX;
    private float dragGrabOffsetY;
    private float dragCenterX;
    private float dragCenterY;
    private ValueAnimator dragCollapseAnimator;
    private float dragCollapseProgress;
    private float dragCollapseStartX;
    private float dragCollapseStartY;
    private int dragCollapseStartWidthPx;
    private int dragCollapseStartHeightPx;
    private float dragCollapseStartFraction;
    private float dragCollapseStartLead;
    private boolean dragging;
    private boolean moved;
    private boolean numberMenu;
    private boolean handwritingExit;
    private boolean handwritingHasDraft;
    private Drawable handwritingBackspace;
    private float exitIconProgress;
    private ValueAnimator exitIconAnimator;
    private boolean alwaysExpanded;
    private Bitmap languageIconSource;

    FloatingToolbarView(Context context, Bitmap[] icons, Bitmap logoIcon, int boundsWidthPx,
            int boundsHeightPx, Listener listener) {
        super(context);
        density = context.getResources().getDisplayMetrics().density;
        this.icons = icons.clone();
        this.logoIcon = logoIcon;
        this.listener = listener;
        iconContentBounds = new Rect[icons.length];
        for (int i = 0; i < iconContentBounds.length; i++) {
            iconContentBounds[i] = IconFit.visibleBounds(icons[i]);
            this.icons[i] = IconFit.adjustStrokeWeight(icons[i], iconContentBounds[i], strokeAdjustment(i));
        }
        logoContentBounds = IconFit.visibleBounds(logoIcon);
        int width = boundsWidthPx > 0
                ? boundsWidthPx
                : context.getResources().getDisplayMetrics().widthPixels;
        int height = boundsHeightPx > 0
                ? boundsHeightPx
                : context.getResources().getDisplayMetrics().heightPixels;
        this.boundsWidthPx = width;
        this.boundsHeightPx = height;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        backgroundPaint.setStyle(Paint.Style.FILL);
        borderPaint.setStyle(Paint.Style.STROKE);
        hintPaint.setStyle(Paint.Style.FILL);
        hintPaint.setTextAlign(Paint.Align.RIGHT);
        hintPaint.setTextSize(7.5f * density);
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        setClickable(true);
        setFocusable(false);
        setFocusableInTouchMode(false);
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        collapsed = true;
        collapseFraction = 1f;
        currentWidthPx = circleSizePx();
        currentHeightPx = circleSizePx();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        scheduleIdleCollapse();
    }

    private void scheduleIdleCollapse() {
        removeCallbacks(idleCollapseTask);
        if (numberMenu || alwaysExpanded) {
            return;
        }
        if (!collapsed && !collapseAnimating && !reopenedOnDown && isAttachedToWindow()) {
            postDelayed(idleCollapseTask, IDLE_COLLAPSE_MS);
        }
    }

    void setLanguageIcon(Bitmap icon, boolean english) {
        if (icon != null) {
            if (icon != languageIconSource) {
                languageIconSource = icon;
                Rect bounds = IconFit.visibleBounds(icon);
                iconContentBounds[LANGUAGE_INDEX] = bounds;
                icons[LANGUAGE_INDEX] = IconFit.adjustStrokeWeight(icon, bounds, strokeAdjustment(LANGUAGE_INDEX));
            }
            languageOpticalScale = languageScale(english);
            invalidate();
        }
    }

    private static float strokeAdjustment(int index) {
        return switch (index) {
            case LANGUAGE_INDEX -> -0.008f;
            case EMOJI_INDEX -> 0.003f;
            case MICROPHONE_INDEX -> -0.003f;
            case HANDWRITING_INDEX -> 0.008f;
            case FILE_TRANSFER_INDEX -> -0.002f;
            case CLIPBOARD_INDEX -> 0.004f;
            default -> 0f;
        };
    }

    static int iconCount() {
        return ICON_COUNT;
    }

    static int shortcutIndex(int digit) {
        return NUMBER_SHORTCUTS.indexOf('0' + digit);
    }

    static boolean isVerticalEdge(int edge) {
        return edge == EDGE_LEFT || edge == EDGE_RIGHT;
    }

    static int handwritingExitSideSpacePx(float density) {
        return (int) Math.ceil(collapsedSizePx(density)
                + (HANDWRITING_EXIT_GAP_DP + EDGE_INSET_DP - SHADOW_PAD_DP) * density);
    }

    void avoidHandwritingCandidate(RectF candidate, boolean animate) {
        if (!handwritingExit || dragging || candidate == null) {
            return;
        }
        int size = circleSizePx();
        float inset = EDGE_INSET_DP * density;
        float range = boundsWidthPx - size - 2f * inset;
        if (range <= 0f) {
            return;
        }
        float pad = SHADOW_PAD_DP * density;
        float gap = HANDWRITING_EXIT_GAP_DP * density;
        float x = snapXFor(size, size);
        float y = snapYFor(size, size);
        boolean dockOverlaps = overlapsCandidate(candidate, x, y, size, pad, gap);
        boolean dropOverlaps = !animate && overlapsCandidate(candidate, posX, posY, size, pad, gap);
        if (!dockOverlaps && !dropOverlaps) {
            return;
        }
        float left = candidate.left - gap - size + pad;
        float right = candidate.right + gap - pad;
        boolean leftFits = left >= inset;
        boolean rightFits = right <= inset + range;
        if (!leftFits && !rightFits) {
            return;
        }
        float referenceX = dropOverlaps ? posX : x;
        float targetX = leftFits && (!rightFits || referenceX - left <= right - referenceX)
                ? left : right;
        edge = candidate.centerY() < boundsHeightPx / 2f ? EDGE_TOP : EDGE_BOTTOM;
        vertical = false;
        offset = clamp01((targetX - inset) / range);
        cancelCollapseAnimation();
        if (animate) {
            setCollapsedInternal(true, SNAP_DURATION_MS);
        }
    }

    private static boolean overlapsCandidate(RectF candidate, float x, float y, int size,
            float pad, float gap) {
        // Allow for float rounding when the circle is already at its clearance boundary.
        float inset = pad - gap + 0.5f;
        return RectF.intersects(candidate, new RectF(x + inset, y + inset,
                x + size - inset, y + size - inset));
    }

    boolean isNumberMenuActive() {
        return numberMenu && (!collapsed || (collapseAnimating && !collapseTargetCollapsed));
    }

    void expandWithNumberMenu() {
        if (handwritingExit) {
            return;
        }
        numberMenu = true;
        removeCallbacks(idleCollapseTask);
        setCollapsedInternal(false, EXPAND_DURATION_MS);
        invalidate();
    }

    void setAlwaysExpanded(boolean enabled) {
        if (alwaysExpanded == enabled) {
            return;
        }
        alwaysExpanded = enabled;
        if (!handwritingExit && !dragging) {
            if (enabled) {
                setCollapsed(false);
            } else {
                scheduleIdleCollapse();
            }
        }
    }

    void setHandwritingExit(boolean enabled) {
        if (handwritingExit == enabled) {
            return;
        }
        handwritingExit = enabled;
        if (enabled) {
            handwritingHasDraft = false;
        }
        setContentDescription(enabled ? "退出手写模式" : null);
        setImportantForAccessibility(enabled ? IMPORTANT_FOR_ACCESSIBILITY_YES : IMPORTANT_FOR_ACCESSIBILITY_NO);
        cancelCollapseAnimation();
        if (enabled) {
            dismissNumberMenu();
        } else {
            setCollapsedInternal(true, SNAP_DURATION_MS);
        }
        animateHandwritingIcon(enabled);
        invalidate();
    }

    void setHandwritingBackspace(Drawable icon) {
        handwritingBackspace = icon;
        if (icon != null) {
            icon.setTint(ClipboardPanelView.Palette.of(false).red);
        }
    }

    void setHandwritingHasDraft(boolean hasDraft) {
        if (handwritingHasDraft == hasDraft) {
            return;
        }
        handwritingHasDraft = hasDraft;
        if (handwritingExit) {
            setContentDescription(hasDraft ? "清除手写字迹和候选" : "退出手写模式");
        }
        invalidate();
    }

    private void animateHandwritingIcon(boolean showExit) {
        cancelHandwritingIconAnimation();
        ValueAnimator animator = ValueAnimator.ofFloat(exitIconProgress, showExit ? 1f : 0f);
        exitIconAnimator = animator;
        animator.setDuration(COLLAPSE_DURATION_MS);
        animator.setInterpolator(FloatingToolbarView::reversalExpandProgress);
        animator.addUpdateListener(frame -> {
            exitIconProgress = (Float) frame.getAnimatedValue();
            invalidate();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator finished) {
                if (exitIconAnimator == finished) {
                    exitIconAnimator = null;
                    if (!handwritingExit && alwaysExpanded && !dragging && isAttachedToWindow()) {
                        setCollapsed(false);
                    }
                }
            }
        });
        animator.start();
    }

    private void cancelHandwritingIconAnimation() {
        ValueAnimator animator = exitIconAnimator;
        exitIconAnimator = null;
        if (animator != null) {
            animator.cancel();
        }
    }

    void dismissNumberMenu() {
        numberMenu = false;
        setCollapsed(handwritingExit || !alwaysExpanded);
        invalidate();
    }

    static int measureWidthPx(float density, boolean vertical, int availableWidthPx,
            int availableHeightPx) {
        int pad = Math.round(2f * SHADOW_PAD_DP * density);
        if (vertical) {
            return Math.round(BAR_HEIGHT_DP * density) + pad;
        }
        return Math.round(layoutFor(density, vertical, availableWidthPx, availableHeightPx)[0]) + pad;
    }

    static int measureHeightPx(float density, boolean vertical, int availableWidthPx,
            int availableHeightPx) {
        int pad = Math.round(2f * SHADOW_PAD_DP * density);
        if (vertical) {
            return Math.round(layoutFor(density, vertical, availableWidthPx, availableHeightPx)[0]) + pad;
        }
        return Math.round(BAR_HEIGHT_DP * density) + pad;
    }

    /**
     * Bar length follows the icon count: the first and last icon keep the same inset to the bar
     * edge as the inset to the top and bottom edge.
     *
     * @return {long side px, icon size px, edge inset px, gap between icons px}
     */
    private static float[] layoutFor(float density, boolean vertical, int availableWidthPx,
            int availableHeightPx) {
        int availablePx = vertical ? availableHeightPx : availableWidthPx;
        float marginPx = (2f * (SHADOW_PAD_DP + EDGE_INSET_DP) + EXPAND_SLACK_DP) * density;
        float maxLongPx = Math.max(0f, availablePx - marginPx);
        float heightPx = BAR_HEIGHT_DP * density;
        float sizePx = ICON_SIZE_DP * density;
        float insetPx = (heightPx - sizePx) / 2f;
        float gapPx = ICON_GAP_DP * density;
        float longPx = 2f * insetPx + ICON_COUNT * sizePx + (ICON_COUNT - 1) * gapPx;
        if (longPx > maxLongPx) {
            float gapFit = (maxLongPx - 2f * insetPx - ICON_COUNT * sizePx) / (ICON_COUNT - 1);
            if (gapFit >= MIN_ICON_GAP_DP * density) {
                gapPx = gapFit;
                longPx = 2f * insetPx + ICON_COUNT * sizePx + (ICON_COUNT - 1) * gapPx;
            } else {
                gapPx = MIN_ICON_GAP_DP * density;
                sizePx = Math.max(0f,
                        (maxLongPx - heightPx - (ICON_COUNT - 1) * gapPx) / (ICON_COUNT - 1));
                insetPx = (heightPx - sizePx) / 2f;
                longPx = 2f * insetPx + ICON_COUNT * sizePx + (ICON_COUNT - 1) * gapPx;
            }
        }
        return new float[]{longPx, sizePx, insetPx, gapPx};
    }

    private float languageOpticalScale = LANGUAGE_FALLBACK_SCALE;

    static float languageScale(boolean english) {
        return english ? LANGUAGE_ENGLISH_SCALE : LANGUAGE_CHINESE_SCALE;
    }

    static float iconDrawSize(int index, float layoutSize, float languageScale) {
        return switch (index) {
            case LANGUAGE_INDEX -> layoutSize * languageScale;
            case MICROPHONE_INDEX, FILE_TRANSFER_INDEX -> layoutSize * MIC_FILE_TRANSFER_SCALE;
            case CLIPBOARD_INDEX -> layoutSize * CLIPBOARD_OPTICAL_SCALE;
            default -> layoutSize;
        };
    }

    static float iconDrawSizeForContent(int index, float layoutSize, float languageScale,
            int bitmapWidth, int bitmapHeight, int visibleWidth, int visibleHeight) {
        float fallback = iconDrawSize(index, layoutSize, languageScale);
        // Host vectors have different transparent padding. Match their visible
        // long edge to the neighboring artwork instead of matching bitmap size.
        float visibleFraction;
        switch (index) {
            case EMOJI_INDEX, HANDWRITING_INDEX:
                visibleFraction = 0.60f;
                break;
            case MICROPHONE_INDEX:
                visibleFraction = 52f / 96f * MIC_FILE_TRANSFER_SCALE;
                break;
            case FILE_TRANSFER_INDEX:
                visibleFraction = 50f / 96f * MIC_FILE_TRANSFER_SCALE;
                break;
            case CLIPBOARD_INDEX:
                visibleFraction = 48f / 96f * CLIPBOARD_OPTICAL_SCALE;
                break;
            default:
                return fallback;
        }
        int bitmapLong = Math.max(bitmapWidth, bitmapHeight);
        int visibleLong = Math.max(visibleWidth, visibleHeight);
        if (bitmapLong <= 0 || visibleLong <= 0 || visibleLong > bitmapLong) {
            return fallback;
        }
        float factor = visibleFraction * bitmapLong / visibleLong;
        return factor >= 0.5f && factor <= 2f ? layoutSize * factor : fallback;
    }

    private float iconDrawSizeForContent(int index, float layoutSize, Bitmap bitmap) {
        Rect content = iconContentBounds[index];
        return iconDrawSizeForContent(index, layoutSize, languageOpticalScale,
                bitmap.getWidth(), bitmap.getHeight(), content.width(), content.height());
    }

    private static float iconOffset(int index, float insetPx, float sizePx, float gapPx) {
        return insetPx + sizePx / 2f + index * (sizePx + gapPx);
    }

    void restoreState(int savedEdge, float savedOffset) {
        resetPressFeedback();
        edge = normalizeEdge(savedEdge);
        vertical = isVerticalEdge(edge);
        offset = clamp01(savedOffset);
        collapsed = true;
        collapseFraction = 1f;
    }

    void updateBounds(int width, int height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        if (width == boundsWidthPx && height == boundsHeightPx) {
            return;
        }
        boundsWidthPx = width;
        boundsHeightPx = height;
        syncSizeAndPosition();
    }

    void placeAtSavedPosition() {
        if (boundsWidthPx <= 0 || boundsHeightPx <= 0) {
            post(this::placeAtSavedPosition);
            return;
        }
        syncSizeAndPosition();
    }

    private void syncSizeAndPosition() {
        finishCollapseAnimation();
        int width = collapsed
                ? circleSizePx()
                : measureWidthPx(density, vertical, boundsWidthPx, boundsHeightPx);
        int height = collapsed
                ? circleSizePx()
                : measureHeightPx(density, vertical, boundsWidthPx, boundsHeightPx);
        currentWidthPx = width;
        currentHeightPx = height;
        applySnapPosition();
    }

    private int circleSizePx() {
        return collapsedSizePx(density);
    }

    static int collapsedSizePx(float density) {
        int pad = Math.round(2f * SHADOW_PAD_DP * density);
        return Math.round(BAR_HEIGHT_DP * density) + pad;
    }

    private void applySnapPosition() {
        posX = snapXFor(currentWidthPx, currentHeightPx);
        posY = snapYFor(currentWidthPx, currentHeightPx);
        notifyWindowLayout();
    }

    private float snapXFor(int width, int height) {
        float inset = EDGE_INSET_DP * density;
        float rangeX = Math.max(0f, boundsWidthPx - width - 2f * inset);
        switch (edge) {
            case EDGE_LEFT:
                return inset;
            case EDGE_RIGHT:
                return boundsWidthPx - width - inset;
            case EDGE_TOP:
            case EDGE_BOTTOM:
            default:
                return inset + offset * rangeX;
        }
    }

    private float snapYFor(int width, int height) {
        float inset = EDGE_INSET_DP * density;
        float horizontalEdgeInset = handwritingExit
                ? Math.round(HANDWRITING_DOCK_INSET_DP * density) : inset;
        float rangeY = Math.max(0f, boundsHeightPx - height - 2f * inset);
        switch (edge) {
            case EDGE_TOP:
                return horizontalEdgeInset;
            case EDGE_BOTTOM:
                return boundsHeightPx - height - horizontalEdgeInset;
            case EDGE_LEFT:
            case EDGE_RIGHT:
            default:
                return inset + offset * rangeY;
        }
    }

    private void notifyWindowLayout() {
        if (listener != null) {
            listener.onWindowLayout(posX, posY, currentWidthPx, currentHeightPx);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                removeCallbacks(idleCollapseTask);
                if (handwritingExit && collapseAnimating) {
                    if (collapseFraction == 1f) {
                        cancelCollapseAnimation();
                    } else {
                        finishCollapseAnimation();
                    }
                }
                reopenedOnDown = !handwritingExit && collapseAnimating && collapseTargetCollapsed;
                if (numberMenu) {
                    numberMenu = false;
                    invalidate();
                }
                downRawX = event.getRawX();
                downRawY = event.getRawY();
                downLocalX = event.getX();
                downLocalY = event.getY();
                dragGrabOffsetX = downRawX - (posX + currentWidthPx / 2f);
                dragGrabOffsetY = downRawY - (posY + currentHeightPx / 2f);
                dragging = false;
                moved = false;
                if (reopenedOnDown) {
                    // Retarget from the current frame without waiting for ACTION_UP.
                    setCollapsed(false);
                }
                if (pressFeedback.begin(feedbackTargetAt(downLocalX, downLocalY))) {
                    animatePressFeedback();
                }
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dx = event.getRawX() - downRawX;
                float dy = event.getRawY() - downRawY;
                boolean startsDrag = !moved && Math.hypot(dx, dy) > touchSlop;
                if (pressFeedback.target() != ToolbarPressFeedback.NONE
                        && pressFeedback.move(feedbackTargetAt(event.getX(), event.getY()),
                                dragging || startsDrag)) {
                    animatePressFeedback();
                }
                if (startsDrag) {
                    moved = true;
                    dragging = true;
                    if (collapseFraction < 1f) {
                        dragGrabOffsetX = 0f;
                        dragGrabOffsetY = 0f;
                        startDragCollapse(event.getRawX(), event.getRawY());
                    }
                }
                if (dragging) {
                    dragCenterX = event.getRawX() - dragGrabOffsetX;
                    dragCenterY = event.getRawY() - dragGrabOffsetY;
                    if (dragCollapseAnimator != null) {
                        applyDragCollapse(dragCollapseProgress);
                    } else {
                        moveDraggedCenterTo(dragCenterX, dragCenterY);
                    }
                }
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                clearPressFeedback();
                if (dragging) {
                    dragging = false;
                    finishDragCollapse();
                    snapToNearestEdge();
                } else if (handwritingExit) {
                    if (!moved && event.getActionMasked() == MotionEvent.ACTION_UP) {
                        performClick();
                    }
                } else if (!reopenedOnDown && event.getActionMasked() == MotionEvent.ACTION_UP) {
                    if (collapsed || collapseAnimating) {
                        setCollapsed(false);
                    } else {
                        int icon = hitTestIcon(downLocalX, downLocalY);
                        performClick();
                        if (icon >= 0 && listener != null) {
                            listener.onIconClick(icon);
                        }
                    }
                }
                reopenedOnDown = false;
                scheduleIdleCollapse();
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_POINTER_UP:
                clearPressFeedback();
                return super.onTouchEvent(event);
            default:
                return super.onTouchEvent(event);
        }
    }

    private int feedbackTargetAt(float x, float y) {
        if (x < 0f || y < 0f || x >= getWidth() || y >= getHeight()) {
            return ToolbarPressFeedback.NONE;
        }
        if (reopenedOnDown || collapseAnimating) {
            return ToolbarPressFeedback.NONE;
        }
        return collapsed ? ToolbarPressFeedback.LOGO : hitTestIcon(x, y);
    }

    private void clearPressFeedback() {
        if (pressFeedback.clear()) {
            animatePressFeedback();
        }
    }

    private void animatePressFeedback() {
        cancelPressAnimator();
        if (!isAttachedToWindow() || !isShown() || getWindowVisibility() != View.VISIBLE) {
            resetPressFeedback();
            return;
        }
        float start = pressFeedback.alpha();
        float end = pressFeedback.targetAlpha();
        // Respect the system animator scale, including disabled/reduced motion.
        if (!ValueAnimator.areAnimatorsEnabled() || Math.abs(start - end) < 0.001f) {
            pressFeedback.finishFade();
            invalidate();
            return;
        }
        ValueAnimator animator = ValueAnimator.ofFloat(start, end);
        animator.setDuration(end > start ? PRESS_FADE_IN_MS : PRESS_FADE_OUT_MS);
        animator.setInterpolator(PRESS_FADE_EASING);
        animator.addUpdateListener(animation -> {
            if (pressAnimator != animation) {
                return;
            }
            pressFeedback.setAlpha((float) animation.getAnimatedValue());
            invalidate();
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (pressAnimator != animation) {
                    return;
                }
                pressAnimator = null;
                pressFeedback.finishFade();
                invalidate();
            }
        });
        pressAnimator = animator;
        animator.start();
        // A different button replaces the old visual target immediately.
        invalidate();
    }

    private void cancelPressAnimator() {
        ValueAnimator animator = pressAnimator;
        pressAnimator = null;
        if (animator != null) {
            animator.cancel();
        }
    }

    private void resetPressFeedback() {
        cancelPressAnimator();
        // View visibility callbacks may run before our fields are initialized.
        if (pressFeedback != null && pressFeedback.reset()) {
            invalidate();
        }
    }

    private void resetPressIfHidden() {
        int visualTarget = pressFeedback.visualTarget();
        if (visualTarget != ToolbarPressFeedback.NONE
                && collapsed != (visualTarget == ToolbarPressFeedback.LOGO)) {
            resetPressFeedback();
        }
    }

    @Override
    public boolean performClick() {
        if (handwritingExit && listener != null) {
            super.performClick();
            listener.onIconClick(KEYBOARD_INDEX);
            return true;
        }
        return super.performClick();
    }

    private float animatedIconCenter(int index, float[] layout) {
        float start = vertical ? barRect.top : barRect.left;
        float center = vertical ? barRect.centerY() : barRect.centerX();
        float slot = start + iconOffset(index, layout[2], layout[1], layout[3]);
        float travelRemaining = collapseFraction;
        float pitch = layout[1] + layout[3];
        center -= EXPAND_ANCHOR_LEADING_SLOTS * pitch * iconExpandLead;
        if (index == KEYBOARD_INDEX) {
            travelRemaining *= 1f - KEYBOARD_EXPAND_LEAD * iconExpandLead;
        }
        return slot + (center - slot) * travelRemaining;
    }

    static boolean insideCapsule(float x, float y, float width, float height) {
        float radius = Math.min(width, height) / 2f;
        if (radius <= 0f) {
            return false;
        }
        float dx = x - clamp(x, radius, width - radius);
        float dy = y - clamp(y, radius, height - radius);
        return dx * dx + dy * dy <= radius * radius;
    }

    private int hitTestIcon(float x, float y) {
        if (collapseFraction > 0.35f || getWidth() <= 0 || getHeight() <= 0) {
            return -1;
        }
        float pad = SHADOW_PAD_DP * density;
        barRect.set(pad, pad, getWidth() - pad, getHeight() - pad);
        if (!insideCapsule(x - barRect.left, y - barRect.top, barRect.width(), barRect.height())) {
            return -1;
        }
        float[] layout = layoutFor(density, vertical, boundsWidthPx, boundsHeightPx);
        float hitRadius = Math.max(layout[1] * 0.725f, (layout[1] + layout[3]) * 0.52f);
        int best = -1;
        float bestDistance = hitRadius;
        for (int i = 0; i < ICON_COUNT; i++) {
            float along = animatedIconCenter(i, layout);
            float centerX = vertical ? barRect.centerX() : along;
            float centerY = vertical ? along : barRect.centerY();
            float distance = (float) Math.hypot(x - centerX, y - centerY);
            if (distance <= bestDistance) {
                bestDistance = distance;
                best = i;
            }
        }
        return best;
    }

    private void startDragCollapse(float centerX, float centerY) {
        cancelDragCollapseAnimation();
        cancelCollapseAnimation();
        dragCenterX = centerX;
        dragCenterY = centerY;
        dragCollapseStartX = posX;
        dragCollapseStartY = posY;
        dragCollapseStartWidthPx = currentWidthPx;
        dragCollapseStartHeightPx = currentHeightPx;
        dragCollapseStartFraction = collapseFraction;
        dragCollapseStartLead = iconExpandLead;
        dragCollapseProgress = 0f;
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(COLLAPSE_DURATION_MS);
        animator.setInterpolator(COLLAPSE_EASING);
        animator.addUpdateListener(animation -> {
            if (dragCollapseAnimator != animation) {
                return;
            }
            dragCollapseProgress = clamp01((float) animation.getAnimatedValue());
            applyDragCollapse(dragCollapseProgress);
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (dragCollapseAnimator != animation) {
                    return;
                }
                dragCollapseAnimator = null;
                dragCollapseProgress = 1f;
                applyDragCollapse(1f);
                collapsed = true;
                collapseFraction = 1f;
                resetPressIfHidden();
            }
        });
        dragCollapseAnimator = animator;
        animator.start();
    }

    private void applyDragCollapse(float progress) {
        int size = circleSizePx();
        float targetX = clamp(dragCenterX - size / 2f, 0f,
                Math.max(0f, boundsWidthPx - size));
        float targetY = clamp(dragCenterY - size / 2f, 0f,
                Math.max(0f, boundsHeightPx - size));
        collapseFraction = dragCollapseStartFraction
                + (1f - dragCollapseStartFraction) * progress;
        iconExpandLead = dragCollapseStartLead * (1f - progress);
        currentWidthPx = Math.round(dragCollapseStartWidthPx
                + (size - dragCollapseStartWidthPx) * progress);
        currentHeightPx = Math.round(dragCollapseStartHeightPx
                + (size - dragCollapseStartHeightPx) * progress);
        posX = clamp(dragCollapseStartX + (targetX - dragCollapseStartX) * progress,
                0f, Math.max(0f, boundsWidthPx - currentWidthPx));
        posY = clamp(dragCollapseStartY + (targetY - dragCollapseStartY) * progress,
                0f, Math.max(0f, boundsHeightPx - currentHeightPx));
        notifyWindowLayout();
        invalidate();
    }

    private void finishDragCollapse() {
        ValueAnimator animator = dragCollapseAnimator;
        if (animator == null) {
            return;
        }
        dragCollapseAnimator = null;
        animator.cancel();
        dragCollapseProgress = 1f;
        applyDragCollapse(1f);
        collapsed = true;
        collapseFraction = 1f;
        iconExpandLead = 0f;
        resetPressIfHidden();
    }

    private void cancelDragCollapseAnimation() {
        ValueAnimator animator = dragCollapseAnimator;
        dragCollapseAnimator = null;
        if (animator != null) {
            animator.cancel();
        }
    }

    private void collapseForDrag(float centerX, float centerY) {
        cancelDragCollapseAnimation();
        removeCallbacks(idleCollapseTask);
        finishCollapseAnimation();
        int size = circleSizePx();
        collapsed = true;
        collapseFraction = 1f;
        iconExpandLead = 0f;
        resetPressIfHidden();
        currentWidthPx = size;
        currentHeightPx = size;
        moveDraggedCenterTo(centerX, centerY);
        invalidate();
    }

    private void moveDraggedCenterTo(float centerX, float centerY) {
        float maxX = Math.max(0f, boundsWidthPx - currentWidthPx);
        float maxY = Math.max(0f, boundsHeightPx - currentHeightPx);
        posX = clamp(centerX - currentWidthPx / 2f, 0f, maxX);
        posY = clamp(centerY - currentHeightPx / 2f, 0f, maxY);
        notifyWindowLayout();
    }

    private void snapToNearestEdge() {
        if (!collapsed) {
            collapseForDrag(posX + currentWidthPx / 2f, posY + currentHeightPx / 2f);
        }
        int width = currentWidthPx;
        int height = currentHeightPx;
        float leftDistance = posX;
        float rightDistance = boundsWidthPx - (posX + width);
        float topDistance = posY;
        float bottomDistance = boundsHeightPx - (posY + height);
        int targetEdge = EDGE_LEFT;
        float best = leftDistance;
        if (rightDistance < best) {
            best = rightDistance;
            targetEdge = EDGE_RIGHT;
        }
        if (topDistance < best) {
            best = topDistance;
            targetEdge = EDGE_TOP;
        }
        if (bottomDistance < best) {
            targetEdge = EDGE_BOTTOM;
        }
        boolean targetVertical = isVerticalEdge(targetEdge);
        int newWidth = handwritingExit ? circleSizePx()
                : measureWidthPx(density, targetVertical, boundsWidthPx, boundsHeightPx);
        int newHeight = handwritingExit ? circleSizePx()
                : measureHeightPx(density, targetVertical, boundsWidthPx, boundsHeightPx);
        float inset = EDGE_INSET_DP * density;
        float rangeX = boundsWidthPx - newWidth - 2f * inset;
        float rangeY = boundsHeightPx - newHeight - 2f * inset;
        float newOffset;
        if (targetVertical) {
            float top = clamp(posY + height / 2f - newHeight / 2f,
                    inset, Math.max(inset, boundsHeightPx - newHeight - inset));
            newOffset = rangeY > 0f ? (top - inset) / rangeY : 0f;
        } else {
            float left = clamp(posX + width / 2f - newWidth / 2f,
                    inset, Math.max(inset, boundsWidthPx - newWidth - inset));
            newOffset = rangeX > 0f ? (left - inset) / rangeX : 0f;
        }
        edge = targetEdge;
        vertical = targetVertical;
        offset = clamp01(newOffset);
        if (listener != null) {
            listener.onSnapStateChanged(edge, offset);
        }
        if (handwritingExit) {
            setCollapsedInternal(true, SNAP_DURATION_MS);
        } else {
            setCollapsedInternal(false, EXPAND_DURATION_MS);
        }
    }

    private void setCollapsed(boolean target) {
        setCollapsedInternal(target, target ? COLLAPSE_DURATION_MS : EXPAND_DURATION_MS);
    }

    private void setCollapsedInternal(boolean target, long durationMs) {
        clearPressFeedback();
        removeCallbacks(idleCollapseTask);
        if (target) {
            numberMenu = false;
        }
        if (collapseAnimating && collapseTargetCollapsed == target) {
            return;
        }
        float targetFraction = target ? 1f : 0f;
        boolean repositioningCircle = target
                && (posX != snapXFor(currentWidthPx, currentHeightPx)
                || posY != snapYFor(currentWidthPx, currentHeightPx));
        if (!collapseAnimating && collapsed == target && collapseFraction == targetFraction && !repositioningCircle) {
            if (!collapsed) {
                scheduleIdleCollapse();
            }
            return;
        }
        boolean reversingToExpanded = !target && collapseAnimating && collapseTargetCollapsed;
        cancelCollapseAnimation();
        int targetWidth = target
                ? circleSizePx()
                : measureWidthPx(density, vertical, boundsWidthPx, boundsHeightPx);
        int targetHeight = target
                ? circleSizePx()
                : measureHeightPx(density, vertical, boundsWidthPx, boundsHeightPx);
        float targetX = snapXFor(targetWidth, targetHeight);
        float targetY = snapYFor(targetWidth, targetHeight);
        collapseStartFraction = collapseFraction;
        collapseStartX = posX;
        collapseStartY = posY;
        collapseStartWidthPx = currentWidthPx;
        collapseStartHeightPx = currentHeightPx;
        collapseTargetX = targetX;
        collapseTargetY = targetY;
        collapseTargetWidthPx = targetWidth;
        collapseTargetHeightPx = targetHeight;
        collapseTargetCollapsed = target;
        collapseAnimating = true;
        float startLead = iconExpandLead;
        float targetLead = target ? 0f : 1f;
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(repositioningCircle && collapseStartFraction == 1f ? durationMs
                : remainingAnimationDuration(durationMs, Math.abs(targetFraction - collapseStartFraction)));
        animator.setInterpolator(reversingToExpanded
                ? FloatingToolbarView::reversalExpandProgress
                : (target ? COLLAPSE_EASING : EXPAND_EASING));
        animator.addUpdateListener(animation -> {
            if (collapseAnimator != animation) {
                return;
            }
            float fraction = (float) animation.getAnimatedValue();
            float progress = clamp01(fraction);
            collapseFraction = collapseStartFraction
                    + (targetFraction - collapseStartFraction) * progress;
            iconExpandLead = startLead + (targetLead - startLead) * progress;
            currentWidthPx = Math.round(collapseStartWidthPx
                    + (targetWidth - collapseStartWidthPx) * fraction);
            currentHeightPx = Math.round(collapseStartHeightPx
                    + (targetHeight - collapseStartHeightPx) * fraction);
            posX = collapseStartX + (targetX - collapseStartX) * progress;
            posY = collapseStartY + (targetY - collapseStartY) * progress;
            notifyWindowLayout();
            invalidate();
            if (listener != null) {
                listener.onSnapAnimationFrame();
            }
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (collapseAnimator != animation) {
                    return;
                }
                collapseAnimator = null;
                collapseAnimating = false;
                collapsed = target;
                collapseFraction = targetFraction;
                iconExpandLead = 0f;
                resetPressIfHidden();
                currentWidthPx = targetWidth;
                currentHeightPx = targetHeight;
                posX = targetX;
                posY = targetY;
                notifyWindowLayout();
                invalidate();
                if (listener != null) {
                    listener.onSnapAnimationFrame();
                }
                if (!collapsed) {
                    scheduleIdleCollapse();
                }
            }
        });
        collapseAnimator = animator;
        animator.start();
    }

    static float reversalExpandProgress(float fraction) {
        // Ease away from the turn without changing the position at either end.
        float t = clamp01(fraction);
        return t * t * (3f - 2f * t);
    }

    static long remainingAnimationDuration(long fullDuration, float distance) {
        // Short reversals still get a few frames of easing.
        return Math.min(fullDuration, Math.max(80L, Math.round(fullDuration * distance)));
    }

    private void finishCollapseAnimation() {
        ValueAnimator animator = collapseAnimator;
        collapseAnimator = null;
        if (animator != null) {
            animator.cancel();
        }
        if (!collapseAnimating) {
            return;
        }
        collapseAnimating = false;
        collapsed = collapseTargetCollapsed;
        collapseFraction = collapsed ? 1f : 0f;
        iconExpandLead = 0f;
        resetPressIfHidden();
        currentWidthPx = collapseTargetWidthPx;
        currentHeightPx = collapseTargetHeightPx;
        posX = collapseTargetX;
        posY = collapseTargetY;
        notifyWindowLayout();
        invalidate();
        if (listener != null) {
            listener.onSnapAnimationFrame();
        }
    }

    private void cancelCollapseAnimation() {
        ValueAnimator animator = collapseAnimator;
        collapseAnimator = null;
        collapseAnimating = false;
        if (animator != null) {
            animator.cancel();
        }
    }

    private static int normalizeEdge(int value) {
        if (value < EDGE_LEFT || value > EDGE_BOTTOM) {
            return DEFAULT_EDGE;
        }
        return value;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float clamp01(float value) {
        return clamp(value, 0f, 1f);
    }

    private void drawIcon(Canvas canvas, Bitmap icon, Rect content, float centerX,
            float centerY, float half, PorterDuffColorFilter tint, float alpha) {
        int width = icon.getWidth();
        int height = icon.getHeight();
        float scale = IconFit.scaleInSquare(width, height, 2f * half);
        // Translate using the visible center while keeping the entire original bitmap.
        float left = centerX - content.exactCenterX() * scale;
        float top = centerY - content.exactCenterY() * scale;
        iconSrc.set(0, 0, width, height);
        iconDst.set(left, top, left + width * scale, top + height * scale);
        iconPaint.setColorFilter(tint);
        iconPaint.setAlpha(Math.round(clamp01(alpha) * 255f));
        canvas.drawBitmap(icon, iconSrc, iconDst, iconPaint);
    }

    static float pressHaloRadius(float iconSize, float iconGap, float density) {
        // Cap the larger halo at the midpoint between adjacent slots.
        return iconSize / 2f + Math.min(PRESS_HALO_MARGIN_DP * density, iconGap / 2f);
    }

    static float logoPressHaloRadius(float capsuleRadius, float density) {
        return Math.max(0f, capsuleRadius - PRESS_LOGO_INSET_DP * density);
    }

    private void drawPressHalo(Canvas canvas, float centerX, float centerY,
            float radius, boolean night, float alpha) {
        if (radius <= 0f) {
            return;
        }
        // Same subtle control-pressed colors as the clipboard panel.
        pressPaint.setColor(night ? 0x1FFFFFFF : 0x14000000);
        pressPaint.setAlpha(Math.round(pressPaint.getAlpha() * clamp01(alpha)));
        canvas.drawCircle(centerX, centerY, radius, pressPaint);
    }

    static void applyCapsuleColors(Paint fill, Paint border, boolean night, float density) {
        fill.setColor(night ? CandidateLook.DARK_BACKGROUND_COLOR : 0xFFFFFFFF);
        border.setColor(night ? CandidateLook.DARK_STROKE_COLOR : 0x14000000);
        border.setStrokeWidth(Math.max(1f, density));
    }

    static void drawCapsuleSurface(Canvas canvas, RectF bounds, Paint fill, Paint border,
            boolean night, float density) {
        applyCapsuleColors(fill, border, night, density);
        fill.setShadowLayer(10f * density, 0f, 3f * density, night ? 0x66000000 : 0x26000000);
        float radius = Math.min(bounds.width(), bounds.height()) / 2f;
        canvas.drawRoundRect(bounds, radius, radius, fill);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float width = getWidth();
        float height = getHeight();
        if (width <= 0f || height <= 0f) {
            return;
        }
        boolean night = CandidateLook.isDark(getContext());
        float pad = SHADOW_PAD_DP * density;
        barRect.set(pad, pad, width - pad, height - pad);
        float[] layout = layoutFor(density, vertical, boundsWidthPx, boundsHeightPx);
        float iconSize = layout[1];
        float iconGap = layout[3];
        float corner = Math.min(barRect.width(), barRect.height()) * 0.5f;
        if (corner <= 0f) {
            return;
        }
        drawCapsuleSurface(canvas, barRect, backgroundPaint, borderPaint, night, density);
        float inset = borderPaint.getStrokeWidth() / 2f;
        borderRect.set(barRect.left + inset, barRect.top + inset,
                barRect.right - inset, barRect.bottom - inset);

        // Reveal the original icon motion through the moving capsule outline.
        capsuleClip.rewind();
        capsuleClip.addRoundRect(barRect, corner, corner, Path.Direction.CW);
        int saved = canvas.save();
        canvas.clipPath(capsuleClip);

        float half = iconSize / 2f;
        float centerX = barRect.centerX();
        float centerY = barRect.centerY();
        float iconAlpha = clamp01((0.45f - collapseFraction) / 0.35f);
        float logoAlpha = clamp01((collapseFraction - 0.45f) / 0.35f);
        float pressRadius = pressHaloRadius(iconSize, iconGap, density);
        int pressTarget = pressFeedback.visualTarget();
        float pressAlpha = pressFeedback.alpha();
        for (int i = 0; i < ICON_COUNT; i++) {
            Bitmap icon = icons != null && i < icons.length ? icons[i] : null;
            if ((i != SETTINGS_INDEX && (icon == null || icon.isRecycled())) || iconAlpha <= 0.001f) {
                continue;
            }
            float along = animatedIconCenter(i, layout);
            float iconCenterX = vertical ? centerX : along;
            float iconCenterY = vertical ? along : centerY;
            if (pressTarget == i && pressAlpha > 0.001f) {
                drawPressHalo(canvas, iconCenterX, iconCenterY, pressRadius, night,
                        iconAlpha * pressAlpha);
            }
            if (i == SETTINGS_INDEX) {
                gear.draw(canvas, iconCenterX, iconCenterY, iconSize,
                        night ? CandidateLook.DARK_MAIN_TEXT_COLOR : 0xFF333333, iconAlpha);
            } else {
                PorterDuffColorFilter tint = i == KEYBOARD_INDEX ? keyboardIconFilter
                        : night ? darkIconFilter : null;
                drawIcon(canvas, icon, iconContentBounds[i], iconCenterX, iconCenterY,
                        iconDrawSizeForContent(i, iconSize, icon) / 2f, tint, iconAlpha);
            }
        }
        if (pressTarget == ToolbarPressFeedback.LOGO && pressAlpha > 0.001f
                && logoAlpha > 0.001f) {
            drawPressHalo(canvas, centerX, centerY, logoPressHaloRadius(corner, density),
                    night, logoAlpha * pressAlpha);
        }
        float exitAlpha = logoAlpha * exitIconProgress;
        if (exitAlpha > 0.001f) {
            drawHandwritingAction(canvas, centerX, centerY, night, exitAlpha);
        }
        float normalLogoAlpha = logoAlpha * (1f - exitIconProgress);
        if (logoIcon != null && !logoIcon.isRecycled() && normalLogoAlpha > 0.001f) {
            float logoHalf = half * (1f + (LOGO_COLLAPSED_SCALE - 1f) * collapseFraction);
            drawIcon(canvas, logoIcon, logoContentBounds, centerX, centerY,
                    logoHalf, null, normalLogoAlpha);
        }
        if (numberMenu && iconAlpha > 0.001f) {
            hintPaint.setColor(night ? CandidateLook.DARK_ORDER_TEXT_COLOR : 0xFF8E8E93);
            hintPaint.setAlpha(Math.round(iconAlpha * hintPaint.getAlpha()));
            float labelGap = 4f * density;
            float baselineDrop = 3f * density;
            for (int i = 0; i < ICON_COUNT; i++) {
                Bitmap icon = icons != null && i < icons.length ? icons[i] : null;
                if (i != SETTINGS_INDEX && (icon == null || icon.isRecycled())) {
                    continue;
                }
                float along = animatedIconCenter(i, layout);
                float iconCenterX = vertical ? centerX : along;
                float iconCenterY = vertical ? along : centerY;
                String label = String.valueOf(NUMBER_SHORTCUTS.charAt(i));
                float badgeAnchorWidth;
                float visibleHeight;
                if (i == SETTINGS_INDEX) {
                    badgeAnchorWidth = Math.min(gear.visibleWidth(iconSize), iconSize * 0.5f);
                    visibleHeight = gear.visibleHeight(iconSize);
                } else {
                    float scale = IconFit.scaleInSquare(icon.getWidth(), icon.getHeight(),
                            iconDrawSizeForContent(i, iconSize, icon));
                    badgeAnchorWidth = iconContentBounds[i].width() * scale;
                    visibleHeight = iconContentBounds[i].height() * scale;
                }
                float visibleBottom = iconCenterY + visibleHeight / 2f;
                float labelX = iconCenterX - badgeAnchorWidth / 2f - labelGap;
                float labelY = visibleBottom + baselineDrop;
                canvas.drawText(label, labelX, labelY, hintPaint);
            }
        }
        canvas.restoreToCount(saved);
        canvas.drawRoundRect(borderRect, corner, corner, borderPaint);
    }

    private void drawHandwritingAction(Canvas canvas, float centerX, float centerY, boolean night, float alpha) {
        int opacity = Math.round(255f * alpha);
        exitPaint.setColor(ClipboardPanelView.Palette.of(night).red);
        exitPaint.setAlpha(opacity);
        if (handwritingHasDraft) {
            Drawable icon = handwritingBackspace;
            if (icon != null) {
                int size = Math.round(24f * density);
                int left = Math.round(centerX - size / 2f);
                int top = Math.round(centerY - size / 2f);
                icon.setBounds(left, top, left + size, top + size);
                icon.setAlpha(opacity);
                icon.draw(canvas);
            } else {
                exitPaint.setTextAlign(Paint.Align.CENTER);
                exitPaint.setTextSize(19f * density);
                float baseline = centerY - (exitPaint.ascent() + exitPaint.descent()) / 2f;
                canvas.drawText("⌫", centerX, baseline, exitPaint);
            }
            return;
        }
        exitPaint.setStrokeWidth(2.2f * density);
        exitPaint.setStrokeCap(Paint.Cap.ROUND);
        float arm = 6f * density;
        canvas.drawLine(centerX - arm, centerY - arm, centerX + arm, centerY + arm, exitPaint);
        canvas.drawLine(centerX - arm, centerY + arm, centerX + arm, centerY - arm, exitPaint);
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility != View.VISIBLE) {
            resetPressFeedback();
        }
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility != View.VISIBLE) {
            resetPressFeedback();
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        resetPressFeedback();
        cancelHandwritingIconAnimation();
        exitIconProgress = handwritingExit ? 1f : 0f;
        removeCallbacks(idleCollapseTask);
        cancelDragCollapseAnimation();
        finishCollapseAnimation();
        removeCallbacks(idleCollapseTask);
        reopenedOnDown = false;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onConfigurationChanged(Configuration newConfig) {
        resetPressFeedback();
        super.onConfigurationChanged(newConfig);
        if (listener != null) {
            listener.onConfigurationChanged();
        }
        invalidate();
    }
}
