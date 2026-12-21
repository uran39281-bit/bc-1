package com.blackice.bc1;

/** Timing for the editor's lifecycle polling loop. */
final class EditorPulseSchedule {
    private EditorPulseSchedule() {}

    // Leave a full stable launch interval after asynchronous project loading.
    // Android's lifecycle observer itself needs roughly 500 ms of quiet; using
    // that exact boundary let the first 100 ms pulse race it on loaded emulators.
    // The one-second launch grace does not change the steady-state cadence.
    static final long START_DELAY_MS = 1000;

    static long nextDelayMs(boolean playing) {
        return playing ? 33 : 100;
    }
}
