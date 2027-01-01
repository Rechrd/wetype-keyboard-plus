package dev.rechrd.wetypekeyboardplus;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.content.pm.PackageManager;
import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.Rect;
import android.graphics.Region;
import android.graphics.drawable.Drawable;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.view.Gravity;
import android.util.AttributeSet;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.widget.Toast;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.text.BreakIterator;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import io.github.libxposed.api.XposedModule;

public final class WeTypeModule extends XposedModule {
    private static final String TAG = "WeTypeDesktop";
    static final String TARGET = "com.tencent.wetype";
    private static final String HLD_SERVICE = TARGET + ".plugin.hld.WxHldService";
    private static final long VOICE_FINISH_POLL_MS = 25L;
    private static final long VOICE_COMPOSITION_TIMEOUT_MS = 500L;
    private static final long VOICE_FINISH_TIMEOUT_MS = 1500L;
    private static final long VOICE_INDICATOR_REVEAL_DELAY_MS = 200L;
    private static final long VOICE_INDICATOR_DISMISS_DELAY_MS = 200L;
    static final int VOICE_CAPSULE_BOTTOM_DP = 132;
    private static final String TOOLBAR_PREFS = "wetype_keyboard_plus_toolbar";
    private static final String KEY_TOOLBAR_EDGE = "edge";
    private static final String KEY_TOOLBAR_OFFSET = "offset";
    private static final String KEY_LAST_SOFT_FLOATING = "last_soft_floating";
    private static final String FILE_TRANSFER_ICON = "icon_custom_toolbar_file_transfer";
    private static final String[] TOOLBAR_ICON_ASSETS = {
            "ic_toolbar_keyboard_plain", "ic_toolbar_chinese",
            "ic_toolbar_symbol", null, "ic_toolbar_mic",
            null, null, "ic_toolbar_phrase", "ic_toolbar_clipboard", null
    };
    // Existing native WeType 4.0.2 (60201) assets, grouped in its custom
    // toolbar. Use the installed host resources instead of bundling new copies
    // of proprietary artwork. The existing PNGs remain compatibility fallbacks.
    private static final String[] TOOLBAR_HOST_DRAWABLES = {
            null, null, null, "icon_keys_emoji", "icon_custom_toolbar_voice_input",
            "icon_custom_toolbar_handwrite_find_word", FILE_TRANSFER_ICON, null,
            "icon_custom_toolbar_clipboard", null
    };
    private static final int TOOLBAR_NATIVE_RASTER_PX = 192;
    private static final int TOOLBAR_NATIVE_ICON_TINT = 0xFF333333;
    private static final String TOOLBAR_LOGO_ASSET = "ic_toolbar_logo";
    private static final String HARDWARE = TARGET + ".plugin.hld.hardware.";
    private static final int GRID_ROOT_ID = 0x7f090072;
    private static final int GRID_CONTENT_ID = 0x7f0900f4;
    private final ThreadLocal<Boolean> positioning = new ThreadLocal<>();
    private final ThreadLocal<Boolean> hardwareViewCreation = new ThreadLocal<>();
    private final ThreadLocal<Integer> hardwareLookDepth = new ThreadLocal<>();
    private final Set<Object> hardwareAdapters =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private final Set<Object> hardwareLookNodes =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private final Set<Object> otherLookNodes =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));
    private Class<?> hardwareCandidateClass;
    private Method selfDrawHost;
    private volatile CandidateWidth widthFix;
    private final Set<ClassLoader> hookedLoaders = ConcurrentHashMap.newKeySet();
    private final AtomicInteger observedViews = new AtomicInteger();
    private final AtomicInteger observedVisibility = new AtomicInteger();
    private final AtomicInteger lookLogs = new AtomicInteger();
    private final AtomicInteger fontLogs = new AtomicInteger();
    private final AtomicInteger colorLogs = new AtomicInteger();
    private final AtomicInteger paddingLogs = new AtomicInteger();
    private final AtomicInteger radiusLogs = new AtomicInteger();
    private final AtomicInteger gridLogs = new AtomicInteger();
    private final Object voiceLock = new Object();
    private final VoiceActivityDetector voiceActivity = new VoiceActivityDetector();
    private int voiceGeneration;
    private boolean voiceArmed;
    private boolean voiceLatched;
    private final List<KeyEvent> pendingVoiceChord = new ArrayList<>();
    private final Set<Long> heldVoiceKeys = new HashSet<>();
    private boolean replayingVoiceChord;
    private SharedPreferences settingsPreferences;
    private final SharedPreferences.OnSharedPreferenceChangeListener settingsListener =
            (prefs, key) -> voiceHandler().post(() -> applyModuleSettings(prefs));
    private boolean voiceStarted;
    private boolean voiceReleased;
    private boolean voiceEndPending;
    private boolean voiceEndCancel;
    private boolean voiceWaveActive;
    private int voiceAudioFrames;
    private int voiceEndGeneration;
    private long voiceEndDeadline;
    private Handler voiceHandler;
    private Object voiceScene;
    private Method voiceStart;
    private Method voiceEnd;
    private Method[] voiceStateChecks;
    private Field voiceManager;
    private Field voiceInfer;
    private Field voiceUserCancel;
    private Field voiceUnit;
    private Class<?> voiceCallback;
    private VoiceIndicatorView voiceIndicatorView;
    private Runnable voiceIndicatorRevealTask;
    private Runnable voiceIndicatorDismissTask;
    private Bitmap voiceMicIcon;
    private boolean toolbarVisible;
    private boolean toolbarAttachPending;
    private FloatingToolbarView floatingToolbarView;
    private InputMethodService activeImeService;
    private boolean imeInputActive;
    private boolean imeLifecycleSeen;
    private Bitmap[] toolbarIcons;
    private Bitmap toolbarLogo;
    private Path macReturnGlyph;
    private boolean macReturnGlyphResolved;
    private ClipboardPanelView clipboardPanelView;
    private HandwritingPanel handwritingPanel;
    private HandwritingEngine handwritingEngine;
    private final List<String> recentSymbols = new ArrayList<>();
    private final List<String> recentEmoji = new ArrayList<>();
    private final FloatingPanelTabPolicy floatingPanelTabs = new FloatingPanelTabPolicy();
    private ScaledCandidateLayout candidateWrapper;
    private int cursorTopOnScreen;
    private int cursorBottomOnScreen;
    private volatile boolean candidateBarSuppressed;
    private View candidateFollowTarget;
    private View.OnLayoutChangeListener candidateFollowListener;
    private boolean typedSinceCommit;
    private KeyEvent toolbarPrefix;
    private boolean replayingToolbarPrefix;
    private final Set<Long> toolbarShortcutKeys = new HashSet<>();
    private int pendingShiftKey = KeyEvent.KEYCODE_UNKNOWN;
    private int pendingShiftDevice;
    private VoiceIndicatorView languageIndicator;
    private VoiceIndicatorView candidateNotice;
    private PendingNotice pendingNotice;
    private NativeNoticeImage nativeNoticeImage;
    private volatile Object nativeNoticeImageView;
    private final Set<Long> handledNoticeKeys = new HashSet<>();
    private Bitmap clipboardNoticeIcon;
    private Bitmap pictureNoticeIcon;
    private Bitmap fileNoticeIcon;
    private Bitmap codeNoticeIcon;
    private FloatingFileReceive fileReceive;
    private long lastClipboardNoticeId = Long.MIN_VALUE;
    private long lastFileNoticeId = Long.MIN_VALUE;
    private int lastSmsNoticeId;
    private int lastNoticeHash;
    private long lastNoticeTime;
    private Bitmap chineseLanguageIcon;
    private Bitmap englishLanguageIcon;
    private Class<?> statusButtonClass;
    private final KeyboardPolicy keyboardPolicy = new KeyboardPolicy();
    private Method floatingKeyboardActive;
    private Method changeFloatingKeyboard;
    private Field floatingKeyboardSingleton;
    private InputMethodService pendingFloatingRestore;
    private EditorInfo pendingFloatingEditor;
    private boolean restoringFloatingKeyboard;
    private boolean hostMainProcess;
    private ApplicationInfo moduleInfo;
    private Boolean embeddedSettings;

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        hostMainProcess = TARGET.equals(param.getProcessName());
        String loaded = "API 102 module 1.0.131 loaded: " + param.getProcessName()
                + "; apk=" + getModuleApplicationInfo().sourceDir;
        Log.i(TAG, loaded);
        log(Log.INFO, TAG, loaded);
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        Log.i(TAG, "Package ready: " + param.getPackageName()
                + "; first=" + param.isFirstPackage());
        if (!TARGET.equals(param.getPackageName()) || !param.isFirstPackage()) {
            return;
        }
        try {
            settingsPreferences = getRemotePreferences(ModuleSettings.GROUP);
            settingsPreferences.registerOnSharedPreferenceChangeListener(settingsListener);
            applyModuleSettings(settingsPreferences);
        } catch (RuntimeException e) {
            Log.w(TAG, "Module preferences unavailable", e);
        }
        if (hostMainProcess) {
            moduleInfo = getModuleApplicationInfo();
        }
        installKeyboardShowHook();
        try {
            installViewHook();
            installHooks(param.getClassLoader());
            Log.i(TAG, "Hardware candidate hooks installed; scale=0.65; styled=true; widthFix=true; look=desktop");
            log(Log.INFO, TAG, "Hardware candidate hooks installed; scale=0.65; styled=true; widthFix=true; look=desktop");
        } catch (Throwable e) {
            Log.e(TAG, "Unsupported WeType layout; expected version 4.0.2", e);
            log(Log.ERROR, TAG, "Unsupported WeType layout; expected version 4.0.2", e);
        }
    }

    private void applyModuleSettings(SharedPreferences prefs) {
        ModuleSettings previous = ModuleSettings.current();
        ModuleSettings.update(prefs);
        ModuleSettings current = ModuleSettings.current();
        if (!current.vMode()) {
            toolbarPrefix = null;
        }
        FloatingToolbarView toolbar = floatingToolbarView;
        if (toolbar != null) {
            toolbar.setAlwaysExpanded(current.expandedToolbar());
            if (!current.vMode() && toolbar.isNumberMenuActive()) {
                toolbar.dismissNumberMenu();
            }
        }
        if (previous.smoothCorners() != current.smoothCorners() || previous.macKeys() != current.macKeys()) {
            if (previous.macKeys() != current.macKeys()) {
                if (pendingNotice != null) {
                    pendingNotice.panel.refreshShortcutStyle();
                }
            }
            Dialog dialog = activeImeService == null ? null : activeImeService.getWindow();
            Window window = dialog == null ? null : dialog.getWindow();
            if (window != null) {
                invalidateViewTree(window.getDecorView());
            }
        }
        Log.i(TAG, "Module settings applied; expanded=" + current.expandedToolbar()
                + "; vMode=" + current.vMode() + "; smooth=" + current.smoothCorners()
                + "; macKeys=" + current.macKeys());
    }

    private static void invalidateViewTree(View view) {
        view.invalidate();
        view.invalidateOutline();
        if (view instanceof ViewGroup parent) {
            for (int i = 0; i < parent.getChildCount(); i++) {
                invalidateViewTree(parent.getChildAt(i));
            }
        }
    }

    private void installKeyboardShowHook() {
        try {
            Method show = InputMethodService.class.getMethod("showWindow", boolean.class);
            hook(show).setId("keyboard-before-window-show").intercept(chain -> {
                Object receiver = chain.getThisObject();
                if (Boolean.TRUE.equals(chain.getArg(0)) && receiver != null
                        && HLD_SERVICE.equals(receiver.getClass().getName())) {
                    InputMethodService service = (InputMethodService) receiver;
                    // Android prepares the input view before calling onStartInputView.
                    // Resolve against this service even if plugin hooks are still pending.
                    applyKeyboardDefault(service, service != activeImeService);
                    log(Log.INFO, TAG, "Keyboard policy before window show");
                }
                return chain.proceed();
            });
            deoptimize(show);
        } catch (Throwable e) {
            log(Log.WARN, TAG, "Early keyboard policy hook unavailable", e);
        }
    }

    private void installViewHook() throws ReflectiveOperationException {
        Method addView = ViewGroup.class.getDeclaredMethod("addView", View.class,
                int.class, ViewGroup.LayoutParams.class);
        hook(addView).setId("hardware-candidate-view").intercept(chain -> {
            int invocation = observedViews.getAndIncrement();
            if (invocation == 0) {
                Log.i(TAG, "Framework addView interceptor reached");
            }
            Object result = chain.proceed();
            ViewGroup parent = (ViewGroup) chain.getThisObject();
            View child = (View) chain.getArg(0);
            String childName = child.getClass().getName();
            String parentName = parent.getClass().getName();
            if (moduleInfo != null && WeTypeHomeEntry.isHomePager(childName, parentName)) {
                WeTypeHomeEntry.onBannerAdded(child, moduleInfo);
            }
            if (invocation < 24 || childName.startsWith(HARDWARE)) {
                Log.i(TAG, "View added: " + childName + "; parent=" + parentName);
            }
            if ((HARDWARE + "c").equals(childName)
                    && (HARDWARE + "f").equals(parentName)) {
                ClassLoader loader = child.getClass().getClassLoader();
                Log.i(TAG, "Runtime candidate attached; loader=" + System.identityHashCode(loader)
                        + "; known=" + hookedLoaders.contains(loader));
                try {
                    installHooks(loader);
                } catch (Throwable e) {
                    Log.e(TAG, "Unsupported runtime candidate layout", e);
                    return result;
                }
                child.post(() -> {
                    if (child.getParent() == parent) {
                        wrapCandidate((FrameLayout) parent, child);
                    }
                });
            }
            return result;
        });
        for (Method method : ViewGroup.class.getDeclaredMethods()) {
            if ("addView".equals(method.getName())) {
                deoptimize(method);
            }
        }
    }

    private void installHooks(ClassLoader loader) throws ReflectiveOperationException {
        if (hookedLoaders.contains(loader)) {
            return;
        }
        Class<?> container = Class.forName(HARDWARE + "f", false, loader);
        Class<?> candidate = Class.forName(HARDWARE + "c", false, loader);
        Class<?> dimensions = Class.forName(HARDWARE + "g", false, loader);
        Class<?> candidateData = Class.forName(TARGET + ".plugin.hld.candidate.d", false, loader);
        Class<?> units = Class.forName(TARGET + ".plugin.hld.utils.p1", false, loader);
        Constructor<?> constructor = container.getDeclaredConstructor(Context.class);
        Method position = candidate.getDeclaredMethod("W", int.class, int.class, int.class);
        Method width = dimensions.getDeclaredMethod("a");
        Method designPixels = units.getDeclaredMethod("g0", int.class);
        Method touchRegion = container.getDeclaredMethod("getTouchRegion");
        Method layout = View.class.getDeclaredMethod("setLayoutParams", ViewGroup.LayoutParams.class);
        Method visibility = View.class.getDeclaredMethod("setVisibility", int.class);
        Method background = View.class.getDeclaredMethod("setBackgroundDrawable", Drawable.class);
        Method outline = candidate.getDeclaredMethod("onDraw", Canvas.class);
        if (!hookedLoaders.add(loader)) {
            return;
        }
        widthFix = CandidateWidth.create(loader, candidateData);

        try {
            Class<?> estimator = Class.forName(TARGET + ".plugin.hld.candidate.F", false, loader);
            Method candidateWidth = estimator.getDeclaredMethod("a",
                    candidateData, float.class, int.class);
            hook(candidateWidth).setId("candidate-width").intercept(chain -> {
                float original = ((Number) chain.proceed()).floatValue();
                return widthFix.actualWidth(chain.getArg(0),
                        CandidateLook.scaledFontSize(
                                ((Number) chain.getArg(1)).floatValue()),
                        ((Number) chain.getArg(2)).intValue(), original);
            });
            deoptimize(candidateWidth);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.e(TAG, "Candidate width estimator hook failed", e);
        }

        hook(layout).setId("candidate-layout").intercept(chain -> {
            if (candidate.isInstance(chain.getThisObject())) {
                View view = (View) chain.getThisObject();
                if (view.getParent() instanceof ScaledCandidateLayout wrapper) {
                    CandidateStyle.applyIfChanged(view, designScale(view));
                    FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) chain.getArg(0);
                    wrapper.updatePosition(params);
                    return chain.proceed(new Object[]{ScaledCandidateLayout.innerParams(params)});
                }
            }
            return chain.proceed();
        });

        hook(visibility).setId("candidate-visibility").intercept(chain -> {
            if (observedVisibility.getAndIncrement() == 0) {
                Log.i(TAG, "Framework visibility interceptor reached");
            }
            Object self = chain.getThisObject();
            Class<?> statusButton = statusButtonClass;
            if (statusButton != null && statusButton.isInstance(self)
                    && ((Number) chain.getArg(0)).intValue() != View.GONE) {
                return null;
            }
            if (candidate.isInstance(self)) {
                View view = (View) self;
                if (container.isInstance(view.getParent())) {
                    wrapCandidate((FrameLayout) view.getParent(), view);
                }
            }
            Object result = chain.proceed();
            if (candidate.isInstance(self)) {
                View view = (View) self;
                if (view.getParent() instanceof ScaledCandidateLayout wrapper) {
                    wrapper.setVisibility(candidateBarSuppressed
                            ? View.INVISIBLE : (Integer) chain.getArg(0));
                }
            }
            return result;
        });

        hook(outline).setId("candidate-outline").intercept(chain -> null);

        hook(background).setId("candidate-background").intercept(chain -> {
            Object self = chain.getThisObject();
            if (candidate.isInstance(self)) {
                View view = (View) self;
                return chain.proceed(new Object[]{CandidateStyle.background(designScale(view),
                        view.getResources().getDisplayMetrics().density,
                        CandidateLook.resolveBackgroundColor(view.getContext()))});
            }
            if (self instanceof View view) {
                int id = view.getId();
                if ((id == GRID_ROOT_ID || id == GRID_CONTENT_ID) && isUnderHardware(view)) {
                    if (gridLogs.getAndIncrement() < 12) {
                        Log.i(TAG, "Grid background: id=" + Integer.toHexString(id)
                                + "; selected=" + view.isSelected());
                    }
                    return chain.proceed(new Object[]{
                            CandidateStyle.gridItemBackground(designScale(view))});
                }
            }
            return chain.proceed();
        });

        hook(position).setId("candidate-position").intercept(chain -> {
            View view = (View) chain.getThisObject();
            if (container.isInstance(view.getParent())) {
                wrapCandidate((FrameLayout) view.getParent(), view);
            }
            if (!(view.getParent() instanceof ScaledCandidateLayout)) {
                Log.i(TAG, "Candidate position reached; parent="
                        + (view.getParent() == null ? "null" : view.getParent().getClass().getName()));
                return chain.proceed();
            }
            // The host's position method receives the screen-space cursor bottom and top.
            updateCursorLine(view, (Integer) chain.getArg(1), (Integer) chain.getArg(0));
            CandidateStyle.applyIfChanged(view, designScale(view));
            Boolean previous = positioning.get();
            positioning.set(true);
            try {
                return chain.proceed();
            } finally {
                if (previous == null) {
                    positioning.remove();
                } else {
                    positioning.set(previous);
                }
            }
        });

        hook(width).setId("candidate-position-width").intercept(chain -> {
            int original = (Integer) chain.proceed();
            int widened = widthFix.widen(original);
            return Boolean.TRUE.equals(positioning.get()) ? CandidateScale.compact(widened) : widened;
        });

        hook(designPixels).setId("candidate-position-height").intercept(chain -> {
            int original = (Integer) chain.proceed();
            return Boolean.TRUE.equals(positioning.get()) ? CandidateScale.compact(original) : original;
        });

        hook(touchRegion).setId("candidate-touch-region").intercept(chain -> {
            FrameLayout root = (FrameLayout) chain.getThisObject();
            boolean wrapped = false;
            boolean hasToolbar = false;
            Region region = new Region();
            int[] location = new int[2];
            for (int i = 0; i < root.getChildCount(); i++) {
                View child = root.getChildAt(i);
                wrapped |= child instanceof ScaledCandidateLayout;
                if (child.getVisibility() == View.VISIBLE) {
                    child.getLocationInWindow(location);
                    Rect rect = new Rect(location[0], location[1],
                            location[0] + child.getMeasuredWidth(),
                            location[1] + child.getMeasuredHeight());
                    region.op(rect, Region.Op.UNION);
                }
            }
            FloatingToolbarView toolbar = floatingToolbarView;
            if (toolbar != null && toolbar.getVisibility() == View.VISIBLE
                    && toolbar.getParent() != null) {
                Rect rect = new Rect();
                fillToolbarWindowRect(toolbar, rect);
                region.op(rect, Region.Op.UNION);
                hasToolbar = true;
            }
            return (wrapped || hasToolbar) ? region : chain.proceed();
        });

        hook(constructor).setId("hardware-candidate-container").intercept(chain -> {
            Object result = chain.proceed();
            FrameLayout root = (FrameLayout) chain.getThisObject();
            boolean wrapped = false;
            for (int i = 0; i < root.getChildCount(); i++) {
                View child = root.getChildAt(i);
                if (candidate.isInstance(child)) {
                    wrapCandidate(root, child);
                    wrapped = true;
                    break;
                }
            }
            if (!wrapped) {
                Log.w(TAG, "No candidate child found; children=" + root.getChildCount());
            }
            return result;
        });

        deoptimize(position);
        deoptimize(outline);
        deoptimize(background);
        for (Method method : container.getDeclaredMethods()) {
            deoptimize(method);
        }
        for (Method method : candidate.getDeclaredMethods()) {
            deoptimize(method);
        }
        installLookHooks(loader);
        installExpandedCandidateLook(loader, candidateData);
        installPendingInputLook(loader);
        installVoiceHooks(loader);
        installStatusButtonHooks(loader);
    }

    private void installVoiceHooks(ClassLoader loader) {
        try {
            Class<?> service = Class.forName(TARGET + ".plugin.hld.WxHldService", false, loader);
            Class<?> manager = Class.forName(TARGET + ".plugin.hld.voice.k", false, loader);
            Class<?> scene = Class.forName("Rb.B5", false, loader);
            Class<?> endCause = Class.forName(TARGET + ".plugin.hld.voice.p0", false, loader);
            voiceCallback = Class.forName("wc.l", false, loader);
            Class<?> unitClass = Class.forName("lc.F", false, loader);
            voiceManager = manager.getDeclaredField("l");
            voiceScene = scene.getDeclaredField("i").get(null);
            voiceInfer = endCause.getDeclaredField("a");
            voiceInfer.setAccessible(true);
            voiceUserCancel = endCause.getDeclaredField("b");
            voiceUserCancel.setAccessible(true);
            voiceUnit = unitClass.getDeclaredField("a");
            voiceUnit.setAccessible(true);
            voiceStart = manager.getDeclaredMethod("c5", Context.class, scene, boolean.class,
                    boolean.class, long.class, voiceCallback);
            voiceEnd = manager.getDeclaredMethod("o2", boolean.class, boolean.class, scene,
                    boolean.class, boolean.class, endCause);
            Method k3 = manager.getDeclaredMethod("K3");
            Method o3 = manager.getDeclaredMethod("O3");
            Method s3 = manager.getDeclaredMethod("S3");
            Method g3 = manager.getDeclaredMethod("G3");
            voiceStateChecks = new Method[]{k3, o3, s3, g3};
            Method onKeyDown = service.getDeclaredMethod("onKeyDown", int.class, KeyEvent.class);
            Method onKeyUp = service.getDeclaredMethod("onKeyUp", int.class, KeyEvent.class);
            Method onFinishInputView = service.getDeclaredMethod("onFinishInputView", boolean.class);
            Method onWindowHidden = service.getDeclaredMethod("onWindowHidden");
            Method onWindowShown = service.getDeclaredMethod("onWindowShown");
            Method onStartInputView = service.getDeclaredMethod("onStartInputView",
                    EditorInfo.class, boolean.class);
            Method onComputeInsets = service.getDeclaredMethod("onComputeInsets",
                    InputMethodService.Insets.class);
            Method onStartInput;
            try {
                onStartInput = service.getDeclaredMethod("onStartInput",
                        EditorInfo.class, boolean.class);
            } catch (NoSuchMethodException e) {
                onStartInput = InputMethodService.class.getDeclaredMethod("onStartInput",
                        EditorInfo.class, boolean.class);
            }
            Class<?> hardwareManager = Class.forName(HARDWARE + "h", false, loader);
            Method hardwareSetState = hardwareManager.getDeclaredMethod("l", boolean.class);
            hook(hardwareSetState).setId("toolbar-hardware-state").intercept(chain -> {
                InputMethodService current = activeImeService;
                if (Boolean.TRUE.equals(chain.getArg(0)) && current != null && current.isInputViewShown()
                        && Boolean.TRUE.equals(readFloatingKeyboard())) {
                    try {
                        rememberFloatingKeyboard(current, true);
                    } catch (RuntimeException e) {
                        Log.w(TAG, "Soft keyboard shape could not be saved", e);
                    }
                }
                Object result = chain.proceed();
                try {
                    if (Boolean.FALSE.equals(chain.getArg(0))) {
                        voiceHandler().post(this::clearCandidateNotices);
                    }
                    InputMethodService svc = activeImeService;
                    if (svc != null) {
                        voiceHandler().postDelayed(() -> refreshImeInsets(svc), 40L);
                    }
                } catch (Throwable e) {
                    Log.w(TAG, "Floating toolbar hardware refresh skipped", e);
                }
                return result;
            });
            hook(onComputeInsets).setId("toolbar-compute-insets").intercept(chain -> {
                Object result = chain.proceed();
                try {
                    InputMethodService.Insets insets = (InputMethodService.Insets) chain.getArg(0);
                    InputMethodService svc = (InputMethodService) chain.getThisObject();
                    activeImeService = svc;
                    extendToolbarTouchRegion(insets);
                    syncToolbarWithInsets(svc, insets);
                } catch (Throwable e) {
                    Log.w(TAG, "Floating toolbar insets skipped", e);
                }
                return result;
            });
            deoptimize(hardwareSetState);
            installFloatingKeyboardMemory(loader, hardwareManager);
            installFloatingRestoreBeforeLayout(hardwareManager);

            hook(onKeyDown).setId("voice-ctrl-down").intercept(chain -> {
                try {
                    int keyCode = ((Number) chain.getArg(0)).intValue();
                    KeyEvent event = (KeyEvent) chain.getArg(1);
                    InputMethodService svc = (InputMethodService) chain.getThisObject();
                    if (replayingToolbarPrefix) {
                        return chain.proceed();
                    }
                    if (event != null && event.getRepeatCount() > 0
                            && toolbarShortcutKeys.contains(noticeKeyId(event, keyCode))) {
                        return true;
                    }
                    ClipboardPanelView panel = clipboardPanelView;
                    if (event != null && !replayingVoiceChord
                            && (handleLatchedVoiceKey(keyCode, event)
                            || handleVoiceShortcutDown(svc, keyCode, event))) {
                        return true;
                    }
                    if (handwritingPanel != null && keyCode == KeyEvent.KEYCODE_ESCAPE && event.hasNoModifiers()) {
                        handledNoticeKeys.add(noticeKeyId(event, keyCode));
                        if (event.getRepeatCount() == 0) {
                            clearOrExitHandwriting();
                        }
                        return true;
                    }
                    if (handleNoticeKey(svc, panel, keyCode, event)) {
                        return true;
                    }
                    // Consume Tab before either shortcut or host hardware dispatch.
                    // Modifier flags do not change Tab semantics inside the panel.
                    if (keyCode == KeyEvent.KEYCODE_TAB && handleFloatingPanelTabDown(panel, event)) {
                        return true;
                    }
                    if (handleLanguageKeyDown(svc, keyCode, event)) {
                        return true;
                    }
                    boolean panelOpen = panel != null;
                    if (panel != null && panel.handleKeyDown(keyCode, event)) {
                        return true;
                    }
                    if (!panelOpen && handwritingPanel == null && handleToolbarNumberMenu(svc, keyCode, event)) {
                        return true;
                    }
                    if (!isModifierKey(keyCode)) {
                        cancelHeldVoice();
                    }
                } catch (Throwable e) {
                    Log.w(TAG, "Voice shortcut key down skipped", e);
                }
                return chain.proceed();
            });

            hook(onKeyUp).setId("voice-ctrl-up").intercept(chain -> {
                try {
                    int keyCode = ((Number) chain.getArg(0)).intValue();
                    KeyEvent event = (KeyEvent) chain.getArg(1);
                    if (!replayingToolbarPrefix && event != null
                            && toolbarShortcutKeys.remove(noticeKeyId(event, keyCode))) {
                        return true;
                    }
                    if (event != null && !replayingVoiceChord
                            && handleVoiceShortcutUp((InputMethodService) chain.getThisObject(), keyCode, event)) {
                        return true;
                    }
                    if (handledNoticeKeys.remove(noticeKeyId(event, keyCode))) {
                        return true;
                    }
                    if (keyCode == KeyEvent.KEYCODE_TAB
                            && handleFloatingPanelTabUp(clipboardPanelView, event)) {
                        return true;
                    }
                    if (handleLanguageKeyUp((InputMethodService) chain.getThisObject(),
                            keyCode, event)) {
                        return true;
                    }
                } catch (Throwable e) {
                    Log.w(TAG, "Voice shortcut key up skipped", e);
                }
                return chain.proceed();
            });

            hook(onFinishInputView).setId("voice-input-finish").intercept(chain -> {
                try {
                    InputMethodService svc = (InputMethodService) chain.getThisObject();
                    activeImeService = svc;
                    imeLifecycleSeen = true;
                    imeInputActive = false;
                    typedSinceCommit = false;
                    pendingVoiceChord.clear();
                    heldVoiceKeys.clear();
                    handledNoticeKeys.clear();
                    toolbarShortcutKeys.clear();
                    toolbarPrefix = null;
                    resetLanguageFeedback();
                    cancelVoice("finish-input-view");
                    hideToolbar();
                } catch (Throwable e) {
                    Log.w(TAG, "Voice shortcut finish cleanup skipped", e);
                }
                return chain.proceed();
            });

            hook(onWindowHidden).setId("voice-window-hidden").intercept(chain -> {
                try {
                    imeLifecycleSeen = true;
                    imeInputActive = false;
                    typedSinceCommit = false;
                    keyboardPolicy.reset();
                    resetLanguageFeedback();
                    clearCandidateNotices();
                    cancelVoice("window-hidden");
                    hideToolbar();
                } catch (Throwable e) {
                    Log.w(TAG, "Voice shortcut hide cleanup skipped", e);
                }
                return chain.proceed();
            });

            hook(onWindowShown).setId("toolbar-window-shown").intercept(chain -> {
                Object result = chain.proceed();
                try {
                    InputMethodService svc = (InputMethodService) chain.getThisObject();
                    activeImeService = svc;
                    imeLifecycleSeen = true;
                    imeInputActive = true;
                    typedSinceCommit = false;
                    voiceHandler().postDelayed(() -> refreshImeInsets(svc), 40L);
                } catch (Throwable e) {
                    Log.w(TAG, "Floating toolbar show skipped", e);
                }
                return result;
            });

            hook(onStartInputView).setId("toolbar-start-input-view").intercept(chain -> {
                InputMethodService svc = (InputMethodService) chain.getThisObject();
                applyKeyboardDefault(svc, false);
                if (svc == pendingFloatingRestore) {
                    restorePendingFloatingKeyboard(svc);
                    clearPendingFloatingRestore();
                }
                Object result = chain.proceed();
                try {
                    activeImeService = svc;
                    imeLifecycleSeen = true;
                    imeInputActive = true;
                    typedSinceCommit = false;
                    voiceHandler().postDelayed(() -> refreshImeInsets(svc), 40L);
                } catch (Throwable e) {
                    Log.w(TAG, "Floating toolbar start show skipped", e);
                }
                return result;
            });

            hook(onStartInput).setId("keyboard-default").intercept(chain -> {
                InputMethodService svc = (InputMethodService) chain.getThisObject();
                boolean restarting = Boolean.TRUE.equals(chain.getArg(1));
                if (svc != activeImeService || !canShowCandidateNotice((EditorInfo) chain.getArg(0))) {
                    clearCandidateNotices();
                }
                if (embeddedSettings == null) {
                    embeddedSettings = EmbeddedSettings.isEmbedded(svc, getModuleApplicationInfo());
                }
                if (embeddedSettings) {
                    SharedPreferences local = EmbeddedSettings.preferences(svc);
                    if (settingsPreferences != local) {
                        if (settingsPreferences != null) {
                            settingsPreferences.unregisterOnSharedPreferenceChangeListener(settingsListener);
                        }
                        settingsPreferences = local;
                        local.registerOnSharedPreferenceChangeListener(settingsListener);
                    }
                    if (!ModuleSettings.read(local).equals(ModuleSettings.current())) {
                        applyModuleSettings(local);
                    }
                }
                boolean fresh = !restarting || svc != activeImeService;
                activeImeService = svc;
                if (fresh) {
                    pendingVoiceChord.clear();
                    heldVoiceKeys.clear();
                    handledNoticeKeys.clear();
                    toolbarShortcutKeys.clear();
                    toolbarPrefix = null;
                    cancelVoice("new-input");
                    hideHandwriting();
                    clearPendingFloatingRestore();
                    cursorTopOnScreen = 0;
                    cursorBottomOnScreen = 0;
                    resetLanguageFeedback();
                    ClipboardPanelView panel = clipboardPanelView;
                    if (panel != null && panel.kind() != ClipboardPanelView.Kind.CLIPBOARD) {
                        hideClipboardPanel();
                    } else if (panel != null) {
                        panel.setCursorLine(0, 0);
                    }
                }
                applyKeyboardDefault(svc, fresh);
                return chain.proceed();
            });

            deoptimize(onKeyDown);
            deoptimize(onKeyUp);
            deoptimize(onFinishInputView);
            deoptimize(onWindowHidden);
            deoptimize(onWindowShown);
            deoptimize(onStartInputView);
            deoptimize(onComputeInsets);
            deoptimize(onStartInput);
            imeLifecycleSeen = false;
            Log.i(TAG, "Voice shortcut hooks installed; key=CTRL_LEFT; scene=keyboard");
            installVoiceAudioHook(loader);
            installKeyboardConfigurationHook(service);
            installCandidateNoticeHooks(loader);
        } catch (Throwable e) {
            Log.e(TAG, "Voice shortcut hooks failed", e);
        }
    }

    private void installKeyboardConfigurationHook(Class<?> service) {
        try {
            Method changed = service.getDeclaredMethod("onConfigurationChanged", Configuration.class);
            hook(changed).setId("keyboard-configuration").intercept(chain -> {
                InputMethodService svc = (InputMethodService) chain.getThisObject();
                boolean wasActive = svc == activeImeService && imeInputActive;
                boolean wasConnected = keyboardPolicy.connected();
                Object result = chain.proceed();
                if (svc == activeImeService) {
                    applyKeyboardDefault(svc, false);
                    if (wasActive && wasConnected && !keyboardPolicy.connected()
                            && svc.getCurrentInputConnection() != null) {
                        requestShowSelf(svc);
                    }
                }
                return result;
            });
            deoptimize(changed);
        } catch (Throwable e) {
            Log.w(TAG, "Keyboard configuration hook unavailable", e);
        }
    }

    private static boolean hasPhysicalKeyboard(InputMethodService service) {
        int keyboard = service.getResources().getConfiguration().keyboard;
        // Match the host's Configuration-based check. Media keys and mice alone
        // do not make a full keyboard. Only enumerate devices if config is unknown.
        if (keyboard != Configuration.KEYBOARD_UNDEFINED) {
            return keyboard == Configuration.KEYBOARD_QWERTY;
        }
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice device = InputDevice.getDevice(id);
            if (device != null && !device.isVirtual()
                    && device.supportsSource(InputDevice.SOURCE_KEYBOARD)
                    && device.getKeyboardType() == InputDevice.KEYBOARD_TYPE_ALPHABETIC
                    && (Build.VERSION.SDK_INT < 27 || device.isEnabled())) {
                return true;
            }
        }
        return false;
    }

    private void applyKeyboardDefault(InputMethodService service, boolean fresh) {
        try {
            boolean connected = hasPhysicalKeyboard(service);
            boolean hardware = keyboardPolicy.update(connected, fresh);
            setKeyboardMode(service, hardware);
        } catch (Throwable e) {
            Log.w(TAG, "Keyboard default unavailable", e);
        }
    }

    private void setKeyboardMode(InputMethodService service, boolean hardware) {
        try {
            ClassLoader loader = service.getClass().getClassLoader();
            Class<?> manager = Class.forName(HARDWARE + "h", false, loader);
            Object instance = manager.getDeclaredField("a").get(null);
            if (Boolean.valueOf(hardware).equals(manager.getDeclaredMethod("j").invoke(instance))) {
                return;
            }
            manager.getDeclaredMethod("l", boolean.class).invoke(instance, hardware);
            Log.i(TAG, "Keyboard mode requested; hardware=" + hardware);
        } catch (Throwable e) {
            Log.w(TAG, "Keyboard mode switch skipped", e);
        }
    }

    private void installFloatingKeyboardMemory(ClassLoader loader, Class<?> hardwareClass) {
        try {
            Class<?> floatingClass = Class.forName(TARGET + ".plugin.hld.float.f", false, loader);
            Field floatingSingleton = floatingClass.getDeclaredField("a");
            Method read = floatingClass.getDeclaredMethod("V");
            Method change = floatingClass.getDeclaredMethod("j0", boolean.class, boolean.class, String.class);
            Method hardwareActive = hardwareClass.getDeclaredMethod("j");
            Field hardwareSingleton = hardwareClass.getDeclaredField("a");
            floatingKeyboardSingleton = floatingSingleton;
            floatingKeyboardActive = read;
            changeFloatingKeyboard = change;
            hook(change).setId("remember-we-type-soft-keyboard-shape").intercept(chain -> {
                Object result = chain.proceed();
                InputMethodService current = activeImeService;
                if (current != null && Boolean.TRUE.equals(chain.getArg(1))) {
                    try {
                        // The host temporarily dismisses a floating window when entering hardware mode.
                        if (Boolean.FALSE.equals(hardwareActive.invoke(hardwareSingleton.get(null)))) {
                            Boolean floating = (Boolean) read.invoke(chain.getThisObject());
                            if (floating != null && floating.equals(chain.getArg(0))) {
                                rememberFloatingKeyboard(current, floating);
                            }
                        }
                    } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                        Log.w(TAG, "Soft keyboard shape could not be remembered", e);
                    }
                }
                return result;
            });
            deoptimize(change);
            Log.i(TAG, "WeType soft keyboard shape hooks installed");
        } catch (Throwable e) {
            Log.w(TAG, "WeType soft keyboard shape hooks unavailable", e);
        }
    }

    private Boolean readFloatingKeyboard() {
        if (floatingKeyboardActive == null) {
            return null;
        }
        try {
            return (Boolean) floatingKeyboardActive.invoke(floatingKeyboardSingleton.get(null));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
        }
    }

    private void installFloatingRestoreBeforeLayout(Class<?> hardwareClass) {
        try {
            Method resetHardwareView = hardwareClass.getDeclaredMethod("k");
            hook(resetHardwareView).setId("restore-floating-before-soft-layout").intercept(chain -> {
                Object result = chain.proceed();
                // h.l(false) has left hardware mode here but has not rebuilt the soft layout yet.
                restorePendingFloatingKeyboard(activeImeService);
                return result;
            });
            deoptimize(resetHardwareView);
            Log.i(TAG, "WeType early floating keyboard restore hook installed");
        } catch (Throwable e) {
            Log.w(TAG, "WeType early floating keyboard restore unavailable", e);
        }
    }

    private void rememberFloatingKeyboard(InputMethodService service, boolean floating) {
        SharedPreferences prefs = service.getSharedPreferences(TOOLBAR_PREFS, Context.MODE_PRIVATE);
        if (!prefs.contains(KEY_LAST_SOFT_FLOATING) || prefs.getBoolean(KEY_LAST_SOFT_FLOATING, false) != floating) {
            prefs.edit().putBoolean(KEY_LAST_SOFT_FLOATING, floating).apply();
        }
    }

    private void clearPendingFloatingRestore() {
        pendingFloatingRestore = null;
        pendingFloatingEditor = null;
    }

    private void restorePendingFloatingKeyboard(InputMethodService service) {
        if (restoringFloatingKeyboard || service == null || service != pendingFloatingRestore
                || changeFloatingKeyboard == null) {
            return;
        }
        EditorInfo editor = pendingFloatingEditor;
        if (editor == null || service.getCurrentInputEditorInfo() != editor) {
            clearPendingFloatingRestore();
            return;
        }
        Boolean floating = readFloatingKeyboard();
        if (Boolean.TRUE.equals(floating)) {
            clearPendingFloatingRestore();
            return;
        }
        if (floating == null) {
            return;
        }
        restoringFloatingKeyboard = true;
        try {
            String packageName = editor.packageName == null ? "" : editor.packageName;
            changeFloatingKeyboard.invoke(floatingKeyboardSingleton.get(null), true, false, packageName);
            if (Boolean.TRUE.equals(readFloatingKeyboard())) {
                clearPendingFloatingRestore();
                Log.i(TAG, "Soft keyboard shape restored before display; floating=true");
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            Log.w(TAG, "Soft keyboard shape restore unavailable", e);
        } finally {
            restoringFloatingKeyboard = false;
        }
    }

    private void requestShowSelf(InputMethodService service) {
        if (service == null || Build.VERSION.SDK_INT < 28) {
            return;
        }
        try {
            service.requestShowSelf(0);
        } catch (Throwable e) {
            Log.w(TAG, "Soft keyboard show request skipped", e);
        }
    }

    private void installStatusButtonHooks(ClassLoader loader) {
        try {
            Class<?> statusButton = Class.forName(HARDWARE + "k", false, loader);
            Constructor<?> constructor = statusButton.getDeclaredConstructor(Context.class);
            statusButtonClass = statusButton;
            hook(constructor).setId("hide-wetype-status-button").intercept(chain -> {
                Object result = chain.proceed();
                try {
                    ((View) chain.getThisObject()).setVisibility(View.GONE);
                } catch (Throwable e) {
                    Log.w(TAG, "Status button hide skipped", e);
                }
                return result;
            });
            deoptimize(constructor);
            for (Method method : statusButton.getDeclaredMethods()) {
                deoptimize(method);
            }
            Log.i(TAG, "Cursor keyboard button hidden: " + statusButton.getName());
        } catch (Throwable e) {
            Log.w(TAG, "Cursor keyboard button hide skipped", e);
        }
    }

    private void installVoiceAudioHook(ClassLoader loader) {
        installAudioRecordHook();
        try {
            Class<?> pcmReader = Class.forName("l6.k", false, loader);
            Method read = pcmReader.getDeclaredMethod("z", byte[].class, int.class);
            hook(read).setId("voice-audio-level").intercept(chain -> {
                Object result = chain.proceed();
                try {
                    Object buffer = chain.getArg(0);
                    Object byteCount = chain.getArg(1);
                    if (buffer instanceof byte[] && byteCount instanceof Number) {
                        onVoicePcm((byte[]) buffer, 0, ((Number) byteCount).intValue());
                    }
                } catch (Throwable e) {
                    Log.w(TAG, "Voice audio level sample skipped", e);
                }
                return result;
            });
            deoptimize(read);
            Log.i(TAG, "Voice audio level hook installed; source=PcmReader");
        } catch (Throwable e) {
            Log.w(TAG, "Voice audio level hook unavailable", e);
        }
    }

    private boolean installAudioRecordHook() {
        try {
            Class<?> recorder = Class.forName("android.media.AudioRecord");
            Method read = recorder.getDeclaredMethod("read",
                    byte[].class, int.class, int.class, int.class);
            hook(read).setId("voice-audio-record").intercept(chain -> {
                Object result = chain.proceed();
                try {
                    Object buffer = chain.getArg(0);
                    Object offset = chain.getArg(1);
                    Object byteCount = chain.getArg(2);
                    if (result instanceof Number && buffer instanceof byte[]
                            && offset instanceof Number && byteCount instanceof Number) {
                        int bytes = ((Number) result).intValue();
                        int size = Math.min(bytes, ((Number) byteCount).intValue());
                        if (bytes > 0) {
                            onVoicePcm((byte[]) buffer, ((Number) offset).intValue(), size);
                        }
                    }
                } catch (Throwable e) {
                    Log.w(TAG, "Voice audio level sample skipped", e);
                }
                return result;
            });
            deoptimize(read);
            Log.i(TAG, "Voice audio level hook installed; source=AudioRecord");
            return true;
        } catch (Throwable e) {
            Log.w(TAG, "AudioRecord level hook unavailable", e);
            return false;
        }
    }

    private void onVoicePcm(byte[] buffer, int offset, int byteCount) {
        float rms = VoiceActivityDetector.rmsFromPcm16(buffer, offset, byteCount);
        boolean changed = false;
        boolean active;
        boolean first = false;
        synchronized (voiceLock) {
            if (!voiceArmed && !voiceStarted) {
                return;
            }
            if (voiceAudioFrames == 0) {
                first = true;
            }
            if (voiceAudioFrames < Integer.MAX_VALUE) {
                voiceAudioFrames++;
            }
            active = voiceActivity.onLevel(rms, android.os.SystemClock.uptimeMillis());
            if (active != voiceWaveActive) {
                voiceWaveActive = active;
                changed = true;
            }
        }
        if (first) {
            Log.i(TAG, "Voice audio level sampling started");
        }
        if (!changed) {
            return;
        }
        final boolean state = active;
        voiceHandler().post(() -> {
            VoiceIndicatorView indicator = voiceIndicatorView;
            if (indicator != null) {
                indicator.setWaveActive(state);
            }
            Log.i(TAG, "Voice capsule waveform: active=" + state);
        });
    }

    private boolean isVoiceBusy() {
        if (voiceStateChecks == null) {
            return false;
        }
        try {
            Object manager = voiceManager.get(null);
            for (Method check : voiceStateChecks) {
                if (Boolean.TRUE.equals(check.invoke(manager))) {
                    return true;
                }
            }
            return false;
        } catch (Throwable e) {
            Log.w(TAG, "Voice shortcut state check skipped", e);
            return true;
        }
    }

    private Object createVoiceCallback(int generation) {
        ClassLoader loader = voiceCallback.getClassLoader();
        return Proxy.newProxyInstance(loader, new Class<?>[]{voiceCallback},
                (proxy, method, args) -> {
                    if (!"invoke".equals(method.getName())) {
                        return voiceUnit.get(null);
                    }
                    boolean ok = args != null && args.length > 0
                            && Boolean.TRUE.equals(args[0]);
                    boolean stale;
                    boolean finish = false;
                    synchronized (voiceLock) {
                        stale = generation != voiceGeneration;
                        if (!stale) {
                            voiceStarted = ok;
                            if (!ok) {
                                voiceArmed = false;
                                voiceLatched = false;
                                voiceReleased = false;
                            } else if (voiceReleased) {
                                voiceGeneration++;
                                voiceArmed = false;
                                voiceLatched = false;
                                voiceStarted = false;
                                voiceReleased = false;
                                finish = true;
                            }
                        }
                    }
                    if (stale) {
                        Log.i(TAG, "Voice shortcut start result: started=" + ok
                                + "; stale=true");
                        boolean pending;
                        synchronized (voiceLock) {
                            pending = voiceEndPending;
                        }
                        if (ok && !pending && !isVoiceEngaged() && isVoiceBusy()) {
                            requestVoiceEnd(true);
                        }
                    } else {
                        Log.i(TAG, "Voice shortcut start result: started=" + ok
                                + "; released=" + finish);
                        if (!ok) {
                            hideVoiceIndicator();
                        }
                        if (finish) {
                            requestVoiceEnd(false);
                        }
                    }
                    return voiceUnit.get(null);
                });
    }

    private boolean handleVoiceShortcutDown(InputMethodService service, int key, KeyEvent event)
            throws Throwable {
        long id = noticeKeyId(event, key);
        if (event.getRepeatCount() > 0) {
            return handledNoticeKeys.contains(id) || pendingVoiceChord.stream()
                    .anyMatch(down -> noticeKeyId(down, down.getKeyCode()) == id);
        }
        if (!pendingVoiceChord.isEmpty()
                && pendingVoiceChord.get(0).getDeviceId() != event.getDeviceId()) {
            replayVoiceChord(service);
        }
        ModuleSettings settings = ModuleSettings.current();
        VoiceShortcut hold = settings.activeHold();
        VoiceShortcut tap = settings.activeTap();
        List<Integer> keys = new ArrayList<>(pendingVoiceChord.size() + 1);
        for (KeyEvent down : pendingVoiceChord) {
            keys.add(down.getKeyCode());
        }
        keys.add(key);
        boolean holdMatch = hold != null && hold.startsWith(keys);
        boolean tapMatch = tap != null && tap.startsWith(keys);
        if (!holdMatch && !tapMatch) {
            replayVoiceChord(service);
            return false;
        }
        // Match configured physical keys exactly. A modifier held outside this chord
        // keeps system and application shortcuts available.
        int modifiers = event.getMetaState() & (KeyEvent.META_CTRL_ON | KeyEvent.META_SHIFT_ON
                | KeyEvent.META_ALT_ON | KeyEvent.META_META_ON | KeyEvent.META_SYM_ON);
        for (int code : keys) {
            modifiers &= ~VoiceShortcut.modifierFlag(code);
        }
        if (modifiers != 0) {
            replayVoiceChord(service);
            return false;
        }
        VoiceShortcut binding = holdMatch && hold.keys().size() == keys.size() ? hold
                : tapMatch && tap.keys().size() == keys.size() ? tap : null;
        if (binding == null) {
            pendingVoiceChord.add(new KeyEvent(event));
            return true;
        }
        boolean latched = binding == tap;
        if (!startVoiceInput(service, latched)) {
            replayVoiceChord(service);
            return false;
        }
        if (!latched) {
            heldVoiceKeys.clear();
        }
        pendingVoiceChord.add(event);
        for (KeyEvent down : pendingVoiceChord) {
            long downId = noticeKeyId(down, down.getKeyCode());
            handledNoticeKeys.add(downId);
            if (!latched) {
                heldVoiceKeys.add(downId);
            }
        }
        pendingVoiceChord.clear();
        return true;
    }

    private boolean handleVoiceShortcutUp(InputMethodService service, int key, KeyEvent event) {
        long id = noticeKeyId(event, key);
        if (heldVoiceKeys.remove(id)) {
            finishVoiceInput(false);
        }
        if (pendingVoiceChord.stream().anyMatch(down -> noticeKeyId(down, down.getKeyCode()) == id)) {
            replayVoiceChord(service);
        }
        return handledNoticeKeys.remove(id);
    }

    private void replayVoiceChord(InputMethodService service) {
        if (pendingVoiceChord.isEmpty()) {
            return;
        }
        replayingVoiceChord = true;
        try {
            for (KeyEvent down : pendingVoiceChord) {
                if (!service.onKeyDown(down.getKeyCode(), down)) {
                    InputConnection connection = service.getCurrentInputConnection();
                    if (connection != null) {
                        connection.sendKeyEvent(down);
                    }
                }
            }
        } finally {
            pendingVoiceChord.clear();
            replayingVoiceChord = false;
        }
    }

    private void cancelHeldVoice() {
        synchronized (voiceLock) {
            if (voiceLatched) {
                return;
            }
        }
        cancelVoice("other-key");
    }

    private boolean startVoiceInput(InputMethodService service, boolean latched) throws Throwable {
        if (service == null || voiceManager == null) {
            return false;
        }
        synchronized (voiceLock) {
            if (voiceArmed || voiceEndPending) {
                return false;
            }
        }
        EditorInfo editor = service.getCurrentInputEditorInfo();
        InputConnection connection = service.getCurrentInputConnection();
        if (editor == null || connection == null || editor.inputType == InputType.TYPE_NULL) {
            return false;
        }
        Object manager = voiceManager.get(null);
        if (manager == null) {
            return false;
        }
        if (isVoiceBusy()) {
            Log.i(TAG, "Voice shortcut skipped: voice already active");
            return false;
        }
        Callable<Boolean> compositionCleared = cancelPendingComposition(service);
        int generation;
        synchronized (voiceLock) {
            generation = ++voiceGeneration;
            voiceArmed = true;
            voiceLatched = latched;
            voiceStarted = false;
            voiceReleased = false;
            voiceEndPending = false;
            voiceActivity.reset();
            voiceWaveActive = false;
            voiceAudioFrames = 0;
        }
        if (compositionCleared == null) {
            beginVoiceInput(service, manager, latched, generation);
        } else {
            waitForVoiceComposition(service, editor, manager, latched, generation, compositionCleared,
                    android.os.SystemClock.uptimeMillis() + VOICE_COMPOSITION_TIMEOUT_MS);
        }
        return true;
    }

    private void waitForVoiceComposition(InputMethodService service, EditorInfo editor, Object manager,
            boolean latched, int generation, Callable<Boolean> compositionCleared, long deadline) {
        synchronized (voiceLock) {
            if (generation != voiceGeneration) {
                return;
            }
            if (voiceReleased || service.getCurrentInputEditorInfo() != editor) {
                resetVoiceStart(generation);
                return;
            }
        }
        try {
            if (compositionCleared.call()) {
                beginVoiceInput(service, manager, latched, generation);
                return;
            }
            if (android.os.SystemClock.uptimeMillis() < deadline) {
                voiceHandler().postDelayed(() -> waitForVoiceComposition(service, editor, manager,
                        latched, generation, compositionCleared, deadline), VOICE_FINISH_POLL_MS);
                return;
            }
            resetVoiceStart(generation);
            Toast.makeText(service, "未能清除拼音，请重试", Toast.LENGTH_SHORT).show();
        } catch (Throwable e) {
            resetVoiceStart(generation);
            Log.w(TAG, "Voice start after composition reset skipped", e);
        }
    }

    private void beginVoiceInput(InputMethodService service, Object manager, boolean latched,
            int generation) throws Throwable {
        boolean hardware = isHardwareMode();
        if (!hardware) {
            activateHardwareMode();
            hardware = isHardwareMode();
            if (hardware && Build.VERSION.SDK_INT >= 28) {
                try {
                    service.requestShowSelf(0);
                } catch (Throwable e) {
                    Log.w(TAG, "Voice shortcut hardware view refresh skipped", e);
                }
            }
        }
        showVoiceIndicator(service);
        Log.i(TAG, "Voice input requested; toolbar=" + latched + "; hardware=" + hardware);
        try {
            voiceStart.invoke(manager, service, voiceScene, false, false, 0L,
                    createVoiceCallback(generation));
        } catch (Throwable e) {
            resetVoiceStart(generation);
            throw e;
        }
    }

    private void resetVoiceStart(int generation) {
        synchronized (voiceLock) {
            if (generation != voiceGeneration || !voiceArmed) {
                return;
            }
            voiceArmed = false;
            voiceLatched = false;
            voiceStarted = false;
            voiceReleased = false;
        }
        hideVoiceIndicator();
    }

    private boolean isModifierKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_CTRL_LEFT || keyCode == KeyEvent.KEYCODE_CTRL_RIGHT
                || keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT
                || keyCode == KeyEvent.KEYCODE_ALT_LEFT || keyCode == KeyEvent.KEYCODE_ALT_RIGHT
                || keyCode == KeyEvent.KEYCODE_META_LEFT || keyCode == KeyEvent.KEYCODE_META_RIGHT;
    }

    private boolean isVoiceEngaged() {
        synchronized (voiceLock) {
            return voiceArmed || voiceStarted;
        }
    }

    private boolean isHardwareMode() {
        try {
            ClassLoader loader = voiceManager.get(null).getClass().getClassLoader();
            Class<?> hardware = Class.forName(HARDWARE + "h", false, loader);
            Object manager = hardware.getDeclaredField("a").get(null);
            return Boolean.TRUE.equals(hardware.getDeclaredMethod("j").invoke(manager));
        } catch (Throwable e) {
            return false;
        }
    }

    private void activateHardwareMode() {
        try {
            ClassLoader loader = voiceManager.get(null).getClass().getClassLoader();
            Class<?> hardware = Class.forName(HARDWARE + "h", false, loader);
            Object manager = hardware.getDeclaredField("a").get(null);
            hardware.getDeclaredMethod("l", boolean.class).invoke(manager, true);
            Log.i(TAG, "Voice shortcut hardware mode activated");
        } catch (Throwable e) {
            Log.w(TAG, "Voice shortcut hardware mode activation skipped", e);
        }
    }

    private boolean handleLatchedVoiceKey(int keyCode, KeyEvent event) {
        long keyId = noticeKeyId(event, keyCode);
        if (event != null && event.getRepeatCount() > 0 && handledNoticeKeys.contains(keyId)) {
            return true;
        }
        if (!finishVoiceInput(true)) {
            return false;
        }
        handledNoticeKeys.add(keyId);
        return true;
    }

    private boolean finishVoiceInput(boolean latched) {
        boolean finish = false;
        synchronized (voiceLock) {
            if (!voiceArmed || voiceLatched != latched || voiceReleased) {
                return false;
            }
            voiceReleased = true;
            if (voiceStarted) {
                voiceGeneration++;
                voiceArmed = false;
                voiceLatched = false;
                voiceStarted = false;
                voiceReleased = false;
                finish = true;
            }
        }
        hideVoiceIndicatorDelayed();
        if (finish) {
            requestVoiceEnd(false);
        }
        return true;
    }

    private void cancelVoice(String reason) {
        boolean engaged;
        synchronized (voiceLock) {
            engaged = voiceArmed || voiceStarted;
            if (engaged) {
                voiceGeneration++;
                voiceArmed = false;
                voiceLatched = false;
                voiceStarted = false;
                voiceReleased = false;
            }
        }
        if (!engaged) {
            return;
        }
        hideVoiceIndicator();
        Log.i(TAG, "Voice shortcut cancel: " + reason);
        requestVoiceEnd(true);
    }

    private void requestVoiceEnd(boolean cancel) {
        int generation;
        synchronized (voiceLock) {
            generation = voiceGeneration;
            voiceEndPending = true;
            voiceEndCancel = cancel;
            voiceEndGeneration = generation;
            voiceEndDeadline = android.os.SystemClock.uptimeMillis()
                    + VOICE_FINISH_TIMEOUT_MS;
        }
        voiceHandler().post(() -> checkVoiceEnd(generation));
    }

    private void checkVoiceEnd(int generation) {
        boolean cancel;
        long deadline;
        synchronized (voiceLock) {
            if (!voiceEndPending || voiceEndGeneration != generation) {
                return;
            }
            cancel = voiceEndCancel;
            deadline = voiceEndDeadline;
        }
        Object manager;
        try {
            manager = voiceManager == null ? null : voiceManager.get(null);
        } catch (Throwable e) {
            Log.w(TAG, "Voice shortcut end state unavailable", e);
            manager = null;
        }
        if (manager == null) {
            clearVoiceEnd(generation);
            return;
        }
        boolean input;
        boolean recognizing;
        boolean polishing;
        boolean animating;
        try {
            input = Boolean.TRUE.equals(voiceStateChecks[0].invoke(manager));
            recognizing = Boolean.TRUE.equals(voiceStateChecks[1].invoke(manager));
            polishing = Boolean.TRUE.equals(voiceStateChecks[2].invoke(manager));
            animating = Boolean.TRUE.equals(voiceStateChecks[3].invoke(manager));
        } catch (Throwable e) {
            Log.w(TAG, "Voice shortcut end state check skipped", e);
            clearVoiceEnd(generation);
            return;
        }
        if (input || (cancel && (recognizing || polishing))) {
            if (clearVoiceEnd(generation)) {
                try {
                    endVoice(manager, cancel);
                } catch (Throwable e) {
                    Log.w(TAG, "Voice shortcut end skipped", e);
                }
            }
            return;
        }
        if (recognizing || polishing) {
            if (clearVoiceEnd(generation)) {
                Log.i(TAG, "Voice shortcut finish skipped: already recognizing");
            }
            return;
        }
        if (android.os.SystemClock.uptimeMillis() >= deadline) {
            if (clearVoiceEnd(generation)) {
                Log.i(TAG, "Voice shortcut finish wait ended; animating=" + animating
                        + "; cancel=" + cancel);
                if (animating) {
                    try {
                        endVoice(manager, true);
                    } catch (Throwable e) {
                        Log.w(TAG, "Voice shortcut timeout end skipped", e);
                    }
                }
            }
            return;
        }
        voiceHandler().postDelayed(() -> checkVoiceEnd(generation), VOICE_FINISH_POLL_MS);
    }

    private boolean clearVoiceEnd(int generation) {
        synchronized (voiceLock) {
            if (!voiceEndPending || voiceEndGeneration != generation) {
                return false;
            }
            voiceEndPending = false;
            return true;
        }
    }

    private Handler voiceHandler() {
        if (voiceHandler == null) {
            voiceHandler = new Handler(Looper.getMainLooper());
        }
        return voiceHandler;
    }

    private void showVoiceIndicator(InputMethodService service) {
        if (service == null) {
            return;
        }
        cancelVoiceIndicatorDismiss();
        cancelVoiceIndicatorReveal();
        Runnable task = () -> {
            voiceIndicatorRevealTask = null;
            attachVoiceIndicator(service);
        };
        voiceIndicatorRevealTask = task;
        voiceHandler().postDelayed(task, VOICE_INDICATOR_REVEAL_DELAY_MS);
    }

    private void hideVoiceIndicator() {
        cancelVoiceIndicatorReveal();
        cancelVoiceIndicatorDismiss();
        voiceHandler().post(this::animateVoiceIndicatorOut);
    }

    private void hideVoiceIndicatorDelayed() {
        cancelVoiceIndicatorReveal();
        cancelVoiceIndicatorDismiss();
        Runnable task = () -> {
            voiceIndicatorDismissTask = null;
            animateVoiceIndicatorOut();
        };
        voiceIndicatorDismissTask = task;
        voiceHandler().postDelayed(task, VOICE_INDICATOR_DISMISS_DELAY_MS);
    }

    private void cancelVoiceIndicatorReveal() {
        if (voiceIndicatorRevealTask != null) {
            voiceHandler().removeCallbacks(voiceIndicatorRevealTask);
            voiceIndicatorRevealTask = null;
        }
    }

    private void cancelVoiceIndicatorDismiss() {
        if (voiceIndicatorDismissTask != null) {
            voiceHandler().removeCallbacks(voiceIndicatorDismissTask);
            voiceIndicatorDismissTask = null;
        }
    }

    private void attachVoiceIndicator(InputMethodService service) {
        if (service == null) {
            return;
        }
        boolean wave;
        boolean tapToStop;
        synchronized (voiceLock) {
            wave = voiceWaveActive;
            tapToStop = voiceLatched;
        }
        if (voiceIndicatorView != null) {
            if (voiceIndicatorView.getParent() != null) {
                configureVoiceIndicatorTouch(voiceIndicatorView, tapToStop);
                voiceIndicatorView.reveal();
                voiceIndicatorView.setWaveActive(wave);
                refreshImeInsets(service);
                return;
            }
            voiceIndicatorView = null;
        }
        Dialog dialog = service.getWindow();
        Window window = dialog == null ? null : dialog.getWindow();
        View decor = window == null ? null : window.getDecorView();
        if (!(decor instanceof FrameLayout)) {
            Log.w(TAG, "Voice indicator host unavailable");
            return;
        }
        float density = service.getResources().getDisplayMetrics().density;
        int barWidth = ScaledCandidateLayout.singleRowWidth();
        int barHeight = ScaledCandidateLayout.singleRowHeight();
        int capsuleHeight = barHeight > 0
                ? barHeight
                : Math.round(VoiceCapsuleMotion.FALLBACK_HEIGHT_DP * density);
        int capsuleWidth = VoiceCapsuleMotion.widthForHeight(capsuleHeight);
        FrameLayout.LayoutParams params = capsuleLayout(density, capsuleWidth, capsuleHeight);
        VoiceIndicatorView indicator = new VoiceIndicatorView(
                service, loadVoiceMicIcon(service), capsuleWidth, capsuleHeight);
        configureVoiceIndicatorTouch(indicator, tapToStop);
        try {
            ((FrameLayout) decor).addView(indicator, params);
            voiceIndicatorView = indicator;
            positionCandidateNotice();
            indicator.reveal();
            indicator.setWaveActive(wave);
            refreshImeInsets(service);
            Log.i(TAG, "Voice capsule shown; size=" + capsuleWidth + "x" + capsuleHeight
                    + "px; bar=" + barWidth + "x" + barHeight
                    + "; bottom=" + VOICE_CAPSULE_BOTTOM_DP + "dp");
        } catch (Throwable e) {
            Log.w(TAG, "Voice indicator show skipped", e);
        }
    }

    private void configureVoiceIndicatorTouch(VoiceIndicatorView indicator, boolean tapToStop) {
        indicator.setOnClickListener(tapToStop ? view -> finishVoiceInput(true) : null);
        indicator.setClickable(tapToStop);
        indicator.setContentDescription(tapToStop ? "结束语音输入" : null);
        indicator.setImportantForAccessibility(tapToStop
                ? View.IMPORTANT_FOR_ACCESSIBILITY_YES : View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private static FrameLayout.LayoutParams capsuleLayout(float density, int width, int height) {
        float padding = height * VoiceCapsuleMotion.SHADOW_PADDING_FACTOR;
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                Math.round(width + 2f * padding), Math.round(height + 2f * padding),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        params.bottomMargin = Math.round(VOICE_CAPSULE_BOTTOM_DP * density - padding);
        return params;
    }

    private void animateVoiceIndicatorOut() {
        VoiceIndicatorView indicator = voiceIndicatorView;
        if (indicator == null) {
            return;
        }
        if (indicator.getParent() == null) {
            voiceIndicatorView = null;
            positionCandidateNotice();
            return;
        }
        indicator.dismiss(() -> {
            if (voiceIndicatorView != indicator) {
                return;
            }
            voiceIndicatorView = null;
            ViewParent parent = indicator.getParent();
            if (parent instanceof ViewGroup) {
                try {
                    ((ViewGroup) parent).removeView(indicator);
                } catch (Throwable e) {
                    Log.w(TAG, "Voice indicator hide skipped", e);
                }
            }
            positionCandidateNotice();
            refreshImeInsets(activeImeService);
            Log.i(TAG, "Voice capsule hidden");
        });
    }

    private Bitmap loadVoiceMicIcon(Context host) {
        if (voiceMicIcon != null) {
            return voiceMicIcon;
        }
        try (ZipFile zip = openModuleApk(host)) {
            ZipEntry entry = zip.getEntry("assets/ic_voice_mic.png");
            if (entry == null) {
                Log.w(TAG, "Voice indicator icon missing");
                return null;
            }
            try (InputStream in = zip.getInputStream(entry)) {
                voiceMicIcon = BitmapFactory.decodeStream(in);
            }
        } catch (Throwable e) {
            Log.w(TAG, "Voice indicator icon unavailable", e);
        }
        return voiceMicIcon;
    }

    private void syncToolbarWithInsets(InputMethodService service,
            InputMethodService.Insets insets) {
        if (service == null || insets == null) {
            return;
        }
        Dialog dialog = service.getWindow();
        Window window = dialog == null ? null : dialog.getWindow();
        View decor = window == null ? null : window.getDecorView();
        if (decor == null || decor.getVisibility() != View.VISIBLE) {
            hideToolbar();
            return;
        }
        int decorHeight = decor.getHeight();
        if (decorHeight <= 0) {
            return;
        }
        boolean collapsed = insets.contentTopInsets >= decorHeight - 1;
        if (collapsed && !imeLifecycleSeen) {
            // Hooks can attach after the IME window is already shown, so a fresh collapsed
            // insets pass on a visible window marks the input session as active.
            imeInputActive = true;
        }
        if (collapsed && imeInputActive) {
            showToolbar(service);
        } else {
            hideToolbar();
        }
    }

    private void refreshImeInsets(InputMethodService service) {
        if (service == null) {
            return;
        }
        Dialog dialog = service.getWindow();
        Window window = dialog == null ? null : dialog.getWindow();
        View decor = window == null ? null : window.getDecorView();
        if (decor == null) {
            return;
        }
        decor.requestLayout();
        decor.invalidate();
    }

    private void showToolbar(InputMethodService service) {
        if (service == null) {
            return;
        }
        boolean post = !toolbarVisible || (floatingToolbarView == null && !toolbarAttachPending);
        toolbarVisible = true;
        if (!post) {
            return;
        }
        toolbarAttachPending = true;
        voiceHandler().post(() -> {
            toolbarAttachPending = false;
            if (toolbarVisible) {
                attachToolbar(service);
            }
        });
    }

    private void hideToolbar() {
        toolbarPrefix = null;
        toolbarVisible = false;
        toolbarAttachPending = false;
        voiceHandler().post(() -> {
            hideClipboardPanel();
            hideHandwriting();
            detachToolbar();
        });
    }

    private void attachToolbar(InputMethodService service) {
        if (service == null) {
            return;
        }
        Dialog dialog = service.getWindow();
        Window window = dialog == null ? null : dialog.getWindow();
        View decor = window == null ? null : window.getDecorView();
        if (!(decor instanceof FrameLayout)) {
            Log.w(TAG, "Floating toolbar host unavailable");
            return;
        }
        if (floatingToolbarView != null) {
            refreshLanguageIcon(service, floatingToolbarView);
            floatingToolbarView.setVisibility(View.VISIBLE);
            return;
        }
        Bitmap[] icons = loadToolbarIcons(service);
        if (icons == null) {
            Log.w(TAG, "Floating toolbar icons unavailable");
            return;
        }
        SharedPreferences prefs = service.getSharedPreferences(TOOLBAR_PREFS, Context.MODE_PRIVATE);
        int savedEdge = prefs.getInt(KEY_TOOLBAR_EDGE, FloatingToolbarView.DEFAULT_EDGE);
        float savedOffset = prefs.getFloat(KEY_TOOLBAR_OFFSET, FloatingToolbarView.DEFAULT_OFFSET);
        int boundsWidth = decor.getWidth() > 0
                ? decor.getWidth()
                : service.getResources().getDisplayMetrics().widthPixels;
        int boundsHeight = decor.getHeight() > 0
                ? decor.getHeight()
                : service.getResources().getDisplayMetrics().heightPixels;
        float density = service.getResources().getDisplayMetrics().density;
        int width = FloatingToolbarView.collapsedSizePx(density);
        int height = FloatingToolbarView.collapsedSizePx(density);
        FloatingToolbarView.Listener listener = new FloatingToolbarView.Listener() {
            @Override
            public void onSnapStateChanged(int edge, float offset) {
                saveToolbarState(service, edge, offset);
                if (handwritingPanel != null && floatingToolbarView != null) {
                    floatingToolbarView.avoidHandwritingCandidate(handwritingPanel.candidateDockBounds(), false);
                }
                long settleDelay = FloatingToolbarView.SNAP_DURATION_MS + 40L;
                voiceHandler().postDelayed(WeTypeModule.this::refreshToolbarTouchRegion,
                        settleDelay);
                voiceHandler().postDelayed(WeTypeModule.this::refreshToolbarTouchRegion,
                        settleDelay + 120L);
            }

            @Override
            public void onSnapAnimationFrame() {
                refreshToolbarTouchRegion();
            }

            @Override
            public void onWindowLayout(float x, float y, int w, int h) {
                layoutToolbarInDecor(x, y, w, h);
                refreshToolbarTouchRegion();
            }

            @Override
            public void onConfigurationChanged() {
                refreshToolbarBounds(service);
                refreshToolbarTouchRegion();
            }

            @Override
            public void onIconClick(int index) {
                Log.i(TAG, "Floating toolbar icon click; index=" + index);
                triggerToolbarItem(service, floatingToolbarView, index);
            }
        };
        FloatingToolbarView toolbar = new FloatingToolbarView(
                service, icons, loadToolbarLogo(service), boundsWidth, boundsHeight, listener);
        refreshLanguageIcon(service, toolbar);
        toolbar.restoreState(savedEdge, savedOffset);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                width, height, Gravity.TOP | Gravity.START);
        try {
            ((FrameLayout) decor).addView(toolbar, params);
            floatingToolbarView = toolbar;
            toolbar.placeAtSavedPosition();
            toolbar.setAlwaysExpanded(ModuleSettings.current().expandedToolbar());
            if (toolbarPrefix != null) {
                toolbar.expandWithNumberMenu();
            }
            toolbar.post(() -> {
                refreshToolbarBounds(service);
                refreshToolbarTouchRegion();
            });
            Log.i(TAG, "Floating toolbar shown; size=" + width + "x" + height
                    + "px; collapsed=true; edge=" + savedEdge + "; offset=" + savedOffset);
        } catch (Throwable e) {
            Log.w(TAG, "Floating toolbar show skipped", e);
            ViewParent parent = toolbar.getParent();
            if (parent instanceof ViewGroup) {
                try {
                    ((ViewGroup) parent).removeView(toolbar);
                } catch (Throwable ignored) {
                }
            }
            floatingToolbarView = null;
        }
    }

    private void layoutToolbarInDecor(float x, float y, int width, int height) {
        FloatingToolbarView toolbar = floatingToolbarView;
        if (toolbar == null) {
            return;
        }
        ViewGroup.LayoutParams lp = toolbar.getLayoutParams();
        boolean resized = false;
        if (lp != null && (lp.width != width || lp.height != height)) {
            lp.width = width;
            lp.height = height;
            resized = true;
        }
        toolbar.setX(x);
        toolbar.setY(y);
        if (resized) {
            toolbar.requestLayout();
        }
    }

    private void extendToolbarTouchRegion(InputMethodService.Insets insets) {
        if (insets == null
                || insets.touchableInsets != InputMethodService.Insets.TOUCHABLE_INSETS_REGION) {
            return;
        }
        Rect rect = new Rect();
        VoiceIndicatorView voice = voiceIndicatorView;
        if (voice != null && voice.isShown() && voice.isClickable()) {
            voice.addTouchableRegion(insets.touchableRegion);
        }
        HandwritingPanel ink = handwritingPanel;
        if (ink != null && ink.isShown()) {
            fillPanelWindowRect(ink, rect);
            insets.touchableRegion.op(rect, Region.Op.UNION);
        }
        ClipboardPanelView panel = clipboardPanelView;
        if (panel != null && panel.getVisibility() == View.VISIBLE
                && panel.getParent() != null) {
            fillPanelWindowRect(panel, rect);
            if (!rect.isEmpty()) {
                insets.touchableRegion.op(rect, Region.Op.UNION);
            }
        }
        PendingNotice notice = pendingNotice;
        if (panel == null && notice != null && notice.panel.isShown()) {
            notice.panel.addTouchableRegions(insets.touchableRegion);
        }
        FloatingToolbarView toolbar = floatingToolbarView;
        if (toolbar != null && toolbar.getVisibility() == View.VISIBLE
                && toolbar.getParent() != null) {
            fillToolbarWindowRect(toolbar, rect);
            if (!rect.isEmpty()) {
                insets.touchableRegion.op(rect, Region.Op.UNION);
            }
        }
    }

    private static void fillPanelWindowRect(View panel, Rect out) {
        int[] location = new int[2];
        panel.getLocationInWindow(location);
        int width = panel.getWidth();
        int height = panel.getHeight();
        ViewGroup.LayoutParams params = panel.getLayoutParams();
        if (params != null) {
            if (params.width > 0) {
                width = params.width;
            }
            if (params.height > 0) {
                height = params.height;
            }
        }
        out.set(location[0], location[1], location[0] + width, location[1] + height);
    }

    private static void fillToolbarWindowRect(FloatingToolbarView toolbar, Rect out) {
        int[] location = new int[2];
        toolbar.getLocationInWindow(location);
        int width = toolbar.getWidth();
        int height = toolbar.getHeight();
        ViewGroup.LayoutParams params = toolbar.getLayoutParams();
        if (params != null) {
            if (params.width > 0) {
                width = params.width;
            }
            if (params.height > 0) {
                height = params.height;
            }
        }
        out.set(location[0], location[1], location[0] + width, location[1] + height);
    }

    private void refreshToolbarTouchRegion() {
        View root = null;
        FloatingToolbarView toolbar = floatingToolbarView;
        if (toolbar != null) {
            root = toolbar.getRootView();
        }
        ClipboardPanelView panel = clipboardPanelView;
        if (root == null && panel != null) {
            root = panel.getRootView();
        }
        if (root == null) {
            return;
        }
        root.requestLayout();
        root.invalidate();
    }

    private void refreshToolbarBounds(InputMethodService service) {
        FloatingToolbarView toolbar = floatingToolbarView;
        if (toolbar == null || service == null) {
            return;
        }
        Dialog dialog = service.getWindow();
        Window window = dialog == null ? null : dialog.getWindow();
        View decor = window == null ? null : window.getDecorView();
        int width = decor != null && decor.getWidth() > 0
                ? decor.getWidth()
                : service.getResources().getDisplayMetrics().widthPixels;
        int height = decor != null && decor.getHeight() > 0
                ? decor.getHeight()
                : service.getResources().getDisplayMetrics().heightPixels;
        toolbar.updateBounds(width, height);
    }

    private void saveToolbarState(InputMethodService service, int edge, float offset) {
        try {
            service.getSharedPreferences(TOOLBAR_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putInt(KEY_TOOLBAR_EDGE, edge)
                    .putFloat(KEY_TOOLBAR_OFFSET, offset)
                    .apply();
            Log.i(TAG, "Floating toolbar snapped; edge=" + edge + "; offset=" + offset);
        } catch (Throwable e) {
            Log.w(TAG, "Floating toolbar position save skipped", e);
        }
    }

    private void detachToolbar() {
        FloatingToolbarView toolbar = floatingToolbarView;
        floatingToolbarView = null;
        if (toolbar == null) {
            return;
        }
        ViewParent parent = toolbar.getParent();
        try {
            if (parent instanceof ViewGroup) {
                ((ViewGroup) parent).removeView(toolbar);
            }
        } catch (Throwable e) {
            Log.w(TAG, "Floating toolbar hide skipped", e);
        }
        if (parent instanceof View) {
            ((View) parent).requestLayout();
        }
        Log.i(TAG, "Floating toolbar hidden");
    }

    private boolean handleToolbarNumberMenu(InputMethodService service, int keyCode,
            KeyEvent event) {
        FloatingToolbarView toolbar = floatingToolbarView;
        if (!ModuleSettings.current().vMode() || event == null) {
            trackInputKey(keyCode);
            return false;
        }
        if (toolbarPrefix != null && toolbar != null && !toolbar.isNumberMenuActive()) {
            toolbarPrefix = null; // The user closed the menu by touch.
        }
        if (toolbarPrefix != null) {
            KeyEvent prefix = toolbarPrefix;
            toolbarPrefix = null;
            int index = FloatingToolbarView.shortcutIndex(numberMenuDigit(keyCode));
            if (index >= 0 && event.hasNoModifiers() && event.getDeviceId() == prefix.getDeviceId()) {
                toolbarShortcutKeys.add(noticeKeyId(event, keyCode));
                triggerToolbarItem(service, toolbar, index);
                return true;
            }
            if (toolbar != null) {
                toolbar.dismissNumberMenu();
            }
            // An ordinary word beginning with V still goes through the host IME.
            replayingToolbarPrefix = true;
            try {
                service.onKeyDown(KeyEvent.KEYCODE_V, prefix);
                service.onKeyUp(KeyEvent.KEYCODE_V, KeyEvent.changeAction(prefix, KeyEvent.ACTION_UP));
            } finally {
                replayingToolbarPrefix = false;
            }
            trackInputKey(KeyEvent.KEYCODE_V);
            trackInputKey(keyCode);
            return false;
        }
        if (keyCode == KeyEvent.KEYCODE_V && event.getRepeatCount() == 0 && event.hasNoModifiers()
                && isFreshInput() && (toolbarVisible || (imeInputActive && isHardwareMode()))) {
            toolbarPrefix = new KeyEvent(event);
            toolbarShortcutKeys.add(noticeKeyId(event, keyCode));
            if (toolbar != null) {
                toolbar.expandWithNumberMenu();
            }
            Log.i(TAG, "Toolbar number menu opened");
            return true;
        }
        trackInputKey(keyCode);
        return false;
    }

    private void triggerToolbarItem(InputMethodService service, FloatingToolbarView toolbar,
            int index) {
        toolbarPrefix = null;
        Log.i(TAG, "Toolbar action; index=" + index);
        if (handwritingPanel != null) {
            clearOrExitHandwriting();
            return;
        }
        if (toolbar != null) {
            toolbar.dismissNumberMenu();
        }
        switch (index) {
            case FloatingToolbarView.KEYBOARD_INDEX -> showSoftKeyboard(service);
            case FloatingToolbarView.LANGUAGE_INDEX -> switchLanguage(service);
            case FloatingToolbarView.SYMBOL_INDEX -> voiceHandler().post(
                    () -> toggleFloatingPanel(service, ClipboardPanelView.Kind.SYMBOLS));
            case FloatingToolbarView.EMOJI_INDEX -> voiceHandler().post(
                    () -> toggleFloatingPanel(service, ClipboardPanelView.Kind.EMOJI));
            case FloatingToolbarView.MICROPHONE_INDEX -> {
                try {
                    startVoiceInput(service, true);
                } catch (Throwable e) {
                    Log.w(TAG, "Toolbar voice start skipped", e);
                }
            }
            case FloatingToolbarView.HANDWRITING_INDEX -> showHandwriting(service);
            case FloatingToolbarView.FILE_TRANSFER_INDEX -> openWeTypeFileTransfer(service);
            case FloatingToolbarView.PHRASE_INDEX -> showCommonPhrases(service);
            case FloatingToolbarView.CLIPBOARD_INDEX -> handleClipboardToolbarClick(service);
            case FloatingToolbarView.SETTINGS_INDEX -> openWeTypeSettings(service);
            default -> { }
        }
    }

    private void openWeTypeFileTransfer(InputMethodService service) {
        if (service == null) {
            return;
        }
        try {
            // Use the same host route as the soft keyboard's file-transfer button.
            Class<?> scheme = Class.forName(TARGET + ".plugin.hld.scheme.c", false, service.getClassLoader());
            Object handler = scheme.getField("a").get(null);
            Method launch = scheme.getMethod("A", Context.class, String.class, Map.class);
            if (Boolean.TRUE.equals(launch.invoke(handler, service, "launchFileTransfer", Collections.emptyMap()))) {
                return;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "WeType file transfer page unavailable", e);
        }
        Toast.makeText(service, "无法打开微信输入法文件传输", Toast.LENGTH_SHORT).show();
    }

    private void openWeTypeSettings(InputMethodService service) {
        if (service == null) {
            return;
        }
        try {
            Intent launch = service.getPackageManager().getLaunchIntentForPackage(TARGET);
            if (launch != null) {
                service.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                return;
            }
        } catch (RuntimeException e) {
            Log.w(TAG, "WeType settings unavailable", e);
        }
        Toast.makeText(service, "无法打开微信输入法设置", Toast.LENGTH_SHORT).show();
    }

    private static FloatingPanelTabPolicy.Panel tabPanel(ClipboardPanelView panel) {
        return panel == null ? FloatingPanelTabPolicy.Panel.NONE : panel.tabPanel();
    }

    private boolean handleFloatingPanelTabDown(ClipboardPanelView panel, KeyEvent event) {
        FloatingPanelTabPolicy.Down decision = floatingPanelTabs.onDown(tabPanel(panel),
                event == null ? 0 : event.getDeviceId(), event == null ? 0 : event.getScanCode(),
                event == null ? -1L : event.getDownTime(), event == null ? 0 : event.getRepeatCount());
        if (decision == FloatingPanelTabPolicy.Down.PASS) {
            return false;
        }
        // Shift+Tab is a chord, not an isolated Shift language switch.
        pendingShiftKey = KeyEvent.KEYCODE_UNKNOWN;
        if (decision == FloatingPanelTabPolicy.Down.TOGGLE_SEGMENT && panel != null) {
            panel.toggleSelectedClipboardSegment();
        } else if (decision == FloatingPanelTabPolicy.Down.NEXT_SYMBOL_CATEGORY && panel != null) {
            panel.advanceSymbolCategory();
        }
        if ((decision == FloatingPanelTabPolicy.Down.CONSUME_PHRASE
                || decision == FloatingPanelTabPolicy.Down.CONSUME_SYMBOL
                || decision == FloatingPanelTabPolicy.Down.NEXT_SYMBOL_CATEGORY)
                && event != null && event.isCtrlPressed() && isVoiceEngaged()) {
            // If left Ctrl had armed voice before the Tab arrived, treat it as
            // a mixed chord rather than committing voice input on Ctrl release.
            try {
                cancelVoice("floating-panel-tab");
            } catch (Throwable ignored) {
                Log.w(TAG, "Floating panel Ctrl+Tab voice cancellation skipped");
            }
        }
        return true;
    }

    private boolean handleFloatingPanelTabUp(ClipboardPanelView panel, KeyEvent event) {
        // Track by keyboard/scan code/downTime, not the currently visible panel;
        // cancellation and closing between down and up do not leak a stray up.
        return floatingPanelTabs.onUp(tabPanel(panel), event == null ? 0 : event.getDeviceId(),
                event == null ? 0 : event.getScanCode(), event == null ? -1L : event.getDownTime());
    }

    private static boolean isShiftKey(int keyCode) {
        return keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT;
    }

    private boolean handleLanguageKeyDown(InputMethodService service, int keyCode, KeyEvent event) {
        if (event == null || service.getCurrentInputConnection() == null
                || !hasPhysicalKeyboard(service)) {
            pendingShiftKey = KeyEvent.KEYCODE_UNKNOWN;
            return false;
        }
        if (!isShiftKey(keyCode)) {
            pendingShiftKey = KeyEvent.KEYCODE_UNKNOWN;
            return false;
        }
        if (event.getRepeatCount() == 0) {
            boolean alone = !event.isCtrlPressed() && !event.isAltPressed()
                    && !event.isMetaPressed() && !event.isSymPressed()
                    && !event.isFunctionPressed()
                    && pendingShiftKey == KeyEvent.KEYCODE_UNKNOWN;
            pendingShiftKey = alone ? keyCode : KeyEvent.KEYCODE_UNKNOWN;
            pendingShiftDevice = event.getDeviceId();
        }
        // WeType toggles on Shift down. Delay our action until release so mixed
        // keystrokes still reach WeType with their Android Shift modifier.
        return true;
    }

    private boolean handleLanguageKeyUp(InputMethodService service, int keyCode, KeyEvent event) {
        if (event == null || !isShiftKey(keyCode) || service.getCurrentInputConnection() == null
                || !hasPhysicalKeyboard(service)) {
            return false;
        }
        boolean alone = !event.isCanceled() && keyCode == pendingShiftKey
                && event.getDeviceId() == pendingShiftDevice;
        pendingShiftKey = KeyEvent.KEYCODE_UNKNOWN;
        if (alone && clipboardPanelView == null) {
            if (floatingToolbarView != null) {
                floatingToolbarView.dismissNumberMenu();
            }
            switchLanguage(service);
        }
        return true;
    }

    private Class<?> languageModel(InputMethodService service) throws ClassNotFoundException {
        return Class.forName(TARGET + ".plugin.hld.model.N", false, imeLoader(service));
    }

    private boolean isEnglish(Class<?> model, Object instance) throws ReflectiveOperationException {
        return Boolean.TRUE.equals(model.getDeclaredMethod("J1").invoke(instance));
    }

    private void switchLanguage(InputMethodService service) {
        if (service == null || service.getCurrentInputConnection() == null) {
            return;
        }
        try {
            ClassLoader loader = imeLoader(service);
            Class<?> model = languageModel(service);
            Object instance = model.getDeclaredField("a").get(null);
            boolean wasEnglish = isEnglish(model, instance);
            if (wasEnglish) {
                // The host's hardware Shift handler restores the configured Chinese layout.
                Class<?> config = Class.forName(TARGET + ".plugin.hld.utils.h1", false, loader);
                int chinese = (Integer) config.getDeclaredMethod("L", config, boolean.class,
                        int.class, Object.class).invoke(null, config.getDeclaredField("a").get(null),
                                false, 1, null);
                Class<?> manager = Class.forName(HARDWARE + "h", false, loader);
                manager.getDeclaredMethod("c", int.class)
                        .invoke(manager.getDeclaredField("a").get(null), chinese);
            } else {
                // Flush composition through the same path as the language key.
                if (!Boolean.TRUE.equals(model.getDeclaredMethod("U1").invoke(instance))) {
                    Class<?> input = Class.forName(TARGET + ".plugin.hld.model.i0", false, loader);
                    Class<?> callback = Class.forName(input.getName() + "$y", false, loader);
                    input.getDeclaredMethod("H4", input, callback, int.class, Object.class)
                            .invoke(null, input.getDeclaredField("a").get(null), null, 1, null);
                }
                Class<?> layout = Class.forName(TARGET + ".plugin.hld.keyboard.t", false, loader);
                Object english = layout.getDeclaredField("l").get(null);
                model.getDeclaredMethod("r3", model, layout, Bundle.class, int.class, Object.class)
                        .invoke(null, instance, english, null, 2, null);
            }
            if (isEnglish(model, instance) != wasEnglish) {
                showLanguageChange(service, !wasEnglish);
            } else {
                voiceHandler().postDelayed(() -> {
                    try {
                        if (service == activeImeService && isEnglish(model, instance) != wasEnglish) {
                            showLanguageChange(service, !wasEnglish);
                        }
                    } catch (ReflectiveOperationException e) {
                        Log.w(TAG, "Language change state unavailable", e);
                    }
                }, 60L);
            }
        } catch (Throwable e) {
            Log.w(TAG, "Language switch skipped", e);
        }
    }

    private Bitmap languageIcon(Context host, boolean english) {
        Bitmap icon = english ? englishLanguageIcon : chineseLanguageIcon;
        if (icon != null) {
            return icon;
        }
        Bitmap nativeIcon = loadHostToolbarIcon(host, english
                ? "icon_quick_switch_english" : "icon_quick_switch_chinese");
        if (nativeIcon != null) {
            // Keep the visible glyph close to the old status template's size.
            int size = Math.round(Math.max(nativeIcon.getWidth(), nativeIcon.getHeight()) / 0.8f);
            icon = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            new Canvas(icon).drawBitmap(nativeIcon, (size - nativeIcon.getWidth()) / 2f,
                    (size - nativeIcon.getHeight()) / 2f, null);
            if (english) {
                englishLanguageIcon = icon;
            } else {
                chineseLanguageIcon = icon;
            }
            return icon;
        }
        String file = english ? "ic_language_english.png" : "ic_language_chinese.png";
        try (ZipFile apk = openModuleApk(host)) {
            ZipEntry entry = apk.getEntry("assets/toolbar/" + file);
            if (entry == null) {
                return null;
            }
            try (InputStream input = apk.getInputStream(entry)) {
                icon = languageGlyph(BitmapFactory.decodeStream(input));
            }
            if (english) {
                englishLanguageIcon = icon;
            } else {
                chineseLanguageIcon = icon;
            }
            return icon;
        } catch (Throwable e) {
            Log.w(TAG, "Language icon unavailable", e);
            return null;
        }
    }

    private static Bitmap languageGlyph(Bitmap source) {
        if (source == null) {
            return null;
        }
        // The desktop status assets contain white glyphs on a dark tile. Keep
        // the glyph coverage and draw it as a template in the toolbar and capsule.
        int width = source.getWidth();
        int height = source.getHeight();
        int[] pixels = new int[width * height];
        source.getPixels(pixels, 0, width, 0, 0, width, height);
        for (int i = 0; i < pixels.length; i++) {
            int pixel = pixels[i];
            int lightness = (pixel >> 16) & 0xff;
            int coverage = Math.max(0, (lightness - 96) * 255 / (255 - 96));
            int alpha = coverage * (pixel >>> 24) / 255;
            pixels[i] = alpha << 24 | 0x222222;
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
    }

    private void refreshLanguageIcon(InputMethodService service, FloatingToolbarView toolbar) {
        try {
            Class<?> model = languageModel(service);
            boolean english = isEnglish(model, model.getDeclaredField("a").get(null));
            toolbar.setLanguageIcon(languageIcon(service, english), english);
        } catch (Throwable e) {
            Log.w(TAG, "Toolbar language state unavailable", e);
        }
    }

    private void resetLanguageFeedback() {
        pendingShiftKey = KeyEvent.KEYCODE_UNKNOWN;
        removeLanguageIndicator();
    }

    private void removeLanguageIndicator() {
        if (languageIndicator == null) {
            return;
        }
        if (languageIndicator.getParent() instanceof ViewGroup) {
            ((ViewGroup) languageIndicator.getParent()).removeView(languageIndicator);
        }
        languageIndicator = null;
        positionCandidateNotice();
    }

    private void showLanguageChange(InputMethodService service, boolean english) {
        Log.i(TAG, "Language switched; english=" + english);
        Bitmap icon = languageIcon(service, english);
        if (floatingToolbarView != null) {
            floatingToolbarView.setLanguageIcon(icon, english);
        }
        if (icon == null) {
            return;
        }
        Dialog dialog = service.getWindow();
        Window window = dialog == null ? null : dialog.getWindow();
        View decor = window == null ? null : window.getDecorView();
        if (!(decor instanceof FrameLayout) || isVoiceEngaged()) {
            return;
        }
        removeLanguageIndicator();
        float density = service.getResources().getDisplayMetrics().density;
        int height = ScaledCandidateLayout.singleRowHeight();
        if (height <= 0) {
            height = Math.round(VoiceCapsuleMotion.FALLBACK_HEIGHT_DP * density);
        }
        int width = VoiceCapsuleMotion.widthForHeight(height);
        VoiceIndicatorView indicator = new VoiceIndicatorView(service, icon, width, height, true);
        ((FrameLayout) decor).addView(indicator, capsuleLayout(density, width, height));
        languageIndicator = indicator;
        positionCandidateNotice();
        indicator.reveal();
        indicator.postDelayed(() -> {
            if (languageIndicator == indicator) {
                indicator.dismiss(() -> {
                    if (languageIndicator == indicator) {
                        removeLanguageIndicator();
                    }
                });
            }
        }, 650L);
    }

    private void installCandidateNoticeHooks(ClassLoader loader) {
        String host = TARGET + ".plugin.hld.";
        installNativeNoticeImage(loader, host);
        try {
            Class<?> model = Class.forName(host + "model.N", false, loader);
            Class<?> clipboard = Class.forName(host + "candidate.a0", false, loader);
            Class<?> entry = Class.forName(host + "clipboard.C", false, loader);
            Class<?> settings = Class.forName(host + "utils.h1", false, loader);
            Field clipboardSingleton = clipboard.getDeclaredField("a");
            Field settingsSingleton = settings.getDeclaredField("a");
            Method quickPasteEnabled = settings.getDeclaredMethod("R0");
            Method latest = clipboard.getDeclaredMethod("G");
            Method id = entry.getDeclaredMethod("f");
            Method type = entry.getDeclaredMethod("q");
            Method source = entry.getDeclaredMethod("j");
            Method content = entry.getDeclaredMethod("a");
            Method path = entry.getDeclaredMethod("i");
            ClipboardRepository repository = new ClipboardRepository(loader);
            // The clipboard producer asks the host to update candidate status even in hardware mode.
            Method update = model.getDeclaredMethod("Q3", boolean.class, boolean.class);
            observeNotice(update, "clipboard", (receiver, argument) -> {
                if (!Boolean.TRUE.equals(quickPasteEnabled.invoke(settingsSingleton.get(null)))) {
                    return;
                }
                Object item = latest.invoke(clipboardSingleton.get(null));
                if (item == null) {
                    return;
                }
                long itemId = (Long) id.invoke(item);
                if (itemId == lastClipboardNoticeId) {
                    return;
                }
                boolean remote = (Integer) source.invoke(item) != 0;
                long itemType = (Long) type.invoke(item);
                PendingNotice notice = null;
                if (itemType == 0L) {
                    String text = (String) content.invoke(item);
                    notice = showPendingNotice(CandidateNoticePanel.Kind.TEXT, text,
                            clipboardNoticeIcon(false));
                    if (notice != null) {
                        notice.pasteText = text;
                        notice.afterPaste = () -> repository.incrementUse(
                                new ClipboardRepository.Record(item, itemId, 0L, text,
                                        Collections.emptyList()));
                        notice.readSegments = () -> repository.segmentKeys(item);
                    }
                } else if (itemType == 1L) {
                    notice = showPendingNotice(CandidateNoticePanel.Kind.IMAGE,
                            remote ? "关联设备复制的图片" : "复制的图片", clipboardNoticeIcon(true));
                    if (notice != null) {
                        notice.imageId = itemId;
                        notice.imagePath = remote ? null : (String) path.invoke(item);
                        loadNoticeImage(notice);
                    }
                }
                if (notice != null) {
                    lastClipboardNoticeId = itemId;
                }
            });
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "Candidate notice hook unavailable: clipboard");
        }
        try {
            Class<?> invitations = Class.forName(host + "ui.filetransfer.c0", false, loader);
            Class<?> invitation = Class.forName(host + "ui.filetransfer.c0$a", false, loader);
            Method current = invitations.getDeclaredMethod("g");
            Method time = invitation.getDeclaredMethod("h");
            Method sender = invitation.getDeclaredMethod("d");
            Method dismiss = invitations.getDeclaredMethod("f");
            Method clearAccepted = invitations.getDeclaredMethod("n", boolean.class);
            Method markConsumed = invitations.getDeclaredMethod("r", String.class);
            Method code = invitation.getDeclaredMethod("c");
            Method created = invitation.getDeclaredMethod("f");
            Method platform = invitation.getDeclaredMethod("e");
            Class<?> transfer = Class.forName(host + "ui.filetransfer.d0", false, loader);
            Field transferSingleton = transfer.getDeclaredField("a");
            Method reject = transfer.getDeclaredMethod("o", String.class, String.class);
            observeNotice(invitations.getDeclaredMethod("s"), "file", (receiver, argument) -> {
                Object item = current.invoke(receiver);
                if (item != null && fileReceive == null && (Long) time.invoke(item) != lastFileNoticeId) {
                    String name = (String) sender.invoke(item);
                    String text = name == null || name.isEmpty()
                            ? "收到文件传送邀请" : name + " 想给你发文件";
                    PendingNotice notice = showPendingNotice(CandidateNoticePanel.Kind.FILE, text, null);
                    if (notice != null) {
                        lastFileNoticeId = (Long) time.invoke(item);
                        notice.fileResponse = accept -> {
                            Object live = current.invoke(receiver);
                            if (live == null || !time.invoke(item).equals(time.invoke(live))
                                    || !code.invoke(item).equals(code.invoke(live))) {
                                return "文件传送邀请已失效";
                            }
                            if (accept) {
                                String invitationCode = (String) code.invoke(live);
                                String error = startFloatingFileReceive(notice.service, invitationCode,
                                        (Integer) platform.invoke(live), (String) sender.invoke(live),
                                        (Long) created.invoke(live));
                                if (error == null) {
                                    clearAccepted.invoke(receiver, false);
                                    markConsumed.invoke(receiver, invitationCode);
                                }
                                return error;
                            }
                            reject.invoke(transferSingleton.get(null), code.invoke(live),
                                    String.valueOf(created.invoke(live)));
                            dismiss.invoke(receiver);
                            return "已拒绝文件传送邀请";
                        };
                    }
                }
            });
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "Candidate notice hook unavailable: file");
        }
        try {
            Class<?> sms = Class.forName(host + "sms.e", false, loader);
            Method current = sms.getDeclaredMethod("n");
            Method clear = sms.getDeclaredMethod("j");
            Method value = current.getReturnType().getDeclaredMethod("g");
            observeNotice(sms.getDeclaredMethod("B", String.class), "sms", (receiver, argument) -> {
                Object item = current.invoke(receiver);
                if (item != null) {
                    int id = System.identityHashCode(item);
                    if (id == lastSmsNoticeId) {
                        return;
                    }
                    String digits = (String) value.invoke(item);
                    if (digits != null && !digits.isEmpty()) {
                        PendingNotice notice = showPendingNotice(CandidateNoticePanel.Kind.CODE,
                                "验证码 " + digits, null);
                        if (notice != null) {
                            lastSmsNoticeId = id;
                            notice.pasteText = digits;
                            notice.codeIsCurrent = () -> item == current.invoke(receiver);
                            notice.clearCode = () -> {
                                if (notice.codeIsCurrent.get()) {
                                    clear.invoke(receiver);
                                }
                            };
                        }
                    }
                }
            });
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "Candidate notice hook unavailable: sms");
        }
        try {
            Class<?> manager = Class.forName(host + "candidate.J", false, loader);
            Class<?> config = Class.forName(host + "candidate.k0", false, loader);
            Class<?> callback = Class.forName("wc.l", false, loader);
            Method active = manager.getDeclaredMethod("f");
            Method status = manager.getDeclaredMethod("g");
            Method current = manager.getDeclaredMethod("i");
            Method text = config.getDeclaredMethod("a");
            observeNotice(manager.getDeclaredMethod("s", int.class, boolean.class, callback),
                    "tip", (receiver, argument) -> {
                        if (Boolean.TRUE.equals(active.invoke(receiver))
                                && argument.equals(status.invoke(receiver))) {
                            Object item = current.invoke(receiver);
                            if (item != null) {
                                showCandidateNotice((CharSequence) text.invoke(item));
                            }
                        }
                    });
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "Candidate notice hook unavailable: tip");
        }
    }

    private interface CandidateNoticeReader {
        void read(Object receiver, Object firstArgument) throws ReflectiveOperationException;
    }

    private void observeNotice(Method method, String source, CandidateNoticeReader reader) {
        hook(method).setId("candidate-notice-" + source).intercept(chain -> {
            Object result = chain.proceed();
            Object receiver = chain.getThisObject();
            Object argument = source.equals("tip") ? chain.getArg(0) : null;
            Runnable read = () -> {
                if (!imeInputActive || activeImeService == null || !isHardwareMode()) {
                    return;
                }
                try {
                    reader.read(receiver, argument);
                } catch (ReflectiveOperationException | RuntimeException e) {
                    Log.w(TAG, "Candidate notice skipped: " + source);
                }
            };
            if (Looper.myLooper() == Looper.getMainLooper()) {
                read.run();
            } else {
                voiceHandler().post(read);
            }
            return result;
        });
        deoptimize(method);
        Log.i(TAG, "Candidate notice hook installed: " + source);
    }

    private Bitmap clipboardNoticeIcon(boolean picture) {
        if (picture && pictureNoticeIcon == null) {
            pictureNoticeIcon = loadHostToolbarIcon(activeImeService, "icon_candidateview_tips_picture");
        }
        if (picture && pictureNoticeIcon != null) {
            return pictureNoticeIcon;
        }
        if (clipboardNoticeIcon == null) {
            clipboardNoticeIcon = loadHostToolbarIcon(activeImeService, "icon_keyboard_copy");
            if (clipboardNoticeIcon == null) {
                Bitmap[] icons = loadToolbarIcons(activeImeService);
                if (icons != null) {
                    clipboardNoticeIcon = icons[FloatingToolbarView.CLIPBOARD_INDEX];
                }
            }
        }
        return clipboardNoticeIcon;
    }

    private interface NoticeCheck {
        boolean get() throws ReflectiveOperationException;
    }

    private interface NoticeCleanup {
        void run() throws ReflectiveOperationException;
    }

    private interface FileNoticeResponse {
        String respond(boolean accept) throws ReflectiveOperationException;
    }

    private static final class FloatingFileReceive {
        final InputMethodService service;
        final NativeFileReceive receiver;
        final FileReceivePanel panel;
        final long startedAt = SystemClock.uptimeMillis();
        boolean receivedData;
        boolean dismissing;

        FloatingFileReceive(InputMethodService service, NativeFileReceive receiver, FileReceivePanel panel) {
            this.service = service;
            this.receiver = receiver;
            this.panel = panel;
        }
    }

    private String startFloatingFileReceive(InputMethodService service, String invitation,
            Integer platform, String sender, Long senderId) throws ReflectiveOperationException {
        if (fileReceive != null) {
            return "正在接收另一项文件";
        }
        if (invitation == null || invitation.trim().isEmpty()) {
            return "文件传送邀请已失效";
        }
        if (candidateNoticeHost(service) == null) {
            return "当前无法显示接收浮窗";
        }
        android.net.wifi.WifiManager wifi = service.getApplicationContext()
                .getSystemService(android.net.wifi.WifiManager.class);
        if (wifi != null && !wifi.isWifiEnabled()) {
            return "打开 WLAN 后可接收文件";
        }
        if (Build.VERSION.SDK_INT <= 29 && service.checkSelfPermission(
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            return "微信输入法需要存储权限才能接收文件";
        }
        NativeFileReceive receiver = new NativeFileReceive(service.getApplication(), service.getClassLoader());
        try {
            FileReceivePanel panel = new FileReceivePanel(service, receiver.createVisuals(service, platform));
            receiver.start(invitation, platform != null && platform != 0 ? platform : null, sender, senderId);
            FloatingFileReceive session = new FloatingFileReceive(service, receiver, panel);
            showFileReceivePanel(session);
            fileReceive = session;
            voiceHandler().post(() -> followFileReceive(session));
            return null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            closeFileReceiver(receiver);
            throw e;
        }
    }

    private void showFileReceivePanel(FloatingFileReceive session) {
        FrameLayout decor = candidateNoticeHost(session.service);
        if (decor == null || !isHardwareMode()) {
            detachFileReceivePanel(session);
            return;
        }
        FileReceivePanel panel = session.panel;
        if (panel.getParent() == null) {
            int width = Math.min(panel.dp(280), decor.getWidth() - panel.dp(24));
            if (width > 0) {
                FrameLayout.LayoutParams bounds = new FrameLayout.LayoutParams(width,
                        ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
                bounds.bottomMargin = panel.dp(VOICE_CAPSULE_BOTTOM_DP);
                decor.addView(panel, bounds);
                panel.setAlpha(0f);
                panel.animate().alpha(1f).setDuration(190L).start();
            }
        }
    }

    private void followFileReceive(FloatingFileReceive session) {
        if (fileReceive != session || session.dismissing) {
            return;
        }
        showFileReceivePanel(session);
        NativeFileReceive.Snapshot snapshot;
        try {
            snapshot = session.receiver.snapshot();
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "Floating file receiver could not read transfer state");
            snapshot = new NativeFileReceive.Snapshot(NativeFileReceive.Status.FAILED, 0);
        }
        NativeFileReceive.Status status = snapshot.status();
        session.receivedData |= status == NativeFileReceive.Status.RECEIVING;
        if (!status.terminal && !session.receivedData && SystemClock.uptimeMillis() - session.startedAt > 90000L) {
            snapshot = new NativeFileReceive.Snapshot(NativeFileReceive.Status.FAILED, 0);
        }
        session.panel.update(snapshot);
        if (snapshot.status().terminal) {
            closeFileReceiver(session.receiver);
            voiceHandler().postDelayed(() -> dismissFileReceive(session), FileReceivePanel.RESULT_HOLD_MS);
        } else {
            voiceHandler().postDelayed(() -> followFileReceive(session), 180L);
        }
    }

    private void dismissFileReceive(FloatingFileReceive session) {
        if (fileReceive != session || session.dismissing) {
            return;
        }
        session.dismissing = true;
        closeFileReceiver(session.receiver);
        if (session.panel.isShown() && session.panel.isAttachedToWindow()) {
            session.panel.fadeOut(() -> finishFileReceiveDismissal(session));
        } else {
            finishFileReceiveDismissal(session);
        }
    }

    private void finishFileReceiveDismissal(FloatingFileReceive session) {
        detachFileReceivePanel(session);
        if (fileReceive == session) {
            fileReceive = null;
        }
    }

    private static void closeFileReceiver(NativeFileReceive receiver) {
        try {
            receiver.close();
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "Floating file receiver could not close cleanly");
        }
    }

    private static void detachFileReceivePanel(FloatingFileReceive session) {
        if (session.panel.getParent() instanceof ViewGroup parent) {
            session.panel.animate().cancel();
            parent.removeView(session.panel);
        }
    }

    private static final class PendingNotice {
        final CandidateNoticePanel.Kind kind;
        final CandidateNoticePanel panel;
        final InputMethodService service;
        String pasteText;
        long imageId;
        String imagePath;
        CandidateNoticeImage image;
        boolean imageLoading;
        boolean saving;
        java.util.function.Supplier<List<String>> readSegments;
        List<String> segments = Collections.emptyList();
        int segmentIndex = -1;
        Runnable afterPaste;
        NoticeCheck codeIsCurrent;
        NoticeCleanup clearCode;
        FileNoticeResponse fileResponse;

        PendingNotice(CandidateNoticePanel.Kind kind, CandidateNoticePanel panel, InputMethodService service) {
            this.kind = kind;
            this.panel = panel;
            this.service = service;
        }
    }

    private PendingNotice showPendingNotice(CandidateNoticePanel.Kind kind, String title, Bitmap icon) {
        if (title == null || title.trim().isEmpty()) {
            return null;
        }
        InputMethodService service = activeImeService;
        FrameLayout decor = candidateNoticeHost(service);
        if (decor == null) {
            return null;
        }
        if (kind == CandidateNoticePanel.Kind.FILE) {
            if (fileNoticeIcon == null) {
                fileNoticeIcon = loadHostToolbarIcon(service, FILE_TRANSFER_ICON);
            }
            icon = fileNoticeIcon;
        } else if (kind == CandidateNoticePanel.Kind.CODE) {
            if (codeNoticeIcon == null) {
                codeNoticeIcon = loadHostToolbarIcon(service, "icon_app_tips_message");
            }
            icon = codeNoticeIcon;
        }
        String preview = title.length() > 200 ? title.substring(0, title.offsetByCodePoints(0,
                Math.min(200, title.codePointCount(0, title.length())))) : title;
        preview = preview.replaceAll("[\\p{Z}\\s]+", " ").trim();
        Resources shortcutResources = null;
        try {
            shortcutResources = service.getPackageManager()
                    .getResourcesForApplication(currentModuleInfo(service));
        } catch (PackageManager.NameNotFoundException e) {
            Log.w(TAG, "Notice shortcut assets unavailable");
        }
        CandidateNoticePanel panel = new CandidateNoticePanel(service, kind, preview, icon,
                shortcutResources, this::handleNoticeTap);
        int width = panel.preferredWidth(decor.getWidth());
        if (width <= 0) {
            return null;
        }
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        params.bottomMargin = panel.dp(VOICE_CAPSULE_BOTTOM_DP);
        removePendingNotice();
        PendingNotice notice = new PendingNotice(kind, panel, service);
        pendingNotice = notice;
        panel.setOnSegmentClick(index -> handleNoticeSegmentTap(notice, index));
        panel.addOnLayoutChangeListener((view, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (b - t != oldB - oldT && candidateNotice != null) {
                candidateNotice.animate().cancel();
                candidateNotice.setTranslationY(candidateNoticeOffset());
            }
        });
        decor.addView(panel, params);
        panel.setTranslationY(primaryCapsuleOffset());
        panel.setAlpha(0f);
        panel.setScaleX(0.94f);
        panel.setScaleY(0.94f);
        panel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(190L)
                .withEndAction(() -> refreshImeInsets(service)).start();
        return pendingNotice;
    }

    private static final class NativeNoticeImage {
        final Constructor<?> preview;
        final Method resolve;
        final Field file;
        final Field request;
        final Method cancel;

        NativeNoticeImage(Class<?> view) throws ReflectiveOperationException {
            preview = view.getConstructor(Context.class, AttributeSet.class);
            resolve = view.getDeclaredMethod("W0", long.class);
            resolve.setAccessible(true);
            file = view.getDeclaredField("A");
            file.setAccessible(true);
            request = view.getDeclaredField("y");
            request.setAccessible(true);
            cancel = request.getType().getMethod("clear");
        }
    }

    private void installNativeNoticeImage(ClassLoader loader, String host) {
        try {
            Class<?> view = Class.forName(host + "keyboard.S33ImagePreviewKeyboard", false, loader);
            NativeNoticeImage preview = new NativeNoticeImage(view);
            Method prepare = view.getDeclaredMethod("V0", String.class);
            hook(prepare).setId("candidate-notice-native-image").intercept(chain -> {
                Object result = chain.proceed();
                Object receiver = chain.getThisObject();
                if (receiver == nativeNoticeImageView) {
                    String file = (String) preview.file.get(receiver);
                    voiceHandler().post(() -> onNativeNoticeImage(receiver, file));
                }
                return result;
            });
            deoptimize(prepare);
            nativeNoticeImage = preview;
            Log.i(TAG, "Candidate notice native image resolver installed");
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "Candidate notice native image resolver unavailable");
        }
    }

    private void loadNoticeImage(PendingNotice notice) {
        notice.imageLoading = true;
        notice.panel.setImageLoading();
        if (notice.imagePath == null) {
            resolveNativeNoticeImage(notice);
        } else {
            decodeNoticeImage(notice, notice.imagePath, true);
        }
    }

    private void decodeNoticeImage(PendingNotice notice, String file, boolean useNativeFallback) {
        CompletableFuture.supplyAsync(() -> CandidateNoticeImage.load(notice.service, file))
                .whenComplete((image, error) -> voiceHandler().post(() -> {
                    if (pendingNotice == notice) {
                        if (image == null && useNativeFallback) {
                            resolveNativeNoticeImage(notice);
                        } else {
                            finishNoticeImage(notice, image);
                        }
                    }
                }));
    }

    private void resolveNativeNoticeImage(PendingNotice notice) {
        if (nativeNoticeImage != null) {
            try {
                // Use WeType's own clipboard-ID lookup and image resolver without mounting
                // its soft keyboard. Only this dedicated instance feeds the floating preview.
                Object view = nativeNoticeImage.preview.newInstance(notice.service, null);
                nativeNoticeImageView = view;
                nativeNoticeImage.resolve.invoke(view, notice.imageId);
                voiceHandler().postDelayed(() -> {
                    if (nativeNoticeImageView == view) {
                        cancelNativeNoticeImage();
                        finishNoticeImage(notice, null);
                    }
                }, 12000L);
                return;
            } catch (ReflectiveOperationException | RuntimeException e) {
                cancelNativeNoticeImage();
                Log.w(TAG, "Candidate notice native image request failed");
            }
        }
        finishNoticeImage(notice, null);
    }

    private void onNativeNoticeImage(Object view, String file) {
        PendingNotice notice = pendingNotice;
        if (nativeNoticeImageView == view && notice != null
                && notice.kind == CandidateNoticePanel.Kind.IMAGE) {
            nativeNoticeImageView = null;
            decodeNoticeImage(notice, file, false);
        }
    }

    private void finishNoticeImage(PendingNotice notice, CandidateNoticeImage image) {
        notice.imageLoading = false;
        notice.image = image;
        notice.panel.setImage(image == null ? null : image.preview);
        Log.i(TAG, image == null ? "Candidate notice image load failed" : "Candidate notice image preview ready");
    }

    private void cancelNativeNoticeImage() {
        Object view = nativeNoticeImageView;
        nativeNoticeImageView = null;
        if (view != null) {
            try {
                Object request = nativeNoticeImage.request.get(view);
                if (request != null) {
                    nativeNoticeImage.cancel.invoke(request);
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                Log.w(TAG, "Candidate notice native image request could not be cleared");
            }
        }
    }

    private static long noticeKeyId(KeyEvent event, int key) {
        return ((long) event.getDeviceId() << 32) | (key & 0xFFFFFFFFL);
    }

    private boolean handleNoticeKey(InputMethodService service, ClipboardPanelView otherPanel,
            int key, KeyEvent event) {
        long keyId = noticeKeyId(event, key);
        if (event.getRepeatCount() > 0) {
            return handledNoticeKeys.contains(keyId);
        }
        handledNoticeKeys.remove(keyId);
        FloatingFileReceive session = fileReceive;
        if (key == KeyEvent.KEYCODE_ESCAPE && event.hasNoModifiers() && otherPanel == null
                && session != null && session.service == service && session.panel.isShown()) {
            handledNoticeKeys.add(keyId);
            dismissFileReceive(session);
            return true;
        }
        PendingNotice notice = pendingNotice;
        if (otherPanel != null || notice == null || notice.service != service || !event.hasNoModifiers()) {
            return false;
        }
        boolean enter = key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER;
        boolean escape = key == KeyEvent.KEYCODE_ESCAPE;
        boolean tab = key == KeyEvent.KEYCODE_TAB;
        boolean move = notice.segmentIndex >= 0 && (key == KeyEvent.KEYCODE_DPAD_LEFT
                || key == KeyEvent.KEYCODE_DPAD_RIGHT);
        InputConnection connection = service.getCurrentInputConnection();
        if (!escape && (connection == null || !canShowCandidateNotice(service.getCurrentInputEditorInfo()))) {
            return false;
        }
        if (!escape && !move && !(tab && notice.kind != CandidateNoticePanel.Kind.CODE)
                && !(enter && notice.kind != CandidateNoticePanel.Kind.FILE)) {
            return false;
        }
        handledNoticeKeys.add(keyId);
        performNoticeAction(notice, connection, key);
        return true;
    }

    private void handleNoticeTap(CandidateNoticePanel panel, int key) {
        PendingNotice notice = pendingNotice;
        if (notice == null || notice.panel != panel || notice.service != activeImeService
                || clipboardPanelView != null) {
            return;
        }
        InputConnection connection = noticeTouchConnection(notice);
        if (key == KeyEvent.KEYCODE_ESCAPE || connection != null) {
            performNoticeAction(notice, connection, key);
        }
    }

    private void handleNoticeSegmentTap(PendingNotice notice, int index) {
        InputConnection connection = noticeTouchConnection(notice);
        if (connection != null && notice.segmentIndex >= 0 && index < notice.segments.size()) {
            notice.segmentIndex = index;
            notice.panel.showSegments(notice.segments, index);
            performNoticeAction(notice, connection, KeyEvent.KEYCODE_ENTER);
        }
    }

    private InputConnection noticeTouchConnection(PendingNotice notice) {
        if (pendingNotice != notice || notice.service != activeImeService || clipboardPanelView != null
                || !canShowCandidateNotice(notice.service.getCurrentInputEditorInfo())) {
            return null;
        }
        return notice.service.getCurrentInputConnection();
    }

    private void performNoticeAction(PendingNotice notice, InputConnection connection, int key) {
        boolean tab = key == KeyEvent.KEYCODE_TAB;
        boolean enter = key == KeyEvent.KEYCODE_ENTER || key == KeyEvent.KEYCODE_NUMPAD_ENTER;
        try {
            if (notice.kind == CandidateNoticePanel.Kind.FILE && notice.fileResponse != null) {
                String result = notice.fileResponse.respond(tab);
                removePendingNotice();
                showCandidateNotice(result);
            } else if (key == KeyEvent.KEYCODE_ESCAPE) {
                removePendingNotice();
                if (notice.clearCode != null) {
                    notice.clearCode.run();
                }
            } else if (notice.kind == CandidateNoticePanel.Kind.IMAGE) {
                handleNoticeImage(notice, connection, tab);
            } else if (tab || key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
                selectNoticeSegment(notice, key);
            } else if (enter) {
                commitNoticeText(notice, connection);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            if (notice.kind == CandidateNoticePanel.Kind.FILE) {
                Throwable cause = e instanceof java.lang.reflect.InvocationTargetException && e.getCause() != null
                        ? e.getCause() : e;
                Log.w(TAG, "File transfer response failed: " + cause.getClass().getSimpleName());
            }
            showCandidateNotice("操作未完成");
        }
    }

    private void selectNoticeSegment(PendingNotice notice, int key) {
        if (key == KeyEvent.KEYCODE_TAB && notice.segmentIndex < 0) {
            List<String> source = notice.readSegments.get();
            notice.segments = source.isEmpty() ? splitNoticeText(notice.pasteText) : source;
            if (notice.segments.isEmpty()) {
                showCandidateNotice("这段内容没有可拆分的词");
                return;
            }
            notice.segmentIndex = 0;
        } else if (key == KeyEvent.KEYCODE_TAB) {
            notice.segmentIndex = -1;
        } else {
            int direction = key == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 1;
            notice.segmentIndex = Math.max(0, Math.min(notice.segments.size() - 1,
                    notice.segmentIndex + direction));
        }
        notice.panel.showSegments(notice.segments, notice.segmentIndex);
    }

    private static List<String> splitNoticeText(String text) {
        BreakIterator words = BreakIterator.getWordInstance();
        words.setText(text);
        List<String> result = new ArrayList<>();
        for (int start = words.first(), end = words.next(); end != BreakIterator.DONE;
                start = end, end = words.next()) {
            String token = text.substring(start, end);
            if (token.codePoints().anyMatch(Character::isLetterOrDigit)) {
                result.add(token);
            }
        }
        return result;
    }

    private void commitNoticeText(PendingNotice notice, InputConnection connection)
            throws ReflectiveOperationException {
        if (notice.codeIsCurrent != null && !notice.codeIsCurrent.get()) {
            removePendingNotice();
            showCandidateNotice("验证码已失效");
            return;
        }
        String text = notice.segmentIndex >= 0
                ? notice.segments.get(notice.segmentIndex) : notice.pasteText;
        if (text == null || !connection.commitText(text, 1)) {
            showCandidateNotice("当前输入框无法键入");
            return;
        }
        if (pendingNotice == notice) {
            removePendingNotice();
        }
        if (notice.afterPaste != null) {
            notice.afterPaste.run();
        }
        if (notice.clearCode != null) {
            notice.clearCode.run();
        }
        showCandidateNotice("已键入");
    }

    private void handleNoticeImage(PendingNotice notice, InputConnection connection, boolean save)
            throws ReflectiveOperationException {
        if (notice.image == null) {
            if (!notice.imageLoading) {
                loadNoticeImage(notice);
            }
            return;
        }
        if (!save) {
            if (notice.image.commit(notice.service, notice.service.getCurrentInputEditorInfo(),
                    connection, notice.service.getClassLoader())) {
                if (pendingNotice == notice) {
                    removePendingNotice();
                }
                showCandidateNotice("已键入图片");
            } else {
                showCandidateNotice("当前输入框不支持键入图片");
            }
            return;
        }
        if (notice.saving) {
            return;
        }
        notice.saving = true;
        CandidateNoticeImage image = notice.image;
        CompletableFuture.supplyAsync(() -> image.save(notice.service))
                .whenComplete((saved, error) -> voiceHandler().post(() -> {
                    notice.saving = false;
                    if (pendingNotice == notice) {
                        if (Boolean.TRUE.equals(saved)) {
                            removePendingNotice();
                        }
                        showCandidateNotice(Boolean.TRUE.equals(saved) ? "已保存到相册" : "未能保存到相册");
                    }
                }));
    }

    private FrameLayout candidateNoticeHost(InputMethodService service) {
        if (service == null || !imeInputActive || !isHardwareMode()
                || !canShowCandidateNotice(service.getCurrentInputEditorInfo())
                || service.getCurrentInputConnection() == null) {
            return null;
        }
        Dialog dialog = service.getWindow();
        Window window = dialog == null ? null : dialog.getWindow();
        View decor = window == null ? null : window.getDecorView();
        return decor instanceof FrameLayout frame && frame.isShown() && frame.getWidth() > 0
                ? frame : null;
    }

    private boolean showCandidateNotice(CharSequence message) {
        if (message == null) {
            return false;
        }
        int end = Math.min(message.length(), 160);
        if (end < message.length() && Character.isHighSurrogate(message.charAt(end - 1))) {
            end--;
        }
        String text = message.subSequence(0, end).toString()
                .replaceAll("[\\p{Z}\\s]+", " ").trim();
        if (text.isEmpty()) {
            return false;
        }
        InputMethodService service = activeImeService;
        FrameLayout decor = candidateNoticeHost(service);
        if (decor == null) {
            return false;
        }
        long now = SystemClock.uptimeMillis();
        if (text.hashCode() == lastNoticeHash && now - lastNoticeTime < 850L) {
            return false;
        }
        removeCandidateNotice();
        float density = service.getResources().getDisplayMetrics().density;
        int height = ScaledCandidateLayout.singleRowHeight();
        if (height <= 0) {
            height = Math.round(VoiceCapsuleMotion.FALLBACK_HEIGHT_DP * density);
        }
        VoiceIndicatorView indicator = VoiceIndicatorView.forNotice(service, text, height,
                decor.getWidth() - Math.round(16f * density));
        FrameLayout.LayoutParams params = capsuleLayout(density, indicator.capsuleWidth(), height);
        decor.addView(indicator, params);
        candidateNotice = indicator;
        indicator.setTranslationY(candidateNoticeOffset());
        lastNoticeHash = text.hashCode();
        lastNoticeTime = now;
        indicator.reveal();
        indicator.postDelayed(() -> {
            if (candidateNotice == indicator) {
                indicator.dismiss(() -> {
                    if (candidateNotice == indicator) {
                        removeCandidateNotice();
                    }
                });
            }
        }, 2300L);
        return true;
    }

    private static boolean canShowCandidateNotice(EditorInfo editor) {
        if (editor == null || editor.inputType == InputType.TYPE_NULL) {
            return false;
        }
        int variation = editor.inputType & (InputType.TYPE_MASK_CLASS | InputType.TYPE_MASK_VARIATION);
        return variation != (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD)
                && variation != (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
                && variation != (InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)
                && variation != (InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
    }

    private int primaryCapsuleOffset() {
        VoiceIndicatorView primary = voiceIndicatorView != null ? voiceIndicatorView : languageIndicator;
        return primary == null ? 0 : -primary.getLayoutParams().height;
    }

    private int candidateNoticeOffset() {
        return primaryCapsuleOffset() - (pendingNotice == null ? 0
                : pendingNotice.panel.getHeight() + pendingNotice.panel.dp(8));
    }

    private void positionCandidateNotice() {
        if (candidateNotice != null) {
            candidateNotice.animate().translationY(candidateNoticeOffset()).setDuration(180L).start();
        }
        if (pendingNotice != null) {
            PendingNotice notice = pendingNotice;
            notice.panel.animate().translationY(primaryCapsuleOffset()).setDuration(180L)
                    .withEndAction(() -> refreshImeInsets(notice.service)).start();
        }
    }

    private void clearCandidateNotices() {
        hideHandwriting();
        removePendingNotice();
        removeCandidateNotice();
        if (fileReceive != null) {
            if (fileReceive.dismissing) {
                finishFileReceiveDismissal(fileReceive);
            } else {
                detachFileReceivePanel(fileReceive);
            }
        }
    }

    private void removePendingNotice() {
        PendingNotice previous = pendingNotice;
        pendingNotice = null;
        cancelNativeNoticeImage();
        if (previous != null && previous.panel.getParent() instanceof ViewGroup parent) {
            previous.panel.animate().cancel();
            parent.removeView(previous.panel);
        }
        positionCandidateNotice();
    }

    private void removeCandidateNotice() {
        if (candidateNotice != null && candidateNotice.getParent() instanceof ViewGroup) {
            candidateNotice.animate().cancel();
            ((ViewGroup) candidateNotice.getParent()).removeView(candidateNotice);
        }
        candidateNotice = null;
    }

    private void showCommonPhrases(InputMethodService service) {
        InputMethodService svc = service != null ? service : activeImeService;
        if (svc == null) {
            Log.w(TAG, "Common phrases panel skipped: no IME service");
            return;
        }
        voiceHandler().post(() -> toggleFloatingPanel(svc, ClipboardPanelView.Kind.COMMON_PHRASES));
    }

    private void showHandwriting(InputMethodService service) {
        if (handwritingPanel != null) {
            hideHandwriting();
            return;
        }
        FrameLayout host = candidateNoticeHost(service);
        if (host == null || service != activeImeService) {
            return;
        }
        EditorInfo editor = service.getCurrentInputEditorInfo();
        try {
            if (handwritingEngine == null) {
                HandwritingEngine engine = new HandwritingEngine(service.getClassLoader(), voiceHandler());
                hook(engine.batch).setId("floating-handwriting-candidates").intercept(chain -> {
                    long id = ((Number) chain.getArg(0)).longValue();
                    return engine.handleBatch(id, chain.getArg(1)) ? null : chain.proceed();
                });
                handwritingEngine = engine;
            }
            hideClipboardPanel();
            HandwritingPanel panel = new HandwritingPanel(service, handwritingEngine, word -> {
                InputConnection connection = service.getCurrentInputConnection();
                if (service != activeImeService || editor != service.getCurrentInputEditorInfo()
                        || connection == null || !isHardwareMode()) {
                    return false;
                }
                return connection.commitText(word, 1);
            }, bounds -> {
                if (floatingToolbarView != null) {
                    floatingToolbarView.avoidHandwritingCandidate(bounds, true);
                }
            }, hasDraft -> {
                if (floatingToolbarView != null) {
                    floatingToolbarView.setHandwritingHasDraft(hasDraft);
                }
            });
            cancelPendingComposition(service);
            handwritingPanel = panel;
            suppressCandidateBar(true);
            int toolbarIndex = host.indexOfChild(floatingToolbarView);
            host.addView(panel, toolbarIndex, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            if (floatingToolbarView != null) {
                floatingToolbarView.setHandwritingBackspace(loadHostDrawable(service, "icon_keys_delete"));
                floatingToolbarView.setHandwritingExit(true);
            }
            panel.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom)
                    -> refreshImeInsets(service));
            refreshImeInsets(service);
            Log.i(TAG, "Floating handwriting panel shown");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            hideHandwriting();
            Log.w(TAG, "Floating handwriting action unavailable", e);
            Toast.makeText(service, "无法打开手写找字", Toast.LENGTH_SHORT).show();
        }
    }

    private void clearOrExitHandwriting() {
        HandwritingPanel panel = handwritingPanel;
        if (panel != null && !panel.clearDraft()) {
            hideHandwriting();
        }
    }

    private Callable<Boolean> cancelPendingComposition(InputMethodService service)
            throws ReflectiveOperationException {
        Class<?> model = Class.forName(TARGET + ".plugin.hld.model.i0", false, imeLoader(service));
        Object input = model.getDeclaredField("a").get(null);
        // The host's empty-input check distinguishes composition from prediction-only candidates.
        Method isEmpty = model.getDeclaredMethod("B3");
        if (Boolean.TRUE.equals(isEmpty.invoke(input))) {
            return null;
        }
        Method resetInput = model.getDeclaredMethod("B4", boolean.class);
        // The host reset finishes composing text, so discard the marked text first.
        clearComposingText(service);
        resetInput.invoke(input, true);
        typedSinceCommit = false;
        return () -> Boolean.TRUE.equals(isEmpty.invoke(input));
    }

    private void hideHandwriting() {
        HandwritingPanel panel = handwritingPanel;
        if (panel == null) {
            return;
        }
        handwritingPanel = null;
        suppressCandidateBar(false);
        if (floatingToolbarView != null) {
            floatingToolbarView.setHandwritingExit(false);
        }
        panel.dispose();
        if (panel.getParent() instanceof ViewGroup parent) {
            parent.removeView(panel);
        }
        if (activeImeService != null) {
            refreshImeInsets(activeImeService);
        }
    }

    private void showSoftKeyboard(InputMethodService service) {
        if (service == null) {
            return;
        }
        EditorInfo editor = service.getCurrentInputEditorInfo();
        boolean restoreFloating = service.getSharedPreferences(TOOLBAR_PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_LAST_SOFT_FLOATING, false);
        clearPendingFloatingRestore();
        if (restoreFloating && changeFloatingKeyboard != null) {
            pendingFloatingRestore = service;
            pendingFloatingEditor = editor;
        }
        keyboardPolicy.showSoftKeyboard();
        setKeyboardMode(service, false);
        restorePendingFloatingKeyboard(service);
        if (service.isInputViewShown()) {
            clearPendingFloatingRestore();
        } else {
            requestShowSelf(service);
        }
        Log.i(TAG, "Soft keyboard requested from toolbar");
    }

    private static int numberMenuDigit(int keyCode) {
        if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) {
            return keyCode - KeyEvent.KEYCODE_0;
        }
        if (keyCode >= KeyEvent.KEYCODE_NUMPAD_0 && keyCode <= KeyEvent.KEYCODE_NUMPAD_9) {
            return keyCode - KeyEvent.KEYCODE_NUMPAD_0;
        }
        return -1;
    }

    private boolean isFreshInput() {
        ScaledCandidateLayout wrapper = candidateWrapper;
        boolean barIdle = wrapper == null || wrapper.getVisibility() != View.VISIBLE;
        return barIdle || !typedSinceCommit;
    }

    private void trackInputKey(int keyCode) {
        if (isCommitKey(keyCode)) {
            typedSinceCommit = false;
        } else if (isTypingKey(keyCode)) {
            typedSinceCommit = true;
        }
    }

    private static boolean isTypingKey(int keyCode) {
        return (keyCode >= KeyEvent.KEYCODE_A && keyCode <= KeyEvent.KEYCODE_Z)
                || (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9)
                || (keyCode >= KeyEvent.KEYCODE_NUMPAD_0 && keyCode <= KeyEvent.KEYCODE_NUMPAD_9);
    }

    private static boolean isCommitKey(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_SPACE:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_ESCAPE:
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

    private void handleClipboardToolbarClick(InputMethodService service) {
        InputMethodService svc = service != null ? service : activeImeService;
        if (svc == null) {
            Log.w(TAG, "Clipboard panel skipped: no IME service");
            return;
        }
        voiceHandler().post(() -> toggleFloatingPanel(svc, ClipboardPanelView.Kind.CLIPBOARD));
    }

    private void toggleFloatingPanel(InputMethodService service, ClipboardPanelView.Kind kind) {
        ClipboardPanelView existing = clipboardPanelView;
        if (existing != null) {
            boolean same = existing.kind() == kind;
            hideClipboardPanel();
            if (same) {
                return;
            }
        }
        if (kind != ClipboardPanelView.Kind.CLIPBOARD && (service == null
                || service != activeImeService || service.getCurrentInputConnection() == null)) {
            return;
        }
        showFloatingPanel(service, kind);
    }

    private void showFloatingPanel(InputMethodService service, ClipboardPanelView.Kind kind) {
        String name = kind.logName;
        boolean commonPhrases = kind == ClipboardPanelView.Kind.COMMON_PHRASES;
        try {
            if (service == null) {
                Log.w(TAG, name + " panel skipped: no IME service");
                return;
            }
            Dialog dialog = service.getWindow();
            Window window = dialog == null ? null : dialog.getWindow();
            View decor = window == null ? null : window.getDecorView();
            if (!(decor instanceof FrameLayout)) {
                Log.w(TAG, name + " panel host unavailable");
                if (commonPhrases) {
                    Toast.makeText(service, "常用语面板暂不可用", Toast.LENGTH_SHORT).show();
                }
                return;
            }
            ClassLoader loader = imeLoader(service);
            if (loader == null) {
                loader = service.getClassLoader();
            }
            Rect anchor = candidateBarRect(decor);
            Path returnGlyph = kind.isGrid() ? null : loadMacReturnGlyph(service);
            ClipboardPanelView panel = switch (kind) {
                case COMMON_PHRASES -> new ClipboardPanelView(service, new PhraseRepository(loader),
                        this::hideClipboardPanel, anchor, returnGlyph);
                case CLIPBOARD -> new ClipboardPanelView(service, new ClipboardRepository(loader),
                        this::hideClipboardPanel, anchor, returnGlyph);
                case SYMBOLS -> new ClipboardPanelView(service, kind, this::hideClipboardPanel,
                        anchor, recentSymbols);
                case EMOJI -> new ClipboardPanelView(service, kind, this::hideClipboardPanel,
                        anchor, recentEmoji);
            };
            // Set the reference before candidate suppression so even a failed
            // attachment restores candidate visibility and cancels pending loads.
            clipboardPanelView = panel;
            clearComposingText(service);
            suppressCandidateBar(true);
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            ((FrameLayout) decor).addView(panel, params);
            applyCursorLine(panel, decor);
            attachCandidateFollow(panel, decor);
            voiceHandler().post(() -> refreshImeInsets(service));
            voiceHandler().postDelayed(() -> refreshImeInsets(service), 60L);
            Log.i(TAG, name + " panel shown");
        } catch (Throwable e) {
            if (commonPhrases) {
                Log.w(TAG, "Common phrases panel show skipped");
                if (service != null) {
                    Toast.makeText(service, "常用语面板暂不可用", Toast.LENGTH_SHORT).show();
                }
            } else {
                Log.w(TAG, name + " panel show skipped", e);
            }
            hideClipboardPanel();
        }
    }

    private void hideClipboardPanel() {
        ClipboardPanelView panel = clipboardPanelView;
        clipboardPanelView = null;
        if (panel == null) {
            return;
        }
        detachCandidateFollow();
        suppressCandidateBar(false);
        panel.dispose();
        ViewParent parent = panel.getParent();
        try {
            if (parent instanceof ViewGroup) {
                ((ViewGroup) parent).removeView(panel);
            }
        } catch (Throwable e) {
            Log.w(TAG, "Clipboard panel hide skipped", e);
        }
        if (parent instanceof View) {
            ((View) parent).requestLayout();
        }
        InputMethodService service = activeImeService;
        if (service != null) {
            voiceHandler().post(() -> refreshImeInsets(service));
        }
        Log.i(TAG, panel.panelName() + " panel hidden");
    }

    private void updateCursorLine(View candidate, int top, int bottom) {
        if (candidate.getParent() != candidateWrapper
                || (top == cursorTopOnScreen && bottom == cursorBottomOnScreen)) {
            return;
        }
        cursorTopOnScreen = top;
        cursorBottomOnScreen = bottom;
        ClipboardPanelView panel = clipboardPanelView;
        if (panel != null && panel.getRootView() == candidate.getRootView()) {
            applyCursorLine(panel, panel.getRootView());
        }
    }

    private void applyCursorLine(ClipboardPanelView panel, View decor) {
        if (cursorTopOnScreen < 0 || cursorBottomOnScreen <= cursorTopOnScreen) {
            panel.setCursorLine(0, 0);
            return;
        }
        int[] origin = new int[2];
        decor.getLocationOnScreen(origin);
        panel.setCursorLine(cursorTopOnScreen - origin[1], cursorBottomOnScreen - origin[1]);
    }

    private Rect candidateBarRect(View decor) {
        ScaledCandidateLayout wrapper = candidateWrapper;
        if (wrapper == null || wrapper.getParent() == null || decor == null) {
            return null;
        }
        int width = wrapper.getWidth();
        int height = wrapper.getHeight();
        if (width <= 0 || height <= 0) {
            return null;
        }
        int[] bar = new int[2];
        int[] host = new int[2];
        wrapper.getLocationInWindow(bar);
        decor.getLocationInWindow(host);
        int left = bar[0] - host[0];
        int top = bar[1] - host[1];
        return new Rect(left, top, left + width, top + height);
    }

    private void clearComposingText(InputMethodService service) {
        try {
            InputConnection connection = service.getCurrentInputConnection();
            if (connection == null) {
                return;
            }
            connection.setComposingText("", 1);
            Log.i(TAG, "Panel cleared pending input");
        } catch (Throwable e) {
            Log.w(TAG, "Panel pending input clear skipped", e);
        }
    }

    private void suppressCandidateBar(boolean suppress) {
        candidateBarSuppressed = suppress;
        ScaledCandidateLayout wrapper = candidateWrapper;
        if (wrapper == null || wrapper.getParent() == null) {
            return;
        }
        if (suppress) {
            wrapper.setVisibility(View.INVISIBLE);
            return;
        }
        View content = wrapper.getChildCount() > 0 ? wrapper.getChildAt(0) : null;
        wrapper.setVisibility(content != null ? content.getVisibility() : View.VISIBLE);
    }

    private void attachCandidateFollow(ClipboardPanelView panel, View decor) {
        detachCandidateFollow();
        ScaledCandidateLayout wrapper = candidateWrapper;
        if (wrapper == null || wrapper.getParent() == null) {
            return;
        }
        View.OnLayoutChangeListener listener = (v, l, t, r, b, ol, ot, or, ob) -> {
            if (clipboardPanelView != panel) {
                return;
            }
            Rect rect = candidateBarRect(decor);
            if (rect != null) {
                panel.setAnchor(rect);
            }
            applyCursorLine(panel, decor);
        };
        wrapper.addOnLayoutChangeListener(listener);
        candidateFollowTarget = wrapper;
        candidateFollowListener = listener;
    }

    private void detachCandidateFollow() {
        if (candidateFollowTarget != null && candidateFollowListener != null) {
            candidateFollowTarget.removeOnLayoutChangeListener(candidateFollowListener);
        }
        candidateFollowTarget = null;
        candidateFollowListener = null;
    }

    private ClassLoader imeLoader(InputMethodService service) {
        try {
            if (voiceManager != null) {
                Object manager = voiceManager.get(null);
                if (manager != null) {
                    return manager.getClass().getClassLoader();
                }
            }
        } catch (Throwable ignored) {
        }
        return service == null ? null : service.getClass().getClassLoader();
    }

    // A separate installed package has no compile-time module R IDs. Resolve
    // by name and load its native vector directly (module minSdk is 26).
    @android.annotation.SuppressLint({"DiscouragedApi", "UseCompatLoadingForDrawables"})
    private Drawable loadHostDrawable(Context host, String resourceName) {
        if (resourceName == null) {
            return null;
        }
        try {
            int id = host.getResources().getIdentifier(resourceName, "drawable", TARGET);
            if (id == 0) {
                Log.w(TAG, "Toolbar host drawable missing: " + resourceName);
                return null;
            }
            return host.getResources().getDrawable(id, host.getTheme()).mutate();
        } catch (RuntimeException e) {
            Log.w(TAG, "Toolbar host drawable unavailable: " + resourceName, e);
            return null;
        }
    }

    private Bitmap loadHostToolbarIcon(Context host, String resourceName) {
        Drawable icon = loadHostDrawable(host, resourceName);
        if (icon == null) {
            return null;
        }
        try {
            int width = icon.getIntrinsicWidth();
            int height = icon.getIntrinsicHeight();
            if (width <= 0 || height <= 0) {
                Log.w(TAG, "Toolbar host drawable has no intrinsic size: " + resourceName);
                return null;
            }
            float scale = IconFit.scaleInSquare(width, height, TOOLBAR_NATIVE_RASTER_PX);
            int bitmapWidth = Math.max(1, Math.round(width * scale));
            int bitmapHeight = Math.max(1, Math.round(height * scale));
            Bitmap bitmap = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888);
            icon.setTint(TOOLBAR_NATIVE_ICON_TINT);
            icon.setBounds(0, 0, bitmapWidth, bitmapHeight);
            icon.draw(new Canvas(bitmap));
            int[] pixels = new int[bitmapWidth * bitmapHeight];
            bitmap.getPixels(pixels, 0, bitmapWidth, 0, 0, bitmapWidth, bitmapHeight);
            for (int pixel : pixels) {
                if ((pixel >>> 24) > 24) {
                    Log.i(TAG, "Toolbar host drawable loaded: " + resourceName);
                    return bitmap;
                }
            }
            bitmap.recycle();
            Log.w(TAG, "Toolbar host drawable is transparent: " + resourceName);
        } catch (Throwable e) {
            Log.w(TAG, "Toolbar host drawable unavailable: " + resourceName, e);
        }
        return null;
    }

    private ApplicationInfo currentModuleInfo(Context host) throws PackageManager.NameNotFoundException {
        ApplicationInfo injected = getModuleApplicationInfo();
        if (new File(injected.sourceDir).isFile()) {
            return injected;
        }
        return host.getPackageManager().getApplicationInfo(injected.packageName, 0);
    }

    private ZipFile openModuleApk(Context host) throws IOException {
        try {
            return new ZipFile(currentModuleInfo(host).sourceDir);
        } catch (PackageManager.NameNotFoundException error) {
            throw new IOException("Current module APK is unavailable", error);
        }
    }

    private Path loadMacReturnGlyph(Context host) {
        if (macReturnGlyphResolved) {
            return macReturnGlyph;
        }
        macReturnGlyphResolved = true;
        // Reuse the existing module APK asset-reading method; the host does
        // not need permission to resolve another application's R IDs.
        try (ZipFile zip = openModuleApk(host)) {
            ZipEntry entry = zip.getEntry(MacReturnGlyph.APK_ENTRY);
            if (entry != null) {
                try (InputStream in = zip.getInputStream(entry)) {
                    Path imported = ClipboardIconView.parsePath(MacReturnGlyph.readPath(in));
                    RectF bounds = new RectF();
                    imported.computeBounds(bounds, true);
                    if (!imported.isEmpty() && Math.abs(bounds.left - 5f) < 0.001f
                            && Math.abs(bounds.top - 6f) < 0.001f
                            && Math.abs(bounds.right - 13f) < 0.001f
                            && Math.abs(bounds.bottom - 12f) < 0.001f) {
                        macReturnGlyph = imported;
                        Log.i(TAG, "Mac candidate return glyph loaded");
                    }
                }
            }
        } catch (RuntimeException | java.io.IOException ignored) {
            // Missing/unreadable asset: keep the already-verified Android fallback.
        }
        if (macReturnGlyph == null) {
            Log.w(TAG, "Mac candidate return glyph unavailable; using Android fallback");
        }
        return macReturnGlyph;
    }

    private Bitmap[] loadToolbarIcons(Context host) {
        if (toolbarIcons != null) {
            return toolbarIcons;
        }
        Bitmap[] icons = new Bitmap[TOOLBAR_ICON_ASSETS.length];
        int loaded = 0;
        try (ZipFile zip = openModuleApk(host)) {
            for (int i = 0; i < TOOLBAR_ICON_ASSETS.length; i++) {
                icons[i] = loadHostToolbarIcon(host, TOOLBAR_HOST_DRAWABLES[i]);
                if (icons[i] != null) {
                    loaded++;
                    continue;
                }
                if (TOOLBAR_ICON_ASSETS[i] == null) {
                    continue;
                }
                ZipEntry entry = zip.getEntry("assets/toolbar/" + TOOLBAR_ICON_ASSETS[i] + ".png");
                if (entry == null) {
                    Log.w(TAG, "Toolbar icon missing: " + TOOLBAR_ICON_ASSETS[i]);
                    continue;
                }
                try (InputStream in = zip.getInputStream(entry)) {
                    icons[i] = BitmapFactory.decodeStream(in);
                    if (icons[i] != null) {
                        loaded++;
                    }
                }
            }
        } catch (Throwable e) {
            Log.w(TAG, "Toolbar icons unavailable", e);
            return null;
        }
        if (loaded == 0) {
            return null;
        }
        toolbarIcons = icons;
        return toolbarIcons;
    }

    private Bitmap loadToolbarLogo(Context host) {
        if (toolbarLogo != null) {
            return toolbarLogo;
        }
        try (ZipFile zip = openModuleApk(host)) {
            ZipEntry entry = zip.getEntry("assets/toolbar/" + TOOLBAR_LOGO_ASSET + ".png");
            if (entry == null) {
                Log.w(TAG, "Toolbar logo missing: " + TOOLBAR_LOGO_ASSET);
                return null;
            }
            try (InputStream in = zip.getInputStream(entry)) {
                toolbarLogo = BitmapFactory.decodeStream(in);
            }
        } catch (Throwable e) {
            Log.w(TAG, "Toolbar logo unavailable", e);
            return null;
        }
        return toolbarLogo;
    }

    private void endVoice(Object manager, boolean cancel) throws Throwable {
        Object cause = (cancel ? voiceUserCancel : voiceInfer).get(null);
        voiceEnd.invoke(manager, cancel, false, voiceScene, false, cancel, cause);
        Log.i(TAG, "Voice shortcut end: cancel=" + cancel);
    }

    private void installLookHooks(ClassLoader loader) {
        try {
            Class<?> ids = Class.forName(TARGET + ".plugin.hld.s", false, loader);
            int textId = ids.getDeclaredField("candidate_item_text").getInt(null);
            int orderId = ids.getDeclaredField("candidate_item_order_iv").getInt(null);
            Class<?> node = Class.forName(TARGET
                    + ".plugin.hld.candidate.selfdraw.selfview.e", false, loader);
            Class<?> selfText = Class.forName(TARGET
                    + ".plugin.hld.candidate.selfdraw.selfview.s", false, loader);
            Class<?> item = Class.forName(TARGET + ".plugin.hld.candidate.f0", false, loader);
            Class<?> host = Class.forName(TARGET
                    + ".plugin.hld.candidate.selfdraw.scrollview.SelfDrawScrollView$f",
                    false, loader);
            Field viewId = node.getDeclaredField("n");
            viewId.setAccessible(true);
            Field selected = node.getDeclaredField("w");
            selected.setAccessible(true);
            Field pressed = node.getDeclaredField("u");
            pressed.setAccessible(true);
            Method bounds = node.getDeclaredMethod("z", Rect.class);
            Method padding = node.getDeclaredMethod("q0", Integer.class, Integer.class,
                    Integer.class, Integer.class);
            Method corner = node.getDeclaredMethod("e0", int.class);
            Method background = node.getDeclaredMethod("i", Context.class, Canvas.class, Rect.class);
            Method fontSize = selfText.getDeclaredMethod("H0", int.class, float.class);
            Method textColor = selfText.getDeclaredMethod("B0");
            Method nodeContext = node.getDeclaredMethod("n");

            Class<?> hardwareView = Class.forName(HARDWARE + "view.c", false, loader);
            Class<?> hardwareRoot = Class.forName(HARDWARE + "c", false, loader);
            Class<?> adapter = Class.forName(TARGET + ".plugin.hld.candidate.E", false, loader);
            Field adapterMode = adapter.getDeclaredField("d");
            adapterMode.setAccessible(true);
            hardwareCandidateClass = hardwareRoot;
            selfDrawHost = node.getDeclaredMethod("x");
            selfDrawHost.setAccessible(true);

            Constructor<?> hardwareViewCtor = hardwareView.getDeclaredConstructor(Context.class);
            hook(hardwareViewCtor).setId("hardware-view-init").intercept(chain -> {
                Boolean previous = hardwareViewCreation.get();
                hardwareViewCreation.set(Boolean.TRUE);
                try {
                    return chain.proceed();
                } finally {
                    if (previous == null) {
                        hardwareViewCreation.remove();
                    } else {
                        hardwareViewCreation.set(previous);
                    }
                }
            });
            deoptimize(hardwareViewCtor);

            Constructor<?> adapterCtor = null;
            for (Constructor<?> candidateCtor : adapter.getDeclaredConstructors()) {
                if (candidateCtor.getParameterCount() == 3) {
                    adapterCtor = candidateCtor;
                    break;
                }
            }
            if (adapterCtor != null) {
                hook(adapterCtor).setId("candidate-adapter-init").intercept(chain -> {
                    Object result = chain.proceed();
                    Object instance = chain.getThisObject();
                    boolean hardware = Boolean.TRUE.equals(hardwareViewCreation.get());
                    if (!hardware) {
                        try {
                            hardware = ((Integer) adapterMode.get(instance)).intValue() == 2;
                        } catch (Throwable ignored) {
                        }
                    }
                    if (hardware) {
                        hardwareAdapters.add(instance);
                    }
                    return result;
                });
                deoptimize(adapterCtor);
            }

            Method itemSetup = null;
            for (Method candidateMethod : adapter.getDeclaredMethods()) {
                if ("v".equals(candidateMethod.getName())
                        && candidateMethod.getParameterCount() == 2
                        && candidateMethod.getParameterTypes()[0] == Context.class) {
                    itemSetup = candidateMethod;
                    break;
                }
            }
            if (itemSetup != null) {
                hook(itemSetup).setId("candidate-item-setup").intercept(chain -> {
                    Object instance = chain.getThisObject();
                    boolean hardware = hardwareAdapters.contains(instance);
                    if (!hardware) {
                        try {
                            hardware = ((Integer) adapterMode.get(instance)).intValue() == 2;
                        } catch (Throwable ignored) {
                        }
                        if (hardware) {
                            hardwareAdapters.add(instance);
                        }
                    }
                    if (hardware) {
                        pushHardwareLook();
                    }
                    try {
                        return chain.proceed();
                    } finally {
                        if (hardware) {
                            popHardwareLook();
                        }
                    }
                });
                deoptimize(itemSetup);
            }

            hook(background).setId("candidate-pill").intercept(chain -> {
                Object self = chain.getThisObject();
                if (item.isInstance(self) && isHardwareLook(self)) {
                    try {
                        boolean isSelected = selected.getBoolean(self);
                        boolean isPressed = pressed.getBoolean(self);
                        if (lookLogs.getAndIncrement() < 4) {
                            Log.i(TAG, "Pill state: selected=" + isSelected
                                    + "; pressed=" + isPressed);
                        }
                        if (isSelected) {
                            Rect rect = (Rect) bounds.invoke(self, chain.getArg(2));
                            if (rect != null && rect.width() > 0 && rect.height() > 0) {
                                CandidateLook.drawPill((Canvas) chain.getArg(1), rect,
                                        CandidateStyle.pillRadius(designScale()));
                                return null;
                            }
                        }
                    } catch (Throwable e) {
                        Log.w(TAG, "Candidate pill fallback", e);
                    }
                }
                return chain.proceed();
            });

            hook(corner).setId("candidate-pill-radius").intercept(chain -> {
                Object self = chain.getThisObject();
                if (item.isInstance(self) && isHardwareLook(self)) {
                    int original = ((Number) chain.getArg(0)).intValue();
                    int styled = CandidateStyle.pillRadius(designScale());
                    if (radiusLogs.getAndIncrement() == 0) {
                        Log.i(TAG, "Pill radius: original=" + original + "; styled=" + styled);
                    }
                    return chain.proceed(new Object[]{styled});
                }
                return chain.proceed();
            });

            hook(padding).setId("candidate-item-padding").intercept(chain -> {
                Object self = chain.getThisObject();
                Integer left = (Integer) chain.getArg(0);
                Integer top = (Integer) chain.getArg(1);
                Integer right = (Integer) chain.getArg(2);
                Integer bottom = (Integer) chain.getArg(3);
                if (left != null && right != null && left > 0 && right > 0
                        && isHardwareLook(self)) {
                    if (item.isInstance(self)) {
                        int scaledLeft = Math.round(left * CandidateLook.ITEM_PADDING_LEFT_FACTOR);
                        int scaledRight = Math.round(right * CandidateLook.ITEM_PADDING_FACTOR);
                        if (paddingLogs.getAndIncrement() == 0) {
                            Log.i(TAG, "Item padding: original=" + left + "/" + right
                                    + "; styled=" + scaledLeft + "/" + scaledRight);
                        }
                        return chain.proceed(new Object[]{scaledLeft, top, scaledRight, bottom});
                    }
                    if (host.isInstance(self)) {
                        int total = left + right;
                        if (paddingLogs.getAndIncrement() < 4) {
                            Log.i(TAG, "Host padding: original=" + left + "/" + right
                                    + "; styled=0/" + total);
                        }
                        return chain.proceed(new Object[]{0, top, total, bottom});
                    }
                }
                return chain.proceed();
            });

            hook(fontSize).setId("candidate-font-size").intercept(chain -> {
                Object self = chain.getThisObject();
                if (!isHardwareLook(self)) {
                    return chain.proceed();
                }
                try {
                    int id = viewId.getInt(self);
                    if (id == textId) {
                        float size = ((Number) chain.getArg(1)).floatValue();
                        float styled = CandidateLook.scaledFontSize(size);
                        if (fontLogs.getAndIncrement() < 6) {
                            Log.i(TAG, "Font size: slot=text; original=" + size
                                    + "; styled=" + styled);
                        }
                        return chain.proceed(new Object[]{chain.getArg(0), styled});
                    }
                    if (id == orderId && fontLogs.getAndIncrement() < 6) {
                        float size = ((Number) chain.getArg(1)).floatValue();
                        Log.i(TAG, "Font size: slot=order; original=" + size
                                + "; styled=" + size);
                    }
                } catch (Throwable e) {
                    Log.w(TAG, "Candidate font size fallback", e);
                }
                return chain.proceed();
            });

            hook(textColor).setId("candidate-text-color").intercept(chain -> {
                Object self = chain.getThisObject();
                if (!isHardwareLook(self)) {
                    return chain.proceed();
                }
                int original = ((Number) chain.proceed()).intValue();
                try {
                    int id = viewId.getInt(self);
                    if (id != orderId && id != textId) {
                        return original;
                    }
                    View hostView = hostViewOf(self);
                    Context context = hostView != null
                            ? hostView.getContext()
                            : (Context) nodeContext.invoke(self);
                    boolean dark = CandidateLook.isDark(context);
                    if (dark) {
                        int styled = CandidateLook.candidateTextColor(true, id == orderId, false);
                        if (colorLogs.getAndIncrement() < 6) {
                            Log.i(TAG, "Text color: slot=" + (id == orderId ? "order" : "text")
                                    + "; styled=" + styled + "; mode=dark");
                        }
                        return styled;
                    }
                    if (id == orderId) {
                        if (CandidateLook.isLight(original)) {
                            return original;
                        }
                        if (colorLogs.getAndIncrement() < 6) {
                            Log.i(TAG, "Text color: slot=order; original=" + original
                                    + "; styled=" + CandidateLook.ORDER_TEXT_COLOR);
                        }
                        return CandidateLook.candidateTextColor(false, true, false);
                    }
                    if (CandidateLook.isLight(original)) {
                        return original;
                    }
                    if (colorLogs.getAndIncrement() < 6) {
                        Log.i(TAG, "Text color: slot=text; original=" + original
                                + "; styled=" + CandidateLook.MAIN_TEXT_COLOR);
                    }
                    return CandidateLook.candidateTextColor(false, false, false);
                } catch (Throwable e) {
                    Log.w(TAG, "Candidate text color fallback", e);
                }
                return original;
            });

            deoptimize(background);
            deoptimize(corner);
            deoptimize(padding);
            deoptimize(fontSize);
            deoptimize(textColor);
        } catch (Throwable e) {
            Log.e(TAG, "Candidate look hooks failed", e);
        }
    }

    private void installPendingInputLook(ClassLoader loader) {
        try {
            Class<?> row = Class.forName(HARDWARE + "view.f", false, loader);
            Method update = row.getDeclaredMethod("b", CharSequence.class);
            hook(update).setId("hardware-pending-input-look").intercept(chain -> {
                ViewGroup pending = (ViewGroup) chain.getThisObject();
                if (pending.getChildAt(0) instanceof TextView text) {
                    int rowHeight = pending.getLayoutParams() == null
                            ? pending.getHeight() : pending.getLayoutParams().height;
                    // Style the native TextView before it updates its text and scroll position.
                    CandidateLook.stylePendingInput(text, rowHeight);
                }
                return chain.proceed();
            });
            deoptimize(update);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "Hardware pending input style unavailable", e);
        }
    }

    private void installExpandedCandidateLook(ClassLoader loader, Class<?> candidateData) {
        try {
            String alternative = TARGET + ".plugin.hld.alternative.";
            Class<?> adapter = Class.forName(alternative + "h", false, loader);
            Class<?> listener = Class.forName(alternative + "b", false, loader);
            Class<?> holder = Class.forName(alternative + "r", false, loader);
            Constructor<?> create = adapter.getDeclaredConstructor(Context.class, ArrayList.class,
                    int.class, int.class, listener);
            Method resetSizes = adapter.getDeclaredMethod("B");
            Field adapterSource = accessibleField(adapter, "g");
            Field wordSize = accessibleField(adapter, "i");
            hook(create).setId("expanded-candidate-font-init").intercept(chain -> {
                Object result = chain.proceed();
                Object instance = chain.getThisObject();
                if (adapterSource.getInt(instance) == 2) {
                    wordSize.setFloat(instance, CandidateLook.scaledFontSize(wordSize.getFloat(instance)));
                }
                return result;
            });
            hook(resetSizes).setId("expanded-candidate-font-update").intercept(chain -> {
                Object result = chain.proceed();
                Object instance = chain.getThisObject();
                if (adapterSource.getInt(instance) == 2) {
                    wordSize.setFloat(instance, CandidateLook.scaledFontSize(wordSize.getFloat(instance)));
                }
                return result;
            });

            Method bind = holder.getDeclaredMethod("e", candidateData, int.class, boolean.class,
                    int.class, int.class, int.class, boolean.class);
            Method select = holder.getDeclaredMethod("f", boolean.class);
            Field source = accessibleField(holder, "f");
            Field cell = accessibleField(holder, "i");
            Field word = accessibleField(holder, "j");
            Field order = accessibleField(holder, "k");
            for (Method update : new Method[]{bind, select}) {
                hook(update).setId(update == bind ? "expanded-candidate-bind" : "expanded-candidate-select")
                        .intercept(chain -> {
                            Object result = chain.proceed();
                            Object instance = chain.getThisObject();
                            if (source.getInt(instance) == 2) {
                                View item = (View) cell.get(instance);
                                boolean dark = CandidateLook.isDark(item.getContext());
                                boolean selected = item.isSelected();
                                styleExpandedCandidateText((TextView) word.get(instance), dark, false, selected);
                                styleExpandedCandidateText((TextView) order.get(instance), dark, true, selected);
                            }
                            return result;
                        });
                deoptimize(update);
            }
            // The host skin can reapply colors after a cell is bound or recycled.
            Class<?> ids = Class.forName(TARGET + ".plugin.hld.s", false, loader);
            int wordId = ids.getDeclaredField("s6_grid_key_text").getInt(null);
            int orderId = ids.getDeclaredField("s6_grid_order").getInt(null);
            for (Class<?> colorType : new Class<?>[]{int.class, ColorStateList.class}) {
                Method setColor = TextView.class.getDeclaredMethod("setTextColor", colorType);
                hook(setColor).setId("expanded-candidate-skin-" + colorType.getSimpleName()).intercept(chain -> {
                    TextView text = (TextView) chain.getThisObject();
                    int id = text.getId();
                    if ((id == wordId || id == orderId) && isUnderHardware(text)) {
                        ViewParent parent = text.getParent();
                        while (parent instanceof View view) {
                            if (view.getId() == GRID_CONTENT_ID) {
                                int color = CandidateLook.candidateTextColor(CandidateLook.isDark(text.getContext()),
                                        id == orderId, view.isSelected());
                                Object styled = colorType == int.class ? color : ColorStateList.valueOf(color);
                                return chain.proceed(new Object[]{styled});
                            }
                            parent = view.getParent();
                        }
                    }
                    return chain.proceed();
                });
                deoptimize(setColor);
            }
            deoptimize(resetSizes);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "Expanded candidate style unavailable", e);
        }
    }

    private static Field accessibleField(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void styleExpandedCandidateText(TextView text, boolean dark, boolean order, boolean selected) {
        if (text.getText() instanceof Spanned source) {
            ForegroundColorSpan[] nativeColors = source.getSpans(0, source.length(), ForegroundColorSpan.class);
            if (nativeColors.length > 0) {
                SpannableString content = new SpannableString(source);
                for (ForegroundColorSpan span : nativeColors) {
                    content.removeSpan(span);
                }
                text.setText(content);
            }
        }
        if (text.getTypeface() != Typeface.DEFAULT) {
            text.setTypeface(Typeface.DEFAULT);
        }
        int color = CandidateLook.candidateTextColor(dark, order, selected);
        if (text.getCurrentTextColor() != color) {
            text.setTextColor(color);
        }
    }

    private void pushHardwareLook() {
        Integer depth = hardwareLookDepth.get();
        hardwareLookDepth.set(depth == null ? 1 : depth + 1);
    }

    private void popHardwareLook() {
        Integer depth = hardwareLookDepth.get();
        if (depth == null || depth <= 1) {
            hardwareLookDepth.remove();
        } else {
            hardwareLookDepth.set(depth - 1);
        }
    }

    private boolean isHardwareLook(Object node) {
        Integer depth = hardwareLookDepth.get();
        if (depth != null && depth > 0) {
            return true;
        }
        if (hardwareLookNodes.contains(node)) {
            return true;
        }
        if (otherLookNodes.contains(node)) {
            return false;
        }
        View hostView = hostViewOf(node);
        if (hostView == null) {
            return false;
        }
        boolean hardware = isUnderHardware(hostView);
        if (!hardware && !hostView.isAttachedToWindow()) {
            return false;
        }
        (hardware ? hardwareLookNodes : otherLookNodes).add(node);
        return hardware;
    }

    private View hostViewOf(Object node) {
        Method method = selfDrawHost;
        if (method == null) {
            return null;
        }
        try {
            Object host = method.invoke(node);
            return host instanceof View ? (View) host : null;
        } catch (Throwable e) {
            return null;
        }
    }

    private boolean isUnderHardware(View view) {
        Class<?> rootClass = hardwareCandidateClass;
        return rootClass != null && hasAncestor(view, rootClass);
    }

    private static boolean hasAncestor(View view, Class<?> type) {
        ViewParent parent = view.getParent();
        while (parent != null) {
            if (type.isInstance(parent)) {
                return true;
            }
            parent = parent.getParent();
        }
        return false;
    }

    private float designScale(View view) {
        float density = view.getResources().getDisplayMetrics().density;
        CandidateWidth metrics = widthFix;
        return metrics == null ? density : metrics.designScale(density);
    }

    private float designScale() {
        CandidateWidth metrics = widthFix;
        return metrics == null ? 1f : metrics.designScale(1f);
    }

    private void wrapCandidate(FrameLayout root, View view) {
        FrameLayout.LayoutParams params =
                new FrameLayout.LayoutParams((FrameLayout.LayoutParams) view.getLayoutParams());
        CandidateStyle.applyIfChanged(view, designScale(view));
        root.setClipChildren(false);
        root.setClipToPadding(false);
        int index = root.indexOfChild(view);
        root.removeViewAt(index);
        ScaledCandidateLayout wrapper = new ScaledCandidateLayout(view, params);
        root.addView(wrapper, index);
        candidateWrapper = wrapper;
        ClipboardPanelView panel = clipboardPanelView;
        if (panel != null) {
            attachCandidateFollow(panel, wrapper.getRootView());
        }
        Log.i(TAG, "Candidate container wrapped: " + params.width + "px");
        log(Log.INFO, TAG, "Candidate container wrapped: " + params.width + "px");
    }
}
