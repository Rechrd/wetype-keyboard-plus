package dev.rechrd.wetypekeyboardplus;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.ImageSpan;
import android.text.style.ReplacementSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.IntConsumer;

final class CandidateNoticePanel extends LinearLayout {
    private static final long RESIZE_DURATION_MS = 230L;
    private static final PathInterpolator RESIZE_EASING = new PathInterpolator(0.4f, 0f, 0.2f, 1f);
    private record Shortcut(int key, String name, String glyph, String label, int icon) {}

    private static final Shortcut SPLIT = tab("拆词");
    private static final Shortcut INSERT = new Shortcut(KeyEvent.KEYCODE_ENTER, "Enter", "↵",
            "键入", R.drawable.ic_notice_enter);
    private static final Shortcut CANCEL = escape("取消");
    private static final Shortcut[] SEGMENT_SHORTCUTS = {
            new Shortcut(KeyEvent.KEYCODE_DPAD_LEFT, "左方向键", "←", "上一项", 0),
            new Shortcut(KeyEvent.KEYCODE_DPAD_RIGHT, "右方向键", "→", "下一项", 0),
            tab("返回"), INSERT, CANCEL
    };

    enum Kind {
        TEXT(SPLIT, INSERT, CANCEL),
        IMAGE(tab("保存到相册"), INSERT, CANCEL),
        FILE(tab("接收"), escape("拒绝")),
        CODE(INSERT, CANCEL);

        private final Shortcut[] shortcuts;

        Kind(Shortcut... shortcuts) {
            this.shortcuts = shortcuts;
        }
    }

    private static Shortcut tab(String label) {
        return new Shortcut(KeyEvent.KEYCODE_TAB, "Tab", "↹", label, R.drawable.ic_notice_tab);
    }

    private static Shortcut escape(String label) {
        return new Shortcut(KeyEvent.KEYCODE_ESCAPE, "Esc", "⎋", label, 0);
    }

    private final float density;
    private final LinearLayout content;
    private final LinearLayout headline;
    private final TextView title;
    private final HorizontalScrollView segmentStrip;
    private final LinearLayout segmentChips;
    private final float panelScale;
    private final ClipboardPanelView.Palette segmentPalette;
    private final HorizontalScrollView footerViewport;
    private final LinearLayout footer;
    private final TextView segmentCounter;
    private final ImageView image;
    private final ProgressBar imageProgress;
    private final TextView imageStatus;
    private final Kind kind;
    private final Resources shortcutResources;
    private final BiConsumer<CandidateNoticePanel, Integer> shortcutAction;
    private final int shortcutColor;
    private final boolean dark;
    private Shortcut[] visibleShortcuts;
    private List<String> visibleSegments;
    private int selectedSegment = -1;
    private IntConsumer onSegmentClick;
    private ValueAnimator resizeAnimator;
    private boolean pinExpandingFooter;

    CandidateNoticePanel(Context context, Kind kind, String message, Bitmap icon,
            Resources shortcutResources, BiConsumer<CandidateNoticePanel, Integer> shortcutAction) {
        super(context);
        this.kind = kind;
        this.shortcutResources = shortcutResources;
        this.shortcutAction = shortcutAction;
        density = getResources().getDisplayMetrics().density;
        dark = CandidateLook.isDark(context);
        shortcutColor = dark ? 0xFFB8B8B8 : 0xFF646464;
        int primaryColor = dark ? CandidateLook.DARK_MAIN_TEXT_COLOR : CandidateLook.MAIN_TEXT_COLOR;
        int background = dark ? CandidateLook.DARK_BACKGROUND_COLOR : Color.WHITE;
        int outline = dark ? CandidateLook.DARK_STROKE_COLOR : 0x14000000;
        float radius = dp(15);
        panelScale = ClipboardPanelView.resolvePanelScale(context);
        segmentPalette = ClipboardPanelView.Palette.of(dark);
        setOrientation(VERTICAL);
        setBackground(new ContinuousRoundedDrawable(background, radius, outline, Math.max(1f, density)));
        setOutlineProvider(new CandidateStyle.ContinuousOutline(radius, dark));
        setClipToOutline(true);
        setElevation(dp(8));
        setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

        content = new LinearLayout(context);
        content.setOrientation(VERTICAL);
        content.setPadding(0, dp(11), 0, dp(11));
        addView(content, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        headline = new LinearLayout(context);
        headline.setGravity(Gravity.CENTER_VERTICAL);
        headline.setPaddingRelative(dp(14), 0, dp(16), 0);
        if (icon != null) {
            ImageView leading = new ImageView(context);
            Rect visible = IconFit.visibleBounds(icon);
            leading.setImageBitmap(Bitmap.createBitmap(icon, visible.left, visible.top,
                    visible.width(), visible.height()));
            leading.setImageTintList(ColorStateList.valueOf(primaryColor));
            leading.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LayoutParams iconSize = new LayoutParams(dp(14), dp(14));
            iconSize.setMarginEnd(dp(6));
            headline.addView(leading, iconSize);
        }
        title = label(message, 15, primaryColor);
        headline.addView(title, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
        content.addView(headline, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        FrameLayout imageFrame = new FrameLayout(context);
        imageFrame.setVisibility(kind == Kind.IMAGE ? View.VISIBLE : View.GONE);
        content.addView(imageFrame, insetContent(dp(156)));
        if (kind == Kind.IMAGE) {
            headline.setVisibility(View.GONE);
        }
        image = new RoundedPreview(context, dp(4));
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams imageSize = new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        imageSize.setMargins(dp(10), dp(8), dp(10), dp(8));
        imageFrame.addView(image, imageSize);
        imageProgress = new ProgressBar(context, null, android.R.attr.progressBarStyleSmall);
        imageProgress.setIndeterminateTintList(ColorStateList.valueOf(dark ? 0xFFB8B8B8 : 0xFF777777));
        imageFrame.addView(imageProgress, new FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER));
        imageStatus = label("图片读取失败 · 按 Tab 或 Enter 重试", 12, primaryColor);
        imageStatus.setVisibility(View.GONE);
        imageFrame.addView(imageStatus, new FrameLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        segmentStrip = new HorizontalScrollView(context) {
            @Override
            protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                super.onLayout(changed, left, top, right, bottom);
                revealSelectedSegment();
            }
        };
        segmentStrip.setHorizontalScrollBarEnabled(false);
        segmentStrip.setOverScrollMode(View.OVER_SCROLL_NEVER);
        segmentStrip.setFocusable(false);
        segmentStrip.setVisibility(View.GONE);
        segmentChips = new LinearLayout(context);
        segmentChips.setGravity(Gravity.CENTER_VERTICAL);
        segmentStrip.addView(segmentChips, new FrameLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
        content.addView(segmentStrip,
                insetContent(Math.max(1, Math.round(ClipboardPanelView.ROW_HEIGHT_DESIGN * panelScale))));

        View divider = new View(context);
        divider.setBackgroundColor(CandidateStyle.panelFooterDividerColor(dark));
        addView(divider, new LayoutParams(LayoutParams.MATCH_PARENT,
                Math.max(1, Math.round(ClipboardPanelView.FOOTER_DIVIDER_DESIGN * panelScale))));

        LinearLayout footerBar = new LinearLayout(context);
        footerBar.setGravity(Gravity.CENTER_VERTICAL);
        footerBar.setBackgroundColor(CandidateStyle.panelFooterColor(dark));
        addView(footerBar, new LayoutParams(LayoutParams.MATCH_PARENT,
                Math.max(1, Math.round(ClipboardPanelView.FOOTER_HEIGHT_DESIGN * panelScale))));

        segmentCounter = label("", 12, shortcutColor);
        segmentCounter.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        segmentCounter.setTypeface(Typeface.MONOSPACE);
        segmentCounter.setPaddingRelative(dp(16), 0, dp(8), 0);
        segmentCounter.setVisibility(View.GONE);
        footerBar.addView(segmentCounter, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));

        footerViewport = new HorizontalScrollView(context) {
            @Override
            protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
                super.onLayout(changed, left, top, right, bottom);
                if (pinExpandingFooter) {
                    int overflow = Math.max(0, footer.getWidth() - getWidth());
                    scrollTo(getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? 0 : overflow, 0);
                    if (resizeAnimator == null) {
                        pinExpandingFooter = false;
                    }
                }
            }
        };
        footerViewport.setFillViewport(true);
        footerViewport.setFocusable(false);
        footerViewport.setHorizontalScrollBarEnabled(false);
        footerViewport.setOverScrollMode(View.OVER_SCROLL_NEVER);
        footer = new LinearLayout(context);
        footer.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        footer.setPaddingRelative(dp(8), 0, dp(10), 0);
        footerViewport.addView(footer, new FrameLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
        footerBar.addView(footerViewport, new LayoutParams(0, LayoutParams.MATCH_PARENT, 1f));
        setShortcuts(kind.shortcuts);
    }

    void setImage(Bitmap preview) {
        image.setImageBitmap(preview);
        image.setVisibility(preview == null ? View.GONE : View.VISIBLE);
        imageProgress.setVisibility(View.GONE);
        imageStatus.setVisibility(preview == null ? View.VISIBLE : View.GONE);
    }

    private LayoutParams insetContent(int height) {
        LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, height);
        params.setMarginStart(dp(16));
        params.setMarginEnd(dp(16));
        return params;
    }

    void setImageLoading() {
        image.setVisibility(View.GONE);
        imageStatus.setVisibility(View.GONE);
        imageProgress.setVisibility(View.VISIBLE);
    }

    void setOnSegmentClick(IntConsumer onSegmentClick) {
        this.onSegmentClick = onSegmentClick;
    }

    void showSegments(List<String> tokens, int index) {
        boolean modeChanged = (index >= 0) != (visibleShortcuts == SEGMENT_SHORTCUTS);
        if (index < 0) {
            segmentStrip.setVisibility(View.GONE);
            headline.setVisibility(View.VISIBLE);
            segmentCounter.setVisibility(View.GONE);
            setShortcuts(kind.shortcuts);
            if (modeChanged) {
                resizeForMode();
            }
            return;
        }
        if (visibleSegments != tokens) {
            segmentChips.removeAllViews();
            for (int i = 0; i < tokens.size(); i++) {
                int tokenIndex = i;
                TextView chip = ClipboardPanelView.addSegmentChip(segmentChips, tokens.get(i), panelScale,
                        view -> {
                            if (onSegmentClick != null) {
                                onSegmentClick.accept(tokenIndex);
                            }
                        });
                chip.setEllipsize(TextUtils.TruncateAt.END);
                chip.setMaxWidth(dp(200));
                ClipboardPanelView.styleSegmentChip(chip, segmentPalette, panelScale, false);
            }
            visibleSegments = tokens;
            selectedSegment = -1;
            int count = tokens.size();
            int textWidth = (int) Math.ceil(segmentCounter.getPaint().measureText(count + "/" + count));
            segmentCounter.setMinWidth(textWidth + segmentCounter.getPaddingLeft()
                    + segmentCounter.getPaddingRight());
        }
        if (selectedSegment >= 0) {
            styleSegment(selectedSegment, false);
        }
        selectedSegment = index;
        styleSegment(index, true);
        headline.setVisibility(View.GONE);
        segmentStrip.setVisibility(View.VISIBLE);
        int count = tokens.size();
        segmentCounter.setText((index + 1) + "/" + count);
        segmentCounter.setContentDescription("第" + (index + 1) + "项，共" + count + "项");
        segmentCounter.setVisibility(View.VISIBLE);
        setShortcuts(SEGMENT_SHORTCUTS);
        if (modeChanged) {
            resizeForMode();
        }
        revealSelectedSegment();
    }

    private void revealSelectedSegment() {
        if (segmentStrip.getVisibility() != View.VISIBLE || selectedSegment < 0
                || selectedSegment >= segmentChips.getChildCount()) {
            return;
        }
        View selected = segmentChips.getChildAt(selectedSegment);
        int width = segmentStrip.getWidth();
        if (width <= 0 || selected.getWidth() <= 0) {
            return;
        }
        LayoutParams itemBounds = (LayoutParams) selected.getLayoutParams();
        int left = segmentChips.getLeft() + selected.getLeft() - itemBounds.leftMargin;
        int right = segmentChips.getLeft() + selected.getRight() + itemBounds.rightMargin;
        int scrollX = segmentStrip.getScrollX();
        int maxScroll = Math.max(0, segmentChips.getWidth() - width);
        if (left < scrollX || selected.getWidth() >= width) {
            segmentStrip.scrollTo(Math.min(maxScroll, left), 0);
        } else if (right > scrollX + width) {
            segmentStrip.scrollTo(Math.min(maxScroll, right - width), 0);
        }
    }

    private void resizeForMode() {
        if (!(getParent() instanceof View parent) || parent.getWidth() <= 0) {
            return;
        }
        ViewGroup.LayoutParams panelBounds = getLayoutParams();
        ViewGroup.LayoutParams contentBounds = content.getLayoutParams();
        int startWidth = panelBounds.width > 0 ? panelBounds.width : getWidth();
        int startHeight = contentBounds.height >= 0 ? contentBounds.height : content.getHeight();
        int endWidth = preferredWidth(parent.getWidth());
        cancelResize();
        if (!ValueAnimator.areAnimatorsEnabled() || startWidth <= 0 || startHeight <= 0 || endWidth <= 0) {
            setSegmentFooterAlpha(1f);
            applySize(endWidth, LayoutParams.WRAP_CONTENT);
            return;
        }
        contentBounds.height = LayoutParams.WRAP_CONTENT;
        content.measure(MeasureSpec.makeMeasureSpec(endWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int endHeight = content.getMeasuredHeight();
        applySize(startWidth, startHeight);
        boolean expanding = visibleShortcuts == SEGMENT_SHORTCUTS;
        if (expanding) {
            pinExpandingFooter = true;
            setSegmentFooterAlpha(0f);
        }
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        resizeAnimator = animator;
        animator.setDuration(RESIZE_DURATION_MS);
        animator.setInterpolator(RESIZE_EASING);
        animator.addUpdateListener(frame -> {
            float progress = (Float) frame.getAnimatedValue();
            applySize(Math.round(startWidth + (endWidth - startWidth) * progress),
                    Math.round(startHeight + (endHeight - startHeight) * progress));
            if (expanding) {
                setSegmentFooterAlpha(progress);
            }
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator finished) {
                if (resizeAnimator == finished) {
                    resizeAnimator = null;
                    applySize(endWidth, LayoutParams.WRAP_CONTENT);
                }
            }
        });
        animator.start();
    }

    private void applySize(int width, int height) {
        getLayoutParams().width = width;
        content.getLayoutParams().height = height;
        content.requestLayout();
    }

    private void cancelResize() {
        pinExpandingFooter = false;
        ValueAnimator animator = resizeAnimator;
        if (animator != null) {
            resizeAnimator = null;
            animator.cancel();
        }
    }

    private void setSegmentFooterAlpha(float alpha) {
        if (visibleShortcuts == SEGMENT_SHORTCUTS) {
            segmentCounter.setAlpha(alpha);
            footer.getChildAt(0).setAlpha(alpha);
            footer.getChildAt(1).setAlpha(alpha);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelResize();
        super.onDetachedFromWindow();
    }

    private void styleSegment(int index, boolean selected) {
        TextView chip = (TextView) segmentChips.getChildAt(index);
        chip.setSelected(selected);
        ClipboardPanelView.styleSegmentChip(chip, segmentPalette, panelScale, selected);
    }

    void addTouchableRegions(Region region) {
        Rect bounds = new Rect();
        int[] location = new int[2];
        addTouchRegion(segmentStrip, region, bounds, location);
        if (footer.getWidth() > footerViewport.getWidth()) {
            addTouchRegion(footerViewport, region, bounds, location);
            return;
        }
        for (int i = 0; i < footer.getChildCount(); i++) {
            addTouchRegion(footer.getChildAt(i), region, bounds, location);
        }
    }

    private static void addTouchRegion(View target, Region region, Rect bounds, int[] location) {
        if (target.getVisibility() == View.VISIBLE && target.getLocalVisibleRect(bounds)) {
            target.getLocationInWindow(location);
            bounds.offset(location[0], location[1]);
            region.op(bounds, Region.Op.UNION);
        }
    }

    void refreshShortcutStyle() {
        Shortcut[] shortcuts = visibleShortcuts;
        if (shortcuts != null) {
            visibleShortcuts = null;
            setShortcuts(shortcuts);
            resizeForMode();
        }
    }

    private void setShortcuts(Shortcut[] shortcuts) {
        if (visibleShortcuts == shortcuts) {
            return;
        }
        visibleShortcuts = shortcuts;
        footerViewport.scrollTo(0, 0);
        footer.removeAllViews();
        boolean mac = ModuleSettings.current().macKeys();
        for (Shortcut shortcut : shortcuts) {
            String suffix = (mac ? "\u202F" : "\u00A0\u00A0") + shortcut.label;
            String keyLabel = mac || shortcut.key >= KeyEvent.KEYCODE_DPAD_UP
                    && shortcut.key <= KeyEvent.KEYCODE_DPAD_RIGHT ? shortcut.glyph : shortcut.name;
            TextView target = label(keyLabel + suffix, 12, shortcutColor);
            if (mac && shortcut.key == KeyEvent.KEYCODE_ESCAPE && !target.getPaint().hasGlyph(shortcut.glyph)) {
                target.setText(shortcut.name + suffix);
            }
            target.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            target.setMinWidth(dp(48));
            target.setContentDescription(shortcut.name + " " + shortcut.label);
            target.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            if (mac) {
                addShortcutIcon(target, shortcut, suffix);
            } else {
                SpannableStringBuilder text = new SpannableStringBuilder(keyLabel + suffix);
                text.setSpan(new WindowsKeySpan(dp(4), dp(2), dp(3),
                                dark ? 0x21FFFFFF : 0x16000000),
                        0, keyLabel.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                target.setText(text);
            }
            StateListDrawable press = new StateListDrawable();
            press.addState(new int[]{android.R.attr.state_pressed}, new InsetDrawable(
                    new ContinuousRoundedDrawable(dark ? 0x1AFFFFFF : 0x14000000, dp(7)),
                    0, dp(5), 0, dp(5)));
            target.setBackground(press);
            target.setPaddingRelative(dp(6), 0, dp(6), 0);
            target.setOnClickListener(view -> shortcutAction.accept(this, shortcut.key));
            target.setFocusable(false);
            LayoutParams layout = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT);
            if (footer.getChildCount() > 0) {
                layout.setMarginStart(dp(6));
            }
            footer.addView(target, layout);
        }
    }

    int preferredWidth(int availableWidth) {
        int widthDp = visibleShortcuts == SEGMENT_SHORTCUTS ? 382 : kind == Kind.IMAGE ? 340 : 304;
        int width = dp(widthDp);
        if (!ModuleSettings.current().macKeys()) {
            int unconstrained = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
            int footerHeight = Math.max(1, Math.round(ClipboardPanelView.FOOTER_HEIGHT_DESIGN * panelScale));
            int height = MeasureSpec.makeMeasureSpec(footerHeight, MeasureSpec.EXACTLY);
            footer.measure(unconstrained, height);
            int required = footer.getMeasuredWidth();
            if (segmentCounter.getVisibility() == View.VISIBLE) {
                segmentCounter.measure(unconstrained, height);
                required += segmentCounter.getMeasuredWidth();
            }
            width = Math.max(width, required);
        }
        return Math.max(0, Math.min(width, availableWidth - dp(24)));
    }

    private static final class WindowsKeySpan extends ReplacementSpan {
        private final Paint background = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int horizontalPadding;
        private final int verticalPadding;
        private final int radius;

        WindowsKeySpan(int horizontalPadding, int verticalPadding, int radius, int color) {
            this.horizontalPadding = horizontalPadding;
            this.verticalPadding = verticalPadding;
            this.radius = radius;
            background.setColor(color);
        }

        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt metrics) {
            return (int) Math.ceil(paint.measureText(text, start, end)) + 2 * horizontalPadding;
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end, float x,
                int top, int baseline, int bottom, Paint paint) {
            canvas.drawRoundRect(x, baseline + paint.ascent() - verticalPadding,
                    x + getSize(paint, text, start, end, null), baseline + paint.descent() + verticalPadding,
                    radius, radius, background);
            canvas.drawText(text, start, end, x + horizontalPadding, baseline, paint);
        }
    }

    private void addShortcutIcon(TextView target, Shortcut shortcut, String suffix) {
        if (shortcut.icon == 0 || shortcutResources == null) {
            return;
        }
        Drawable icon = shortcutResources.getDrawable(shortcut.icon, null).mutate();
        int size = Math.round(target.getTextSize() * 1.18f);
        icon.setBounds(0, 0, size, size);
        icon.setTint(shortcutColor);
        SpannableStringBuilder text = new SpannableStringBuilder(shortcut.glyph + suffix);
        text.setSpan(new ImageSpan(icon) {
            @Override
            public int getSize(Paint paint, CharSequence text, int start, int end,
                    Paint.FontMetricsInt metrics) {
                return size;
            }

            @Override
            public void draw(Canvas canvas, CharSequence text, int start, int end, float x,
                    int top, int baseline, int bottom, Paint paint) {
                Paint.FontMetrics metrics = paint.getFontMetrics();
                float center = baseline + (metrics.ascent + metrics.descent) * 0.5f;
                canvas.save();
                canvas.translate(x, center - size * 0.5f);
                icon.draw(canvas);
                canvas.restore();
            }
        }, 0, shortcut.glyph.length(),
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        target.setText(text);
    }

    private TextView label(String text, int size, int color) {
        TextView view = new TextView(getContext());
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setSingleLine();
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setIncludeFontPadding(false);
        return view;
    }

    int dp(int value) {
        return Math.round(value * density);
    }

    // The preview is constructed inside the host IME context without an AppCompat theme.
    @android.annotation.SuppressLint("AppCompatCustomView")
    private static final class RoundedPreview extends ImageView {
        private final float radius;
        private final RectF imageBounds = new RectF();
        private final Path clip = new Path();

        RoundedPreview(Context context, float radius) {
            super(context);
            this.radius = radius;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            Drawable drawable = getDrawable();
            if (drawable == null) {
                return;
            }
            imageBounds.set(drawable.getBounds());
            getImageMatrix().mapRect(imageBounds);
            imageBounds.offset(getPaddingLeft(), getPaddingTop());
            clip.rewind();
            clip.addRoundRect(imageBounds, radius, radius, Path.Direction.CW);
            int checkpoint = canvas.save();
            canvas.clipPath(clip);
            super.onDraw(canvas);
            canvas.restoreToCount(checkpoint);
        }
    }
}
