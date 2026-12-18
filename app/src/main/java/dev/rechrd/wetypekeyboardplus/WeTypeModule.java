package dev.rechrd.wetypekeyboardplus;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.Region;
import android.graphics.drawable.Drawable;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import io.github.libxposed.api.XposedModule;

public final class WeTypeModule extends XposedModule {
    private static final String TAG = "WeTypeDesktop";
    static final String TARGET = "com.tencent.wetype";
    private static final long VOICE_FINISH_POLL_MS = 25L;
    private static final long VOICE_FINISH_TIMEOUT_MS = 1500L;
    private static final long VOICE_INDICATOR_REVEAL_DELAY_MS = 200L;
    private static final long VOICE_INDICATOR_DISMISS_DELAY_MS = 200L;
    static final int VOICE_CAPSULE_BOTTOM_DP = 132;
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
    private final AtomicInteger touchLogs = new AtomicInteger();
    private final AtomicInteger gridLogs = new AtomicInteger();
    private final Object voiceLock = new Object();
    private final VoiceActivityDetector voiceActivity = new VoiceActivityDetector();
    private int voiceGeneration;
    private boolean voiceArmed;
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

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        String loaded = "API 102 module 1.0.26 loaded: " + param.getProcessName()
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
            installViewHook();
            installHooks(param.getClassLoader());
            Log.i(TAG, "Hardware candidate hooks installed; scale=0.65; styled=true; widthFix=true; look=desktop");
            log(Log.INFO, TAG, "Hardware candidate hooks installed; scale=0.65; styled=true; widthFix=true; look=desktop");
        } catch (Throwable e) {
            Log.e(TAG, "Unsupported WeType layout; expected version 4.0.2", e);
            log(Log.ERROR, TAG, "Unsupported WeType layout; expected version 4.0.2", e);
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
            Object result = chain.proceed();
            if (candidate.isInstance(chain.getThisObject())) {
                View view = (View) chain.getThisObject();
                if (view.getParent() instanceof ScaledCandidateLayout wrapper) {
                    wrapper.setVisibility((Integer) chain.getArg(0));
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
            Region region = new Region();
            int[] location = new int[2];
            StringBuilder detail = new StringBuilder();
            for (int i = 0; i < root.getChildCount(); i++) {
                View child = root.getChildAt(i);
                wrapped |= child instanceof ScaledCandidateLayout;
                if (child.getVisibility() == View.VISIBLE) {
                    child.getLocationInWindow(location);
                    Rect rect = new Rect(location[0], location[1],
                            location[0] + child.getMeasuredWidth(),
                            location[1] + child.getMeasuredHeight());
                    region.op(rect, Region.Op.UNION);
                    detail.append(child.getClass().getSimpleName()).append('=')
                            .append(rect.toShortString()).append(' ');
                }
            }
            if (touchLogs.getAndIncrement() < 6) {
                Log.i(TAG, "Touch region: wrapped=" + wrapped
                        + "; bounds=" + region.getBounds().toShortString()
                        + "; " + detail);
            }
            return wrapped ? region : chain.proceed();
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
        installVoiceHooks(loader);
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

            hook(onKeyDown).setId("voice-ctrl-down").intercept(chain -> {
                try {
                    handleVoiceKeyDown((InputMethodService) chain.getThisObject(),
                            ((Number) chain.getArg(0)).intValue(),
                            (KeyEvent) chain.getArg(1));
                } catch (Throwable e) {
                    Log.w(TAG, "Voice shortcut key down skipped", e);
                }
                return chain.proceed();
            });

            hook(onKeyUp).setId("voice-ctrl-up").intercept(chain -> {
                try {
                    handleVoiceKeyUp(((Number) chain.getArg(0)).intValue());
                } catch (Throwable e) {
                    Log.w(TAG, "Voice shortcut key up skipped", e);
                }
                return chain.proceed();
            });

            hook(onFinishInputView).setId("voice-input-finish").intercept(chain -> {
                try {
                    cancelVoice("finish-input-view");
                } catch (Throwable e) {
                    Log.w(TAG, "Voice shortcut finish cleanup skipped", e);
                }
                return chain.proceed();
            });

            hook(onWindowHidden).setId("voice-window-hidden").intercept(chain -> {
                try {
                    cancelVoice("window-hidden");
                } catch (Throwable e) {
                    Log.w(TAG, "Voice shortcut hide cleanup skipped", e);
                }
                return chain.proceed();
            });

            deoptimize(onKeyDown);
            deoptimize(onKeyUp);
            deoptimize(onFinishInputView);
            deoptimize(onWindowHidden);
            Log.i(TAG, "Voice shortcut hooks installed; key=CTRL_LEFT; scene=keyboard");
            installVoiceAudioHook(loader);
        } catch (Throwable e) {
            Log.e(TAG, "Voice shortcut hooks failed", e);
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
                                voiceReleased = false;
                            } else if (voiceReleased) {
                                voiceGeneration++;
                                voiceArmed = false;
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

    private void handleVoiceKeyDown(InputMethodService service, int keyCode, KeyEvent event)
            throws Throwable {
        if (keyCode != KeyEvent.KEYCODE_CTRL_LEFT) {
            if (!isModifierKey(keyCode)) {
                cancelVoice("other-key");
            }
            return;
        }
        if (event == null || event.getRepeatCount() > 0) {
            return;
        }
        synchronized (voiceLock) {
            if (voiceArmed) {
                return;
            }
        }
        if (event.isShiftPressed() || event.isAltPressed() || event.isMetaPressed()) {
            return;
        }
        EditorInfo editor = service.getCurrentInputEditorInfo();
        InputConnection connection = service.getCurrentInputConnection();
        if (editor == null || connection == null || editor.inputType == InputType.TYPE_NULL) {
            return;
        }
        Object manager = voiceManager.get(null);
        if (manager == null) {
            return;
        }
        if (isVoiceBusy()) {
            Log.i(TAG, "Voice shortcut skipped: voice already active");
            return;
        }
        int generation;
        synchronized (voiceLock) {
            generation = ++voiceGeneration;
            voiceArmed = true;
            voiceStarted = false;
            voiceReleased = false;
            voiceEndPending = false;
            voiceActivity.reset();
            voiceWaveActive = false;
            voiceAudioFrames = 0;
        }
        boolean hardware = isHardwareMode();
        if (!hardware) {
            activateHardwareMode();
            hardware = isHardwareMode();
        }
        showVoiceIndicator(service);
        Log.i(TAG, "Voice shortcut down: hardware=" + hardware);
        try {
            voiceStart.invoke(manager, service, voiceScene, false, false, 0L,
                    createVoiceCallback(generation));
        } catch (Throwable e) {
            boolean current;
            synchronized (voiceLock) {
                current = generation == voiceGeneration;
                if (current) {
                    voiceArmed = false;
                    voiceStarted = false;
                    voiceReleased = false;
                }
            }
            if (current) {
                hideVoiceIndicator();
            }
            throw e;
        }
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

    private void handleVoiceKeyUp(int keyCode) {
        if (keyCode != KeyEvent.KEYCODE_CTRL_LEFT) {
            return;
        }
        boolean finish = false;
        synchronized (voiceLock) {
            if (!voiceArmed && !voiceStarted) {
                return;
            }
            voiceReleased = true;
            if (voiceStarted) {
                voiceGeneration++;
                voiceArmed = false;
                voiceStarted = false;
                voiceReleased = false;
                finish = true;
            }
        }
        hideVoiceIndicatorDelayed();
        if (finish) {
            requestVoiceEnd(false);
        }
    }

    private void cancelVoice(String reason) {
        boolean engaged;
        synchronized (voiceLock) {
            engaged = voiceArmed || voiceStarted;
            if (engaged) {
                voiceGeneration++;
                voiceArmed = false;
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
        synchronized (voiceLock) {
            wave = voiceWaveActive;
        }
        if (voiceIndicatorView != null) {
            if (voiceIndicatorView.getParent() != null) {
                voiceIndicatorView.reveal();
                voiceIndicatorView.setWaveActive(wave);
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
        float padPx = capsuleHeight * VoiceCapsuleMotion.SHADOW_PADDING_FACTOR;
        int width = Math.round(capsuleWidth + 2f * padPx);
        int height = Math.round(capsuleHeight + 2f * padPx);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                width, height, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        params.bottomMargin = Math.round(VOICE_CAPSULE_BOTTOM_DP * density - padPx);
        VoiceIndicatorView indicator = new VoiceIndicatorView(
                service, loadVoiceMicIcon(), capsuleWidth, capsuleHeight);
        try {
            ((FrameLayout) decor).addView(indicator, params);
            voiceIndicatorView = indicator;
            indicator.reveal();
            indicator.setWaveActive(wave);
            Log.i(TAG, "Voice capsule shown; size=" + capsuleWidth + "x" + capsuleHeight
                    + "px; bar=" + barWidth + "x" + barHeight
                    + "; bottom=" + VOICE_CAPSULE_BOTTOM_DP + "dp");
        } catch (Throwable e) {
            Log.w(TAG, "Voice indicator show skipped", e);
        }
    }

    private void animateVoiceIndicatorOut() {
        VoiceIndicatorView indicator = voiceIndicatorView;
        if (indicator == null) {
            return;
        }
        if (indicator.getParent() == null) {
            voiceIndicatorView = null;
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
            Log.i(TAG, "Voice capsule hidden");
        });
    }

    private Bitmap loadVoiceMicIcon() {
        if (voiceMicIcon != null) {
            return voiceMicIcon;
        }
        try (ZipFile zip = new ZipFile(getModuleApplicationInfo().sourceDir)) {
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
                    if (Boolean.TRUE.equals(hardwareViewCreation.get())) {
                        hardwareAdapters.add(chain.getThisObject());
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
                    boolean hardware = hardwareAdapters.contains(chain.getThisObject());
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
                        if (colorLogs.getAndIncrement() < 6) {
                            Log.i(TAG, "Text color: slot=" + (id == orderId ? "order" : "text")
                                    + "; original=" + original + "; mode=dark");
                        }
                        return original;
                    }
                    if (id == orderId) {
                        if (CandidateLook.isLight(original)) {
                            return original;
                        }
                        if (colorLogs.getAndIncrement() < 6) {
                            Log.i(TAG, "Text color: slot=order; original=" + original
                                    + "; styled=" + CandidateLook.ORDER_TEXT_COLOR);
                        }
                        return CandidateLook.ORDER_TEXT_COLOR;
                    }
                    if (CandidateLook.isLight(original)) {
                        return original;
                    }
                    if (colorLogs.getAndIncrement() < 6) {
                        Log.i(TAG, "Text color: slot=text; original=" + original
                                + "; styled=" + CandidateLook.MAIN_TEXT_COLOR);
                    }
                    return CandidateLook.MAIN_TEXT_COLOR;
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
        Log.i(TAG, "Candidate container wrapped: " + params.width + "px");
        log(Log.INFO, TAG, "Candidate container wrapped: " + params.width + "px");
    }
}
