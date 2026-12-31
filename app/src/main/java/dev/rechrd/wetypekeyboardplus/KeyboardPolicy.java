package dev.rechrd.wetypekeyboardplus;

/** Main-thread state for one IME. Restarting the same editor preserves a manual request. */
final class KeyboardPolicy {
    private boolean connected;
    private boolean manualSoft;

    boolean update(boolean attached, boolean freshEditor) {
        if (freshEditor || attached != connected) {
            reset();
        }
        connected = attached;
        return connected && !manualSoft;
    }

    boolean connected() {
        return connected;
    }

    void showSoftKeyboard() {
        manualSoft = connected;
    }

    void reset() {
        manualSoft = false;
    }
}
