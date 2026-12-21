package com.blackice.bc1;

import java.util.function.LongConsumer;
import java.util.function.LongSupplier;

/** Keep geometry work and stale timestamp reads out of rejected capture checks. */
final class PlayCapturePreflight {
    private PlayCapturePreflight() {}

    static boolean prepare(Object receipt, LongSupplier readiness,
            LongConsumer rejected, Runnable geometry) {
        if (receipt != null) {
            final long result;
            // Sample the monotonic time in readiness only after acquiring the
            // same monitor used by the decoder receipt and release planner.
            synchronized (receipt) {
                result = readiness.getAsLong();
            }
            if (result < 0) {
                rejected.accept(result);
                return false;
            }
        }
        // Surface geometry is needed for an actual candidate, not every poll.
        // The caller still rechecks the real clock and receipt after preparation.
        geometry.run();
        return true;
    }
}
