package com.blackice.bc1;

/** Timing for the editor's lifecycle polling loop. */
final class EditorPulseSchedule {
    private EditorPulseSchedule() {}

    // Leave one stable launch interval after asynchronous project loading. This
    // lets lifecycle observers see the resumed Activity before periodic UI work
    // begins, without changing the steady-state transport cadence.
    static final long START_DELAY_MS = 500;

    static long nextDelayMs(boolean playing) {
        return playing ? 33 : 100;
    }
}
