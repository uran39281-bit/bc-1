package com.blackice.bc1;

import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;

/** Keep screenshot geometry work and stale timestamp reads out of native copy timing. */
final class PlayCapturePreflight {
    private PlayCapturePreflight() {}

    static boolean capture(Object receipt, LongSupplier readiness,
            LongConsumer rejected, BooleanSupplier submit, Runnable geometry) {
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
        // The final live receipt gate and native submission must precede the
        // separate compositor screenshot's geometry lookup. Both happen in
        // the same application-thread dispatch, before signalling the decision.
        if (!submit.getAsBoolean()) return false;
        geometry.run();
        return true;
    }
}
