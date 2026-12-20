package com.blackice.bc1;

/** Original capture-clock proof shared by direct Play-surface QC routes. */
final class PlayCaptureTiming {
    private PlayCaptureTiming() {}

    static boolean inOriginalWindow(long target, long before, long after, long completionBudgetMs) {
        return before >= target && after >= before && after <= target + completionBudgetMs;
    }
}
