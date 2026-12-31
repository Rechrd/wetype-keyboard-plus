package dev.rechrd.wetypekeyboardplus;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ClipboardPanelScrollTest {
    @Test
    public void nextRowScrollsIntoThePaddedViewport() {
        int viewportHeight = 120;
        assertEquals(40, ClipboardPanelView.selectionScrollY(40, viewportHeight, 120, 160));
        assertEquals(80, ClipboardPanelView.selectionScrollY(40, viewportHeight, 160, 200));
        assertEquals(120, ClipboardPanelView.selectionScrollY(80, viewportHeight, 200, 240));
    }

    @Test
    public void upwardSelectionKeepsTheEntireRowVisible() {
        assertEquals(80, ClipboardPanelView.selectionScrollY(120, 120, 80, 120));
        assertEquals(0, ClipboardPanelView.selectionScrollY(40, 120, 0, 40));
    }
}
