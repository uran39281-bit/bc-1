package com.blackice.bc1;

/** Defers the one Play resume owed by a completed Surface hold until evidence capture is finished. */
final class PlayCaptureResume {
    private boolean pending;

    synchronized void defer(boolean resume) { pending |= resume; }

    synchronized boolean consume() {
        boolean resume = pending;
        pending = false;
        return resume;
    }

    synchronized boolean pending() { return pending; }
}
