package dev.rechrd.wetypekeyboardplus;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class KeyboardPolicyTest {
    private final KeyboardPolicy policy = new KeyboardPolicy();

    @Test public void softwareByDefaultWithoutHardware() {
        assertFalse(policy.update(false, true));
        assertFalse(policy.update(false, false));
    }

    @Test public void hardwareOnFirstFocusAndRestart() {
        assertTrue(policy.update(true, true));
        assertTrue(policy.update(true, false));
    }

    @Test public void manualChoiceSurvivesRestartButNotNewEditor() {
        policy.update(true, true);
        policy.showSoftKeyboard();
        assertFalse(policy.update(true, false));
        assertTrue(policy.update(true, true));
    }

    @Test public void hidingWindowEndsManualOverride() {
        policy.update(true, true);
        policy.showSoftKeyboard();
        policy.reset();
        assertTrue(policy.update(true, false));
    }

    @Test public void hotplugResetsManualOverride() {
        policy.update(false, true);
        assertTrue(policy.update(true, false));
        policy.showSoftKeyboard();
        assertFalse(policy.update(false, false));
        assertFalse(policy.connected());
        assertTrue(policy.update(true, false));
    }
}
