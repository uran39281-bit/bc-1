package com.blackice.bc1;

/** Retry policy for a timed PixelCopy capture. Kept Android-free so the
 * boundary conditions are covered by host tests. */
final class PlayCaptureRetry {
    static final int PENDING = Integer.MIN_VALUE;

    private PlayCaptureRetry() {}

    static boolean completed(int status) {
        return status != PENDING;
    }

    static boolean shouldRetry(boolean timingRejected, int status, int success,
                               int sourceNoData, int attempt, long before,
                               long after, long pts, long start, long limit) {
        if (before < 0 || after < before || after + 4 >= limit) return false;
        // A completion receipt can advance beyond the original sample bounds.
        // Retry while still in the window, before inspecting the copied pixels.
        boolean invalidReceipt = status == success && pts >= 0
                && !validCompletedWindow(before, after, pts, start, limit);
        if (invalidReceipt || timingRejected && (status == PENDING || status == success))
            return attempt < 31;
        // Some emulator graphics stacks have returned the native negative
        // unknown-error value instead of PixelCopy.ERROR_UNKNOWN. It is a
        // completed request, not our pending sentinel. Retry it only twice;
        // the final attempt must still produce PixelCopy.SUCCESS.
        boolean missingOrNativeUnknown = status == sourceNoData
                || status < 0 && status != PENDING;
        return missingOrNativeUnknown && attempt < 2;
    }

    /** Validate the selected Surface buffer, not the player clock observed after
     * an asynchronous native copy. The receipt checks separately prove that the
     * selected buffer did not become ambiguous while PixelCopy acquired it. */
    static boolean validCompletedWindow(long before, long after, long pts,
                                        long start, long limit) {
        if (pts < 0) {
            // CompositionPlayer does not expose ExoPlayer's frame metadata.
            // Retain the original enclosing-clock proof for that route; only
            // receipt-backed captures may outlive the clock window.
            return before >= start && after >= before && after <= limit;
        }
        return after >= before && PlayFrameReceipt.inWindow(pts, before, start, limit);
    }
}
