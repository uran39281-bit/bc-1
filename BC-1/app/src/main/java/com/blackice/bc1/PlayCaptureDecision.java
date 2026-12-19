package com.blackice.bc1;

import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/** Wait for either the normal UI poll or a release-armed capture decision. */
final class PlayCaptureDecision {
    private PlayCaptureDecision() {}

    interface Waiter { boolean await(long millis) throws InterruptedException; }

    static boolean await(long timeoutMs, LongSupplier clock, BooleanSupplier decided,
            Runnable poll, Waiter wait) throws InterruptedException {
        long deadline = clock.getAsLong() + timeoutMs;
        do {
            // An armed check can finish while the test thread is between polls.
            // Do not queue another synchronous UI dispatch just to observe it.
            if (decided.getAsBoolean()) return true;
            poll.run();
            if (decided.getAsBoolean()) return true;
            long remaining = deadline - clock.getAsLong();
            if (remaining <= 0) return false;
            // Keep the original 4 ms polling interval, but wake as soon as a
            // priority check submits a copy or reports a terminal failure.
            if (wait.await(Math.min(4, remaining))) return true;
        } while (clock.getAsLong() < deadline);
        return false;
    }
}
