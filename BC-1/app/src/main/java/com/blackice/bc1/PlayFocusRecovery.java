package com.blackice.bc1;

/** Bounded policy for re-promoting an editor task before a real Play capture. */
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

    int promotions() {
        return promotions;
    }
}
