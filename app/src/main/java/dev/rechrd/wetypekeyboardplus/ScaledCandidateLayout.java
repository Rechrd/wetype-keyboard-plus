package dev.rechrd.wetypekeyboardplus;

import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;

final class ScaledCandidateLayout extends FrameLayout {
    private static final int SINGLE_ROW_MAX_ORIGINAL_HEIGHT = 160;
    private static volatile int singleRowWidth;
    private static volatile int singleRowHeight;
    private final View content;
    private int maxInnerWidth;
    private int maxInnerHeight;
    private int reportedWidth;
    private int reportedHeight;
    private int reportedFit;
    private boolean outerLayoutPosted;

    ScaledCandidateLayout(View content, FrameLayout.LayoutParams original) {
        super(content.getContext());
        this.content = content;
        saveMaxSize(original);
        setClipChildren(false);
        setClipToPadding(false);
        setVisibility(content.getVisibility());
        content.setPivotX(0);
        content.setPivotY(0);
        content.setScaleX(CandidateScale.FACTOR);
        content.setScaleY(CandidateScale.FACTOR);
        setLayoutParams(outerParams(original));
        addView(content, innerParams(original));
    }

    void updatePosition(FrameLayout.LayoutParams original) {
        saveMaxSize(original);
        setLayoutParams(outerParams(original));
    }

    private void saveMaxSize(FrameLayout.LayoutParams original) {
        if (original.width > 0) {
            maxInnerWidth = original.width;
        }
        if (original.height > 0) {
            maxInnerHeight = original.height;
        }
    }

    static int singleRowWidth() {
        return singleRowWidth;
    }

    static int singleRowHeight() {
        return singleRowHeight;
    }

    static FrameLayout.LayoutParams innerParams(FrameLayout.LayoutParams original) {
        return new FrameLayout.LayoutParams(original.width, original.height,
                Gravity.TOP | Gravity.START);
    }

    private FrameLayout.LayoutParams outerParams(FrameLayout.LayoutParams original) {
        FrameLayout.LayoutParams outer = new FrameLayout.LayoutParams(original);
        outer.width = CandidateScale.compact(maxInnerWidth > 0 ? maxInnerWidth : original.width);
        outer.height = CandidateScale.compact(
                maxInnerHeight > 0 ? maxInnerHeight : original.height);
        return outer;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (content.getVisibility() == GONE) {
            setMeasuredDimension(0, 0);
            return;
        }
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) content.getLayoutParams();
        int innerMaxWidth = maxInnerWidth > 0
                ? maxInnerWidth : CandidateScale.expanded(MeasureSpec.getSize(widthMeasureSpec));
        int heightSpec = getChildMeasureSpec(expandedSpec(heightMeasureSpec), 0, params.height);
        content.measure(MeasureSpec.makeMeasureSpec(innerMaxWidth, MeasureSpec.EXACTLY), heightSpec);
        int height = content.getMeasuredHeight();
        if (height > 0 && height <= SINGLE_ROW_MAX_ORIGINAL_HEIGHT) {
            int fit = fitWidth(content, innerMaxWidth);
            if (fit > 0 && fit < content.getMeasuredWidth()) {
                content.measure(MeasureSpec.makeMeasureSpec(fit, MeasureSpec.EXACTLY), heightSpec);
            }
        }
        int outerWidth = CandidateScale.compact(content.getMeasuredWidth());
        int outerHeight = CandidateScale.compact(content.getMeasuredHeight());
        updateOuterWidth(outerWidth);
        setMeasuredDimension(outerWidth, resolveSize(outerHeight, heightMeasureSpec));
    }

    private int fitWidth(View root, int maxWidth) {
        View list = findList(root);
        if (list == null) {
            return maxWidth;
        }
        int listHeight = list.getMeasuredHeight();
        if (listHeight <= 0) {
            return maxWidth;
        }
        int extra = root.getPaddingLeft() + root.getPaddingRight();
        ViewParent parent = list.getParent();
        if (parent instanceof ViewGroup group) {
            extra += group.getPaddingLeft() + group.getPaddingRight();
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child != list && child.getVisibility() != GONE) {
                    extra += child.getMeasuredWidth();
                }
            }
        }
        int heightSpec = MeasureSpec.makeMeasureSpec(listHeight, MeasureSpec.EXACTLY);
        list.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), heightSpec);
        int listWidth = list.getMeasuredWidth();
        if (listWidth <= 0) {
            return maxWidth;
        }
        int available = Math.max(0, maxWidth - extra);
        int items = callIntMethod(list, "getItemCount");
        int children = callIntMethod(list, "getChildNum");
        if (available > listWidth && items > children) {
            int savedRight = list.getRight();
            int savedWidth = savedRight - list.getLeft();
            list.setRight(list.getLeft() + Math.max(available, savedWidth));
            list.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED), heightSpec);
            listWidth = list.getMeasuredWidth();
            list.setRight(savedRight);
        }
        int desired = Math.min(maxWidth, listWidth + extra);
        if (desired != reportedFit) {
            reportedFit = desired;
            Log.i("WeTypeDesktop", "Candidate fit: list=" + listWidth + "; extra=" + extra
                    + "; desired=" + desired + "; max=" + maxWidth
                    + "; items=" + items + "; children=" + children);
        }
        return desired;
    }

    private static int callIntMethod(View view, String name) {
        try {
            Object result = view.getClass().getMethod(name).invoke(view);
            return result instanceof Number number ? number.intValue() : -1;
        } catch (Throwable e) {
            return -1;
        }
    }

    private static View findList(View view) {
        if (view.getClass().getName().endsWith(".SelfDrawScrollView")) {
            return view;
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findList(group.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private void updateOuterWidth(int width) {
        ViewGroup.LayoutParams params = getLayoutParams();
        if (params == null || params.width <= 0 || params.width == width) {
            return;
        }
        params.width = width;
        if (!outerLayoutPosted) {
            outerLayoutPosted = true;
            post(() -> {
                outerLayoutPosted = false;
                requestLayout();
            });
        }
    }

    private static int expandedSpec(int spec) {
        return MeasureSpec.makeMeasureSpec(CandidateScale.expanded(MeasureSpec.getSize(spec)),
                MeasureSpec.getMode(spec));
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int width = content.getMeasuredWidth();
        int height = content.getMeasuredHeight();
        content.layout(0, 0, width, height);
        if (width > 0 && height > 0) {
            if (height <= SINGLE_ROW_MAX_ORIGINAL_HEIGHT) {
                singleRowWidth = getWidth();
                singleRowHeight = getHeight();
            }
            if (width != reportedWidth || height != reportedHeight) {
                reportedWidth = width;
                reportedHeight = height;
                Log.i("WeTypeDesktop", "Candidate size: original=" + width + "x" + height
                        + "; compact=" + getWidth() + "x" + getHeight()
                        + "; scale=" + content.getScaleX() + "," + content.getScaleY());
            }
        }
    }
}
