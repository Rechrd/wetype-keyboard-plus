package dev.rechrd.wetypekeyboardplus;

final class VoiceActivityDetector {
    static final float QUIET_FLOOR = 0.002f;
    static final float MIN_ON_THRESHOLD = 0.008f;
    static final float MIN_OFF_THRESHOLD = 0.0045f;
    static final long RELEASE_HOLD_MS = 800L;

    private float noiseFloor = QUIET_FLOOR;
    private boolean active;
    private long lastLoudMs;

    void reset() {
        noiseFloor = QUIET_FLOOR;
        active = false;
        lastLoudMs = 0L;
    }

    boolean isActive() {
        return active;
    }

    boolean onLevel(float rms, long nowMs) {
        float onThreshold = Math.max(MIN_ON_THRESHOLD, noiseFloor * 2.5f + 0.003f);
        float offThreshold = Math.max(MIN_OFF_THRESHOLD, noiseFloor * 1.8f + 0.0015f);
        if (!active) {
            if (rms < offThreshold) {
                noiseFloor += (Math.min(rms, 0.03f) - noiseFloor) * 0.05f;
            }
            if (rms >= onThreshold) {
                active = true;
                lastLoudMs = nowMs;
            }
        } else {
            if (rms >= offThreshold) {
                lastLoudMs = nowMs;
            } else if (nowMs - lastLoudMs >= RELEASE_HOLD_MS) {
                active = false;
            }
        }
        return active;
    }

    static float rmsFromPcm16(byte[] data, int byteCount) {
        return rmsFromPcm16(data, 0, byteCount);
    }

    static float rmsFromPcm16(byte[] data, int offset, int byteCount) {
        int start = Math.max(0, offset);
        int length = Math.min(byteCount, data.length - start);
        int samples = length / 2;
        if (samples <= 0) {
            return 0f;
        }
        long sum = 0L;
        for (int i = start; i + 1 < start + length; i += 2) {
            int sample = (short) ((data[i] & 0xff) | (data[i + 1] << 8));
            sum += (long) sample * sample;
        }
        return (float) (Math.sqrt((double) sum / samples) / 32768.0);
    }
}
