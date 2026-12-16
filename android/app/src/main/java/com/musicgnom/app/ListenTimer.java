package com.musicgnom.app;

/** Accumulate only time actually playing, independent of seeks and screen state. */
final class ListenTimer {
    static final long THRESHOLD_MS = 30_000L;
    private long started = -1;
    private long elapsed;
    private long saved;
    private boolean counted;

    void reset() {
        started = -1;
        elapsed = 0;
        saved = 0;
        counted = false;
    }

    long unsavedMillis(long now) {
        return elapsed - saved + (started < 0 ? 0 : Math.max(0, now - started));
    }

    long takeElapsedMillis() {
        long delta = elapsed - saved;
        saved = elapsed;
        return delta;
    }

    // -1: no timer needed, zero: record once, positive: schedule next check.
    long update(boolean playing, long now) {
        if (started >= 0) elapsed += Math.max(0, now - started);
        started = playing ? now : -1;
        if (counted) return -1;
        if (elapsed >= THRESHOLD_MS) {
            counted = true;
            return 0;
        }
        return playing ? THRESHOLD_MS - elapsed : -1;
    }
}
