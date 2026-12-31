package dev.rechrd.wetypekeyboardplus;

import org.junit.Test;
import static org.junit.Assert.*;

public class PanelReturnIconFitTest {
    @Test
    public void native64SquareRetainsExisting40Slot() {
        assertBounds(IconFit.centeredBounds(64, 64, 40, 40), 0, 0, 40, 40);
        // The host declares 64dp, not a fixed pixel size. All densities fit identically.
        assertBounds(IconFit.centeredBounds(192, 192, 40, 40), 0, 0, 40, 40);
    }

    @Test
    public void fitForRectangularSlotCentersWithoutDistorting() {
        assertBounds(IconFit.centeredBounds(64, 64, 40, 60), 0, 10, 40, 50);
        assertBounds(IconFit.centeredBounds(64, 64, 60, 40), 10, 0, 50, 40);
    }

    @Test
    public void nonSquareViewportPreservesItsNaturalAspectRatio() {
        assertBounds(IconFit.centeredBounds(64, 32, 40, 40), 0, 10, 40, 30);
        assertBounds(IconFit.centeredBounds(32, 64, 40, 40), 10, 0, 30, 40);
        assertBounds(IconFit.centeredBounds(3, 2, 1, 1), 0, 0, 1, 1);
    }

    @Test
    public void invalidResourceGeometryCannotBeDrawnAndFallsBack() {
        assertNull(IconFit.centeredBounds(0, 64, 40, 40));
        assertNull(IconFit.centeredBounds(64, -1, 40, 40));
        assertNull(IconFit.centeredBounds(64, 64, 0, 40));
        assertNull(IconFit.centeredBounds(64, 64, 40, -1));
    }

    @Test
    public void measuredNativeReturnHasSimilarHeightAndFitsOriginalBadge() {
        // Offline path bounds from the installed host APK vector (64x64):
        // (5,10)-(59,54.144). Existing fallback stroke bounds:
        // (9.75,8.75)-(45.25,54.25). No copied path is bundled.
        IconFit.Bounds b = IconFit.centeredBounds(64, 64, 40, 40);
        float scale = (b.right - b.left) / 64f;
        assertEquals(33.75f, 54f * scale, 0.01f);
        assertEquals(27.59f, 44.144f * scale, 0.01f);
        assertEquals(28.4375f, 45.5f * scale, 0.01f);
        assertTrue(Math.abs(44.144f * scale - 45.5f * scale) < 1f);
        assertEquals(20f, 32f * scale, 0.01f);
        assertEquals(20.045f, 32.072f * scale, 0.01f);
        // Outer badge is still 60 design units, leaving >13 either side.
        assertTrue((60f - 54f * scale) / 2f > 13f);
        assertEquals("icon_keys_return", ClipboardIconView.HOST_ENTER_DRAWABLE);
    }

    private static void assertBounds(IconFit.Bounds actual, int l, int t, int r, int b) {
        assertNotNull(actual);
        assertEquals(l, actual.left);
        assertEquals(t, actual.top);
        assertEquals(r, actual.right);
        assertEquals(b, actual.bottom);
    }
}
