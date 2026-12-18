package dev.rechrd.wetypekeyboardplus;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class CandidateStyleTest {
    @Test
    public void scalesWithWeTypeDesignPixels() {
        float wide = 2400f / 1856f;
        assertEquals(40, CandidateStyle.radius(wide));
        assertEquals(3, CandidateStyle.stroke(wide));
        assertEquals(10, CandidateStyle.elevation(wide));
        assertEquals(24, CandidateStyle.pillRadius(wide));

        assertEquals(31, CandidateStyle.radius(1f));
        assertEquals(2, CandidateStyle.stroke(1f));
        assertEquals(8, CandidateStyle.elevation(1f));
        assertEquals(19, CandidateStyle.pillRadius(1f));
    }

    @Test
    public void shrinksConsistentlyWhenDesignBaseSwitches() {
        float compact = 1080f / 1856f;
        assertEquals(18, CandidateStyle.radius(compact));
        assertEquals(1, CandidateStyle.stroke(compact));
        assertEquals(4, CandidateStyle.elevation(compact));
        assertEquals(11, CandidateStyle.pillRadius(compact));
        assertEquals(1, CandidateStyle.stroke(0.1f));
    }
}
