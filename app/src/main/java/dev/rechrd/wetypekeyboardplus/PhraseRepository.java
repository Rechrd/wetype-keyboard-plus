package dev.rechrd.wetypekeyboardplus;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Read-only access to the host's native phrase list, in its actual display order.
 * WeType 4.0.2: customphrase.PhrasePageCache (r) uses i0.Z2()/i0.Y2(offset, limit).
 * Keep the JNI calls on the IME UI thread, as the host's page cache does. */
final class PhraseRepository {
    static final int PAGE_SIZE = 50;
    static final int TEXT = 0;
    static final int IMAGE = 1;

    static final class Entry {
        final int kind;
        final String text;

        Entry(int kind, String words) {
            this.kind = kind;
            // Never retain image data, file paths, thumbnails, IDs, or shortcut keys.
            text = kind == TEXT && words != null && !words.isEmpty() ? words : null;
        }

        boolean selectable() {
            return text != null;
        }

        String displayText() {
            if (selectable()) {
                return text;
            }
            if (kind == IMAGE) {
                return "图片常用语（暂不支持输入）";
            }
            return kind == TEXT ? "空常用语（无法输入）" : "此类型常用语暂不支持";
        }
    }

    interface Reader {
        int count() throws Exception;
        List<Entry> page(int offset, int limit) throws Exception;
    }

    /** One step per frame means a long list does not make one large JNI call.
     * A changing count or malformed page is an error, not an empty/truncated list. */
    static final class LoadSession {
        private final Reader reader;
        private final List<Entry> entries = new ArrayList<>();
        private int count = -1;
        private boolean done;
        private boolean successful;

        LoadSession(Reader reader) {
            this.reader = reader;
        }

        boolean next() {
            if (done) {
                return false;
            }
            try {
                if (count < 0) {
                    count = reader.count();
                    if (count < 0) {
                        throw new IllegalStateException();
                    }
                    // Like PhrasePageCache, trust total_cnt only after the ready
                    // and non-null stats checks. Do not request an out-of-range
                    // page when the count is zero; the host never does so.
                }
                if (entries.size() < count) {
                    int size = Math.min(PAGE_SIZE, count - entries.size());
                    List<Entry> page = reader.page(entries.size(), size);
                    if (page == null || page.size() != size) {
                        throw new IllegalStateException();
                    }
                    for (Entry entry : page) {
                        if (entry == null) {
                            throw new IllegalStateException();
                        }
                    }
                    entries.addAll(page);
                }
                if (entries.size() < count) {
                    return true;
                }
                if (reader.count() != count) {
                    throw new IllegalStateException();
                }
                successful = true;
            } catch (Throwable ignored) {
                // Do not log exceptions/payloads that could include phrase content.
                entries.clear();
            }
            done = true;
            return false;
        }

        boolean successful() {
            return done && successful;
        }

        List<Entry> entries() {
            return successful() ? Collections.unmodifiableList(entries)
                    : Collections.emptyList();
        }

        void cancel() {
            successful = false;
            done = true;
            entries.clear();
        }
    }

    private final ClassLoader loader;
    private Object model;
    private Method ready;
    private Method stats;
    private Method page;
    private Method clearComposition;
    private Field totalCount;
    private Field words;
    private Field kind;
    private Class<?> infoType;
    private Class<?> statsType;

    PhraseRepository(ClassLoader loader) {
        this.loader = loader;
    }

    private void resolve() throws ReflectiveOperationException {
        if (model != null) {
            return;
        }
        Class<?> modelType = Class.forName("com.tencent.wetype.plugin.hld.model.i0",
                false, loader);
        Class<?> info = Class.forName("com.tencent.wxhld.info.UserHotWordInfo",
                false, loader);
        Class<?> stat = Class.forName("com.tencent.wxhld.info.UserHotWordStats",
                false, loader);
        ready = modelType.getDeclaredMethod("t3");
        stats = modelType.getDeclaredMethod("Z2");
        page = modelType.getDeclaredMethod("Y2", int.class, int.class);
        clearComposition = modelType.getDeclaredMethod("a5");
        totalCount = stat.getField("total_cnt");
        words = info.getField("words");
        kind = info.getField("kind");
        infoType = info;
        statsType = stat;
        model = modelType.getDeclaredField("a").get(null);
        if (model == null) {
            throw new IllegalStateException();
        }
    }

    private void requireReady() throws ReflectiveOperationException {
        resolve();
        if (!Boolean.TRUE.equals(ready.invoke(model))) {
            throw new IllegalStateException();
        }
    }

    LoadSession beginLoad() {
        return new LoadSession(new Reader() {
            @Override
            public int count() throws ReflectiveOperationException {
                requireReady();
                Object value = stats.invoke(model);
                if (!statsType.isInstance(value)) {
                    throw new IllegalStateException();
                }
                return totalCount.getInt(value);
            }

            @Override
            public List<Entry> page(int offset, int limit) throws ReflectiveOperationException {
                requireReady();
                Object value = page.invoke(model, offset, limit);
                if (value == null || value.getClass().getComponentType() != infoType) {
                    throw new IllegalStateException();
                }
                List<Entry> result = new ArrayList<>();
                for (int i = 0; i < Array.getLength(value); i++) {
                    Object item = Array.get(value, i);
                    if (!infoType.isInstance(item)) {
                        throw new IllegalStateException();
                    }
                    int itemKind = kind.getInt(item);
                    result.add(new Entry(itemKind,
                            itemKind == TEXT ? (String) words.get(item) : null));
                }
                return result;
            }
        });
    }

    /** Native phrase selection resets composing state before committing the text.
     * Do not call its reporting/usage history or UI/keyboard switch methods. */
    void clearComposition() throws ReflectiveOperationException {
        requireReady();
        clearComposition.invoke(model);
    }
}
