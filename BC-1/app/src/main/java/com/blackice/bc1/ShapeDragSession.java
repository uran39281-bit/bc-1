package com.blackice.bc1;

import java.util.function.BooleanSupplier;

/** Coalesces a card's touch movement and platform long-press into one native drag. */
final class ShapeDragSession {
    private boolean active, started, starting;

    void down() { active = true; started = false; }
    void end() { active = false; }
    boolean active() { return active; }
    boolean started() { return started; }

    static boolean shouldStartOnMove(boolean wide, boolean mouse, long heldMs,
            int longPressTimeout, float dx, float dy, int slop) {
        if (Math.hypot(dx, dy) <= slop) return false;
        // If the platform long-click has not dispatched yet, a held touch
        // must still be able to drag in any direction, including on phones.
        return heldMs >= longPressTimeout || (wide && (mouse || Math.abs(dx) > Math.abs(dy)));
    }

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
