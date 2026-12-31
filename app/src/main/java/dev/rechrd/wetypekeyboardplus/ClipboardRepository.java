package dev.rechrd.wetypekeyboardplus;

import android.util.Log;

import org.json.JSONArray;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class ClipboardRepository {
    interface LoadCallback {
        void onLoaded(List<Record> records);
    }

    static final class Record {
        final Object raw;
        final long id;
        final long createTime;
        final String content;
        final List<String> keyInfo;

        Record(Object raw, long id, long createTime, String content, List<String> keyInfo) {
            this.raw = raw;
            this.id = id;
            this.createTime = createTime;
            this.content = content;
            this.keyInfo = keyInfo;
        }
    }

    private static final String TAG = "WeTypeDesktop";

    private final ClassLoader loader;
    private boolean resolved;
    private Class<?> recordClass;
    private Object manager;
    private Object unitInstance;
    private Method loadMethod;
    private Method deleteMethod;
    private Method incrementUseMethod;
    private Method contentMethod;
    private Method idMethod;
    private Method createTimeMethod;
    private Method keyListMethod;
    private Method keyJsonMethod;

    ClipboardRepository(ClassLoader loader) {
        this.loader = loader;
    }

    private synchronized void resolve() throws Throwable {
        if (resolved) {
            return;
        }
        resolved = true;
        recordClass = Class.forName(WeTypeModule.TARGET
                + ".plugin.hld.clipboard.C", false, loader);
        Class<?> managerClass = Class.forName(WeTypeModule.TARGET
                + ".plugin.hld.clipboard.B", false, loader);
        manager = managerClass.getDeclaredField("a").get(null);
        loadMethod = managerClass.getDeclaredMethod("A", boolean.class,
                Class.forName("wc.l", false, loader));
        deleteMethod = managerClass.getDeclaredMethod("y", recordClass);
        incrementUseMethod = managerClass.getDeclaredMethod("I", recordClass);
        contentMethod = recordClass.getDeclaredMethod("a");
        idMethod = recordClass.getDeclaredMethod("f");
        createTimeMethod = recordClass.getDeclaredMethod("c");
        keyListMethod = recordClass.getDeclaredMethod("h");
        keyJsonMethod = recordClass.getDeclaredMethod("g");
        try {
            Class<?> unitClass = Class.forName("kotlin.Unit", false, loader);
            unitInstance = unitClass.getDeclaredField("INSTANCE").get(null);
        } catch (Throwable ignored) {
        }
    }

    void load(LoadCallback callback) {
        try {
            resolve();
            Class<?> functionClass = Class.forName("wc.l", false, loader);
            Object proxy = Proxy.newProxyInstance(loader, new Class<?>[]{functionClass},
                    (instance, method, args) -> {
                        if ("invoke".equals(method.getName()) && args != null
                                && args.length > 0) {
                            callback.onLoaded(convert(args[0]));
                            return unitInstance;
                        }
                        if ("toString".equals(method.getName())) {
                            return "ClipboardLoadCallback";
                        }
                        if ("hashCode".equals(method.getName())) {
                            return System.identityHashCode(instance);
                        }
                        if ("equals".equals(method.getName())) {
                            return instance == (args != null && args.length > 0 ? args[0] : null);
                        }
                        return null;
                    });
            loadMethod.invoke(manager, false, proxy);
        } catch (Throwable e) {
            Log.w(TAG, "Clipboard panel load unavailable", e);
            callback.onLoaded(Collections.emptyList());
        }
    }

    void delete(Record record) {
        if (record == null) {
            return;
        }
        try {
            resolve();
            deleteMethod.invoke(manager, record.raw);
        } catch (Throwable e) {
            Log.w(TAG, "Clipboard panel delete unavailable", e);
        }
    }

    void incrementUse(Record record) {
        if (record == null) {
            return;
        }
        try {
            resolve();
            incrementUseMethod.invoke(manager, record.raw);
        } catch (Throwable e) {
            Log.w(TAG, "Clipboard panel use count unavailable", e);
        }
    }

    List<String> segmentKeys(Object raw) {
        try {
            resolve();
            return readKeys(raw);
        } catch (Throwable e) {
            return Collections.emptyList();
        }
    }

    private List<Record> convert(Object value) {
        if (!(value instanceof List<?> list) || list.isEmpty()) {
            return Collections.emptyList();
        }
        List<Record> records = new ArrayList<>(list.size());
        for (Object item : list) {
            if (recordClass == null || !recordClass.isInstance(item)) {
                continue;
            }
            try {
                Object contentValue = contentMethod.invoke(item);
                String content = contentValue instanceof String ? (String) contentValue : "";
                Object idValue = idMethod.invoke(item);
                long id = idValue instanceof Number ? ((Number) idValue).longValue() : 0L;
                Object timeValue = createTimeMethod.invoke(item);
                long createTime = timeValue instanceof Number
                        ? ((Number) timeValue).longValue() : 0L;
                List<String> keys = readKeys(item);
                records.add(new Record(item, id, createTime, content, keys));
            } catch (Throwable e) {
                Log.w(TAG, "Clipboard panel item skipped", e);
            }
        }
        return records;
    }

    private List<String> readKeys(Object item) {
        List<String> result = new ArrayList<>();
        try {
            Object rawList = keyListMethod.invoke(item);
            if (rawList instanceof List<?> list) {
                for (Object key : list) {
                    if (key instanceof String text && !text.isEmpty()) {
                        result.add(text);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        if (result.isEmpty()) {
            try {
                Object rawJson = keyJsonMethod.invoke(item);
                if (rawJson instanceof String json && !json.isEmpty()) {
                    JSONArray array = new JSONArray(json);
                    for (int i = 0; i < array.length(); i++) {
                        Object key = array.opt(i);
                        if (key instanceof String text && !text.isEmpty()) {
                            result.add(text);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return result;
    }
}
