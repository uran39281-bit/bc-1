package com.blackice.bc1;

import java.util.function.BooleanSupplier;

/** Coalesces a card's touch movement and platform long-press into one native drag. */
final class ShapeDragSession {
    private boolean active, started, starting;

    void down() { active = true; started = false; }
    void end() { active = false; }
    boolean active() { return active; }
    boolean started() { return started; }

    boolean start(BooleanSupplier launch) {
        if (starting || (active && started)) return started;
        starting = true;
        try {
            boolean accepted = launch.getAsBoolean();
            if (active) started = accepted;
            return accepted;
        } finally {
            starting = false;
        }
    }
}
