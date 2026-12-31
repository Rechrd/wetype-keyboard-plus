package dev.rechrd.wetypekeyboardplus;

import org.junit.Test;

import static dev.rechrd.wetypekeyboardplus.FloatingPanelTabPolicy.Down.*;
import static dev.rechrd.wetypekeyboardplus.FloatingPanelTabPolicy.Panel.*;
import static org.junit.Assert.*;

public class FloatingPanelTabPolicyTest {
    private final FloatingPanelTabPolicy policy = new FloatingPanelTabPolicy();
    private static final int KEYBOARD = 7;
    private static final int TAB_SCAN = 15;
    private static final long PRESS = 100L;

    private FloatingPanelTabPolicy.Down down(FloatingPanelTabPolicy.Panel panel,
            long time, int repeat) {
        return policy.onDown(panel, KEYBOARD, TAB_SCAN, time, repeat);
    }

    private boolean up(FloatingPanelTabPolicy.Panel panel, long time) {
        return policy.onUp(panel, KEYBOARD, TAB_SCAN, time);
    }

    @Test
    public void commonPhrasesConsumesDownAndUpWithoutSegmentOrDismiss() {
        assertEquals(CONSUME_PHRASE, down(COMMON_PHRASES, PRESS, 0));
        assertTrue(up(COMMON_PHRASES, PRESS));
        assertEquals(CONSUME_PHRASE, down(COMMON_PHRASES, PRESS + 10, 0));
        assertTrue(up(COMMON_PHRASES, PRESS + 10));
    }

    @Test
    public void longPressAndAllRepeatsAreNoOpsInPhrases() {
        assertEquals(CONSUME_PHRASE, down(COMMON_PHRASES, PRESS, 0));
        for (int repeat = 1; repeat <= 100; repeat++) {
            assertEquals(CONSUME_PHRASE, down(COMMON_PHRASES, PRESS, repeat));
        }
        assertTrue(up(COMMON_PHRASES, PRESS));
    }

    @Test
    public void closingPhrasesWhileHoldingTabStillConsumesMatchingRepeatsAndUp() {
        assertEquals(CONSUME_PHRASE, down(COMMON_PHRASES, PRESS, 0));
        assertEquals(CONSUME_PHRASE, down(NONE, PRESS, 1));
        assertEquals(CONSUME_PHRASE, down(NONE, PRESS, 2));
        assertTrue(up(NONE, PRESS));
        assertEquals(PASS, down(NONE, PRESS + 1000, 0));
        assertFalse(up(NONE, PRESS + 1000));
    }

    @Test
    public void matchingUpAlsoConsumedAfterCloseWithoutAnyRepeat() {
        assertEquals(CONSUME_PHRASE, down(COMMON_PHRASES, PRESS, 0));
        // A canceled up is still the same physical press; flags are deliberately irrelevant.
        assertTrue(up(NONE, PRESS));
        assertFalse(up(NONE, PRESS));
    }

    @Test
    public void unrelatedNormalNewDownSupersedesMissingUp() {
        assertEquals(CONSUME_PHRASE, down(COMMON_PHRASES, PRESS, 0));
        assertEquals(PASS, down(NONE, PRESS + 30, 0));
        assertEquals(PASS, down(NONE, PRESS + 30, 1));
        assertFalse(up(NONE, PRESS + 30));
        assertFalse(up(NONE, PRESS));
    }

    @Test
    public void unrelatedKeyboardAndScanCodeDoNotConsumeTheirTabs() {
        assertEquals(CONSUME_PHRASE, down(COMMON_PHRASES, PRESS, 0));
        assertEquals(PASS, policy.onDown(NONE, 9, TAB_SCAN, PRESS, 0));
        assertFalse(policy.onUp(NONE, 9, TAB_SCAN, PRESS));
        assertEquals(PASS, policy.onDown(NONE, KEYBOARD, 16, PRESS, 0));
        assertFalse(policy.onUp(NONE, KEYBOARD, 16, PRESS));
        assertTrue(up(NONE, PRESS));
    }

    @Test
    public void multipleKeyboardsCanOwnIndependentPresses() {
        assertEquals(CONSUME_PHRASE, down(COMMON_PHRASES, PRESS, 0));
        assertEquals(CONSUME_PHRASE, policy.onDown(COMMON_PHRASES, 9, TAB_SCAN, PRESS, 0));
        assertTrue(policy.onUp(NONE, 9, TAB_SCAN, PRESS));
        assertTrue(up(NONE, PRESS));
    }

    @Test
    public void clipboardTabTogglesOnlyOnceAndKeepsPreviousKeyUpBehavior() {
        assertEquals(TOGGLE_SEGMENT, down(CLIPBOARD, PRESS, 0));
        assertEquals(CONSUME_CLIPBOARD, down(CLIPBOARD, PRESS, 1));
        assertEquals(CONSUME_CLIPBOARD, down(CLIPBOARD, PRESS, 2));
        assertFalse(up(CLIPBOARD, PRESS));
        assertEquals(TOGGLE_SEGMENT, down(CLIPBOARD, PRESS + 20, 0));
        assertFalse(up(CLIPBOARD, PRESS + 20));
    }

    @Test
    public void symbolTabAdvancesOnceAndOwnsThePressAfterClose() {
        assertEquals(NEXT_SYMBOL_CATEGORY, down(SYMBOLS, PRESS, 0));
        assertEquals(CONSUME_SYMBOL, down(SYMBOLS, PRESS, 1));
        assertEquals(CONSUME_SYMBOL, down(NONE, PRESS, 2));
        assertTrue(up(NONE, PRESS));
        assertEquals(PASS, down(NONE, PRESS + 10L, 0));
    }

    @Test
    public void switchingToClipboardWhileHoldingPhraseTabDoesNotToggleSegment() {
        assertEquals(CONSUME_PHRASE, down(COMMON_PHRASES, PRESS, 0));
        assertEquals(CONSUME_PHRASE, down(CLIPBOARD, PRESS, 1));
        assertTrue(up(CLIPBOARD, PRESS));
        assertEquals(TOGGLE_SEGMENT, down(CLIPBOARD, PRESS + 100, 0));
        assertFalse(up(CLIPBOARD, PRESS + 100));
    }

    @Test
    public void repeatFirstObservedWhilePhrasesOpenClaimsMatchingUp() {
        assertEquals(PASS, down(NONE, PRESS, 0));
        assertEquals(CONSUME_PHRASE, down(COMMON_PHRASES, PRESS, 1));
        assertTrue(up(NONE, PRESS));
    }

    @Test
    public void unmatchedKeyUpIsConsumedOnlyDuringActivePhrases() {
        assertTrue(up(COMMON_PHRASES, PRESS));
        assertFalse(up(CLIPBOARD, PRESS));
        assertFalse(up(NONE, PRESS));
    }

    @Test
    public void missingKeyEventNeverClaimsALaterNormalPress() {
        assertEquals(CONSUME_PHRASE, down(COMMON_PHRASES, -1L, 0));
        assertTrue(up(COMMON_PHRASES, -1L));
        assertFalse(up(NONE, -1L));
        assertEquals(PASS, down(NONE, PRESS, 0));
        assertFalse(up(NONE, PRESS));
    }
}
