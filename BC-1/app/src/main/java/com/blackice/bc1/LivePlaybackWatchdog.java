package com.blackice.bc1;

/** Main-thread guard for a silent rebuffer after live playback has actually started. */
final class LivePlaybackWatchdog {
    private final long timeoutMs;
    private Object playing;
    private long positionMs, since = -1;

    LivePlaybackWatchdog(long timeoutMs) {
        this.timeoutMs = timeoutMs;
    }

    void running(Object player) {
        playing = player;
        interrupt();
    }

    void interrupt() {
        since = -1;
    }

    void reset() {
        playing = null;
        interrupt();
    }

    boolean stalled(Object player, boolean eligible, long positionMs, long nowMs) {
        if (player == null || player != playing) {
            reset();
            return false;
        }
        if (!eligible || positionMs < 0) {
            interrupt();
            return false;
        }
        if (since < 0 || nowMs < since || positionMs != this.positionMs) {
            since = nowMs;
            this.positionMs = positionMs;
            return false;
        }
        if (nowMs - since < timeoutMs) return false;
        reset();
        return true;
    }
}
