package dev.rechrd.wetypekeyboardplus;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ToolbarPressFeedbackTest {
    @Test
    public void everyIconAndCollapsedLogoCanShowFeedbackUntilRelease() {
        ToolbarPressFeedback feedback = new ToolbarPressFeedback();
        for (int target : new int[]{ToolbarPressFeedback.LOGO, 0, 1, 2, 3, 4, 5, 6}) {
            assertTrue(feedback.begin(target));
            assertEquals(target, feedback.target());
            assertFalse(feedback.move(target, false));
            assertTrue(feedback.clear());
            assertEquals(ToolbarPressFeedback.NONE, feedback.target());
        }
        assertFalse(feedback.begin(ToolbarPressFeedback.NONE));
    }

    @Test
    public void leavingOriginalButtonDoesNotHighlightAnotherOrRestartWithoutDown() {
        ToolbarPressFeedback feedback = new ToolbarPressFeedback();
        feedback.begin(5);
        assertTrue(feedback.move(6, false));
        assertEquals(ToolbarPressFeedback.NONE, feedback.target());
        assertFalse(feedback.move(5, false));
        assertEquals(ToolbarPressFeedback.NONE, feedback.target());
    }

    @Test
    public void draggingClearsEvenBeforeLeavingTheButton() {
        ToolbarPressFeedback feedback = new ToolbarPressFeedback();
        feedback.begin(ToolbarPressFeedback.LOGO);
        assertTrue(feedback.move(ToolbarPressFeedback.LOGO, true));
        assertEquals(ToolbarPressFeedback.NONE, feedback.target());
        feedback.begin(0);
        assertTrue(feedback.move(0, true));
        assertEquals(ToolbarPressFeedback.NONE, feedback.target());
    }

    @Test
    public void fadeRetainsVisualTargetAfterReleaseUntilFullyTransparent() {
        ToolbarPressFeedback feedback = new ToolbarPressFeedback();
        assertTrue(feedback.begin(5));
        assertEquals(5, feedback.visualTarget());
        assertEquals(0f, feedback.alpha(), 0f);
        assertEquals(1f, feedback.targetAlpha(), 0f);
        feedback.setAlpha(0.6f);
        assertTrue(feedback.clear());
        assertEquals(ToolbarPressFeedback.NONE, feedback.target());
        assertEquals(5, feedback.visualTarget());
        assertEquals(0f, feedback.targetAlpha(), 0f);
        feedback.setAlpha(0.2f);
        assertEquals(5, feedback.visualTarget());
        feedback.finishFade();
        assertEquals(ToolbarPressFeedback.NONE, feedback.visualTarget());
        assertEquals(0f, feedback.alpha(), 0f);
    }

    @Test
    public void repeatedPressOnSameButtonReversesFromCurrentAlpha() {
        ToolbarPressFeedback feedback = new ToolbarPressFeedback();
        feedback.begin(5);
        feedback.finishFade();
        feedback.clear();
        feedback.setAlpha(0.42f);
        assertTrue(feedback.begin(5));
        assertEquals(5, feedback.visualTarget());
        assertEquals(0.42f, feedback.alpha(), 0.0001f);
        assertEquals(1f, feedback.targetAlpha(), 0f);
        feedback.finishFade();
        assertEquals(1f, feedback.alpha(), 0f);
    }

    @Test
    public void rapidlySwitchingButtonsDiscardsOldVisualOnly() {
        ToolbarPressFeedback feedback = new ToolbarPressFeedback();
        feedback.begin(5);
        feedback.setAlpha(0.85f);
        feedback.clear();
        assertTrue(feedback.begin(6));
        assertEquals(6, feedback.target());
        assertEquals(6, feedback.visualTarget());
        assertEquals(0f, feedback.alpha(), 0f);
        feedback.setAlpha(0.4f);
        assertTrue(feedback.move(5, true));
        assertEquals(6, feedback.visualTarget());
        assertFalse(feedback.move(6, false));
        feedback.finishFade();
        assertEquals(ToolbarPressFeedback.NONE, feedback.visualTarget());
    }

    @Test
    public void resetClearsAnInterruptedFadeAndDisabledAnimationCanSettleImmediately() {
        ToolbarPressFeedback feedback = new ToolbarPressFeedback();
        feedback.begin(ToolbarPressFeedback.LOGO);
        feedback.setAlpha(0.3f);
        assertTrue(feedback.reset());
        assertEquals(ToolbarPressFeedback.NONE, feedback.target());
        assertEquals(ToolbarPressFeedback.NONE, feedback.visualTarget());
        assertEquals(0f, feedback.alpha(), 0f);
        assertFalse(feedback.reset());
        feedback.begin(0);
        feedback.finishFade(); // Animator scale 0.
        assertEquals(1f, feedback.alpha(), 0f);
        feedback.clear();
        feedback.finishFade();
        assertEquals(ToolbarPressFeedback.NONE, feedback.visualTarget());
        assertEquals(0f, feedback.alpha(), 0f);
    }

    @Test
    public void largerPressHaloCannotCrossTheNextSlotCenterMidpoint() {
        assertEquals(20f, FloatingToolbarView.pressHaloRadius(28f, 16f, 1f), 0f);
        assertEquals(40f, FloatingToolbarView.pressHaloRadius(56f, 32f, 2f), 0f);
        assertEquals(27f, FloatingToolbarView.logoPressHaloRadius(28f, 1f), 0f);
        assertEquals(54f, FloatingToolbarView.logoPressHaloRadius(56f, 2f), 0f);
        for (float size : new float[]{14f, 18f, 28f}) {
            for (float gap : new float[]{6f, 8f, 12f, 16f}) {
                float radius = FloatingToolbarView.pressHaloRadius(size, gap, 1f);
                assertTrue(radius * 2f <= size + gap);
            }
        }
    }

    @Test
    public void cancellationAndRepeatedClearAreSafe() {
        ToolbarPressFeedback feedback = new ToolbarPressFeedback();
        feedback.begin(5);
        assertTrue(feedback.clear());
        assertFalse(feedback.clear());
        assertTrue(feedback.begin(5));
        assertTrue(feedback.move(ToolbarPressFeedback.NONE, false));
        assertEquals(ToolbarPressFeedback.NONE, feedback.target());
    }
}
