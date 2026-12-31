package dev.rechrd.wetypekeyboardplus;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.StateListDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.inputmethod.InputConnection;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class ClipboardPanelView extends FrameLayout {
    enum Kind {
        CLIPBOARD("Clipboard"), COMMON_PHRASES("Common phrases"), SYMBOLS("Symbols"), EMOJI("Emoji");

        final String logName;

        Kind(String logName) {
            this.logName = logName;
        }

        boolean isGrid() {
            return this == SYMBOLS || this == EMOJI;
        }
    }

    interface Listener {
        void onDismiss();
    }

    private interface RowCallbacks {
        void onRowClick(RowView row);

        boolean onRowLongClick(RowView row);

        void onToken(RowView row, String token);

        void onDelete(RowView row);
    }

    private static final String TAG = "WeTypeDesktop";
    private static final float PANEL_WIDTH_DESIGN = 900f;
    private static final float LIST_WIDTH_FRACTION = 0.80f;
    private static final float SYMBOL_WIDTH_FRACTION = 0.60f;
    private static final float PANEL_MIN_WIDTH_DESIGN = 640f;
    private static final int HEADER_TOP_INSET_DESIGN = 20;
    private static final int HEADER_HEIGHT_DESIGN = HEADER_TOP_INSET_DESIGN + SymbolPanelContent.SECTION_TITLE_HEIGHT;
    static final int FOOTER_HEIGHT_DESIGN = 98;
    static final int FOOTER_DIVIDER_DESIGN = 2;
    private static final String CLIPBOARD_PREFS = "wetype_keyboard_plus_clipboard";
    private static final String HIDE_SEGMENT_HINT = "hide_segment_hint";
    static final float ROW_HEIGHT_DESIGN = 84f;
    private static final int MAX_VISIBLE_ROWS = 5;
    private static final float PANEL_RADIUS_DESIGN = 26f;
    private static final float CARD_INSET_DESIGN = 12f;
    private static final float STRIP_INSET_DESIGN = 12f;
    private static final float EDGE_MARGIN_DESIGN = 16f;
    // The host uses g0(28) between the caret and both candidate layouts.
    private static final int CANDIDATE_CURSOR_GAP_DESIGN = 28;
    private static final float CHIP_RADIUS_DESIGN = 14f;
    private static final long SPLIT_WINDOW_MS = 24L * 60L * 60L * 1000L;
    private static final long ESCAPE_GUARD_MS = 600L;
    private static final int MAX_PREVIEW_CHARS = 3000;

    private final InputMethodService service;
    private final Kind kind;
    private final SymbolPanelContent symbols;
    private final List<String> recentSymbols;
    private final InputConnection symbolConnection;
    private final ClipboardRepository repository;
    private final PhraseRepository phraseRepository;
    private final Path macReturnGlyph;
    private PhraseRepository.LoadSession phraseLoad;
    private Runnable phraseLoadTask;
    private final Listener listener;
    private final float density;
    private final float scale;
    private final int cursorGap;
    private final boolean dark;
    private final Palette palette;
    private final FrameLayout card;
    private final ListContent listContent;
    private final LinearLayout listContainer;
    private final ScrollView scrollView;
    private final List<FloatingPanelItem> currentRecords = new ArrayList<>();
    private final List<RowView> rowViews = new ArrayList<>();
    private Rect anchor;
    private int cursorTop;
    private int cursorBottom;
    private boolean belowAnchor;
    private final RowCallbacks rowCallbacks = new RowCallbacks() {
        @Override
        public void onRowClick(RowView row) {
            int index = indexOfRecord(row.item);
            if (index < 0 || !row.item.selectable()) {
                return;
            }
            selectedIndex = index;
            applySelection();
            paste(row.item);
        }

        @Override
        public boolean onRowLongClick(RowView row) {
            int index = indexOfRecord(row.item);
            if (index < 0 || isCommonPhrasePanel()) {
                return false;
            }
            selectedIndex = index;
            applySelection();
            toggleSegment(index);
            return true;
        }

        @Override
        public void onToken(RowView row, String token) {
            if (!isCommonPhrasePanel()) {
                pasteToken(token);
            }
        }

        @Override
        public void onDelete(RowView row) {
            int index = indexOfRecord(row.item);
            if (index < 0 || row.item.clipboard == null || isCommonPhrasePanel()) {
                return;
            }
            repository.delete(row.item.clipboard);
            Log.i(TAG, "Clipboard panel item deleted");
            removeRecord(index);
        }
    };
    private boolean active = true;
    private boolean hasOldSeparator;
    private int loadGeneration;
    private int selectedIndex = -1;
    private boolean scrollPending;
    private float cardX;
    private float cardTop;
    private boolean downInsideCard;
    private long segmentEscapeTime;

    ClipboardPanelView(InputMethodService service, ClipboardRepository repository,
            Listener listener, Rect anchor, Path macReturnGlyph) {
        this(service, Kind.CLIPBOARD, repository, null, listener, anchor, macReturnGlyph, null);
    }

    ClipboardPanelView(InputMethodService service, PhraseRepository repository,
            Listener listener, Rect anchor, Path macReturnGlyph) {
        this(service, Kind.COMMON_PHRASES, null, repository, listener, anchor, macReturnGlyph, null);
    }

    ClipboardPanelView(InputMethodService service, Kind kind, Listener listener, Rect anchor,
            List<String> recentSymbols) {
        this(service, kind, null, null, listener, anchor, null, recentSymbols);
    }

    private ClipboardPanelView(InputMethodService service, Kind kind, ClipboardRepository repository,
            PhraseRepository phraseRepository, Listener listener, Rect anchor,
            Path macReturnGlyph, List<String> recentSymbols) {
        super(service);
        this.service = service;
        this.kind = kind;
        this.recentSymbols = recentSymbols;
        symbolConnection = kind.isGrid() ? service.getCurrentInputConnection() : null;
        this.repository = repository;
        this.phraseRepository = phraseRepository;
        this.macReturnGlyph = macReturnGlyph;
        this.listener = listener;
        this.anchor = anchor == null ? null : new Rect(anchor);
        density = service.getResources().getDisplayMetrics().density;
        scale = resolvePanelScale(service);
        cursorGap = resolveCursorGap(service.getClassLoader(), density);
        dark = CandidateLook.isDark(service);
        palette = Palette.of(dark);
        setClipChildren(false);
        setClickable(true);
        setFocusable(false);

        card = new FrameLayout(service);
        card.setBackground(new ContinuousRoundedDrawable(palette.panelStart, palette.panelEnd,
                cardRadius(), palette.panelStroke, Math.max(1f, density * 0.6f)));
        card.setOutlineProvider(new CandidateStyle.ContinuousOutline(cardRadius(), dark));
        card.setClipToOutline(true);
        card.setElevation(density * 12f * CandidateScale.FACTOR);
        card.setClipChildren(true);
        addView(card, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (kind.isGrid()) {
            listContent = null;
            listContainer = null;
            scrollView = null;
            symbols = new SymbolPanelContent(service, scale, dark, recentSymbols, this::commitSymbol,
                    kind == Kind.EMOJI);
            card.addView(symbols, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return;
        }
        symbols = null;
        scrollView = new ScrollView(service);
        scrollView.setFillViewport(false);
        scrollView.setVerticalScrollBarEnabled(false);
        scrollView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scrollView.setClipToPadding(true);
        scrollView.setPadding(cardInset(), cardInset(), cardInset(), cardInset());
        listContainer = new LinearLayout(service);
        listContainer.setOrientation(LinearLayout.VERTICAL);
        scrollView.addView(listContainer, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        View footer = kind == Kind.CLIPBOARD ? buildClipboardHint() : null;
        listContent = new ListContent(service, buildHeader(), scrollView, footer,
                px(HEADER_HEIGHT_DESIGN), MAX_VISIBLE_ROWS * px(ROW_HEIGHT_DESIGN),
                px(FOOTER_HEIGHT_DESIGN) + px(FOOTER_DIVIDER_DESIGN));
        card.addView(listContent, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Log.i(TAG, panelName() + " panel created; scale="
                + String.format(Locale.US, "%.3f", scale) + "; dark=" + dark
                + "; density=" + String.format(Locale.US, "%.2f", density)
                + "; bar=" + (anchor == null ? "none" : anchor.width() + "x" + anchor.height()
                + "@" + anchor.left + "," + anchor.top));
        reload();
    }

    Kind kind() {
        return kind;
    }

    private boolean isCommonPhrasePanel() {
        return kind == Kind.COMMON_PHRASES;
    }

    String panelName() {
        return kind.logName;
    }

    FloatingPanelTabPolicy.Panel tabPanel() {
        if (!active) {
            return FloatingPanelTabPolicy.Panel.NONE;
        }
        if (symbols != null) {
            return FloatingPanelTabPolicy.Panel.SYMBOLS;
        }
        return isCommonPhrasePanel() ? FloatingPanelTabPolicy.Panel.COMMON_PHRASES
                : FloatingPanelTabPolicy.Panel.CLIPBOARD;
    }

    void toggleSelectedClipboardSegment() {
        if (active && !isCommonPhrasePanel() && selectedIndex >= 0) {
            toggleSegment(selectedIndex);
        }
    }

    void advanceSymbolCategory() {
        if (active && symbols != null) {
            symbols.advanceCategory();
        }
    }

    private View buildHeader() {
        FrameLayout header = new FrameLayout(service);

        TextView title = sectionTitle(isCommonPhrasePanel() ? "常用语" : "剪贴板");
        FrameLayout.LayoutParams titleLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, px(SymbolPanelContent.SECTION_TITLE_HEIGHT),
                Gravity.START | Gravity.TOP);
        titleLp.setMarginStart(px(28f));
        titleLp.topMargin = px(HEADER_TOP_INSET_DESIGN);
        header.addView(title, titleLp);
        return header;
    }

    private TextView sectionTitle(String text) {
        TextView title = new TextView(service);
        title.setText(text);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(SymbolPanelContent.SECTION_TITLE_SIZE));
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setTextColor(palette.textSecondary);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        title.setIncludeFontPadding(false);
        title.setSingleLine(true);
        return title;
    }

    private View buildClipboardHint() {
        SharedPreferences prefs = service.getSharedPreferences(CLIPBOARD_PREFS, Context.MODE_PRIVATE);
        if (prefs.getBoolean(HIDE_SEGMENT_HINT, false)) {
            return null;
        }
        LinearLayout footer = new LinearLayout(service);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setBackgroundColor(CandidateStyle.panelFooterColor(dark));
        View topLine = new View(service);
        topLine.setBackgroundColor(palette.divider);
        footer.addView(topLine, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, px(FOOTER_DIVIDER_DESIGN)));

        LinearLayout row = new LinearLayout(service);
        row.setGravity(Gravity.CENTER);
        row.setPadding(px(18f), 0, px(18f), 0);
        LinearLayout.LayoutParams hintRowLayout = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, 0, 1f);
        hintRowLayout.gravity = Gravity.CENTER_HORIZONTAL;
        footer.addView(row, hintRowLayout);
        TextView hint = new TextView(service);
        hint.setText("按下 Tab 拆词和删除记录");
        hint.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(31f));
        hint.setTextColor(palette.textSecondary);
        hint.setSingleLine(true);
        hint.setEllipsize(TextUtils.TruncateAt.END);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(px(12f), 0, px(12f), 0);
        row.addView(hint, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT, 1f));

        Button dismiss = new Button(service, null, 0);
        dismiss.setFocusable(false);
        dismiss.setText("不再提示");
        dismiss.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(31f));
        dismiss.setTextColor(CandidateLook.PILL_COLOR);
        dismiss.setSingleLine(true);
        dismiss.setGravity(Gravity.CENTER);
        dismiss.setPadding(px(12f), 0, px(12f), 0);
        dismiss.setBackground(pressedBackground(Color.TRANSPARENT, palette.pressedControlBg, px(15f)));
        dismiss.setOnClickListener(v -> {
            prefs.edit().putBoolean(HIDE_SEGMENT_HINT, true).apply();
            footer.setVisibility(View.GONE);
        });
        row.addView(dismiss, new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT));
        return footer;
    }

    private void reload() {
        if (!active) {
            return;
        }
        final int generation = ++loadGeneration;
        if (isCommonPhrasePanel()) {
            renderStatus("正在读取常用语…", false);
            phraseLoad = phraseRepository.beginLoad();
            phraseLoadTask = new Runnable() {
                @Override
                public void run() {
                    if (!active || generation != loadGeneration) {
                        return;
                    }
                    if (phraseLoad.next()) {
                        postOnAnimation(this);
                        return;
                    }
                    PhraseRepository.LoadSession finished = phraseLoad;
                    phraseLoad = null;
                    phraseLoadTask = null;
                    if (!finished.successful()) {
                        Log.w(TAG, "Common phrases panel read unavailable");
                        renderStatus("常用语读取失败，点击重试", true);
                    } else {
                        List<FloatingPanelItem> items = new ArrayList<>();
                        for (PhraseRepository.Entry entry : finished.entries()) {
                            items.add(FloatingPanelItem.phrase(entry));
                        }
                        render(items);
                    }
                    finished.cancel();
                }
            };
            postOnAnimation(phraseLoadTask);
            return;
        }
        repository.load(records -> post(() -> {
            if (!active || generation != loadGeneration) {
                return;
            }
            renderClipboard(records);
        }));
    }

    private void renderClipboard(List<ClipboardRepository.Record> records) {
        List<FloatingPanelItem> copy = new ArrayList<>();
        if (records != null) {
            for (ClipboardRepository.Record record : records) {
                if (record != null) {
                    copy.add(FloatingPanelItem.clipboard(record));
                }
            }
        }
        render(copy);
    }

    private void renderStatus(String message, boolean retry) {
        currentRecords.clear();
        rowViews.clear();
        listContainer.removeAllViews();
        selectedIndex = -1;
        hasOldSeparator = false;
        addEmptyView(message, retry);
    }

    private void render(List<FloatingPanelItem> records) {
        currentRecords.clear();
        currentRecords.addAll(records);
        listContainer.removeAllViews();
        rowViews.clear();
        Log.i(TAG, panelName() + " panel loaded; count=" + currentRecords.size());
        if (currentRecords.isEmpty()) {
            selectedIndex = -1;
            hasOldSeparator = false;
            addEmptyView();
            return;
        }
        long cutoff = System.currentTimeMillis() - SPLIT_WINDOW_MS;
        boolean hasOld = false;
        if (!isCommonPhrasePanel()) {
            for (FloatingPanelItem item : currentRecords) {
                if (item.clipboard.createTime <= cutoff) {
                    hasOld = true;
                    break;
                }
            }
        }
        hasOldSeparator = hasOld;
        boolean separatorAdded = false;
        for (FloatingPanelItem item : currentRecords) {
            if (hasOld && !separatorAdded && item.clipboard.createTime <= cutoff) {
                addSeparator();
                separatorAdded = true;
            }
            RowView row = new RowView(service, item, palette, scale, rowRadius(),
                    stripInset(), rowCallbacks, macReturnGlyph);
            listContainer.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, px(ROW_HEIGHT_DESIGN)));
            rowViews.add(row);
        }
        selectedIndex = FloatingPanelItem.firstSelectable(currentRecords);
        scrollToSelected();
    }

    private void addSeparator() {
        TextView title = sectionTitle("以下为 1 天前的内容");
        title.setPaddingRelative(px(16f), 0, 0, 0);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, px(SymbolPanelContent.SECTION_TITLE_HEIGHT));
        if (listContainer.getChildCount() > 0) {
            params.topMargin = px(SymbolPanelContent.SECTION_GAP);
        }
        listContainer.addView(title, params);
    }

    private void addEmptyView() {
        addEmptyView(isCommonPhrasePanel() ? "暂无常用语" : "3个月内暂无复制内容", false);
    }

    private void addEmptyView(String message, boolean retry) {
        LinearLayout empty = new LinearLayout(service);
        empty.setOrientation(LinearLayout.VERTICAL);
        empty.setGravity(Gravity.CENTER_HORIZONTAL);
        empty.setPadding(0, px(120f), 0, px(80f));

        if (!isCommonPhrasePanel()) {
            EmptyIconView icon = new EmptyIconView(service, palette.textHint);
            LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(px(104f), px(104f));
            iconLp.bottomMargin = px(28f);
            empty.addView(icon, iconLp);
        }

        TextView label = new TextView(service);
        label.setText(message);
        label.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(40f));
        label.setTextColor(palette.textHint);
        label.setGravity(Gravity.CENTER);
        label.setIncludeFontPadding(false);
        label.setSingleLine(true);
        empty.addView(label, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (retry) {
            empty.setClickable(true);
            empty.setBackground(pressedBackground(Color.TRANSPARENT, palette.pressedControlBg,
                    rowRadius()));
            empty.setOnClickListener(v -> reload());
        }
        listContainer.addView(empty, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    boolean handleKeyDown(int keyCode, KeyEvent event) {
        if (!active) {
            return false;
        }
        int repeat = event == null ? 0 : event.getRepeatCount();
        if (symbols != null) {
            if (keyCode == KeyEvent.KEYCODE_ESCAPE) {
                if (repeat == 0) {
                    dismiss();
                }
                return true;
            }
            if (symbols.handleKeyDown(keyCode, repeat)) {
                return true;
            }
            if (isTypingKey(keyCode)) {
                dismiss();
            }
            return false;
        }
        RowView row = selectedRow();
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_DOWN:
                collapseSegments();
                moveSelection(1);
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                collapseSegments();
                moveSelection(-1);
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (row != null && row.isSegmentMode()) {
                    row.moveItem(-1);
                    return true;
                }
                return false;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (row != null && row.isSegmentMode()) {
                    row.moveItem(1);
                    return true;
                }
                return false;
            case KeyEvent.KEYCODE_TAB:
                // Usually resolved by the service-level Tab policy before dispatch.
                // Never dismiss phrases for Tab; only clipboard may segment.
                if (repeat == 0) {
                    toggleSelectedClipboardSegment();
                }
                return true;
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_DPAD_CENTER:
                if (repeat == 0) {
                    if (row != null && row.isSegmentMode()) {
                        row.activateSelectedItem();
                    } else {
                        FloatingPanelItem record = selectedRecord();
                        if (record != null) {
                            paste(record);
                        } else {
                            dismiss();
                        }
                    }
                }
                return true;
            case KeyEvent.KEYCODE_ESCAPE:
                if (repeat == 0) {
                    long now = SystemClock.uptimeMillis();
                    if (collapseSegments()) {
                        segmentEscapeTime = now;
                    } else if (now - segmentEscapeTime > ESCAPE_GUARD_MS) {
                        dismiss();
                    }
                }
                return true;
            default:
                if (isTypingKey(keyCode)) {
                    dismiss();
                }
                return false;
        }
    }

    private static boolean isTypingKey(int keyCode) {
        if (keyCode >= KeyEvent.KEYCODE_A && keyCode <= KeyEvent.KEYCODE_Z) {
            return true;
        }
        if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) {
            return true;
        }
        if (keyCode >= KeyEvent.KEYCODE_NUMPAD_0 && keyCode <= KeyEvent.KEYCODE_NUMPAD_9) {
            return true;
        }
        switch (keyCode) {
            case KeyEvent.KEYCODE_SPACE:
            case KeyEvent.KEYCODE_MINUS:
            case KeyEvent.KEYCODE_EQUALS:
            case KeyEvent.KEYCODE_LEFT_BRACKET:
            case KeyEvent.KEYCODE_RIGHT_BRACKET:
            case KeyEvent.KEYCODE_BACKSLASH:
            case KeyEvent.KEYCODE_SEMICOLON:
            case KeyEvent.KEYCODE_APOSTROPHE:
            case KeyEvent.KEYCODE_SLASH:
            case KeyEvent.KEYCODE_COMMA:
            case KeyEvent.KEYCODE_PERIOD:
            case KeyEvent.KEYCODE_GRAVE:
                return true;
            default:
                return false;
        }
    }

    private RowView selectedRow() {
        return selectedIndex >= 0 && selectedIndex < rowViews.size()
                ? rowViews.get(selectedIndex) : null;
    }

    private boolean collapseSegments() {
        boolean collapsed = false;
        for (RowView row : rowViews) {
            if (row.isSegmentMode()) {
                row.setSegmentMode(false);
                collapsed = true;
            }
        }
        if (collapsed) {
            applySelection();
        }
        return collapsed;
    }

    private void moveSelection(int delta) {
        if (rowViews.isEmpty()) {
            return;
        }
        int next = FloatingPanelItem.moveSelection(currentRecords, selectedIndex, delta);
        if (next == selectedIndex) {
            return;
        }
        selectedIndex = next;
        scrollToSelected();
        Log.i(TAG, panelName() + " panel selection; index=" + selectedIndex);
    }

    private void applySelection() {
        for (int i = 0; i < rowViews.size(); i++) {
            rowViews.get(i).setChosen(i == selectedIndex);
        }
    }

    private FloatingPanelItem selectedRecord() {
        if (selectedIndex < 0 || selectedIndex >= currentRecords.size()) {
            return null;
        }
        return currentRecords.get(selectedIndex);
    }

    private int indexOfRecord(FloatingPanelItem record) {
        if (record == null) {
            return -1;
        }
        for (int i = 0; i < currentRecords.size(); i++) {
            if (currentRecords.get(i) == record) {
                return i;
            }
        }
        return -1;
    }

    private void toggleSegment(int index) {
        if (isCommonPhrasePanel() || index < 0 || index >= rowViews.size()) {
            return;
        }
        RowView target = rowViews.get(index);
        boolean expand = !target.isSegmentMode();
        for (RowView row : rowViews) {
            if (row != target && row.isSegmentMode()) {
                row.setSegmentMode(false);
            }
        }
        target.setSegmentMode(expand);
        Log.i(TAG, "Clipboard panel segment " + (expand ? "expanded" : "collapsed")
                + "; index=" + index);
        applySelection();
        scrollToSelected();
    }

    private void removeRecord(int index) {
        if (isCommonPhrasePanel() || index < 0 || index >= currentRecords.size()) {
            return;
        }
        RowView row = rowViews.get(index);
        currentRecords.remove(index);
        rowViews.remove(index);
        listContainer.removeView(row);
        if (currentRecords.isEmpty()) {
            listContainer.removeAllViews();
            rowViews.clear();
            hasOldSeparator = false;
            selectedIndex = -1;
            addEmptyView();
            Log.i(TAG, "Clipboard panel loaded; count=0");
            return;
        }
        long cutoff = System.currentTimeMillis() - SPLIT_WINDOW_MS;
        boolean hasOld = false;
        for (FloatingPanelItem item : currentRecords) {
            if (item.clipboard.createTime <= cutoff) {
                hasOld = true;
                break;
            }
        }
        if (hasOld != hasOldSeparator) {
            render(new ArrayList<>(currentRecords));
            return;
        }
        if (selectedIndex > index) {
            selectedIndex -= 1;
        } else if (selectedIndex == index) {
            selectedIndex = Math.min(index, currentRecords.size() - 1);
        }
        if (selectedIndex < 0) {
            selectedIndex = 0;
        }
        scrollToSelected();
    }

    private void paste(FloatingPanelItem item) {
        if (item == null || !item.selectable()) {
            return;
        }
        if (isCommonPhrasePanel()) {
            pastePhrase(item.phrase);
            return;
        }
        ClipboardRepository.Record record = item.clipboard;
        if (record == null || record.content == null) {
            return;
        }
        try {
            InputConnection connection = service.getCurrentInputConnection();
            if (connection == null) {
                Log.w(TAG, "Clipboard panel paste skipped: no input connection");
                return;
            }
            connection.commitText(record.content, 1);
            repository.incrementUse(record);
            Log.i(TAG, "Clipboard panel pasted");
            dismiss();
        } catch (Throwable e) {
            Log.w(TAG, "Clipboard panel paste failed", e);
        }
    }

    private void pastePhrase(PhraseRepository.Entry entry) {
        if (entry == null || !entry.selectable()) {
            return;
        }
        try {
            InputConnection connection = service.getCurrentInputConnection();
            if (connection == null) {
                throw new IllegalStateException();
            }
            phraseRepository.clearComposition();
            if (!active || connection != service.getCurrentInputConnection()
                    || !connection.commitText(entry.text, 1)) {
                throw new IllegalStateException();
            }
            Log.i(TAG, "Common phrases panel committed");
            dismiss();
        } catch (Throwable ignored) {
            // Never put a user phrase or an exception containing one into logs.
            Log.w(TAG, "Common phrases panel commit unavailable");
            if (active) {
                Toast.makeText(service, "常用语输入失败，请重试", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void commitSymbol(String symbol) {
        if (!active || symbolConnection == null
                || symbolConnection != service.getCurrentInputConnection()) {
            return;
        }
        try {
            if (symbolConnection.commitText(symbol, 1)) {
                recentSymbols.remove(symbol);
                recentSymbols.add(0, symbol);
                if (recentSymbols.size() > 32) {
                    recentSymbols.remove(recentSymbols.size() - 1);
                }
                Log.i(TAG, panelName() + " panel committed");
                dismiss();
                return;
            }
        } catch (RuntimeException ignored) {
            // An editor can invalidate its connection while the panel is open.
        }
        Toast.makeText(service, kind == Kind.EMOJI ? "表情输入失败，请重试" : "符号输入失败，请重试",
                Toast.LENGTH_SHORT).show();
    }

    private void pasteToken(String token) {
        if (token == null || token.isEmpty()) {
            return;
        }
        try {
            InputConnection connection = service.getCurrentInputConnection();
            if (connection == null) {
                Log.w(TAG, "Clipboard panel segment skipped: no input connection");
                return;
            }
            connection.commitText(token, 1);
            Log.i(TAG, "Clipboard panel segment pasted");
            dismiss();
        } catch (Throwable e) {
            Log.w(TAG, "Clipboard panel segment paste failed", e);
        }
    }

    void dispose() {
        active = false;
        loadGeneration++;
        if (phraseLoadTask != null) {
            removeCallbacks(phraseLoadTask);
            phraseLoadTask = null;
        }
        if (phraseLoad != null) {
            phraseLoad.cancel();
            phraseLoad = null;
        }
        if (isCommonPhrasePanel()) {
            currentRecords.clear();
            rowViews.clear();
            listContainer.removeAllViews();
        }
    }

    private void dismiss() {
        if (!active) {
            return;
        }
        listener.onDismiss();
    }

    private void scrollToSelected() {
        scrollPending = true;
        // Rows just inserted or resized need fresh positions from layout. For a
        // key press on an existing list, update scroll and highlight together.
        if (!listContainer.isLayoutRequested() && !scrollView.isLayoutRequested()
                && scrollView.getHeight() > 0) {
            revealSelection();
        }
    }

    private void revealSelection() {
        if (!scrollPending || !active) {
            return;
        }
        scrollPending = false;
        RowView row = selectedRow();
        int viewportHeight = scrollView.getHeight()
                - scrollView.getPaddingTop() - scrollView.getPaddingBottom();
        if (row != null && viewportHeight > 0) {
            int scrollY = scrollView.getScrollY();
            int targetY = selectionScrollY(scrollY, viewportHeight, row.getTop(), row.getBottom());
            if (targetY != scrollY) {
                scrollView.scrollTo(0, targetY);
            }
        }
        applySelection();
    }

    static int selectionScrollY(int scrollY, int viewportHeight, int rowTop, int rowBottom) {
        if (rowTop < scrollY || rowBottom - rowTop > viewportHeight) {
            return Math.max(0, rowTop);
        }
        return Math.max(scrollY, rowBottom - viewportHeight);
    }

    private int cardRadius() {
        return px(PANEL_RADIUS_DESIGN);
    }

    private int cardInset() {
        return px(CARD_INSET_DESIGN);
    }

    private int rowRadius() {
        return Math.max(0, cardRadius() - cardInset());
    }

    private int stripInset() {
        return px(STRIP_INSET_DESIGN);
    }

    private int edgeMargin() {
        return px(EDGE_MARGIN_DESIGN);
    }

    private boolean hasAnchor() {
        return anchor != null && anchor.width() > 0 && anchor.height() > 0;
    }

    private int cardWidth(int panelWidth) {
        int width = hasAnchor() ? anchor.width() : px(PANEL_WIDTH_DESIGN);
        int screenWidth = Math.max(0, panelWidth - 2 * edgeMargin());
        int availableWidth = Math.min(width, screenWidth);
        float fraction = symbols == null ? LIST_WIDTH_FRACTION : SYMBOL_WIDTH_FRACTION;
        int preferredWidth = Math.round(availableWidth * fraction);
        return Math.min(screenWidth, Math.max(preferredWidth, px(PANEL_MIN_WIDTH_DESIGN)));
    }

    private boolean hasCursorLine(int height) {
        return cursorTop >= 0 && cursorBottom > cursorTop && cursorBottom <= height;
    }

    private int upperEdge(int height) {
        return hasCursorLine(height) ? cursorTop - cursorGap : anchor.top - anchor.height();
    }

    private int lowerEdge(int height) {
        return hasCursorLine(height) ? cursorBottom + cursorGap : anchor.top;
    }

    void setAnchor(Rect next) {
        if (next == null || next.width() <= 0 || next.height() <= 0 || next.equals(anchor)) {
            return;
        }
        anchor = new Rect(next);
        requestLayout();
    }

    void setCursorLine(int top, int bottom) {
        if (cursorTop != top || cursorBottom != bottom) {
            cursorTop = top;
            cursorBottom = bottom;
            requestLayout();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = MeasureSpec.getSize(heightMeasureSpec);
        int cardWidthSpec = MeasureSpec.makeMeasureSpec(cardWidth(width), MeasureSpec.EXACTLY);
        int maxHeight = symbols == null ? listContent.preferredHeight() : symbols.preferredHeight();
        card.measure(cardWidthSpec, MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST));
        int available = height - 2 * edgeMargin();
        if (hasAnchor() || hasCursorLine(height)) {
            int above = upperEdge(height) - edgeMargin();
            int below = height - edgeMargin() - lowerEdge(height);
            belowAnchor = below >= card.getMeasuredHeight() || below >= above;
            available = belowAnchor ? below : above;
        }
        if (card.getMeasuredHeight() > available) {
            card.measure(cardWidthSpec,
                    MeasureSpec.makeMeasureSpec(Math.max(0, available), MeasureSpec.AT_MOST));
        }
        setMeasuredDimension(width, height);
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int width = right - left;
        int height = bottom - top;
        int measuredWidth = card.getMeasuredWidth();
        int measuredHeight = card.getMeasuredHeight();
        int previousViewport = scrollView == null ? 0 : scrollView.getHeight();
        card.layout(0, 0, measuredWidth, measuredHeight);
        if (previousViewport > 0 && scrollView.getHeight() < previousViewport) {
            scrollPending = true;
        }
        float maxX = Math.max(0f, width - measuredWidth);
        float anchorLeft = hasAnchor() ? anchor.left : (width - measuredWidth) / 2f;
        float anchorTop;
        if (!hasAnchor() && !hasCursorLine(height)) {
            anchorTop = height - measuredHeight - edgeMargin();
        } else if (belowAnchor) {
            anchorTop = lowerEdge(height);
        } else {
            anchorTop = upperEdge(height) - measuredHeight;
        }
        float maxTop = Math.max(edgeMargin(), height - measuredHeight - edgeMargin());
        cardX = Math.min(Math.max(anchorLeft, 0f), maxX);
        cardTop = Math.min(Math.max(anchorTop, edgeMargin()), maxTop);
        card.setX(Math.round(cardX));
        card.setY(Math.round(cardTop));
        if (symbols == null) {
            revealSelection();
        }
    }

    private boolean insideCard(float x, float y) {
        return x >= cardX && x < cardX + card.getMeasuredWidth()
                && y >= cardTop && y < cardTop + card.getMeasuredHeight();
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downInsideCard = insideCard(event.getX(), event.getY());
        }
        return false;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downInsideCard = insideCard(event.getX(), event.getY());
            return true;
        }
        if (action == MotionEvent.ACTION_UP) {
            if (!downInsideCard) {
                dismiss();
            } else {
                performClick();
            }
        }
        return true;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }

    private int px(float designPx) {
        return Math.max(1, Math.round(designPx * scale));
    }

    private static int resolveCursorGap(ClassLoader loader, float density) {
        try {
            Class<?> units = Class.forName(WeTypeModule.TARGET
                    + ".plugin.hld.utils.p1", false, loader);
            int gap = (Integer) units.getDeclaredMethod("g0", int.class)
                    .invoke(null, CANDIDATE_CURSOR_GAP_DESIGN);
            if (gap > 0) {
                return CandidateScale.compact(gap);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "Candidate cursor gap unavailable", e);
        }
        return Math.max(1, Math.round(8f * density));
    }

    static float resolvePanelScale(Context context) {
        try {
            Class<?> units = Class.forName(WeTypeModule.TARGET
                    + ".plugin.hld.utils.p1", false, context.getClassLoader());
            Object value = units.getDeclaredMethod("m0", int.class).invoke(null, 1000);
            if (value instanceof Number number) {
                float scale = number.intValue() / 1000f;
                if (scale > 0.05f && scale < 20f) {
                    return scale * CandidateScale.FACTOR;
                }
            }
        } catch (Throwable e) {
            Log.w(TAG, "Clipboard panel design scale fallback", e);
        }
        return context.getResources().getDisplayMetrics().density * CandidateScale.FACTOR;
    }

    private static StateListDrawable pressedBackground(int normalColor, int pressedColor,
            float radius) {
        StateListDrawable background = new StateListDrawable();
        background.addState(new int[]{android.R.attr.state_pressed},
                new ContinuousRoundedDrawable(pressedColor, radius));
        background.addState(new int[0], new ContinuousRoundedDrawable(normalColor, radius));
        return background;
    }

    private static String preview(String content) {
        if (content == null || content.isEmpty()) {
            return "";
        }
        String single = content.replace('\n', ' ').replace('\r', ' ');
        if (single.length() <= MAX_PREVIEW_CHARS) {
            return single;
        }
        return single.substring(0, MAX_PREVIEW_CHARS) + "…";
    }

    static final class Palette {
        final int panelStart;
        final int panelEnd;
        final int panelStroke;
        final int textPrimary;
        final int textSecondary;
        final int textHint;
        final int green;
        final int red;
        final int redPressed;
        final int chipBg;
        final int divider;
        final int actionBg;
        final int actionPressedBg;
        final int pressedControlBg;
        final int detailBg;
        final int enterBadgeBg;

        private Palette(int panelStart, int panelEnd, int panelStroke, int textPrimary,
                int textSecondary, int textHint, int green, int red, int redPressed, int chipBg,
                int divider, int actionBg, int actionPressedBg, int pressedControlBg,
                int detailBg, int enterBadgeBg) {
            this.panelStart = panelStart;
            this.panelEnd = panelEnd;
            this.panelStroke = panelStroke;
            this.textPrimary = textPrimary;
            this.textSecondary = textSecondary;
            this.textHint = textHint;
            this.green = green;
            this.red = red;
            this.redPressed = redPressed;
            this.chipBg = chipBg;
            this.divider = divider;
            this.actionBg = actionBg;
            this.actionPressedBg = actionPressedBg;
            this.pressedControlBg = pressedControlBg;
            this.detailBg = detailBg;
            this.enterBadgeBg = enterBadgeBg;
        }

        static Palette of(boolean dark) {
            if (dark) {
                return new Palette(CandidateLook.DARK_BACKGROUND_COLOR,
                        CandidateLook.DARK_BACKGROUND_COLOR, CandidateLook.DARK_STROKE_COLOR,
                        CandidateLook.DARK_MAIN_TEXT_COLOR, CandidateLook.DARK_ORDER_TEXT_COLOR,
                        0x66FFFFFF, CandidateLook.PILL_COLOR, 0xFFFF5252, 0xFFE04646, 0x0DFFFFFF, 0x1AFFFFFF,
                        0x26FFFFFF, 0x40FFFFFF, 0x1FFFFFFF, 0x14FFFFFF, 0x40FFFFFF);
            }
            return new Palette(0xFFFFFFFF, 0xFFFFFFFF, 0x1A000000, 0xFF000000, 0x99000000,
                    0x66000000, 0xFF23C891, 0xFFFF5252, 0xFFE04646, 0x0D000000, 0x14000000,
                    0xBFFFFFFF, 0xE6FFFFFF, 0x14000000, 0x0A000000, 0x40FFFFFF);
        }
    }

    static TextView addSegmentChip(LinearLayout strip, String token, float scale, View.OnClickListener click) {
        TextView chip = new TextView(strip.getContext());
        chip.setText(token);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(1, Math.round(38f * scale)));
        chip.setIncludeFontPadding(false);
        chip.setSingleLine(true);
        chip.setGravity(Gravity.CENTER);
        int padding = Math.max(1, Math.round(26f * scale));
        chip.setPadding(padding, 0, padding, 0);
        chip.setOnClickListener(click);
        chip.setFocusable(false);
        LinearLayout.LayoutParams bounds = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Math.max(1, Math.round(64f * scale)));
        bounds.leftMargin = Math.max(1, Math.round(8f * scale));
        bounds.rightMargin = bounds.leftMargin;
        strip.addView(chip, bounds);
        return chip;
    }

    static void styleSegmentChip(TextView chip, Palette palette, float scale, boolean selected) {
        chip.setBackground(new ContinuousRoundedDrawable(selected ? palette.green : palette.chipBg,
                Math.max(1, Math.round(CHIP_RADIUS_DESIGN * scale))));
        chip.setTextColor(selected ? Color.WHITE : palette.textSecondary);
    }

    @android.annotation.SuppressLint("ViewConstructor")
    static final class ListContent extends FrameLayout {
        private final View header;
        private final ScrollView scroll;
        private final View footer;
        private final int headerHeight;
        private final int maxListHeight;
        private final int footerHeight;

        ListContent(Context context, View header, ScrollView scroll, View footer,
                int headerHeight, int maxListHeight, int footerHeight) {
            super(context);
            this.header = header;
            this.scroll = scroll;
            this.footer = footer;
            this.headerHeight = headerHeight;
            this.maxListHeight = maxListHeight;
            this.footerHeight = footerHeight;
            addView(header);
            addView(scroll);
            if (footer != null) {
                addView(footer);
            }
        }

        private boolean hasFooter() {
            return footer != null && footer.getVisibility() != View.GONE;
        }

        int preferredHeight() {
            return headerHeight + maxListHeight
                    + scroll.getPaddingTop() + scroll.getPaddingBottom() + (hasFooter() ? footerHeight : 0);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int height = Math.min(MeasureSpec.getSize(heightSpec), preferredHeight());
            int headerSize = Math.min(height, headerHeight);
            int available = height - headerSize;
            int footerSize = hasFooter() ? Math.min(available, footerHeight) : 0;
            int contentWidth = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY);
            header.measure(contentWidth, MeasureSpec.makeMeasureSpec(headerSize, MeasureSpec.EXACTLY));
            scroll.measure(contentWidth,
                    MeasureSpec.makeMeasureSpec(available - footerSize, MeasureSpec.AT_MOST));
            if (hasFooter()) {
                footer.measure(contentWidth, MeasureSpec.makeMeasureSpec(footerSize, MeasureSpec.EXACTLY));
            }
            setMeasuredDimension(width, headerSize + scroll.getMeasuredHeight() + footerSize);
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            int width = right - left;
            int headerBottom = header.getMeasuredHeight();
            header.layout(0, 0, width, headerBottom);
            scroll.layout(0, headerBottom, width, headerBottom + scroll.getMeasuredHeight());
            if (hasFooter()) {
                footer.layout(0, scroll.getBottom(), width, bottom - top);
            }
        }
    }

    private static final class EmptyIconView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        EmptyIconView(Context context, int color) {
            super(context);
            setWillNotDraw(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(color);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int width = getWidth();
            int height = getHeight();
            if (width <= 0 || height <= 0) {
                return;
            }
            float stroke = width * 0.055f;
            paint.setStrokeWidth(stroke);
            float left = width * 0.20f;
            float right = width * 0.80f;
            float top = height * 0.18f;
            float bottom = height * 0.90f;
            rect.set(left, top, right, bottom);
            canvas.drawRoundRect(rect, width * 0.12f, width * 0.12f, paint);
            float clipLeft = width * 0.35f;
            float clipRight = width * 0.65f;
            float clipTop = height * 0.08f;
            float clipBottom = height * 0.29f;
            rect.set(clipLeft, clipTop, clipRight, clipBottom);
            canvas.drawRoundRect(rect, stroke, stroke, paint);
            float lineLeft = width * 0.35f;
            float lineRight = width * 0.65f;
            canvas.drawLine(lineLeft, height * 0.48f, lineRight, height * 0.48f, paint);
            canvas.drawLine(lineLeft, height * 0.65f, lineRight, height * 0.65f, paint);
        }
    }

    private static final class RowView extends LinearLayout {
        private static final int KIND_TOKEN = 0;
        private static final int KIND_DELETE = 1;

        final FloatingPanelItem item;
        private final Palette palette;
        private final float scale;
        private final RowCallbacks callbacks;
        private final int rowRadius;
        private final int stripInset;
        private final LinearLayout normalRow;
        private final TextView text;
        private final FrameLayout badge;
        private final TapScrollView strip;
        private final LinearLayout stripContent;
        private final List<View> itemViews = new ArrayList<>();
        private final List<Integer> itemKinds = new ArrayList<>();
        private View deleteButton;
        private boolean chosen;
        private boolean segmentMode;
        private int itemIndex;

        RowView(Context context, FloatingPanelItem item, Palette palette, float scale,
                int rowRadius, int stripInset, RowCallbacks callbacks, Path macReturnGlyph) {
            super(context);
            this.item = item;
            this.palette = palette;
            this.scale = scale;
            this.rowRadius = rowRadius;
            this.stripInset = stripInset;
            this.callbacks = callbacks;
            setOrientation(HORIZONTAL);
            setGravity(Gravity.CENTER_VERTICAL);
            setClickable(item.selectable());
            setFocusable(false);
            if (item.selectable()) {
                setOnClickListener(v -> {
                    if (!segmentMode) {
                        callbacks.onRowClick(RowView.this);
                    }
                });
            }
            if (item.clipboard != null) {
                setOnLongClickListener(v -> callbacks.onRowLongClick(RowView.this));
            }

            normalRow = new LinearLayout(context);
            normalRow.setOrientation(HORIZONTAL);
            normalRow.setGravity(Gravity.CENTER_VERTICAL);
            normalRow.setPaddingRelative(px(16f), 0, px(16f), 0);
            addView(normalRow, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            text = new TextView(context);
            text.setText(preview(item.displayText()));
            text.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(SymbolPanelContent.SYMBOL_SIZE));
            text.setTextColor(palette.textPrimary);
            text.setSingleLine(true);
            text.setEllipsize(TextUtils.TruncateAt.END);
            text.setIncludeFontPadding(false);
            text.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            textLp.rightMargin = px(20f);
            normalRow.addView(text, textLp);

            badge = new FrameLayout(context);
            badge.setBackground(new ContinuousRoundedDrawable(palette.enterBadgeBg,
                    px(CHIP_RADIUS_DESIGN)));
            badge.setVisibility(View.INVISIBLE);
            ClipboardIconView enter = new ClipboardIconView(context, ClipboardIconView.ENTER,
                    Color.WHITE, macReturnGlyph);
            int iconSlot = px(Math.min(50, MacReturnGlyph.iconSlotDesign(macReturnGlyph != null)));
            badge.addView(enter, new FrameLayout.LayoutParams(iconSlot, iconSlot, Gravity.CENTER));
            int badgeSize = px(50f);
            normalRow.addView(badge, new LinearLayout.LayoutParams(badgeSize, badgeSize));

            // Phrase rows are deliberately read-only, without clipboard segment/delete controls.
            if (item.clipboard == null) {
                strip = null;
                stripContent = null;
                applyAppearance();
                return;
            }

            strip = new TapScrollView(context);
            strip.setHorizontalScrollBarEnabled(false);
            strip.setOverScrollMode(View.OVER_SCROLL_NEVER);
            strip.setClipToPadding(false);
            strip.setPadding(stripInset, 0, stripInset, 0);
            strip.setVisibility(View.GONE);
            strip.setClickable(true);
            strip.setFocusable(false);
            strip.setOnClickListener(v -> setSegmentMode(false));
            stripContent = new LinearLayout(context);
            stripContent.setOrientation(HORIZONTAL);
            stripContent.setGravity(Gravity.CENTER_VERTICAL);
            strip.addView(stripContent, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER_VERTICAL));
            addView(strip, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            for (String key : item.segmentKeys()) {
                TextView chip = addSegmentChip(stripContent, key, scale,
                        v -> callbacks.onToken(RowView.this, key));
                chip.setTextColor(palette.textSecondary);
            }

            deleteButton = buildDeleteButton(context);
            LinearLayout.LayoutParams deleteLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, px(64f));
            deleteLp.leftMargin = px(16f);
            stripContent.addView(deleteButton, deleteLp);

            rebuildItems();
            applyAppearance();
        }

        private LinearLayout buildDeleteButton(Context context) {
            LinearLayout button = new LinearLayout(context);
            button.setOrientation(HORIZONTAL);
            button.setGravity(Gravity.CENTER_VERTICAL);
            button.setPadding(px(24f), 0, px(36f), 0);
            button.setClickable(true);
            button.setFocusable(false);
            button.setOnClickListener(v -> callbacks.onDelete(RowView.this));
            ClipboardIconView icon = new ClipboardIconView(context, ClipboardIconView.DELETE,
                    Color.WHITE);
            button.addView(icon, new LinearLayout.LayoutParams(px(48f), px(48f)));
            TextView label = new TextView(context);
            label.setText("删除");
            label.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(36f));
            label.setTextColor(Color.WHITE);
            label.setIncludeFontPadding(false);
            label.setSingleLine(true);
            LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            labelLp.leftMargin = px(6f);
            button.addView(label, labelLp);
            return button;
        }

        private void rebuildItems() {
            itemViews.clear();
            itemKinds.clear();
            int tokenCount = item.segmentKeys().size();
            for (int i = 0; i < stripContent.getChildCount(); i++) {
                View child = stripContent.getChildAt(i);
                if (child.getVisibility() != View.VISIBLE) {
                    continue;
                }
                itemViews.add(child);
                itemKinds.add(i < tokenCount ? KIND_TOKEN : KIND_DELETE);
            }
        }

        private void applyItemSelection() {
            for (int i = 0; i < itemViews.size(); i++) {
                boolean selected = i == itemIndex;
                View view = itemViews.get(i);
                int kind = itemKinds.get(i);
                if (kind == KIND_TOKEN) {
                    styleSegmentChip((TextView) view, palette, scale, selected);
                } else {
                    view.setBackground(new ContinuousRoundedDrawable(
                            selected ? palette.redPressed : palette.red, px(CHIP_RADIUS_DESIGN)));
                }
            }
        }

        private void applyAppearance() {
            if (segmentMode) {
                setBackground(new ContinuousRoundedDrawable(palette.detailBg, rowRadius));
                return;
            }
            if (!item.selectable()) {
                setBackgroundColor(Color.TRANSPARENT);
                text.setTextColor(palette.textHint);
                badge.setVisibility(View.INVISIBLE);
            } else if (chosen) {
                setBackground(new ContinuousRoundedDrawable(palette.green, rowRadius));
                text.setTextColor(Color.WHITE);
                badge.setVisibility(View.VISIBLE);
            } else {
                setBackground(pressedBackground(Color.TRANSPARENT, palette.pressedControlBg,
                        rowRadius));
                text.setTextColor(palette.textPrimary);
                badge.setVisibility(View.INVISIBLE);
            }
        }

        void setChosen(boolean chosen) {
            if (this.chosen == chosen) {
                return;
            }
            this.chosen = chosen;
            applyAppearance();
        }

        boolean isSegmentMode() {
            return segmentMode;
        }

        void setSegmentMode(boolean mode) {
            if (item.clipboard == null || segmentMode == mode) {
                return;
            }
            segmentMode = mode;
            rebuildItems();
            itemIndex = 0;
            normalRow.setVisibility(mode ? View.GONE : View.VISIBLE);
            strip.setVisibility(mode ? View.VISIBLE : View.GONE);
            applyAppearance();
            if (mode) {
                applyItemSelection();
                scrollToSelectedItem();
            }
        }

        void moveItem(int delta) {
            if (!segmentMode || itemViews.isEmpty()) {
                return;
            }
            int next = Math.max(0, Math.min(itemViews.size() - 1, itemIndex + delta));
            if (next == itemIndex) {
                return;
            }
            itemIndex = next;
            applyItemSelection();
            scrollToSelectedItem();
            Log.i(TAG, "Clipboard panel segment selection; item=" + itemIndex);
        }

        void activateSelectedItem() {
            if (!segmentMode || itemIndex < 0 || itemIndex >= itemViews.size()) {
                return;
            }
            itemViews.get(itemIndex).performClick();
        }

        private void scrollToSelectedItem() {
            strip.post(() -> {
                if (itemIndex < 0 || itemIndex >= itemViews.size()) {
                    return;
                }
                View item = itemViews.get(itemIndex);
                int width = strip.getWidth();
                if (width <= 0) {
                    return;
                }
                int left = item.getLeft() - strip.getPaddingLeft();
                int right = item.getRight() + strip.getPaddingRight();
                int scrollX = strip.getScrollX();
                if (left < scrollX) {
                    strip.scrollTo(Math.max(0, left), 0);
                } else if (right > scrollX + width) {
                    strip.scrollTo(right - width, 0);
                }
            });
        }

        private int px(float designPx) {
            return Math.max(1, Math.round(designPx * scale));
        }
    }

    static final class TapScrollView extends HorizontalScrollView {
        private final float slop;
        private float downX;
        private float downY;
        private boolean moved;

        TapScrollView(Context context) {
            super(context);
            slop = ViewConfiguration.get(context).getScaledTouchSlop();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                downX = event.getX();
                downY = event.getY();
                moved = false;
            } else if (action == MotionEvent.ACTION_MOVE && !moved) {
                if (Math.hypot(event.getX() - downX, event.getY() - downY) > slop) {
                    moved = true;
                }
            }
            boolean handled = super.onTouchEvent(event);
            if (action == MotionEvent.ACTION_UP && !moved) {
                performClick();
            }
            return handled;
        }

        @Override
        public boolean performClick() {
            return super.performClick();
        }
    }
}
