package dev.rechrd.wetypekeyboardplus;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class FloatingToolbarIconFitTest {
    @Test
    public void reversalStartsMovingSoftlyWithoutOvershoot() {
        assertEquals(0f, FloatingToolbarView.reversalExpandProgress(0f), 0f);
        assertEquals(1f, FloatingToolbarView.reversalExpandProgress(1f), 0f);
        float firstStep = FloatingToolbarView.reversalExpandProgress(0.1f);
        assertTrue(firstStep > 0f && firstStep < 0.1f);
        float previous = 0f;
        for (int i = 1; i <= 100; i++) {
            float progress = FloatingToolbarView.reversalExpandProgress(i / 100f);
            assertTrue(progress >= previous && progress <= 1f);
            previous = progress;
        }
    }

    @Test
    public void interruptedAnimationUsesOnlyItsRemainingTravel() {
        assertEquals(300L, FloatingToolbarView.remainingAnimationDuration(300L, 1f));
        assertEquals(150L, FloatingToolbarView.remainingAnimationDuration(300L, 0.5f));
        assertEquals(80L, FloatingToolbarView.remainingAnimationDuration(300L, 0.1f));
        assertEquals(110L, FloatingToolbarView.remainingAnimationDuration(220L, 0.5f));
    }

    @Test
    public void roundedHitBoundaryRejectsClippedAreasInBothOrientations() {
        for (float length : new float[]{56f, 150f, 320f}) {
            assertTrue(FloatingToolbarView.insideCapsule(28f, 28f, length, 56f));
            assertTrue(FloatingToolbarView.insideCapsule(28f, length - 28f, 56f, length));
            assertFalse(FloatingToolbarView.insideCapsule(length - 2f, 2f, length, 56f));
            assertFalse(FloatingToolbarView.insideCapsule(2f, length - 2f, 56f, length));
            assertFalse(FloatingToolbarView.insideCapsule(length + 1f, 28f, length, 56f));
            assertFalse(FloatingToolbarView.insideCapsule(28f, length + 1f, 56f, length));
        }
    }

    @Test
    public void opticalSizesApplyToRenderingNotTheLayout() {
        float[] scales = {1f, 1.20f, 1f, 1f, 1.17f, 1f, 1.17f, 1f, 1.20f, 1f};
        assertEquals(scales.length, FloatingToolbarView.iconCount());
        assertEquals(1, FloatingToolbarView.LANGUAGE_INDEX);
        assertEquals(9, FloatingToolbarView.SETTINGS_INDEX);
        for (float size : new float[]{18f, 28f, 56f}) {
            for (int index = 0; index < FloatingToolbarView.iconCount(); index++) {
                assertEquals(size * scales[index],
                        FloatingToolbarView.iconDrawSize(index, size,
                                FloatingToolbarView.LANGUAGE_FALLBACK_SCALE), 0.0001f);
            }
        }
    }

    @Test
    public void handwritingInsertionMovesTheFollowingShortcutsAndUsesZeroForSettings() {
        assertEquals(FloatingToolbarView.HANDWRITING_INDEX, FloatingToolbarView.shortcutIndex(6));
        assertEquals(FloatingToolbarView.FILE_TRANSFER_INDEX, FloatingToolbarView.shortcutIndex(7));
        assertEquals(FloatingToolbarView.PHRASE_INDEX, FloatingToolbarView.shortcutIndex(8));
        assertEquals(FloatingToolbarView.CLIPBOARD_INDEX, FloatingToolbarView.shortcutIndex(9));
        assertEquals(FloatingToolbarView.SETTINGS_INDEX, FloatingToolbarView.shortcutIndex(0));
        assertEquals(-1, FloatingToolbarView.shortcutIndex(-1));
    }

    @Test
    public void measuredVisibleBoundsPreserveTheReferenceAndNaturalProportions() {
        float fallback = FloatingToolbarView.LANGUAGE_FALLBACK_SCALE;
        dimensions(0, 96, 96, 72, 59, fallback, 21f, 17.2083f);
        dimensions(1, 96, 96, 42, 49, fallback, 14.70f, 17.15f);
        dimensions(1, 52, 52, 24, 28, FloatingToolbarView.languageScale(false),
                14.8615f, 17.3385f);
        dimensions(1, 52, 52, 27, 28, FloatingToolbarView.languageScale(true),
                15.9923f, 16.5846f);
        dimensions(2, 160, 192, 108, 110, fallback, 15.75f, 16.0417f);
        dimensions(4, 96, 96, 40, 52, fallback, 13.65f, 17.745f);
        dimensions(FloatingToolbarView.FILE_TRANSFER_INDEX, 96, 96, 50, 47, fallback, 17.0625f, 16.0388f);
        dimensions(FloatingToolbarView.PHRASE_INDEX, 160, 192, 106, 116, fallback, 15.4583f, 16.9167f);
        dimensions(FloatingToolbarView.CLIPBOARD_INDEX, 96, 96, 40, 48, fallback, 14f, 16.8f);
    }

    @Test
    public void hostVectorOpticsKeepPriorLongEdgesDespiteDifferentPadding() {
        float fallback = FloatingToolbarView.LANGUAGE_FALLBACK_SCALE;
        dimensions(FloatingToolbarView.EMOJI_INDEX, 192, 192, 160, 160, fallback,
                16.8f, 16.8f);
        dimensions(4, 192, 192, 71, 91, fallback, 13.845f, 17.745f);
        dimensions(FloatingToolbarView.FILE_TRANSFER_INDEX, 192, 192, 84, 78, fallback,
                17.0625f, 15.84375f);
        dimensions(FloatingToolbarView.CLIPBOARD_INDEX, 192, 192, 76, 90, fallback,
                14.18667f, 16.8f);
    }

    @Test
    public void unknownContentUsesCompatibilityScaleAndOtherSlotsStayUnchanged() {
        float language = FloatingToolbarView.LANGUAGE_FALLBACK_SCALE;
        for (int index : new int[]{0, 1, 2, FloatingToolbarView.PHRASE_INDEX}) {
            assertEquals(FloatingToolbarView.iconDrawSize(index, 28f, language),
                    FloatingToolbarView.iconDrawSizeForContent(index, 28f, language,
                            192, 192, 80, 92), 0.0001f);
        }
        for (int index : new int[]{3, 4, FloatingToolbarView.HANDWRITING_INDEX,
                FloatingToolbarView.FILE_TRANSFER_INDEX, FloatingToolbarView.CLIPBOARD_INDEX}) {
            assertEquals(FloatingToolbarView.iconDrawSize(index, 28f, language),
                    FloatingToolbarView.iconDrawSizeForContent(index, 28f, language,
                            192, 192, 0, 0), 0.0001f);
            assertEquals(FloatingToolbarView.iconDrawSize(index, 28f, language),
                    FloatingToolbarView.iconDrawSizeForContent(index, 28f, language,
                            192, 192, 1, 1), 0.0001f);
        }
    }

    private static void dimensions(int index, int width, int height, int visibleWidth,
            int visibleHeight, float languageScale, float expectedWidth, float expectedHeight) {
        float scale = IconFit.scaleInSquare(width, height,
                FloatingToolbarView.iconDrawSizeForContent(index, 28f, languageScale,
                        width, height, visibleWidth, visibleHeight));
        assertEquals(expectedWidth, visibleWidth * scale, 0.001f);
        assertEquals(expectedHeight, visibleHeight * scale, 0.001f);
    }
}
