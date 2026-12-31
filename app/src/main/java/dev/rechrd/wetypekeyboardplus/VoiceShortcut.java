package dev.rechrd.wetypekeyboardplus;

import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

record VoiceShortcut(List<Integer> keys) {
    static final VoiceShortcut TAP_DEFAULT = new VoiceShortcut(List.of(KeyEvent.KEYCODE_TAB));
    static final VoiceShortcut HOLD_DEFAULT = new VoiceShortcut(List.of(KeyEvent.KEYCODE_CTRL_LEFT));

    VoiceShortcut {
        keys = List.copyOf(keys);
    }

    boolean valid() {
        return !keys.isEmpty() && functionKey(keys.get(0))
                && keys.stream().allMatch(key -> key > 0 && key <= KeyEvent.getMaxKeyCode())
                && keys.stream().distinct().count() == keys.size();
    }

    boolean startsWith(List<Integer> prefix) {
        return keys.size() >= prefix.size() && keys.subList(0, prefix.size()).equals(prefix);
    }

    boolean conflictsWith(VoiceShortcut other) {
        return other != null && (startsWith(other.keys) || other.startsWith(keys));
    }

    String encode() {
        StringJoiner value = new StringJoiner(",");
        for (int key : keys) {
            value.add(Integer.toString(key));
        }
        return value.toString();
    }

    static VoiceShortcut read(String value, VoiceShortcut fallback) {
        if (value == null) {
            return fallback;
        }
        if (value.isEmpty()) {
            return null;
        }
        try {
            List<Integer> keys = new ArrayList<>();
            for (String part : value.split(",", -1)) {
                keys.add(Integer.parseInt(part));
            }
            VoiceShortcut shortcut = new VoiceShortcut(keys);
            return shortcut.valid() ? shortcut : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    String label(boolean mac) {
        StringJoiner label = new StringJoiner(" + ");
        for (int key : keys) {
            label.add(keyLabel(key, mac));
        }
        return label.toString();
    }

    private static String keyLabel(int key, boolean mac) {
        return switch (key) {
            case KeyEvent.KEYCODE_CTRL_LEFT -> mac ? "左 ⌃" : "左 Ctrl";
            case KeyEvent.KEYCODE_CTRL_RIGHT -> mac ? "右 ⌃" : "右 Ctrl";
            case KeyEvent.KEYCODE_SHIFT_LEFT -> mac ? "左 ⇧" : "左 Shift";
            case KeyEvent.KEYCODE_SHIFT_RIGHT -> mac ? "右 ⇧" : "右 Shift";
            case KeyEvent.KEYCODE_ALT_LEFT -> mac ? "左 ⌥" : "左 Alt";
            case KeyEvent.KEYCODE_ALT_RIGHT -> mac ? "右 ⌥" : "右 Alt";
            case KeyEvent.KEYCODE_META_LEFT -> mac ? "左 ⌘" : "左 Win";
            case KeyEvent.KEYCODE_META_RIGHT -> mac ? "右 ⌘" : "右 Win";
            case KeyEvent.KEYCODE_TAB -> mac ? "⇥" : "Tab";
            case KeyEvent.KEYCODE_ESCAPE -> mac ? "⎋" : "Esc";
            case KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> mac ? "↩" : "Enter";
            case KeyEvent.KEYCODE_DEL -> mac ? "⌫" : "Backspace";
            case KeyEvent.KEYCODE_FORWARD_DEL -> mac ? "⌦" : "Delete";
            case KeyEvent.KEYCODE_SPACE -> mac ? "␣" : "Space";
            case KeyEvent.KEYCODE_DPAD_LEFT -> "←";
            case KeyEvent.KEYCODE_DPAD_RIGHT -> "→";
            case KeyEvent.KEYCODE_DPAD_UP -> "↑";
            case KeyEvent.KEYCODE_DPAD_DOWN -> "↓";
            default -> KeyEvent.keyCodeToString(key).replaceFirst("^KEYCODE_", "")
                    .replace('_', ' ');
        };
    }

    static int modifierFlag(int key) {
        return switch (key) {
            case KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT -> KeyEvent.META_CTRL_ON;
            case KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> KeyEvent.META_SHIFT_ON;
            case KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT -> KeyEvent.META_ALT_ON;
            case KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT -> KeyEvent.META_META_ON;
            case KeyEvent.KEYCODE_SYM -> KeyEvent.META_SYM_ON;
            default -> 0;
        };
    }

    static boolean functionKey(int key) {
        return (key >= KeyEvent.KEYCODE_F1 && key <= KeyEvent.KEYCODE_F12)
                || switch (key) {
                    case KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT,
                            KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT,
                            KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT,
                            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT,
                            KeyEvent.KEYCODE_CAPS_LOCK, KeyEvent.KEYCODE_NUM_LOCK, KeyEvent.KEYCODE_SCROLL_LOCK,
                            KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
                            KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_FORWARD_DEL,
                            KeyEvent.KEYCODE_INSERT, KeyEvent.KEYCODE_MOVE_HOME, KeyEvent.KEYCODE_MOVE_END,
                            KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_SYSRQ,
                            KeyEvent.KEYCODE_BREAK, KeyEvent.KEYCODE_FUNCTION, KeyEvent.KEYCODE_MENU,
                            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP,
                            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER -> true;
                    default -> false;
                };
    }
}
