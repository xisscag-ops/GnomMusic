package com.musicgnom.app;

/** Accumulate only time actually playing, independent of seeks and screen state. */
final class ListenTimer {
    private long started = -1;
    private long elapsed;
    private boolean counted;

    void reset() {
        started = -1;
        elapsed = 0;
        counted = false;
    }

    // -1: no timer needed, zero: record once, positive: schedule next check.
    long update(boolean playing, long now, long duration) {
        if (counted) return -1;
        if (started >= 0) elapsed += Math.max(0, now - started);
        started = playing ? now : -1;
        long target = duration > 0 ? Math.max(1, Math.min(10000, duration / 2)) : 10000;
        if (elapsed >= target) {
            counted = true;
            return 0;
        }
        return playing ? target - elapsed : -1;
    }
}
