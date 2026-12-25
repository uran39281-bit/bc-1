package com.blackice.bc1;

import java.util.function.BooleanSupplier;

/** Distinguishes a consumed swipe from an accepted native marker drag. */
final class MarkerDragSession {
    private boolean active, moved, started, starting;

    void down() { active = true; moved = started = false; }

    boolean move(boolean crossedSlop, BooleanSupplier launch) {
        if (!active) return false;
        if (!moved && !crossedSlop) return false;
        moved = true;
        if (!started && !starting) {
            starting = true;
            try {
                boolean accepted = launch.getAsBoolean();
                if (active) started = accepted;
            } finally {
                starting = false;
            }
        }
        return true;
    }

    boolean end() {
        boolean consumed = moved;
        active = moved = started = false;
        return consumed;
    }
}
