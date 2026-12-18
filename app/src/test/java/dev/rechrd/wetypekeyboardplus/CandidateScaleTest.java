package dev.rechrd.wetypekeyboardplus;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class CandidateScaleTest {
    @Test
    public void keepsLayoutSentinels() {
        assertEquals(-1, CandidateScale.compact(-1));
        assertEquals(-2, CandidateScale.compact(-2));
        assertEquals(0, CandidateScale.compact(0));
        assertEquals(-1, CandidateScale.expanded(-1));
        assertEquals(-2, CandidateScale.expanded(-2));
    }

    @Test
    public void shrinksBothDimensionsWithoutRoundingToZero() {
        assertEquals(1, CandidateScale.compact(1));
        assertEquals(650, CandidateScale.compact(1000));
        assertEquals(52, CandidateScale.compact(80));
    }

    @Test
    public void coversOriginalContentAtDifferentDensities() {
        for (int pixels = 1; pixels < 5000; pixels++) {
            int compact = CandidateScale.compact(pixels);
            assertTrue(compact >= pixels * CandidateScale.FACTOR);
            assertTrue(Math.abs(CandidateScale.expanded(compact) - pixels) <= 2);
        }
    }
}
