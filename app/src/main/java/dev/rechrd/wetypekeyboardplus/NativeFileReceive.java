package dev.rechrd.wetypekeyboardplus;

import android.app.Application;
import android.content.Context;
import android.content.res.XmlResourceParser;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.util.Log;
import android.util.Xml;
import android.view.View;
import android.widget.TextView;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Adapter for WeType's existing receive controller. The host handles connections and file storage. */
final class NativeFileReceive {
    record Visuals(View connecting, Drawable device, TextView progress, View complete,
            Runnable speedUpRipples, Runnable stopRipples, Runnable playComplete) {}

    record Snapshot(Status status, int percent) {}
    private static final Runnable NO_ANIMATION = () -> {};

    enum Status {
        CONNECTING("正在连接", false),
        WAITING("等待对方发送", false),
        RECEIVING("正在接收文件", false),
        COMPLETE("已接收", true),
        FAILED("文件接收未完成", true);

        final String text;
        final boolean terminal;

        Status(String text, boolean terminal) {
            this.text = text;
            this.terminal = terminal;
        }
    }

    private final Object store;
    private final Object model;
    private final Method clear;
    private final Method start;
    private final Method shutdown;
    private final Method stateValue;
    private final Object stateFlow;
    private final Method phase;
    private final Method tasks;
    private final Method batchDirection;
    private final Method taskStatus;
    private final Method uploading;
    private final Method savingMedia;
    private final Method batchProgress;
    private final Constructor<?> animation;
    private boolean started;
    private boolean closed;

    NativeFileReceive(Application application, ClassLoader loader) throws ReflectiveOperationException {
        String host = WeTypeModule.TARGET + ".plugin.hld.ui.filetransfer.";
        Class<?> modelClass = Class.forName(host + "M0", false, loader);
        Class<?> storeClass = Class.forName("androidx.lifecycle.S", false, loader);
        Class<?> baseModel = Class.forName("androidx.lifecycle.N", false, loader);
        Class<?> fileTask = Class.forName(host + "r1", false, loader);
        Method state = modelClass.getMethod("o2");
        stateValue = state.getReturnType().getMethod("getValue");
        Class<?> stateClass = Class.forName(host + "F", false, loader);
        phase = stateClass.getMethod("c");
        tasks = stateClass.getMethod("s");
        batchDirection = stateClass.getMethod("h");
        taskStatus = fileTask.getMethod("k");
        uploading = fileTask.getMethod("n");
        savingMedia = fileTask.getMethod("m");
        batchProgress = Class.forName(host + "o", false, loader).getMethod("d", List.class);
        animation = Class.forName(host + "FileTransferConnectingGraphicView", false, loader)
                .getConstructor(Context.class, AttributeSet.class);
        start = modelClass.getMethod("o3", String.class, Integer.class, String.class, Long.class,
                boolean.class);
        shutdown = modelClass.getMethod("n3");
        clear = storeClass.getMethod("a");
        Method put = storeClass.getMethod("d", String.class, baseModel);
        store = storeClass.getConstructor().newInstance();
        model = modelClass.getConstructor(Application.class).newInstance(application);
        put.invoke(store, "floating-file-receive", model);
        stateFlow = state.invoke(model);
    }

    void start(String invitation, Integer platform, String sender, Long senderId)
            throws ReflectiveOperationException {
        start.invoke(model, invitation, platform, sender, senderId, false);
        started = true;
    }

    Visuals createVisuals(Context context, Integer platform) {
        TextView progress = new TextView(context);
        progress.setTextSize(18);
        progress.setTextColor(CandidateLook.PILL_COLOR);
        try {
            progress.setTypeface(Typeface.createFromAsset(context.getAssets(), "fonts/WeReadLS-Medium.otf"));
            progress.setTextColor(hostColor(context,
                    CandidateLook.isDark(context) ? "ime_color_14_dark" : "ime_color_14_light"));
        } catch (RuntimeException error) {
            Log.w("WeTypeDesktop", "Native file transfer progress styling unavailable");
        }
        View connecting = null;
        Runnable speedUp = NO_ANIMATION;
        Runnable stop = NO_ANIMATION;
        try {
            connecting = createRipple(context);
            applyRippleColor(connecting, rippleCenterColor(CandidateLook.isDark(context)));
            Class<?> ripple = animation.getDeclaringClass();
            speedUp = action(ripple.getMethod("setRippleTiming", long.class), connecting, 1000L);
            stop = action(ripple.getMethod("f"), connecting);
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w("WeTypeDesktop", "Native file transfer ripple unavailable: " + error.getClass().getSimpleName());
        }
        Drawable device = null;
        try {
            String deviceAsset = switch (platform == null ? 0 : platform) {
                case 5, 6 -> "icon_transfer_equipment_pc";
                case 2 -> "icon_transfer_equipment_iphone";
                default -> "icon_transfer_equipment_android";
            };
            int deviceId = context.getResources().getIdentifier(deviceAsset, "drawable", WeTypeModule.TARGET);
            if (deviceId != 0) {
                device = context.getResources().getDrawable(deviceId, context.getTheme());
            }
        } catch (RuntimeException error) {
            Log.w("WeTypeDesktop", "Native file transfer equipment icon unavailable");
        }
        View complete = null;
        Runnable play = NO_ANIMATION;
        try {
            ClassLoader loader = animation.getDeclaringClass().getClassLoader();
            Class<?> lottie = Class.forName("com.airbnb.lottie.LottieAnimationView", false, loader);
            int completionId = context.getResources().getIdentifier(
                    "file_transfer_complete", "raw", WeTypeModule.TARGET);
            if (completionId != 0) {
                View completion = (View) lottie.getConstructor(Context.class).newInstance(context);
                lottie.getMethod("setAnimation", int.class).invoke(completion, completionId);
                lottie.getMethod("setRepeatCount", int.class).invoke(completion, 0);
                play = action(lottie.getMethod("v"), completion);
                complete = completion;
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w("WeTypeDesktop", "Native file transfer completion animation unavailable");
        }
        return new Visuals(connecting, device, progress, complete, speedUp, stop, play);
    }

    private View createRipple(Context context) throws ReflectiveOperationException {
        ClassLoader loader = animation.getDeclaringClass().getClassLoader();
        Class<?> layouts = Class.forName(WeTypeModule.TARGET + ".plugin.hld.t", false, loader);
        int layoutId = layouts.getField("ime_file_transfer_ui").getInt(null);
        try (XmlResourceParser layout = context.getResources().getLayout(layoutId)) {
            for (int event = layout.getEventType(); event != XmlPullParser.END_DOCUMENT; event = layout.next()) {
                if (event == XmlPullParser.START_TAG && animation.getDeclaringClass().getName().equals(layout.getName())) {
                    return (View) animation.newInstance(context, Xml.asAttributeSet(layout));
                }
            }
        } catch (IOException | XmlPullParserException error) {
            throw new ReflectiveOperationException("WeType file transfer animation layout", error);
        }
        return (View) animation.newInstance(context, null);
    }

    private static void applyRippleColor(View connecting, int color) {
        try {
            Class<?> ripple = connecting.getClass();
            var ringColor = ripple.getDeclaredField("c");
            var centerPaint = ripple.getDeclaredField("b");
            ringColor.setAccessible(true);
            centerPaint.setAccessible(true);
            // Native fading blends each disk toward the panel. Using the center color
            // for every disk keeps overlapping waves within the same gray range.
            ringColor.setInt(connecting, color);
            ((Paint) centerPaint.get(connecting)).setColor(color);
        } catch (ReflectiveOperationException | RuntimeException error) {
            Log.w("WeTypeDesktop", "Native file transfer ripple kept its default colors");
        }
    }

    static int rippleCenterColor(boolean dark) {
        return dark ? 0xFF323232 : 0xFFF2F2F2;
    }

    private static int hostColor(Context context, String asset) {
        int id = context.getResources().getIdentifier(asset, "color", WeTypeModule.TARGET);
        return id == 0 ? CandidateLook.PILL_COLOR : context.getColor(id);
    }

    private static Runnable action(Method method, Object view, Object... args) {
        return () -> {
            try {
                method.invoke(view, args);
            } catch (ReflectiveOperationException | RuntimeException error) {
                Log.w("WeTypeDesktop", "Native file transfer animation update unavailable");
            }
        };
    }

    Snapshot snapshot() throws ReflectiveOperationException {
        Object state = stateValue.invoke(stateFlow);
        String connection = ((Enum<?>) phase.invoke(state)).name();
        List<Object> incoming = new ArrayList<>();
        boolean receiving = false;
        boolean failed = false;
        for (Object task : (List<?>) tasks.invoke(state)) {
            if (Boolean.TRUE.equals(uploading.invoke(task))) {
                continue;
            }
            incoming.add(task);
            String status = ((Enum<?>) taskStatus.invoke(task)).name();
            receiving |= "Waiting".equals(status) || "Transferring".equals(status)
                    || Boolean.TRUE.equals(savingMedia.invoke(task));
            failed |= "Failed".equals(status) || "Canceled".equals(status);
        }
        Status status = displayStatus(connection, !incoming.isEmpty(), receiving, failed,
                Boolean.FALSE.equals(batchDirection.invoke(state)));
        int percent = status == Status.RECEIVING ? (int) batchProgress.invoke(null, incoming) : 0;
        return new Snapshot(status, percent);
    }

    static Status displayStatus(String connection, boolean hasIncoming, boolean receiving,
            boolean failed, boolean batchFinished) {
        if ("ERROR".equals(connection)) {
            return Status.FAILED;
        }
        if (receiving) {
            return Status.RECEIVING;
        }
        if (hasIncoming && batchFinished) {
            return failed ? Status.FAILED : Status.COMPLETE;
        }
        return "CONNECTED".equals(connection) ? Status.WAITING : Status.CONNECTING;
    }

    void close() throws ReflectiveOperationException {
        if (closed) {
            return;
        }
        closed = true;
        try {
            if (started) {
                shutdown.invoke(model);
            }
        } finally {
            clear.invoke(store);
        }
    }
}
