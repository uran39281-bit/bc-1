package com.blackice.bc1;

/** One-shot lease used to hold a submitted Play buffer until readback completes. */
final class PlayCaptureHold {
    private boolean held;

    synchronized boolean begin(boolean running) {
        if (held) throw new IllegalStateException("Capture hold already active");
        held = running;
        return held;
    }

    synchronized boolean complete() {
        boolean resume = held;
        held = false;
        return resume;
    }

    synchronized boolean active() { return held; }
}
