package dev.rechrd.wetypekeyboardplus;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class VoiceCapsuleMotionTest {
    private static final float EPS = 0.001f;

    @Test
    public void matchesDesktopBarGeometry() {
        assertEquals(0.2f, VoiceCapsuleMotion.BASE_OPACITY[0], EPS);
        assertEquals(0.4f, VoiceCapsuleMotion.BASE_OPACITY[1], EPS);
        assertEquals(0.8f, VoiceCapsuleMotion.BASE_OPACITY[2], EPS);
        assertEquals(1.0f, VoiceCapsuleMotion.BASE_OPACITY[3], EPS);
        assertEquals(10f, VoiceCapsuleMotion.barSpacingDp(0f) + VoiceCapsuleMotion.barWidthDp(0f), EPS);
        assertEquals(10f, VoiceCapsuleMotion.barSpacingDp(1f) + VoiceCapsuleMotion.barWidthDp(1f), EPS);
        assertEquals(6f, VoiceCapsuleMotion.barWidthDp(0f), EPS);
        assertEquals(4f, VoiceCapsuleMotion.barWidthDp(1f), EPS);
        assertEquals(3f, VoiceCapsuleMotion.barCornerDp(0f), EPS);
        assertEquals(2f, VoiceCapsuleMotion.barCornerDp(1f), EPS);
    }

    @Test
    public void idleStateDrawsDotsWithBaseOpacity() {
        for (int i = 0; i < 4; i++) {
            assertEquals(6f, VoiceCapsuleMotion.barHeightDp(true, i, 0.33f, 0f), EPS);
            assertEquals(6f, VoiceCapsuleMotion.barHeightDp(false, i, 0.33f, 0f), EPS);
        }
        assertEquals(0.2f, VoiceCapsuleMotion.barAlpha(true, 0, 0f), EPS);
        assertEquals(1.0f, VoiceCapsuleMotion.barAlpha(true, 3, 0f), EPS);
        assertEquals(1.0f, VoiceCapsuleMotion.barAlpha(false, 0, 0f), EPS);
        assertEquals(0.2f, VoiceCapsuleMotion.barAlpha(false, 3, 0f), EPS);
        for (int i = 0; i < 4; i++) {
            assertEquals(1.0f, VoiceCapsuleMotion.barAlpha(true, i, 1f), EPS);
            assertEquals(1.0f, VoiceCapsuleMotion.barAlpha(false, i, 1f), EPS);
        }
    }

    @Test
    public void waveformFollowsRecoveredKeyframes() {
        assertEquals(12f, VoiceCapsuleMotion.barHeightDp(true, 0, 0f, 1f), EPS);
        assertEquals(20f, VoiceCapsuleMotion.barHeightDp(true, 0, 0.25f, 1f), EPS);
        assertEquals(8f, VoiceCapsuleMotion.barHeightDp(true, 0, 0.5f, 1f), EPS);
        assertEquals(28f, VoiceCapsuleMotion.barHeightDp(true, 0, 0.75f, 1f), EPS);
        assertEquals(12f, VoiceCapsuleMotion.barHeightDp(true, 0, 0.999999f, 1f), 0.01f);
        assertEquals(28f, VoiceCapsuleMotion.barHeightDp(true, 3, 0f, 1f), EPS);
        assertEquals(4f, VoiceCapsuleMotion.barHeightDp(true, 3, 0.5f, 1f), EPS);
        assertEquals(12f, VoiceCapsuleMotion.barHeightDp(false, 0, 0f, 1f), EPS);
        assertEquals(28f, VoiceCapsuleMotion.barHeightDp(false, 1, 0f, 1f), EPS);
        assertEquals(16f, VoiceCapsuleMotion.barHeightDp(false, 2, 0f, 1f), EPS);
        assertEquals(4f, VoiceCapsuleMotion.barHeightDp(false, 3, 0f, 1f), EPS);
        assertEquals(16f, VoiceCapsuleMotion.barHeightDp(true, 0, 0.125f, 1f), EPS);
        assertEquals(17f, VoiceCapsuleMotion.barHeightDp(true, 3, 0f, 0.5f), EPS);
    }

    @Test
    public void capsuleKeepsDesktopAspectRatio() {
        assertEquals(176f / 72f, VoiceCapsuleMotion.DESIGN_WIDTH_DP
                / VoiceCapsuleMotion.DESIGN_HEIGHT_DP, EPS);
        assertEquals(198, VoiceCapsuleMotion.widthForHeight(81f));
        assertEquals(484, VoiceCapsuleMotion.widthForHeight(198f));
    }

    @Test
    public void waveformRunsOnlyWhileVoiceIsActive() {
        assertEquals(0f, VoiceCapsuleMotion.waveProgress(0L), EPS);
        assertEquals(0.5f, VoiceCapsuleMotion.waveProgress(375L), 0.002f);
        assertEquals(0f, VoiceCapsuleMotion.waveProgress(750L), 0.002f);
        assertEquals(0.48f, VoiceCapsuleMotion.transitionStep(100L), 0.002f);
        assertTrue(VoiceCapsuleMotion.transitionStep(209L) >= 1f);
    }

    @Test
    public void capsuleExpandsHorizontallyAcrossReveal() {
        assertEquals(0.55f, VoiceCapsuleMotion.MIN_EXPAND_SCALE, EPS);
        assertEquals(0f, VoiceCapsuleMotion.expandEase(0f), EPS);
        assertEquals(0.7071f, VoiceCapsuleMotion.expandEase(0.5f), 0.002f);
        assertEquals(1f, VoiceCapsuleMotion.expandEase(1f), EPS);
    }
}
