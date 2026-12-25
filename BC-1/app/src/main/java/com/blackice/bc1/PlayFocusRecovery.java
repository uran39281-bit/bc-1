package com.blackice.bc1;

/** Bounded policy for re-promoting an existing app task before a real frame capture. */
final class PlayFocusRecovery {
    private static final int MAX_PROMOTIONS = 1;
    private int promotions;

    boolean ready(boolean focused, boolean decorShown) {
        return focused && decorShown;
    }

    boolean promoteAfterTimeout(boolean focused, boolean decorShown) {
        if (ready(focused, decorShown) || promotions >= MAX_PROMOTIONS) return false;
        promotions++;
        return true;
    }

    /** Only recover a presented modal after several misses. An absent
     * or unrenderable dialog is a capture failure, not a foreground issue. */
    boolean promoteVisibleModal(int missedPolls, boolean windowFocused, boolean renderable) {
        return missedPolls >= 8 && renderable && !windowFocused
                && promoteAfterTimeout(false, true);
    }

    int promotions() {
        return promotions;
    }
}
