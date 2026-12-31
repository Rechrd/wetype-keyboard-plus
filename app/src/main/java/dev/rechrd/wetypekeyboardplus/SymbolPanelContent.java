package dev.rechrd.wetypekeyboardplus;

import android.annotation.SuppressLint;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

@SuppressLint("ViewConstructor") // The IME constructs the panel with its commit callback.
final class SymbolPanelContent extends FrameLayout {
    private final SymbolCatalog.Category[] categories;
    private final boolean emoji;
    static final int SECTION_GAP = 28;
    static final int SECTION_TITLE_HEIGHT = 40;
    static final int SECTION_TITLE_SIZE = 29;
    private static final int GRID_INSET = 18;
    static final int SYMBOL_SIZE = 40;
    private static final int CATEGORY_ICON_SIZE = 34;
    private static final int CATEGORY_BUTTON_SIZE = 68;
    private static final int CATEGORY_ACTIVE_FILL = (CandidateLook.PILL_COLOR & 0x00FFFFFF) | 0x26000000;
    private static final int GRID_REGION_HEIGHT = 408;
    private static final PathInterpolator CATEGORY_SCROLL_EASING =
            new PathInterpolator(0.4f, 0f, 0.2f, 1f);

    private final float scale;
    private final ColorStateList symbolColors;
    private final int hintColor;
    private final int categoryIconColor;
    private final int pressedSymbolFill;
    private final SymbolCatalog catalog;
    private final Consumer<String> commit;
    private final ScrollView scroll;
    private final LinearLayout grid;
    private final HorizontalScrollView categoryStrip;
    private final LinearLayout tabs;
    private final View divider;
    private final ImageView[] categoryIcons;
    private final FrameLayout[] categoryButtons;
    private final LinearLayout[] categoryGroups;
    private final int[] firstRows;
    private final List<GridRow> rows = new ArrayList<>();

    private SymbolCatalog.Category category;
    private SymbolCatalog.Category pendingScroll;
    private boolean animatePendingScroll;
    private ValueAnimator categoryScroll;
    private int columns;
    private int cellSize;
    private int selectedRow = -1;
    private int selectedColumn;
    private int categoryHeight;
    private int dividerHeight;

    SymbolPanelContent(Context context, float scale, boolean dark, List<String> recent,
            Consumer<String> commit) {
        this(context, scale, dark, recent, commit, false);
    }

    SymbolPanelContent(Context context, float scale, boolean dark, List<String> recent,
            Consumer<String> commit, boolean emoji) {
        super(context);
        this.emoji = emoji;
        SymbolCatalog.Category[] all = SymbolCatalog.Category.values();
        int emojiStart = SymbolCatalog.Category.EMOJI_RECENT.ordinal();
        categories = emoji ? Arrays.copyOfRange(all, emojiStart, all.length)
                : Arrays.copyOf(all, emojiStart);
        categoryIcons = new ImageView[categories.length];
        categoryButtons = new FrameLayout[categories.length];
        categoryGroups = new LinearLayout[categories.length];
        firstRows = new int[categories.length];
        category = emoji && recent.isEmpty() ? SymbolCatalog.Category.EMOJI_SMILEYS : categories[0];
        if (category != categories[0]) {
            pendingScroll = category;
        }
        this.scale = scale;
        this.commit = commit;
        this.catalog = new SymbolCatalog(context, recent);
        int textColor = dark ? CandidateLook.DARK_MAIN_TEXT_COLOR : 0xFF202020;
        symbolColors = new ColorStateList(new int[][]{
                {android.R.attr.state_pressed}, {android.R.attr.state_selected}, {}
        }, new int[]{textColor, Color.WHITE, textColor});
        hintColor = dark ? CandidateLook.DARK_ORDER_TEXT_COLOR : 0x99000000;
        categoryIconColor = dark ? 0xBFFFFFFF : hintColor;
        pressedSymbolFill = dark ? 0xFF383838 : 0xFFEAEAEA;

        scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(true);
        scroll.setPadding(0, px(GRID_INSET), 0, px(GRID_INSET));
        scroll.setOnScrollChangeListener((view, x, y, oldX, oldY) -> {
            if (categoryScroll == null) {
                syncCategory(y);
            }
            materializeEmojiRows();
        });
        scroll.setOverScrollMode(OVER_SCROLL_NEVER);
        grid = new LinearLayout(context);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(px(GRID_INSET), px(2), px(GRID_INSET), 0);
        scroll.addView(grid, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        addView(scroll);

        divider = new View(context);
        divider.setBackgroundColor(CandidateStyle.panelFooterDividerColor(dark));
        addView(divider);
        categoryStrip = new HorizontalScrollView(context);
        categoryStrip.setBackgroundColor(CandidateStyle.panelFooterColor(dark));
        categoryStrip.setFillViewport(true);
        categoryStrip.setHorizontalScrollBarEnabled(false);
        categoryStrip.setOverScrollMode(OVER_SCROLL_NEVER);
        tabs = new LinearLayout(context);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        tabs.setPadding(px(14), 0, px(14), 0);
        categoryStrip.addView(tabs, new LayoutParams(LayoutParams.WRAP_CONTENT,
                LayoutParams.MATCH_PARENT));
        addView(categoryStrip);

        for (SymbolCatalog.Category entry : categories) {
            ImageView tab = new ImageView(context);
            tab.setImageBitmap(loadCategoryIcon(context, entry.icon));
            tab.setScaleType(ImageView.ScaleType.FIT_CENTER);
            tab.setDuplicateParentStateEnabled(true);
            StateListDrawable feedback = new StateListDrawable();
            feedback.addState(new int[]{android.R.attr.state_pressed}, categoryCircle(pressedSymbolFill));
            feedback.addState(new int[]{android.R.attr.state_selected}, categoryCircle(CATEGORY_ACTIVE_FILL));
            feedback.addState(new int[0], new ColorDrawable(Color.TRANSPARENT));
            tab.setBackground(feedback);
            int iconInset = px((CATEGORY_BUTTON_SIZE - CATEGORY_ICON_SIZE) / 2);
            tab.setPadding(iconInset, iconInset, iconInset, iconInset);
            FrameLayout slot = new FrameLayout(context);
            slot.addView(tab, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
            slot.setTag(entry);
            slot.setContentDescription(entry.title);
            slot.setOnClickListener(v -> showCategory(entry));
            int buttonSize = px(CATEGORY_BUTTON_SIZE);
            LinearLayout.LayoutParams slotLayout = new LinearLayout.LayoutParams(buttonSize, buttonSize);
            slotLayout.setMargins(px(3), 0, px(3), 0);
            tabs.addView(slot, slotLayout);
            categoryButtons[categoryIndex(entry)] = slot;
            categoryIcons[categoryIndex(entry)] = tab;
        }
        updateCategory(category);
    }

    private static GradientDrawable categoryCircle(int color) {
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(color);
        return circle;
    }

    @SuppressLint({"DiscouragedApi", "UseCompatLoadingForDrawables"})
    private static Bitmap loadCategoryIcon(Context context, String name) {
        try {
            int id = context.getResources().getIdentifier(name, "drawable", WeTypeModule.TARGET);
            Drawable icon = id == 0 ? null : context.getDrawable(id);
            if (icon == null) {
                return null;
            }
            IconFit.Bounds raster = IconFit.centeredBounds(
                    icon.getIntrinsicWidth(), icon.getIntrinsicHeight(), 144, 144);
            if (raster == null) {
                return null;
            }
            int width = raster.right - raster.left;
            int height = raster.bottom - raster.top;
            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            icon.setBounds(0, 0, width, height);
            icon.draw(new Canvas(bitmap));
            Rect ink = IconFit.visibleBounds(bitmap);
            return Bitmap.createBitmap(bitmap, ink.left, ink.top, ink.width(), ink.height());
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    boolean handleKeyDown(int keyCode, int repeat) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                stopCategoryScroll();
                moveSelection(keyCode);
                return true;
            case KeyEvent.KEYCODE_PAGE_UP:
            case KeyEvent.KEYCODE_PAGE_DOWN:
                int step = keyCode == KeyEvent.KEYCODE_PAGE_UP ? -1 : 1;
                stepCategory(step);
                return true;
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_DPAD_CENTER:
                if (repeat == 0 && selectedRow >= 0) {
                    rows.get(selectedRow).cells.get(selectedColumn).performClick();
                }
                return true;
            default:
                return false;
        }
    }

    void advanceCategory() {
        stepCategory(1);
    }

    private int categoryIndex(SymbolCatalog.Category entry) {
        return entry.ordinal() - categories[0].ordinal();
    }

    private void stepCategory(int step) {
        SymbolCatalog.Category current = pendingScroll == null ? category : pendingScroll;
        showCategory(categories[Math.floorMod(categoryIndex(current) + step, categories.length)]);
    }

    private void showCategory(SymbolCatalog.Category entry) {
        clearSelection();
        stopCategoryScroll();
        LinearLayout group = categoryGroups[categoryIndex(entry)];
        if (group == null || !group.isLaidOut()) {
            pendingScroll = entry;
            animatePendingScroll = true;
        } else {
            scrollToCategory(entry, true);
        }
    }

    private void scrollToCategory(SymbolCatalog.Category entry, boolean animate) {
        stopCategoryScroll();
        scroll.fling(0);
        int viewportHeight = scroll.getHeight() - scroll.getPaddingTop() - scroll.getPaddingBottom();
        int maxScroll = Math.max(0, grid.getHeight() - viewportHeight);
        int target = Math.max(0, Math.min(maxScroll,
                categoryGroups[categoryIndex(entry)].getTop() - grid.getPaddingTop()));
        int start = scroll.getScrollY();
        if (!animate || start == target) {
            scroll.scrollTo(0, target);
            updateCategory(entry);
            return;
        }
        ValueAnimator animator = ValueAnimator.ofInt(start, target);
        categoryScroll = animator;
        animator.setInterpolator(CATEGORY_SCROLL_EASING);
        animator.setDuration(Math.min(480, 220 + 80L * Math.abs(target - start)
                / Math.max(1, viewportHeight)));
        animator.addUpdateListener(frame -> scroll.scrollTo(0, (Integer) frame.getAnimatedValue()));
        animator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator ended) {
                if (categoryScroll == ended) {
                    categoryScroll = null;
                }
            }
        });
        updateCategory(entry);
        animator.start();
    }

    private void stopCategoryScroll() {
        ValueAnimator animator = categoryScroll;
        if (animator != null) {
            categoryScroll = null;
            animator.cancel();
            syncCategory(scroll.getScrollY());
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            stopCategoryScroll();
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    protected void onDetachedFromWindow() {
        stopCategoryScroll();
        super.onDetachedFromWindow();
    }

    private void syncCategory(int scrollY) {
        int current = 0;
        for (int i = 1; i < categoryGroups.length; i++) {
            LinearLayout group = categoryGroups[i];
            if (group == null || group.getTop() > scrollY + grid.getPaddingTop()) {
                break;
            }
            current = i;
        }
        if (category != categories[current]) {
            updateCategory(categories[current]);
        }
    }

    private void updateCategory(SymbolCatalog.Category entry) {
        category = entry;
        for (SymbolCatalog.Category item : categories) {
            ImageView tab = categoryIcons[categoryIndex(item)];
            boolean active = item == entry;
            categoryButtons[categoryIndex(item)].setSelected(active);
            tab.setColorFilter(active ? CandidateLook.PILL_COLOR : categoryIconColor);
        }
        categoryStrip.post(() -> {
            View slot = categoryButtons[categoryIndex(category)];
            if (slot.getLeft() < categoryStrip.getScrollX()
                    || slot.getRight() > categoryStrip.getScrollX() + categoryStrip.getWidth()) {
                categoryStrip.smoothScrollTo(
                        slot.getLeft() - (categoryStrip.getWidth() - slot.getWidth()) / 2, 0);
            }
        });
    }

    private void rebuildGrid() {
        clearSelection();
        grid.removeAllViews();
        rows.clear();
        for (SymbolCatalog.Category entry : categories) {
            LinearLayout group = new LinearLayout(getContext());
            group.setOrientation(LinearLayout.VERTICAL);
            categoryGroups[categoryIndex(entry)] = group;
            firstRows[categoryIndex(entry)] = rows.size();
            LinearLayout.LayoutParams groupLayout = new LinearLayout.LayoutParams(
                    LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            if (categoryIndex(entry) > 0) {
                groupLayout.topMargin = px(SECTION_GAP);
            }
            grid.addView(group, groupLayout);
            addSections(entry, group);
        }
    }

    private void addSections(SymbolCatalog.Category entry, LinearLayout group) {
        for (SymbolCatalog.Section section : catalog.sections(entry)) {
            TextView title = label(section.title, SECTION_TITLE_SIZE);
            title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            title.setTextColor(hintColor);
            title.setPadding(px(10), 0, 0, 0);
            LinearLayout.LayoutParams titleLayout = new LinearLayout.LayoutParams(
                    LayoutParams.MATCH_PARENT, px(SECTION_TITLE_HEIGHT));
            if (group.getChildCount() > 0) {
                titleLayout.topMargin = px(SECTION_GAP);
            }
            group.addView(title, titleLayout);
            if (section.symbols.isEmpty()) {
                TextView empty = label(emoji ? "暂无最近使用的表情" : "暂无符号", 29);
                empty.setTextColor(hintColor);
                group.addView(empty, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, px(72)));
                continue;
            }
            for (int start = 0; start < section.symbols.size(); start += columns) {
                int end = Math.min(start + columns, section.symbols.size());
                GridRow row = new GridRow(section.symbols.subList(start, end));
                group.addView(row, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, cellSize));
                rows.add(row);
                if (!emoji) {
                    row.ensureCells();
                }
            }
        }
    }

    // Keep the full scroll range, but create emoji cells only near the viewport.
    private void materializeEmojiRows() {
        LinearLayout last = categoryGroups[categoryGroups.length - 1];
        if (!emoji || scroll.getHeight() == 0 || last == null || last.getHeight() == 0) {
            return;
        }
        int top = scroll.getScrollY() - scroll.getHeight();
        int bottom = scroll.getScrollY() + 2 * scroll.getHeight();
        for (GridRow row : rows) {
            LinearLayout group = (LinearLayout) row.getParent();
            int rowTop = group.getTop() + row.getTop();
            if (rowTop > bottom) {
                break;
            }
            if (rowTop + cellSize >= top) {
                row.ensureCells();
            }
        }
    }

    private final class GridRow extends LinearLayout {
        private final List<String> values;
        private final List<TextView> cells = new ArrayList<>();

        GridRow(List<String> values) {
            super(SymbolPanelContent.this.getContext());
            this.values = values;
            setGravity(Gravity.CENTER_HORIZONTAL);
        }

        void ensureCells() {
            if (!cells.isEmpty()) {
                return;
            }
            for (int col = 0; col < columns; col++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(cellSize, cellSize);
                if (col >= values.size()) {
                    addView(new View(getContext()), lp);
                    continue;
                }
                String symbol = values.get(col);
                TextView cell = label(symbol, SYMBOL_SIZE);
                cell.setTextColor(symbolColors);
                StateListDrawable background = new StateListDrawable();
                int inset = Math.min(px(5), cellSize / 8);
                int radius = px(15);
                background.addState(new int[]{android.R.attr.state_pressed},
                        new ContinuousRoundedDrawable(pressedSymbolFill, radius));
                background.addState(new int[]{android.R.attr.state_selected},
                        new ContinuousRoundedDrawable(CandidateLook.PILL_COLOR, radius));
                background.addState(new int[0], new ColorDrawable(Color.TRANSPARENT));
                cell.setBackground(new InsetDrawable(background, inset));
                cell.setPadding(0, 0, 0, 0);
                cell.setOnClickListener(v -> commit.accept(symbol));
                addView(cell, lp);
                cells.add(cell);
            }
        }
    }

    private void clearSelection() {
        if (selectedRow >= 0) {
            TextView old = rows.get(selectedRow).cells.get(selectedColumn);
            old.setSelected(false);
        }
        selectedRow = -1;
        selectedColumn = 0;
    }

    private void moveSelection(int keyCode) {
        if (rows.isEmpty()) {
            return;
        }
        if (selectedRow < 0) {
            selectedRow = Math.min(rows.size() - 1, firstRows[categoryIndex(category)]);
        } else {
            TextView old = rows.get(selectedRow).cells.get(selectedColumn);
            old.setSelected(false);
            if (keyCode == KeyEvent.KEYCODE_DPAD_UP || keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                int step = keyCode == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1;
                selectedRow = Math.max(0, Math.min(rows.size() - 1, selectedRow + step));
            } else {
                selectedColumn += keyCode == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
            }
        }
        GridRow row = rows.get(selectedRow);
        row.ensureCells();
        selectedColumn = Math.max(0, Math.min(row.cells.size() - 1, selectedColumn));
        row.cells.get(selectedColumn).setSelected(true);
        Rect rect = new Rect(0, 0, row.getWidth(), row.getHeight());
        grid.offsetDescendantRectToMyCoords(row, rect);
        int viewportHeight = scroll.getHeight() - scroll.getPaddingTop() - scroll.getPaddingBottom();
        if (viewportHeight > 0) {
            int target = ClipboardPanelView.selectionScrollY(scroll.getScrollY(), viewportHeight,
                    rect.top, rect.bottom);
            scroll.scrollTo(0, target);
        }
    }

    private TextView label(String text, int size) {
        TextView view = new TextView(getContext());
        view.setText(text);
        view.setGravity(Gravity.CENTER);
        view.setIncludeFontPadding(false);
        view.setSingleLine(true);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size));
        return view;
    }

    private int px(int units) {
        return Math.max(1, Math.round(units * scale));
    }

    int preferredHeight() {
        return px(GRID_REGION_HEIGHT + ClipboardPanelView.FOOTER_HEIGHT_DESIGN);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = Math.min(MeasureSpec.getSize(heightSpec), preferredHeight());
        if (width > 0) {
            int innerWidth = Math.max(0, width - grid.getPaddingLeft() - grid.getPaddingRight());
            int next = Math.max(4, Math.min(10, innerWidth / px(64))) / 2 * 2;
            int nextCellSize = innerWidth / next;
            if (next != columns || nextCellSize != cellSize) {
                if (columns != 0 && pendingScroll == null) {
                    pendingScroll = category;
                    animatePendingScroll = false;
                }
                columns = next;
                cellSize = nextCellSize;
                rebuildGrid();
            }
        }
        categoryHeight = Math.min(height, px(ClipboardPanelView.FOOTER_HEIGHT_DESIGN));
        dividerHeight = Math.min(height - categoryHeight, px(ClipboardPanelView.FOOTER_DIVIDER_DESIGN));
        int contentWidth = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY);
        scroll.measure(contentWidth,
                MeasureSpec.makeMeasureSpec(height - categoryHeight - dividerHeight, MeasureSpec.EXACTLY));
        divider.measure(contentWidth, MeasureSpec.makeMeasureSpec(dividerHeight, MeasureSpec.EXACTLY));
        categoryStrip.measure(contentWidth, MeasureSpec.makeMeasureSpec(categoryHeight, MeasureSpec.EXACTLY));
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int width = right - left;
        int height = bottom - top;
        int categoryTop = height - categoryHeight;
        scroll.layout(0, 0, width, categoryTop - dividerHeight);
        divider.layout(0, categoryTop - dividerHeight, width, categoryTop);
        categoryStrip.layout(0, categoryTop, width, height);
        if (pendingScroll != null) {
            SymbolCatalog.Category entry = pendingScroll;
            pendingScroll = null;
            scrollToCategory(entry, animatePendingScroll);
            animatePendingScroll = false;
        }
        materializeEmojiRows();
    }
}
