package dev.rechrd.wetypekeyboardplus;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class VoiceActivityDetectorTest {
    private static final float EPS = 0.001f;

    @Test
    public void staysQuietOnSilence() {
        VoiceActivityDetector detector = new VoiceActivityDetector();
        for (long t = 0; t <= 5000; t += 50) {
            assertFalse(detector.onLevel(0.002f, t));
        }
    }

    @Test
    public void waveformStaysActiveThroughShortPauses() {
        VoiceActivityDetector detector = new VoiceActivityDetector();
        assertTrue(detector.onLevel(0.08f, 1000L));
        assertTrue(detector.onLevel(0.003f, 1400L));
        assertTrue(detector.onLevel(0.003f, 1799L));
        assertTrue(detector.onLevel(0.06f, 1800L));
        assertTrue(detector.onLevel(0.003f, 2300L));
    }

    @Test
    public void waveformDropsOnlyAfterLongSilence() {
        VoiceActivityDetector detector = new VoiceActivityDetector();
        assertTrue(detector.onLevel(0.08f, 1000L));
        assertTrue(detector.onLevel(0.003f, 1799L));
        assertFalse(detector.onLevel(0.003f, 1800L));
        assertFalse(detector.onLevel(0.003f, 2500L));
    }

    @Test
    public void continuousSpeechNeverCyclesBackToDots() {
        VoiceActivityDetector detector = new VoiceActivityDetector();
        for (long t = 1000; t <= 7000; t += 50) {
            assertTrue(detector.onLevel(0.05f, t));
        }
    }

    @Test
    public void computesPcm16Rms() {
        byte[] halfScale = new byte[8];
        for (int i = 0; i < halfScale.length; i += 2) {
            halfScale[i] = 0x00;
            halfScale[i + 1] = 0x40;
        }
        assertEquals(0.5f, VoiceActivityDetector.rmsFromPcm16(halfScale, halfScale.length), EPS);
        assertEquals(0f, VoiceActivityDetector.rmsFromPcm16(new byte[8], 8), EPS);
    }
}
