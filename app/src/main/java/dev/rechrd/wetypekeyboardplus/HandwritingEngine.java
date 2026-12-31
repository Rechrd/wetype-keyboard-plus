package dev.rechrd.wetypekeyboardplus;

import android.os.Handler;
import android.os.HandlerThread;
import android.util.Log;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.BiConsumer;

/** Owns a separate WeType session so handwriting does not change the live keyboard layout. */
final class HandwritingEngine {
    private static final String TAG = "WeTypeDesktop";
    record Point(float x, float y, int stroke, int elapsed) {}

    final Method batch;
    private final Constructor<?> config;
    private final Constructor<?> point;
    private final Class<?> lists;
    private final Field keyboardType, disableDictionary, x, y, stroke, time, iterator, cloudIterator, text;
    private final int handwritingType;
    private final Method alive, create, process, read, deleteIterator, destroy;
    private final Handler worker, main;
    private volatile long session;
    private volatile BiConsumer<Integer, List<String>> output;
    private volatile int revision;

    HandwritingEngine(ClassLoader loader, Handler main) throws ReflectiveOperationException {
        String prefix = "com.tencent.wxhld.";
        Class<?> api = Class.forName(prefix + "WxhldApi", false, loader);
        Class<?> configuration = Class.forName(prefix + "info.SessionConfig", false, loader);
        Class<?> pointType = Class.forName(prefix + "info.HandWritePoint", false, loader);
        Class<?> events = Class.forName(prefix + "info.BatchEmitEvent", false, loader);
        lists = Class.forName(prefix + "info.CandidateList", false, loader);
        Class<?> candidate = Class.forName(prefix + "info.Candidate", false, loader);
        batch = api.getDeclaredMethod("onBatchEvent", long.class, Array.newInstance(events, 0).getClass());
        handwritingType = Class.forName(prefix + "info.SessionConfig$KeyBoardType", false, loader)
                .getField("HAND_WRITING").getInt(null);
        config = configuration.getConstructor();
        keyboardType = configuration.getField("keyboard_type");
        disableDictionary = configuration.getField("disable_user_dict");
        point = pointType.getConstructor();
        x = pointType.getField("x");
        y = pointType.getField("y");
        stroke = pointType.getField("stroke");
        time = pointType.getField("time");
        iterator = lists.getField("newIterator");
        cloudIterator = lists.getField("cloudIterator");
        text = candidate.getField("text");
        alive = api.getMethod("is_alive");
        create = api.getMethod("create_session", configuration);
        process = api.getMethod("process_handwrite_input", long.class, Array.newInstance(pointType, 0).getClass());
        read = api.getMethod("candidate_get_n", long.class, int.class);
        deleteIterator = api.getMethod("delete_candidate_iterator", long.class);
        destroy = api.getMethod("destroy_session", long.class);
        this.main = main;
        HandlerThread thread = new HandlerThread("WeType handwriting");
        thread.start();
        worker = new Handler(thread.getLooper());
    }

    void recognize(List<Point> points, int revision, BiConsumer<Integer, List<String>> callback) {
        worker.post(() -> {
            try {
                if (session == 0) {
                    if (!Boolean.TRUE.equals(alive.invoke(null))) {
                        throw new IllegalStateException("Engine not ready");
                    }
                    Object settings = config.newInstance();
                    keyboardType.setInt(settings, handwritingType);
                    disableDictionary.setBoolean(settings, true);
                    session = (long) create.invoke(null, settings);
                    if (session == 0) {
                        throw new IllegalStateException("Handwriting session unavailable");
                    }
                }
                output = callback;
                this.revision = revision;
                Object input = Array.newInstance(point.getDeclaringClass(), points.size());
                for (int i = 0; i < points.size(); i++) {
                    Point sample = points.get(i);
                    Object entry = point.newInstance();
                    x.setFloat(entry, sample.x());
                    y.setFloat(entry, sample.y());
                    stroke.setInt(entry, sample.stroke());
                    time.setInt(entry, sample.elapsed());
                    Array.set(input, i, entry);
                }
                process.invoke(null, session, input);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                Log.w(TAG, "Floating handwriting recognition failed: " + error.getClass().getSimpleName());
                main.post(() -> callback.accept(revision, null));
            }
        });
    }

    boolean handleBatch(long id, Object events) {
        if (id == 0 || id != session) {
            return false;
        }
        BiConsumer<Integer, List<String>> callback = output;
        int request = revision;
        for (Object event : (Object[]) events) {
            if (!lists.isInstance(event)) {
                continue;
            }
            try {
                long local = iterator.getLong(event);
                long cloud = cloudIterator.getLong(event);
                worker.post(() -> {
                    try {
                        List<String> words = readCandidates(local);
                        if (callback != null && id == session) {
                            main.post(() -> callback.accept(request, words));
                        }
                    } finally {
                        releaseIterator(local);
                        if (cloud != local) {
                            releaseIterator(cloud);
                        }
                    }
                });
            } catch (IllegalAccessException error) {
                Log.w(TAG, "Floating handwriting candidates unavailable");
            }
        }
        return true;
    }

    private List<String> readCandidates(long handle) {
        LinkedHashSet<String> words = new LinkedHashSet<>();
        if (handle != 0) {
            try {
                Object[] results = (Object[]) read.invoke(null, handle, 12);
                if (results != null) {
                    for (Object result : results) {
                        if (result != null && text.get(result) instanceof String word && !word.isEmpty()) {
                            words.add(word);
                        }
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException error) {
                Log.w(TAG, "Floating handwriting candidates could not be read");
            }
        }
        return List.copyOf(words);
    }

    private void releaseIterator(long handle) {
        if (handle != 0) {
            try {
                deleteIterator.invoke(null, handle);
            } catch (ReflectiveOperationException | RuntimeException error) {
                Log.w(TAG, "Floating handwriting iterator could not be released");
            }
        }
    }

    void clear() {
        worker.post(() -> {
            output = null;
            if (session != 0) {
                try {
                    destroy.invoke(null, session);
                } catch (ReflectiveOperationException | RuntimeException error) {
                    Log.w(TAG, "Floating handwriting session could not be closed");
                } finally {
                    session = 0;
                }
            }
        });
    }
}
