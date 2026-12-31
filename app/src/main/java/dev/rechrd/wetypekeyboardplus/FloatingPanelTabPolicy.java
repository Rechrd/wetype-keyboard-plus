package dev.rechrd.wetypekeyboardplus;

import java.util.HashMap;
import java.util.Map;

/** Phrase and symbol panels own the whole Tab press, even if they close before key-up. */
final class FloatingPanelTabPolicy {
    enum Panel { NONE, CLIPBOARD, COMMON_PHRASES, SYMBOLS }
    enum Down { PASS, CONSUME_PHRASE, TOGGLE_SEGMENT, CONSUME_CLIPBOARD, NEXT_SYMBOL_CATEGORY, CONSUME_SYMBOL }

    private record Press(long downTime, Down repeatAction) {}

    private final Map<Long, Press> ownedPresses = new HashMap<>();

    private static long key(int deviceId, int scanCode) {
        return ((long) deviceId << 32) | (scanCode & 0xffffffffL);
    }

    Down onDown(Panel panel, int deviceId, int scanCode, long downTime, int repeat) {
        // Android's real hardware repeats share the first downTime, not eventTime.
        // A missing event is handled according to the panel without claiming a key.
        boolean identified = downTime >= 0;
        long key = key(deviceId, scanCode);
        if (identified) {
            Press owned = ownedPresses.get(key);
            if (repeat > 0 && owned != null && owned.downTime() == downTime) {
                return owned.repeatAction();
            }
            // A fresh down (or a newer repeat without its own observed down)
            // supersedes an abandoned press, so later ordinary Tabs are not lost.
            ownedPresses.remove(key);
        }
        if (panel == Panel.COMMON_PHRASES || panel == Panel.SYMBOLS) {
            Down repeatAction = panel == Panel.SYMBOLS ? Down.CONSUME_SYMBOL : Down.CONSUME_PHRASE;
            if (identified) {
                ownedPresses.put(key, new Press(downTime, repeatAction));
            }
            return panel == Panel.SYMBOLS && repeat == 0 ? Down.NEXT_SYMBOL_CATEGORY : repeatAction;
        }
        if (panel == Panel.CLIPBOARD) {
            return repeat == 0 ? Down.TOGGLE_SEGMENT : Down.CONSUME_CLIPBOARD;
        }
        return Down.PASS;
    }

    boolean onUp(Panel panel, int deviceId, int scanCode, long downTime) {
        if (downTime >= 0) {
            long key = key(deviceId, scanCode);
            Press owned = ownedPresses.get(key);
            if (owned != null && owned.downTime() == downTime) {
                ownedPresses.remove(key);
                return true;
            }
        }
        // Clipboard ups retain their previous host behavior. Any up delivered
        // while phrases or symbols are open must not transfer focus or trigger input.
        return panel == Panel.COMMON_PHRASES || panel == Panel.SYMBOLS;
    }
}
