package dev.rechrd.wetypekeyboardplus;

import android.content.SharedPreferences;

record ModuleSettings(boolean expandedToolbar, boolean vMode, boolean smoothCorners, boolean macKeys,
                      boolean tapEnabled, VoiceShortcut tapShortcut,
                      boolean holdEnabled, VoiceShortcut holdShortcut) {
    static final String GROUP = "desktop_settings";
    static final String EXPANDED = "expanded_toolbar";
    static final String V_MODE = "v_mode";
    static final String SMOOTH = "smooth_corners";
    static final String MAC = "mac_keys";
    static final String TAP_ENABLED = "voice_tap_enabled";
    static final String HOLD_ENABLED = "voice_hold_enabled";
    static final String TAP_SHORTCUT = "voice_tap_key";
    static final String HOLD_SHORTCUT = "voice_hold_key";
    static final ModuleSettings DEFAULT = new ModuleSettings(false, true, true, true,
            false, VoiceShortcut.TAP_DEFAULT, true, VoiceShortcut.HOLD_DEFAULT);

    private static volatile ModuleSettings current = DEFAULT;

    static ModuleSettings current() {
        return current;
    }

    static void update(SharedPreferences prefs) {
        current = read(prefs);
    }

    static ModuleSettings read(SharedPreferences prefs) {
        if (prefs == null) {
            return DEFAULT;
        }
        return new ModuleSettings(prefs.getBoolean(EXPANDED, false), prefs.getBoolean(V_MODE, true),
                prefs.getBoolean(SMOOTH, true),
                prefs.getBoolean(MAC, true), prefs.getBoolean(TAP_ENABLED, false),
                VoiceShortcut.read(prefs.getString(TAP_SHORTCUT, null), VoiceShortcut.TAP_DEFAULT),
                prefs.getBoolean(HOLD_ENABLED, true),
                VoiceShortcut.read(prefs.getString(HOLD_SHORTCUT, null), VoiceShortcut.HOLD_DEFAULT));
    }

    VoiceShortcut activeTap() {
        return tapEnabled ? tapShortcut : null;
    }

    VoiceShortcut activeHold() {
        return holdEnabled ? holdShortcut : null;
    }
}
