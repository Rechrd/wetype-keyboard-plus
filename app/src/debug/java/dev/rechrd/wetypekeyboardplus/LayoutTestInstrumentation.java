package dev.rechrd.wetypekeyboardplus;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Outline;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.lang.reflect.Field;

public final class LayoutTestInstrumentation extends Instrumentation {
    private boolean symbols;

    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        symbols = arguments != null && "symbols".equals(arguments.getString("scenario"));
        start();
    }

    @Override
    public void onStart() {
        Bundle results = new Bundle();
        try {
            if (symbols) {
                checkSymbolPanel();
                runOnMainSync(this::checkCapsuleShadow);
                runOnMainSync(this::checkNoticePanels);
                runOnMainSync(this::checkWindowsNoticeKeycaps);
                runOnMainSync(this::checkNoticeResize);
                CountDownLatch rippleFaded = new CountDownLatch(1);
                runOnMainSync(() -> checkFileReceivePanel(rippleFaded));
                require(rippleFaded.await(3, TimeUnit.SECONDS), "The completion transition finishes");
                checkFileReceiveRippleColor();
                runOnMainSync(this::checkListSizing);
                runOnMainSync(this::checkEmojiPanel);
                results.putString("stream", "PASS: floating panels, file receive states, notice shortcuts and capsule styling\n");
                finish(Activity.RESULT_OK, results);
                return;
            }
            runOnMainSync(this::checkLayout);
            results.putString("stream", "PASS: compact size, original layout, inverse touch coordinates, "
                    + "edge hit testing, expanded height, hidden candidates, rounded style\n");
            finish(Activity.RESULT_OK, results);
        } catch (Throwable error) {
            results.putString("stream", "FAIL: " + error + "\n");
            finish(Activity.RESULT_CANCELED, results);
        }
    }

    private void checkEmojiPanel() {
        ArrayList<String> inserted = new ArrayList<>();
        SymbolPanelContent emoji = new SymbolPanelContent(getTargetContext(), 1f, false,
                new ArrayList<>(), inserted::add, true);
        emoji.measure(View.MeasureSpec.makeMeasureSpec(420, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.AT_MOST));
        emoji.layout(0, 0, emoji.getMeasuredWidth(), emoji.getMeasuredHeight());
        require(emoji.findViewWithTag(SymbolCatalog.Category.BRACKETS) == null,
                "Emoji footer does not contain symbol categories");
        require(emoji.findViewWithTag(SymbolCatalog.Category.EMOJI_SMILEYS).isSelected(),
                "Smileys are initially selected when history is empty");
        emoji.handleKeyDown(KeyEvent.KEYCODE_DPAD_DOWN, 0);
        emoji.handleKeyDown(KeyEvent.KEYCODE_ENTER, 0);
        require(inserted.size() == 1 && inserted.get(0).equals("😀"), "Emoji is inserted as a whole");
        require(SymbolCatalog.decodeEmoji("1F3F3 FE0F 200D 1F308").equals("🏳️‍🌈"),
                "Emoji joiner and variation selector are preserved");
        require(SymbolCatalog.decodeEmoji("1F1E8 1F1F3").equals("🇨🇳"), "Flag code points stay together");
        emoji.advanceCategory();
        require(emoji.findViewWithTag(SymbolCatalog.Category.EMOJI_NATURE).isSelected(),
                "Tab advances to the next emoji category");
    }

    private void checkListSizing() {
        Context context = getTargetContext();
        View header = new View(context);
        ScrollView scroll = new ScrollView(context);
        scroll.setPadding(12, 12, 12, 12);
        LinearLayout rows = new LinearLayout(context);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rows);
        for (int i = 0; i < 7; i++) {
            rows.addView(new View(context), new LinearLayout.LayoutParams(-1, 84));
        }
        View footer = new View(context);
        int footerHeight = ClipboardPanelView.FOOTER_HEIGHT_DESIGN + ClipboardPanelView.FOOTER_DIVIDER_DESIGN;
        ClipboardPanelView.ListContent content = new ClipboardPanelView.ListContent(
                context, header, scroll, footer, 60, 5 * 84, footerHeight);
        int wide = View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY);
        int tall = View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.AT_MOST);
        content.measure(wide, tall);
        content.layout(0, 0, content.getMeasuredWidth(), content.getMeasuredHeight());
        require(scroll.getHeight() == 5 * 84 + 24, "Long list reserves exactly five rows and insets");
        scroll.scrollTo(0, 94);
        require(scroll.getScrollY() > 0 && footer.getTop() == scroll.getBottom()
                && footer.getBottom() == content.getHeight(), "Clipboard footer stays fixed");

        int narrow = View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY);
        content.measure(narrow, View.MeasureSpec.makeMeasureSpec(245, View.MeasureSpec.AT_MOST));
        content.layout(0, 0, content.getMeasuredWidth(), content.getMeasuredHeight());
        require(header.getHeight() == 60 && scroll.getTop() == 60 && scroll.getBottom() == 245 - footerHeight
                && scroll.getWidth() == 320 && footer.getHeight() == footerHeight,
                "Content adapts to less space without clipping the header or footer");

        rows.removeViews(1, 6);
        content.measure(wide, tall);
        require(content.getMeasuredHeight() == 60 + 84 + 24 + footerHeight, "Short list still shows the hint");
        footer.setVisibility(View.GONE);
        content.measure(wide, tall);
        require(content.getMeasuredHeight() == 60 + 84 + 24,
                "Hidden footer releases all its space");
    }

    private void checkCapsuleShadow() {
        Configuration day = new Configuration(getTargetContext().getResources().getConfiguration());
        day.uiMode = (day.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | Configuration.UI_MODE_NIGHT_NO;
        Context context = getTargetContext().createConfigurationContext(day);
        Bitmap actual = renderCapsule(context, true);
        Bitmap voice = renderCapsule(context, false);
        int languageShadow = Color.red(actual.getPixel(120, 100));
        int voiceShadow = Color.red(voice.getPixel(120, 100));
        require(voiceShadow < 255 && Math.abs(languageShadow - voiceShadow) <= 6,
                "Voice and language capsules have similar soft shadows");
        require(Color.green(voice.getPixel(120, 66)) > Color.red(voice.getPixel(120, 66)),
                "Voice capsule retains its green fill");

        Bitmap before = Bitmap.createBitmap(240, 132, Bitmap.Config.ARGB_8888);
        before.eraseColor(Color.WHITE);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.BLACK);
        paint.setShadowLayer(60f * 15f / 72f, 0, 60f * 4f / 72f, 0x33000000);
        RectF surface = new RectF(45, 36, 195, 96);
        Canvas reference = new Canvas(before);
        reference.drawRoundRect(surface, 30, 30, paint);
        paint.clearShadowLayer();
        paint.setColor(Color.WHITE);
        reference.drawRoundRect(surface, 30, 30, paint);
        require(actual.getPixel(120, 66) == Color.WHITE, "Light capsule face is white");
        require(Color.red(actual.getPixel(120, 100)) < 255, "Soft shadow extends outside the capsule");
        require(darkestGray(actual) > darkestGray(before), "No dark underpaint at the capsule edge");

        day.uiMode = (day.uiMode & ~Configuration.UI_MODE_NIGHT_MASK) | Configuration.UI_MODE_NIGHT_YES;
        Context night = getTargetContext().createConfigurationContext(day);
        checkNoticeCapsule(context, CandidateLook.MAIN_TEXT_COLOR, Color.WHITE);
        checkNoticeCapsule(night, CandidateLook.DARK_MAIN_TEXT_COLOR,
                CandidateLook.DARK_BACKGROUND_COLOR);

        Outline outline = new Outline();
        View panel = new View(context);
        panel.layout(0, 0, 240, 132);
        new CandidateStyle.ContinuousOutline(18, false).getOutline(panel, outline);
        require(outline.getAlpha() > 0f && outline.getAlpha() < 1f, "Soft panel outline shadow");
    }

    private static Bitmap renderCapsule(Context context, boolean languageIndicator) {
        return renderCapsule(new VoiceIndicatorView(context, null, 150, 60, languageIndicator));
    }

    private static void checkNoticeCapsule(Context context, int foreground, int background) {
        VoiceIndicatorView capsule = VoiceIndicatorView.forNotice(context, "Clipboard notice", 60, 220);
        require(capsule.capsuleWidth() > 60 && capsule.capsuleWidth() < 220,
                "Notice width fits its text and leaves room for shadow");
        require(!capsule.isClickable() && !capsule.isFocusable(), "Notice does not capture input");
        Bitmap rendered = renderCapsule(capsule);
        boolean hasTextColor = false;
        for (int y = 50; y < 82; y++) {
            for (int x = 75; x < 165; x++) {
                hasTextColor |= rendered.getPixel(x, y) == foreground;
            }
        }
        require(hasTextColor, "Notice uses neutral candidate text color");
        require(rendered.getPixel(120, 43) == background, "Notice uses the language capsule surface");

        Bitmap icon = Bitmap.createBitmap(12, 24, Bitmap.Config.ARGB_8888);
        icon.eraseColor(Color.BLACK);
        VoiceIndicatorView iconNotice = VoiceIndicatorView.forNotice(context, "Tip", icon, 60, 220);
        require(iconNotice.capsuleWidth()
                > VoiceIndicatorView.forNotice(context, "Tip", 60, 220).capsuleWidth(),
                "Clipboard notice reserves space for the leading icon");
        Bitmap iconRender = renderCapsule(iconNotice);
        int iconX = -1;
        for (int x = 65; x < 120; x++) {
            if (iconRender.getPixel(x, 66) == foreground) {
                iconX = x + 4;
                break;
            }
        }
        require(iconX >= 0 && iconRender.getPixel(iconX, 54) == foreground
                && iconRender.getPixel(iconX, 78) == foreground,
                "Leading icon uses neutral tint and keeps its tall proportions");
    }

    private static Bitmap renderCapsule(VoiceIndicatorView capsule) {
        capsule.layout(0, 0, 240, 132);
        try {
            Field opacity = VoiceIndicatorView.class.getDeclaredField("alpha");
            opacity.setAccessible(true);
            opacity.setFloat(capsule, 1f);
            Field scale = VoiceIndicatorView.class.getDeclaredField("widthScale");
            scale.setAccessible(true);
            scale.setFloat(capsule, 1f);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
        Bitmap result = Bitmap.createBitmap(240, 132, Bitmap.Config.ARGB_8888);
        result.eraseColor(Color.WHITE);
        capsule.setVisibility(View.VISIBLE);
        capsule.draw(new Canvas(result));

        return result;
    }

    private void checkWindowsNoticeKeycaps() {
        Context context = getTargetContext();
        android.content.SharedPreferences prefs = context.getSharedPreferences(
                "layout_test_windows_keycaps", Context.MODE_PRIVATE);
        prefs.edit().putBoolean(ModuleSettings.MAC, false).apply();
        ModuleSettings.update(prefs);
        try {
            ArrayList<Integer> clicked = new ArrayList<>();
            CandidateNoticePanel panel = new CandidateNoticePanel(context, CandidateNoticePanel.Kind.TEXT,
                    "测试提示", null, context.getResources(), (notice, key) -> clicked.add(key));
            LinearLayout footerBar = (LinearLayout) panel.getChildAt(2);
            android.widget.HorizontalScrollView viewport =
                    (android.widget.HorizontalScrollView) footerBar.getChildAt(1);
            LinearLayout footer = (LinearLayout) viewport.getChildAt(0);
            panel.measure(View.MeasureSpec.makeMeasureSpec(panel.dp(304), View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            panel.layout(0, 0, panel.getMeasuredWidth(), panel.getMeasuredHeight());
            String[] keys = {"Tab", "Enter", "Esc"};
            for (int i = 0; i < keys.length; i++) {
                TextView target = (TextView) footer.getChildAt(i);
                android.text.Spanned label = (android.text.Spanned) target.getText();
                android.text.style.ReplacementSpan[] spans = label.getSpans(
                        0, label.length(), android.text.style.ReplacementSpan.class);
                require(spans.length == 1 && label.getSpanStart(spans[0]) == 0
                                && label.getSpanEnd(spans[0]) == keys[i].length()
                                && label.toString().startsWith(keys[i]),
                        "Windows keycap covers just " + keys[i]);
                Bitmap image = Bitmap.createBitmap(target.getWidth(), target.getHeight(),
                        Bitmap.Config.ARGB_8888);
                target.draw(new Canvas(image));
                int keyWidth = spans[0].getSize(target.getPaint(), label, 0, keys[i].length(), null);
                int keyStart = target.getPaddingLeft();
                int centerY = target.getHeight() / 2;
                int keyAlpha = Color.alpha(image.getPixel(keyStart + panel.dp(2), centerY));
                int gapAlpha = Color.alpha(image.getPixel(keyStart + keyWidth + panel.dp(1), centerY));
                require(keyAlpha > 0 && keyAlpha < 255 && gapAlpha == 0,
                        "Windows keycap paints a translucent fill with a clear gap before the action");
                image.recycle();
                target.performClick();
            }
            require(clicked.equals(java.util.List.of(KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_ENTER,
                    KeyEvent.KEYCODE_ESCAPE)), "Windows keycaps retain the existing touch actions");
            panel.showSegments(java.util.List.of("甲", "乙"), 0);
            int width = panel.preferredWidth(panel.dp(600));
            panel.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            panel.layout(0, 0, panel.getMeasuredWidth(), panel.getMeasuredHeight());
            require(footer.getWidth() == viewport.getWidth(),
                    "Five Windows keycaps fit at the preferred segmentation width");
        } finally {
            prefs.edit().clear().apply();
            ModuleSettings.update(null);
        }
    }

    private void checkNoticePanels() {
        Context context = getTargetContext();
        for (CandidateNoticePanel.Kind kind : CandidateNoticePanel.Kind.values()) {
            ArrayList<Integer> clicked = new ArrayList<>();
            Bitmap icon = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888);
            Paint ink = new Paint();
            ink.setColor(Color.BLACK);
            new Canvas(icon).drawRect(10f, 5f, 22f, 27f, ink);
            CandidateNoticePanel panel = new CandidateNoticePanel(context, kind, "测试提示", icon,
                    context.getResources(), (notice, key) -> clicked.add(key));
            LinearLayout content = (LinearLayout) panel.getChildAt(0);
            LinearLayout headline = (LinearLayout) content.getChildAt(0);
            android.widget.ImageView leading = (android.widget.ImageView) headline.getChildAt(0);
            TextView title = (TextView) headline.getChildAt(1);
            View divider = panel.getChildAt(1);
            LinearLayout footerBar = (LinearLayout) panel.getChildAt(2);
            TextView counter = (TextView) footerBar.getChildAt(0);
            android.widget.HorizontalScrollView footerViewport =
                    (android.widget.HorizontalScrollView) footerBar.getChildAt(1);
            LinearLayout footer = (LinearLayout) footerViewport.getChildAt(0);
            int iconCount = 0;
            for (int i = 0; i < footer.getChildCount(); i++) {
                TextView target = (TextView) footer.getChildAt(i);
                require(target.getContentDescription().length() > 0 && target.isClickable(),
                        "Each shortcut has a named touch target");
                if (target.getText() instanceof android.text.Spanned text) {
                    iconCount += text.getSpans(0, text.length(), android.text.style.ImageSpan.class).length;
                }
            }
            int nativeIconCount = kind == CandidateNoticePanel.Kind.TEXT
                    || kind == CandidateNoticePanel.Kind.IMAGE ? 2 : 1;
            require(iconCount == nativeIconCount, "Tab and Enter use native icon spans");
            TextView escape = (TextView) footer.getChildAt(footer.getChildCount() - 1);
            String escapeGlyph = escape.getPaint().hasGlyph("⎋") ? "⎋" : "Esc";
            require(escape.getText().toString().startsWith(escapeGlyph),
                    "Escape uses the system glyph when available");
            int width = View.MeasureSpec.makeMeasureSpec(panel.dp(304), View.MeasureSpec.EXACTLY);
            int height = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED);
            panel.measure(width, height);
            panel.layout(0, 0, panel.getMeasuredWidth(), panel.getMeasuredHeight());
            if (kind != CandidateNoticePanel.Kind.IMAGE) {
                require(leading.getLeft() == panel.dp(14)
                        && leading.getWidth() == panel.dp(14) && leading.getHeight() == panel.dp(14)
                        && title.getLeft() - leading.getRight() == panel.dp(6)
                        && leading.getDrawable().getIntrinsicWidth() < leading.getDrawable().getIntrinsicHeight(),
                        "Notice heading uses a close proportional icon and a smaller left inset");
            }
            float scale = ClipboardPanelView.resolvePanelScale(context);
            require(divider.getTop() == content.getBottom() && divider.getBottom() == footerBar.getTop()
                    && footerBar.getBottom() == panel.getHeight() && footerBar.getWidth() == panel.getWidth()
                    && counter.getVisibility() == View.GONE,
                    "Shortcut footer spans the panel and is attached to its bottom");
            require(footer.getHeight() == Math.max(1, Math.round(ClipboardPanelView.FOOTER_HEIGHT_DESIGN * scale))
                    && divider.getHeight() == Math.max(1,
                            Math.round(ClipboardPanelView.FOOTER_DIVIDER_DESIGN * scale)),
                    "Shortcut footer and divider match symbol panel dimensions");
            TextView first = (TextView) footer.getChildAt(0);
            require(escape.getRight() == footer.getWidth() - footer.getPaddingRight()
                    && first.getGravity() == (android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL)
                    && first.getHeight() == footer.getHeight()
                    && footer.getChildAt(1).getLeft() > first.getRight(),
                    "Shortcut groups align to the right, vertically centered with gaps");
            first.setPressed(true);
            StateListDrawable feedback = (StateListDrawable) first.getBackground();
            feedback.setBounds(0, 0, first.getWidth(), first.getHeight());
            Rect pressed = ((InsetDrawable) feedback.getCurrent()).getDrawable().getBounds();
            require(pressed.top == panel.dp(5) && pressed.bottom == first.getHeight() - panel.dp(5),
                    "Press feedback leaves equal vertical margins within the touch target");
            first.setPressed(false);
            android.graphics.Region hitRegion = new android.graphics.Region();
            panel.addTouchableRegions(hitRegion);
            int[] location = new int[2];
            first.getLocationInWindow(location);
            int centerY = location[1] + first.getHeight() / 2;
            require(hitRegion.contains(location[0] + first.getWidth() / 2, centerY)
                    && !hitRegion.contains(location[0] + first.getWidth() + 1, centerY),
                    "Only shortcut targets take touches from the editor");
            first.performClick();
            escape.performClick();
            require(clicked.equals(java.util.Arrays.asList(kind == CandidateNoticePanel.Kind.CODE
                    ? KeyEvent.KEYCODE_ENTER : KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_ESCAPE)),
                    "Shortcut taps invoke the same keys as the keyboard");
            if (kind == CandidateNoticePanel.Kind.TEXT) {
                ArrayList<Integer> selectedTokens = new ArrayList<>();
                panel.setOnSegmentClick(selectedTokens::add);
                panel.showSegments(java.util.Arrays.asList("测试", "提示", "词块"), 1);
                require(counter.getVisibility() == View.VISIBLE && "2/3".contentEquals(counter.getText()),
                        "Counter shows the one-based selection and number of words");
                android.widget.HorizontalScrollView strip =
                        (android.widget.HorizontalScrollView) content.getChildAt(2);
                LinearLayout chips = (LinearLayout) strip.getChildAt(0);
                TextView selected = (TextView) chips.getChildAt(1);
                require(headline.getVisibility() == View.GONE && strip.getVisibility() == View.VISIBLE
                        && strip.getBackground() == null
                        && chips.getChildCount() == 3 && selected.isSelected()
                        && selected.getBackground() instanceof ContinuousRoundedDrawable
                        && selected.getCurrentTextColor() == Color.WHITE,
                        "Segmentation shows rounded chips with a highlighted selection");
                chips.getChildAt(2).performClick();
                require(selectedTokens.equals(java.util.Collections.singletonList(2)),
                        "Touching a chip selects its word for insertion");
                require(footer.getChildCount() == 5
                        && "左方向键 上一项".contentEquals(footer.getChildAt(0).getContentDescription())
                        && "右方向键 下一项".contentEquals(footer.getChildAt(1).getContentDescription())
                        && "Tab 返回".contentEquals(footer.getChildAt(2).getContentDescription())
                        && "Enter 键入".contentEquals(footer.getChildAt(3).getContentDescription())
                        && "Esc 取消".contentEquals(footer.getChildAt(4).getContentDescription()),
                        "Segmentation shows the two arrows before Tab, Enter and Escape");
                int expanded = View.MeasureSpec.makeMeasureSpec(panel.preferredWidth(panel.dp(450)),
                        View.MeasureSpec.EXACTLY);
                panel.measure(expanded, height);
                panel.layout(0, 0, panel.getMeasuredWidth(), panel.getMeasuredHeight());
                require(footer.getWidth() == footerViewport.getWidth(), "All five shortcuts fit at normal width");
                require(counter.getLeft() == 0 && counter.getRight() == footerViewport.getLeft(),
                        "Counter stays at the left edge of the footer");
                int narrow = View.MeasureSpec.makeMeasureSpec(panel.dp(245), View.MeasureSpec.EXACTLY);
                panel.measure(narrow, height);
                panel.layout(0, 0, panel.getMeasuredWidth(), panel.getMeasuredHeight());
                require(footer.getWidth() > footerViewport.getWidth(), "Narrow layouts can scroll the shortcuts");
                footerViewport.scrollTo(footer.getWidth(), 0);
                require(footerViewport.getScrollX() > 0 && counter.getLeft() == 0
                        && "2/3".contentEquals(counter.getText()), "The counter is pinned when shortcuts scroll");
                java.util.List<String> manyWords = java.util.Arrays.asList(
                        "第一个词块", "第二个词块", "第三个词块", "第四个词块", "第五个词块", "最后一个词块");
                panel.showSegments(manyWords, 0);
                panel.measure(narrow, height);
                panel.layout(0, 0, panel.getMeasuredWidth(), panel.getMeasuredHeight());
                panel.showSegments(manyWords, manyWords.size() - 1);
                View lastChip = chips.getChildAt(manyWords.size() - 1);
                require(lastChip.isSelected() && strip.getScrollX() > 0
                        && lastChip.getRight() <= strip.getScrollX() + strip.getWidth()
                        && "6/6".contentEquals(counter.getText()),
                        "Selection scrolls to show the last chip");
                panel.showSegments(manyWords, 0);
                require(chips.getChildAt(0).isSelected() && strip.getScrollX() == 0
                        && "1/6".contentEquals(counter.getText()),
                        "Selection scrolls back to the first chip");
                for (int i = 0; i < footer.getChildCount(); i++) {
                    footer.getChildAt(i).performClick();
                }
                require(clicked.subList(clicked.size() - 5, clicked.size()).equals(
                                java.util.Arrays.asList(KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
                                        KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_ESCAPE)),
                        "Segmentation footer uses the corresponding keys");
                panel.showSegments(java.util.Collections.emptyList(), -1);
                require(headline.getVisibility() == View.VISIBLE && "测试提示".contentEquals(title.getText())
                        && strip.getVisibility() == View.GONE && counter.getVisibility() == View.GONE,
                        "Leaving segmentation restores preview and hides the counter");
            }
            if (kind == CandidateNoticePanel.Kind.IMAGE) {
                try {
                    java.io.File image = java.io.File.createTempFile("notice-", ".png", context.getCacheDir());
                    try {
                        Bitmap source = Bitmap.createBitmap(1200, 300, Bitmap.Config.ARGB_8888);
                        try (java.io.FileOutputStream out = new java.io.FileOutputStream(image)) {
                            require(source.compress(Bitmap.CompressFormat.PNG, 100, out), "Test image is encoded");
                        }
                        CandidateNoticeImage loaded = CandidateNoticeImage.load(context, image.getAbsolutePath());
                        require(loaded != null && loaded.preview.getWidth() <= 900
                                && loaded.preview.getWidth() == 4 * loaded.preview.getHeight(),
                                "Image notice loads a bounded, proportional preview");
                        panel.setImage(loaded.preview);
                        panel.measure(width, height);
                        panel.layout(0, 0, panel.getMeasuredWidth(), panel.getMeasuredHeight());
                        FrameLayout preview = (FrameLayout) content.getChildAt(1);
                        android.widget.ImageView photo = (android.widget.ImageView) preview.getChildAt(0);
                        require(preview.getVisibility() == View.VISIBLE && preview.getHeight() > 0
                                && preview.getBackground() == null
                                && photo.getDrawable() != null
                                && photo.getScaleType() == android.widget.ImageView.ScaleType.FIT_CENTER
                                && headline.getVisibility() == View.GONE
                                && preview.getBottom() <= content.getHeight()
                                && content.getBottom() < footerBar.getTop(), "Image and shortcuts use two rows");
                    } finally {
                        image.delete();
                    }
                } catch (java.io.IOException error) {
                    throw new AssertionError(error);
                }
            }
        }
    }

    private void checkNoticeResize() {
        Context context = getTargetContext();
        CandidateNoticePanel panel = new CandidateNoticePanel(context, CandidateNoticePanel.Kind.TEXT,
                "测试提示", null, context.getResources(), (notice, key) -> {});
        FrameLayout host = new FrameLayout(context);
        int available = panel.dp(450);
        int originalWidth = panel.preferredWidth(available);
        host.addView(panel, new FrameLayout.LayoutParams(originalWidth, ViewGroup.LayoutParams.WRAP_CONTENT));
        int spec = View.MeasureSpec.makeMeasureSpec(available, View.MeasureSpec.EXACTLY);
        host.measure(spec, spec);
        host.layout(0, 0, available, available);
        LinearLayout footerBar = (LinearLayout) panel.getChildAt(2);
        View counter = footerBar.getChildAt(0);
        android.widget.HorizontalScrollView footerViewport =
                (android.widget.HorizontalScrollView) footerBar.getChildAt(1);
        LinearLayout shortcuts = (LinearLayout) footerViewport.getChildAt(0);
        int rightInset = shortcuts.getWidth() - shortcuts.getChildAt(2).getRight();
        java.util.List<String> words = java.util.Arrays.asList("测试", "提示");
        panel.showSegments(words, 0);
        int expandedWidth = panel.preferredWidth(available);
        if (!android.animation.ValueAnimator.areAnimatorsEnabled()) {
            require(panel.getLayoutParams().width == expandedWidth, "Reduced motion applies the final width");
            panel.showSegments(words, -1);
            require(panel.getLayoutParams().width == originalWidth, "Reduced motion restores the original width");
            return;
        }
        try {
            Field field = CandidateNoticePanel.class.getDeclaredField("resizeAnimator");
            field.setAccessible(true);
            android.animation.ValueAnimator expand = (android.animation.ValueAnimator) field.get(panel);
            require(expand != null && panel.getLayoutParams().width == originalWidth,
                    "Expansion starts at the current width");
            host.measure(spec, spec);
            host.layout(0, 0, available, available);
            View cancel = shortcuts.getChildAt(4);
            require(counter.getAlpha() == 0f && shortcuts.getChildAt(0).getAlpha() == 0f
                    && footerViewport.getWidth() - cancel.getRight() + footerViewport.getScrollX() == rightInset,
                    "The new controls start hidden while the trailing shortcuts stay anchored");
            require(Math.abs(expand.getInterpolator().getInterpolation(0.5f) - 0.5f) > 0.05f,
                    "Resize uses a nonlinear easing curve");
            expand.setCurrentFraction(0.45f);
            int midwayWidth = panel.getLayoutParams().width;
            require(midwayWidth > originalWidth && midwayWidth < expandedWidth,
                    "The width changes through intermediate frames");
            host.measure(spec, spec);
            host.layout(0, 0, available, available);
            require(counter.getAlpha() > 0f && counter.getAlpha() < 1f
                    && footerViewport.getWidth() - cancel.getRight() + footerViewport.getScrollX() == rightInset,
                    "New controls fade in without shifting the existing right edge");
            panel.showSegments(words, -1);
            android.animation.ValueAnimator shrink = (android.animation.ValueAnimator) field.get(panel);
            require(shrink != null && shrink != expand && panel.getLayoutParams().width == midwayWidth,
                    "Reversing a resize continues from the current frame");
            shrink.end();
            require(panel.getLayoutParams().width == originalWidth, "Returning restores the original width");
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private void checkFileReceivePanel(CountDownLatch rippleFaded) {
        Context context = getTargetContext();
        View graphic = new View(context);
        TextView progress = new TextView(context);
        View completion = new View(context);
        java.util.concurrent.atomic.AtomicInteger playCount = new java.util.concurrent.atomic.AtomicInteger();
        FileReceivePanel panel = new FileReceivePanel(context,
                new NativeFileReceive.Visuals(graphic, null, progress, completion,
                        () -> {}, () -> {
                            require(graphic.getAlpha() == 0f && graphic.getVisibility() == View.GONE
                                            && completion.getAlpha() == 1f,
                                    "Only stop the native ripples once the backplate has faded into the check");
                            rippleFaded.countDown();
                        }, playCount::incrementAndGet));
        FrameLayout animationArea = (FrameLayout) panel.getChildAt(0);
        TextView status = (TextView) panel.getChildAt(1);
        require(graphic.getParent() == animationArea && completion.getVisibility() == View.GONE
                && panel.getChildCount() == 2 && "正在连接".contentEquals(status.getText()),
                "A receive panel has an animation and status with no sending controls");
        panel.update(new NativeFileReceive.Snapshot(
                NativeFileReceive.displayStatus("CONNECTED", false, false, false, false), 0));
        require("等待对方发送".contentEquals(status.getText()), "Connection waits for the sender");
        NativeFileReceive.Status receiving = NativeFileReceive.displayStatus("CONNECTED", true, true, false, false);
        panel.update(new NativeFileReceive.Snapshot(receiving, 24));
        require("正在接收文件".contentEquals(status.getText()) && progress.getVisibility() == View.VISIBLE
                        && "24%".contentEquals(progress.getText()),
                "Incoming files show the current percentage");
        panel.update(new NativeFileReceive.Snapshot(receiving, 89));
        require("89%".contentEquals(progress.getText()), "Progress refreshes within the same receive state");
        NativeFileReceive.Status complete = NativeFileReceive.displayStatus("CONNECTED", true, false, false, true);
        panel.update(new NativeFileReceive.Snapshot(complete, 100));
        panel.update(new NativeFileReceive.Snapshot(complete, 100));
        require("已接收".contentEquals(status.getText()) && graphic.getParent() == animationArea
                        && progress.getVisibility() == View.GONE && completion.getVisibility() == View.VISIBLE
                        && playCount.get() == 1,
                "Completion shows the result and plays the check animation once");
        require(NativeFileReceive.displayStatus("ERROR", false, false, false, false)
                == NativeFileReceive.Status.FAILED, "Connection failures report a failed receive");
        require(NativeFileReceive.displayStatus("CONNECTED", true, false, true, true)
                == NativeFileReceive.Status.FAILED, "A failed incoming batch cannot appear as received");
        TextView fallbackProgress = new TextView(context);
        FileReceivePanel fallback = new FileReceivePanel(context,
                new NativeFileReceive.Visuals(null, null, fallbackProgress, null, () -> {}, () -> {}, () -> {}));
        fallback.update(new NativeFileReceive.Snapshot(receiving, 45));
        require("45%".contentEquals(fallbackProgress.getText()),
                "A missing optional animation does not prevent progress updates");
        fallback.update(new NativeFileReceive.Snapshot(complete, 100));
        require("已接收".contentEquals(((TextView) fallback.getChildAt(1)).getText()),
                "A missing completion animation does not suppress the received status");
    }

    private void checkFileReceiveRippleColor() {
        Bitmap sample = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(sample);
        for (boolean dark : new boolean[]{false, true}) {
            int background = ClipboardPanelView.Palette.of(dark).panelStart;
            int tint = NativeFileReceive.rippleCenterColor(dark);
            int center = Color.red(tint);
            for (int count : new int[]{2, 3}) {
                int maxContrast = 0;
                for (int frame = 0; frame < 120; frame++) {
                    sample.eraseColor(background);
                    for (int wave = 0; wave < count; wave++) {
                        float progress = (frame / 120f + wave / (float) count) % 1;
                        int alpha = (int) (Color.alpha(tint) * (1 - progress));
                        canvas.drawColor((tint & 0x00FFFFFF) | (alpha << 24));
                    }
                    maxContrast = Math.max(maxContrast, Math.abs(Color.red(sample.getPixel(0, 0))
                            - Color.red(background)));
                }
                int centerContrast = Math.abs(center - Color.red(background));
                // 8-bit premultiplication can shift a composite by one gray level.
                require(Math.abs(maxContrast - centerContrast) <= 1,
                        "Ripple contrast " + maxContrast + " against center contrast " + centerContrast
                                + " (dark=" + dark + ", count=" + count + ", alpha=" + Color.alpha(tint) + ")");
            }
        }
        sample.recycle();
    }

    private static int darkestGray(Bitmap image) {
        int darkest = 255;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                darkest = Math.min(darkest, Color.red(image.getPixel(x, y)));
            }
        }
        return darkest;
    }

    private void checkSymbolPanel() throws InterruptedException {
        ArrayList<String> inserted = new ArrayList<>();
        AtomicReference<SymbolPanelContent> panel = new AtomicReference<>();
        int width = 420;
        int height = 280;
        runOnMainSync(() -> {
            SymbolPanelContent symbols = new SymbolPanelContent(getTargetContext(), 1f, false,
                    new ArrayList<>(), inserted::add);
            panel.set(symbols);
            symbols.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.AT_MOST));
            symbols.layout(0, 0, width, height);
            View brackets = symbols.findViewWithTag(SymbolCatalog.Category.BRACKETS);
            View icon = ((ViewGroup) brackets).getChildAt(0);
            StateListDrawable iconBackground = (StateListDrawable) icon.getBackground();
            brackets.setPressed(true);
            require(icon.getWidth() == icon.getHeight()
                    && ((GradientDrawable) iconBackground.getCurrent()).getShape() == GradientDrawable.OVAL,
                    "Circular category press feedback");
            brackets.setPressed(false);
            Rect tabBounds = new Rect(0, 0, brackets.getWidth(), brackets.getHeight());
            symbols.offsetDescendantRectToMyCoords(brackets, tabBounds);
            float x = tabBounds.exactCenterX();
            float y = tabBounds.exactCenterY();
            require(dispatch(symbols, MotionEvent.ACTION_DOWN, x, y), "Category touch down");
            require(dispatch(symbols, MotionEvent.ACTION_UP, x, y), "Category touch up");
            // This detached test view cannot post its normal click runnable to a window.
            require(brackets.performClick() && brackets.isSelected(), "Category click starts scrolling");
            brackets.setPressed(false);
            int categoryColor = ((GradientDrawable) iconBackground.getCurrent()).getColor().getDefaultColor();
            require(Color.alpha(categoryColor) < 255
                    && (categoryColor | 0xFF000000) == CandidateLook.PILL_COLOR, "Translucent green category");
            require(((ScrollView) symbols.getChildAt(0)).getScrollY() == 0, "No hard category jump");
        });
        Thread.sleep(600);
        runOnMainSync(() -> checkSymbolGrid(panel.get(), inserted, height));
        Thread.sleep(600);
        runOnMainSync(() -> {
            SymbolPanelContent symbols = panel.get();
            require(((ScrollView) symbols.getChildAt(0)).getScrollY() == 0,
                    "Animated return to the first category");
            symbols.handleKeyDown(KeyEvent.KEYCODE_PAGE_UP, 0);
            require(symbols.findViewWithTag(SymbolCatalog.Category.SPECIAL).isSelected(), "Last category");
            symbols.advanceCategory();
            require(symbols.findViewWithTag(SymbolCatalog.Category.COMMON).isSelected(), "Wrap to first");
            symbols.advanceCategory();
            require(symbols.findViewWithTag(SymbolCatalog.Category.CHINESE).isSelected(), "Advance one category");
        });
    }

    private void checkSymbolGrid(SymbolPanelContent symbols, ArrayList<String> inserted, int height) {
        ScrollView grid = (ScrollView) symbols.getChildAt(0);
        View strip = symbols.getChildAt(2);
        require(strip.getBottom() == height && strip.getTop() > grid.getBottom(), "Fixed footer bounds");
        int bracketStart = grid.getScrollY();
        require(bracketStart > 0 && strip.getBottom() == height, "Fixed footer after category jump");
        grid.scrollTo(0, bracketStart - 1);
        require(symbols.findViewWithTag(SymbolCatalog.Category.ENGLISH).isSelected(),
                "Previous category linked immediately above brackets");
        grid.scrollTo(0, bracketStart + 1);
        require(symbols.findViewWithTag(SymbolCatalog.Category.BRACKETS).isSelected(),
                "Scroll updates active category");
        ViewGroup sections = (ViewGroup) grid.getChildAt(0);
        ViewGroup brackets = (ViewGroup) sections.getChildAt(SymbolCatalog.Category.BRACKETS.ordinal());
        ViewGroup firstRow = (ViewGroup) brackets.getChildAt(1);
        View firstCell = firstRow.getChildAt(0);
        require(((TextView) firstCell).getCurrentTextColor() != Color.WHITE,
                "Unselected light-mode symbol uses dark text");
        ViewGroup categoryButton = strip.findViewWithTag(SymbolCatalog.Category.BRACKETS);
        View categoryIcon = categoryButton.getChildAt(0);
        int iconSize = categoryIcon.getWidth() - categoryIcon.getPaddingLeft() - categoryIcon.getPaddingRight();
        require(iconSize == 34 && categoryButton.getWidth() == 68,
                "Icon ink target is separate from the hit area");
        Bitmap paddedIcon = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888);
        Paint ink = new Paint();
        ink.setColor(Color.WHITE);
        new Canvas(paddedIcon).drawRect(7, 13, 31, 30, ink);
        require(IconFit.visibleBounds(paddedIcon).equals(new Rect(7, 13, 31, 30)),
                "Transparent margins do not count towards icon size");
        View lastCategory = strip.findViewWithTag(SymbolCatalog.Category.SPECIAL);
        strip.scrollTo(lastCategory.getRight(), 0);
        require(strip.getScrollX() > 0 && lastCategory.getRight() - strip.getScrollX() <= strip.getWidth(),
                "Overflow categories can be scrolled into view");
        require(firstCell.getWidth() > 0 && firstCell.getWidth() == firstCell.getHeight()
                && firstCell.getRight() == firstRow.getChildAt(1).getLeft(), "Square adjacent hit areas");
        firstCell.setPressed(true);
        InsetDrawable feedback = (InsetDrawable) firstCell.getBackground();
        StateListDrawable states = (StateListDrawable) feedback.getDrawable();
        require(states.getCurrent() instanceof ContinuousRoundedDrawable,
                "Rounded gray press feedback");
        feedback.setBounds(0, 0, firstCell.getWidth(), firstCell.getHeight());
        Rect pressedBounds = new Rect(states.getCurrent().getBounds());
        require(pressedBounds.left > 0 && pressedBounds.width() < firstCell.getWidth(),
                "Feedback is smaller than the hit area");
        firstCell.setPressed(false);
        require(symbols.handleKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT, 0), "Symbol navigation");
        require(((TextView) firstCell).getCurrentTextColor() == Color.WHITE, "White text on green selection");
        require(states.getCurrent() instanceof ContinuousRoundedDrawable, "Rounded keyboard selection");
        require(pressedBounds.equals(states.getCurrent().getBounds()), "Matching feedback size");
        require(symbols.handleKeyDown(KeyEvent.KEYCODE_ENTER, 0), "Symbol activation");
        require(inserted.size() == 1 && "【".equals(inserted.get(0)), "Full-width bracket");
        require(grid.getPaddingTop() == sections.getPaddingLeft()
                && grid.getPaddingBottom() == sections.getPaddingRight(), "Equal viewport insets");
        for (int i = 0; i < 6; i++) {
            symbols.handleKeyDown(KeyEvent.KEYCODE_DPAD_DOWN, 0);
        }
        View selected = findSelected(sections);
        require(selected != null, "Keyboard selection after scrolling down");
        Rect bounds = new Rect(0, 0, selected.getWidth(), selected.getHeight());
        grid.offsetDescendantRectToMyCoords(selected, bounds);
        require(bounds.bottom - grid.getScrollY() <= grid.getHeight() - grid.getPaddingBottom(),
                "Selected cell stays above bottom inset");
        for (int i = 0; i < 6; i++) {
            symbols.handleKeyDown(KeyEvent.KEYCODE_DPAD_UP, 0);
        }
        bounds.set(0, 0, firstCell.getWidth(), firstCell.getHeight());
        grid.offsetDescendantRectToMyCoords(firstCell, bounds);
        require(firstCell.isSelected() && bounds.top - grid.getScrollY() >= grid.getPaddingTop(),
                "Selected cell stays below top inset");
        View recent = strip.findViewWithTag(SymbolCatalog.Category.COMMON);
        require(recent != null && recent.performClick() && recent.isSelected(), "Category click");
    }

    private static View findSelected(View view) {
        if (view.isSelected()) {
            return view;
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View selected = findSelected(group.getChildAt(i));
                if (selected != null) {
                    return selected;
                }
            }
        }
        return null;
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
