package dev.rechrd.wetypekeyboardplus;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.Toast;

final class WeTypeHomeEntry {
    private static final String ACTIVITY =
            "com.tencent.wetype.plugin.hld.reactnative.activity.ImeMainSettingActivity";
    private static final String ENTRY_TAG = "dev.rechrd.wetypekeyboardplus.home_entry";

    static boolean isHomePager(String child, String parent) {
        return "androidx.viewpager2.widget.ViewPager2".equals(child)
                && "com.reactnativepagerview.a".equals(parent);
    }

    static void onBannerAdded(View banner, ApplicationInfo module) {
        if (banner.isAttachedToWindow()) {
            attachForBanner(banner, module);
            return;
        }
        banner.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View view) {
                view.removeOnAttachStateChangeListener(this);
                attachForBanner(view, module);
            }

            @Override
            public void onViewDetachedFromWindow(View view) {}
        });
    }

    private static void attachForBanner(View banner, ApplicationInfo module) {
        banner.post(() -> {
            if (!(banner.getRootView() instanceof FrameLayout root) || !banner.isAttachedToWindow()
                    || root.findViewWithTag(ENTRY_TAG) != null) {
                return;
            }
            Activity activity = hostActivity(banner.getContext());
            if (activity != null && ACTIVITY.equals(activity.getClass().getName())) {
                new WeTypeHomeEntry(activity, root, banner, module).attach();
            }
        });
    }

    private static Activity hostActivity(Context context) {
        for (Context current = context; current instanceof ContextWrapper wrapper;
                current = wrapper.getBaseContext()) {
            if (current instanceof Activity activity) {
                return activity;
            }
            try {
                Object activity = current.getClass().getMethod("getCurrentActivity").invoke(current);
                if (activity instanceof Activity owner) {
                    return owner;
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // A native ContextWrapper may contain the activity directly.
            }
        }
        return null;
    }

    private final FrameLayout decor;
    private final Button entry;
    private final Rect visible = new Rect();
    private final int[] decorPosition = new int[2];
    private final int[] pagerPosition = new int[2];
    private final ViewTreeObserver.OnGlobalLayoutListener onLayout = this::update;
    private final ViewTreeObserver.OnScrollChangedListener onScroll = this::update;
    private final View pager;
    private boolean dark;

    private WeTypeHomeEntry(Activity activity, FrameLayout decor, View pager, ApplicationInfo module) {
        this.decor = decor;
        this.pager = pager;
        entry = new Button(activity);
        entry.setTag(ENTRY_TAG);
        entry.setText("实体键盘增强 ›");
        entry.setContentDescription("打开实体键盘增强设置");
        entry.setAllCaps(false);
        entry.setSingleLine(true);
        entry.setTextSize(13);
        entry.setTypeface(Typeface.DEFAULT, Typeface.NORMAL);
        entry.setGravity(Gravity.CENTER);
        entry.setMinWidth(0);
        entry.setMinimumWidth(0);
        entry.setPaddingRelative(dp(12), 0, dp(12), 0);
        entry.setElevation(dp(1));
        entry.setVisibility(View.GONE);
        applyColors(isDark());
        entry.setOnClickListener(view -> {
            try {
                if (EmbeddedSettings.isEmbedded(activity, module)) {
                    EmbeddedSettings.open(activity, module);
                } else {
                    activity.startActivity(new Intent().setClassName(module.packageName,
                            module.packageName + ".MainActivity"));
                }
            } catch (Exception error) {
                Log.w("WeTypeDesktop", "Module home entry could not open", error);
                Toast.makeText(activity, "无法打开实体键盘增强设置", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void attach() {
        decor.addView(entry, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(44), Gravity.TOP | Gravity.LEFT));

        decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View view) {
                observe();
            }

            @Override
            public void onViewDetachedFromWindow(View view) {
                ViewTreeObserver observer = decor.getViewTreeObserver();
                if (observer.isAlive()) {
                    observer.removeOnGlobalLayoutListener(onLayout);
                    observer.removeOnScrollChangedListener(onScroll);
                }
            }
        });
        if (decor.isAttachedToWindow()) {
            observe();
        }
    }

    private void observe() {
        decor.getViewTreeObserver().addOnGlobalLayoutListener(onLayout);
        decor.getViewTreeObserver().addOnScrollChangedListener(onScroll);
        update();
    }

    private void update() {
        if (!pager.isShown() || !pager.getLocalVisibleRect(visible) || visible.top != 0) {
            entry.setVisibility(View.GONE);
            return;
        }
        // The home banner shares the header's content width, including on tablets.
        decor.getLocationInWindow(decorPosition);
        pager.getLocationInWindow(pagerPosition);
        int top = pagerPosition[1] - decorPosition[1] - dp(61);
        int minTop = decor.getRootWindowInsets() == null ? 0
                : decor.getRootWindowInsets().getSystemWindowInsetTop();
        if (top < minTop || pager.getWidth() <= 0) {
            entry.setVisibility(View.GONE);
            return;
        }
        boolean night = isDark();
        if (night != dark) {
            applyColors(night);
        }
        int right = pagerPosition[0] - decorPosition[0] + pager.getWidth();
        if (entry.getWidth() == 0) {
            entry.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    View.MeasureSpec.makeMeasureSpec(dp(44), View.MeasureSpec.EXACTLY));
        }
        int width = entry.getWidth() > 0 ? entry.getWidth() : entry.getMeasuredWidth();
        entry.setTranslationX(right - width);
        entry.setTranslationY(top);
        entry.setVisibility(View.VISIBLE);
    }

    private boolean isDark() {
        return (decor.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    private void applyColors(boolean dark) {
        this.dark = dark;
        GradientDrawable capsule = new GradientDrawable();
        capsule.setCornerRadius(dp(22));
        capsule.setColor(dark ? 0xFF253A34 : 0xFFF5FFFB);
        entry.setTextColor(dark ? 0xFF88E3C1 : 0xFF12664E);
        entry.setBackground(new RippleDrawable(
                ColorStateList.valueOf(dark ? 0x26FFFFFF : 0x1A12664E), capsule, null));
    }

    private int dp(float value) {
        return Math.round(value * decor.getResources().getDisplayMetrics().density);
    }
}
