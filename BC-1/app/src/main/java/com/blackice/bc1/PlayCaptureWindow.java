package com.blackice.bc1;

/** Polling state for a fixed Play sample window. A missed window is a failure, not a retry. */
final class PlayCaptureWindow {
    enum State { WAIT, READY, MISSED }
    private PlayCaptureWindow() {}

    static State evaluate(boolean requested, boolean ended, boolean visiblePlaying,
                          long positionMs, long startMs, long limitMs) {
        if ((requested && ended) || ((requested || visiblePlaying) && positionMs > limitMs))
            return State.MISSED;
        if (!visiblePlaying || positionMs < startMs) return State.WAIT;
        return State.READY;
    }

    /** A timed Play check must not spend its first sample window preparing the
     * decoder or an effect proxy. Pre-roll is accepted only while paused at the
     * timeline origin; the following play() still exercises the real Surface. */
    static boolean preRollReady(boolean playerPresent, boolean previewPending,
                                boolean playWhenReady, boolean playerReady,
                                long positionMs) {
        return playerPresent && !previewPending && !playWhenReady && playerReady
                && positionMs >= 0 && positionMs <= 1;
    }
}
