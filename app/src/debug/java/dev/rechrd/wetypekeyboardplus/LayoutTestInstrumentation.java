package dev.rechrd.wetypekeyboardplus;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

public final class LayoutTestInstrumentation extends Instrumentation {
    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        start();
    }

    @Override
    public void onStart() {
        Bundle results = new Bundle();
        try {
            runOnMainSync(this::checkLayout);
            results.putString("stream", "PASS: compact size, original layout, inverse touch coordinates, "
                    + "edge hit testing, expanded height, hidden candidates, rounded style\n");
            finish(Activity.RESULT_OK, results);
        } catch (Throwable error) {
            results.putString("stream", "FAIL: " + error + "\n");
            finish(Activity.RESULT_CANCELED, results);
        }
    }

    private void checkLayout() {
        TouchView content = new TouchView(getTargetContext());
        CandidateStyle.applyIfChanged(content, 1f);
        require(content.getBackground() instanceof GradientDrawable, "Rounded background");
        require(((GradientDrawable) content.getBackground()).getCornerRadius() > 0,
                "Corner radius");
        require(content.getElevation() > 0, "Shadow elevation");
        ScaledCandidateLayout wrapper = create(content, 1000, 100);
        require(wrapper.getMeasuredWidth() == 650 && wrapper.getMeasuredHeight() == 65,
                "Compact dimensions");
        require(content.getMeasuredWidth() == 1000 && content.getMeasuredHeight() == 100,
                "Original content dimensions");
        dispatch(wrapper, MotionEvent.ACTION_DOWN, 65, 13);
        require(Math.abs(content.x - 100) < 0.01 && Math.abs(content.y - 20) < 0.01,
                "Inverse touch coordinates");
        dispatch(wrapper, MotionEvent.ACTION_UP, 65, 13);
        require(dispatch(wrapper, MotionEvent.ACTION_DOWN, 649, 64), "Inside edge");
        dispatch(wrapper, MotionEvent.ACTION_UP, 649, 64);
        require(!dispatch(wrapper, MotionEvent.ACTION_DOWN, 651, 13), "Outside edge");
        ScaledCandidateLayout expanded = create(new TouchView(getTargetContext()), 1000, 620);
        require(expanded.getMeasuredHeight() == 403, "Expanded height");
        TouchView hidden = new TouchView(getTargetContext());
        hidden.setVisibility(View.GONE);
        ScaledCandidateLayout hiddenWrapper = create(hidden, 1000, 100);
        require(hiddenWrapper.getVisibility() == View.GONE
                && hiddenWrapper.getMeasuredHeight() == 0, "Hidden candidates");
    }

    private ScaledCandidateLayout create(View content, int width, int height) {
        ScaledCandidateLayout wrapper = new ScaledCandidateLayout(content,
                new FrameLayout.LayoutParams(width, height));
        wrapper.measure(View.MeasureSpec.makeMeasureSpec(CandidateScale.compact(width),
                        View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.AT_MOST));
        wrapper.layout(0, 0, wrapper.getMeasuredWidth(), wrapper.getMeasuredHeight());
        return wrapper;
    }

    private static boolean dispatch(View target, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(0, 0, action, x, y, 0);
        try {
            return target.dispatchTouchEvent(event);
        } finally {
            event.recycle();
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class TouchView extends View {
        float x;
        float y;

        TouchView(Context context) {
            super(context);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            x = event.getX();
            y = event.getY();
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                performClick();
            }
            return true;
        }

        @Override
        public boolean performClick() {
            super.performClick();
            return true;
        }
    }
}
