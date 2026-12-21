package com.blackice.bc1;

import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

/** Wait for either the normal UI poll or a release-armed capture decision. */
final class PlayCaptureDecision {
    private PlayCaptureDecision() {}

    interface Waiter { boolean await(long millis) throws InterruptedException; }

    /** Called in one application-thread dispatch, after capture resources are ready. */
    static void startArmed(Runnable arm, Runnable startPlayback, Runnable check) {
        arm.run();
        startPlayback.run();
        // Observe the newly started player before the instrumentation thread
        // can be descheduled. All ordinary receipt and visibility gates apply.
        check.run();
    }

    /** Normal polling must not block the waiter behind already queued UI work.
     * Keep at most one ordinary poll queued; a priority decision can wake the
     * waiter even if that poll has not run. Discard polls from ended attempts. */
    static Runnable coalescedPoll(Predicate<Runnable> post, BooleanSupplier active,
            Runnable check) {
        PlayArmDispatch dispatch = new PlayArmDispatch(post, () -> {
            if (active.getAsBoolean()) check.run();
        });
        return () -> {
            if (active.getAsBoolean()) dispatch.request();
        };
    }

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
