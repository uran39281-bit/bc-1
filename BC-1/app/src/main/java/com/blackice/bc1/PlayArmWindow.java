package com.blackice.bc1;

/** Limits priority wakeups to a single actual Play sample, not the whole timeline. */
final class PlayArmWindow {
    final long startMs, limitMs;
    final Runnable check;

    PlayArmWindow(long startMs, long limitMs, Runnable check) {
        this.startMs = startMs;
        this.limitMs = limitMs;
        this.check = check;
    }

    boolean accepts(long ptsUs) {
        // The newly queued buffer itself must be in the original PTS window.
        // The live request still validates both released and queued identities.
        return ptsUs >= startMs * 1000L && ptsUs <= limitMs * 1000L;
    }

    void dispatchIfCurrent(PlayArmWindow active, Runnable dispatch) {
        // A delayed timer from a previous attempt cannot arm the next attempt.
        if (active == this) dispatch.run();
    }
}
