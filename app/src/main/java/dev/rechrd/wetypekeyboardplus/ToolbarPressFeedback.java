package dev.rechrd.wetypekeyboardplus;

/** Visual-only touch state, independent of the existing tap and drag dispatch. */
final class ToolbarPressFeedback {
    static final int NONE = -1;
    static final int LOGO = -2;
    private int target = NONE;
    private int visualTarget = NONE;
    private float alpha;

    int target() {
        return target;
    }

    int visualTarget() {
        return visualTarget;
    }

    float alpha() {
        return alpha;
    }

    float targetAlpha() {
        return target == NONE ? 0f : 1f;
    }

    boolean begin(int hit) {
        if (!setTarget(hit)) {
            return false;
        }
        if (hit != NONE && visualTarget != hit) {
            // Never keep a halo on two buttons. A repeat press on the same
            // button instead reverses the current fade from its displayed alpha.
            visualTarget = hit;
            alpha = 0f;
        }
        return true;
    }

    void setAlpha(float value) {
        alpha = Math.max(0f, Math.min(1f, value));
    }

    void finishFade() {
        alpha = targetAlpha();
        if (target == NONE) {
            visualTarget = NONE;
        }
    }

    boolean reset() {
        boolean changed = target != NONE || visualTarget != NONE || alpha != 0f;
        target = NONE;
        visualTarget = NONE;
        alpha = 0f;
        return changed;
    }

    boolean move(int hit, boolean dragging) {
        if (dragging || hit != target) {
            return clear();
        }
        return false;
    }

    boolean clear() {
        return setTarget(NONE);
    }

    private boolean setTarget(int next) {
        if (next == target) {
            return false;
        }
        target = next;
        return true;
    }
}
