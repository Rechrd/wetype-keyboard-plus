package dev.rechrd.wetypekeyboardplus;

final class CandidateScale {
    static final float FACTOR = 0.65f;

    private CandidateScale() {}

    static int compact(int pixels) {
        return pixels <= 0 ? pixels : (int) Math.ceil(pixels * FACTOR);
    }

    static int expanded(int pixels) {
        return pixels <= 0 ? pixels : Math.round(pixels / FACTOR);
    }
}
