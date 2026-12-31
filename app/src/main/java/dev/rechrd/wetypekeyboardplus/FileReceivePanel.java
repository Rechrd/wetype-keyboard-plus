package dev.rechrd.wetypekeyboardplus;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

final class FileReceivePanel extends LinearLayout {
    static final long RESULT_HOLD_MS = 2000L;
    private static final long FADE_OUT_MS = 180L;
    private static final long COMPLETION_FADE_MS = 200L;
    private final TextView statusLabel;
    private final NativeFileReceive.Visuals visuals;
    private final ImageView device;
    private NativeFileReceive.Status status;

    FileReceivePanel(Context context, NativeFileReceive.Visuals visuals) {
        super(context);
        this.visuals = visuals;
        boolean dark = CandidateLook.isDark(context);
        ClipboardPanelView.Palette palette = ClipboardPanelView.Palette.of(dark);
        float radius = dp(15);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        setPadding(dp(18), dp(10), dp(18), dp(14));
        setBackground(new ContinuousRoundedDrawable(palette.panelStart, radius,
                palette.panelStroke, Math.max(1f, dp(1))));
        setOutlineProvider(new CandidateStyle.ContinuousOutline(radius, dark));
        setClipToOutline(true);
        setElevation(dp(8));

        int graphicSize = dp(112);
        FrameLayout graphic = new FrameLayout(context);
        if (visuals.connecting() != null) {
            graphic.addView(visuals.connecting(), new FrameLayout.LayoutParams(
                    graphicSize, graphicSize, Gravity.CENTER));
        }
        device = new ImageView(context);
        device.setImageDrawable(visuals.device());
        device.setScaleType(ImageView.ScaleType.FIT_CENTER);
        device.setImageTintList(ColorStateList.valueOf(palette.textPrimary));
        graphic.addView(device, new FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER));
        visuals.progress().setGravity(Gravity.CENTER);
        visuals.progress().setIncludeFontPadding(false);
        visuals.progress().setVisibility(View.GONE);
        graphic.addView(visuals.progress(), new FrameLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        if (visuals.complete() != null) {
            visuals.complete().setVisibility(View.GONE);
            graphic.addView(visuals.complete(), new FrameLayout.LayoutParams(dp(36), dp(36), Gravity.CENTER));
        }
        addView(graphic, new LayoutParams(LayoutParams.MATCH_PARENT, graphicSize));
        statusLabel = new TextView(context);
        statusLabel.setGravity(Gravity.CENTER);
        statusLabel.setTextSize(14);
        statusLabel.setTextColor(palette.textPrimary);
        addView(statusLabel, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        update(new NativeFileReceive.Snapshot(NativeFileReceive.Status.CONNECTING, 0));
    }

    void update(NativeFileReceive.Snapshot snapshot) {
        NativeFileReceive.Status next = snapshot.status();
        boolean receiving = next == NativeFileReceive.Status.RECEIVING;
        if (receiving) {
            String percent = snapshot.percent() + "%";
            if (!percent.contentEquals(visuals.progress().getText())) {
                visuals.progress().setText(percent);
            }
        }
        if (status == next) {
            return;
        }
        status = next;
        statusLabel.setText(next.text);
        visuals.progress().setVisibility(receiving ? View.VISIBLE : View.GONE);
        device.setVisibility(receiving || next == NativeFileReceive.Status.COMPLETE ? View.GONE : View.VISIBLE);
        if (receiving) {
            visuals.speedUpRipples().run();
        }
        if (next == NativeFileReceive.Status.COMPLETE) {
            showCompletion();
        } else if (next.terminal) {
            visuals.stopRipples().run();
        }
    }

    private void showCompletion() {
        View ripple = visuals.connecting();
        View check = visuals.complete();
        if (check != null) {
            check.setAlpha(ripple == null ? 1f : 0f);
            check.setVisibility(View.VISIBLE);
            visuals.playComplete().run();
        }
        if (ripple == null) {
            return;
        }
        ValueAnimator transition = ValueAnimator.ofFloat(0f, 1f);
        transition.setDuration(COMPLETION_FADE_MS);
        transition.setInterpolator(new AccelerateDecelerateInterpolator());
        transition.addUpdateListener(animation -> {
            float progress = (float) animation.getAnimatedValue();
            ripple.setAlpha(1f - progress);
            if (check != null) {
                check.setAlpha(progress);
            }
        });
        transition.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                ripple.setVisibility(View.GONE);
                visuals.stopRipples().run();
            }
        });
        transition.start();
    }

    void fadeOut(Runnable onEnd) {
        animate().cancel();
        animate().alpha(0f).setDuration(FADE_OUT_MS)
                .setInterpolator(new AccelerateDecelerateInterpolator()).withEndAction(onEnd).start();
    }

    int dp(int size) {
        return Math.round(size * getResources().getDisplayMetrics().density);
    }
}
