package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.ArrayDeque;

public final class PlayArmAttemptTest {
    private static final class Fixture {
        final ArrayDeque<Runnable> queue = new ArrayDeque<>();
        int firstChecks, retryChecks;
        final PlayArmWindow first = new PlayArmWindow(300, 880, () -> firstChecks++);
        final PlayArmWindow retry = new PlayArmWindow(300, 880, () -> retryChecks++);
        PlayArmWindow active = first;
        void request(PlayArmWindow sample) {
            sample.requestPriority(() -> active, queue::offerFirst);
        }
    }

    @Test public void oldPendingWakeCannotCoalesceNewAttempt() {
        Fixture f = new Fixture();
        f.request(f.first);
        // An ordinary poll may decide while a priority post is racing it.
        // New retry's release must go ahead of intervening UI work.
        f.queue.offerFirst(() -> fail("Retry lost its priority wake"));
        f.active = f.retry;
        f.request(f.retry);
        f.queue.removeFirst().run();
        assertEquals(1, f.retryChecks);
        assertEquals(0, f.firstChecks);
    }

    @Test public void retiredCallbackCannotRunNewAttempt() {
        Fixture f = new Fixture();
        f.request(f.first);
        f.active = f.retry;
        f.queue.removeFirst().run();
        assertEquals(0, f.firstChecks);
        assertEquals(0, f.retryChecks);
        f.request(f.retry);
        f.queue.removeFirst().run();
        assertEquals(1, f.retryChecks);
    }

    @Test public void sameAttemptStillCoalescesAndCanWakeAgain() {
        Fixture f = new Fixture();
        for (int i = 0; i < 64; i++) f.request(f.first);
        assertEquals(1, f.queue.size());
        f.queue.removeFirst().run();
        f.request(f.first);
        f.queue.removeFirst().run();
        assertEquals(2, f.firstChecks);
    }

    @Test public void retiredAttemptCannotPostAndRejectedPostCanRecover() {
        Fixture f = new Fixture();
        f.active = f.retry;
        f.request(f.first);
        assertTrue(f.queue.isEmpty());
        f.retry.requestPriority(() -> f.active, r -> false);
        f.request(f.retry);
        f.queue.removeFirst().run();
        assertEquals(1, f.retryChecks);
    }
}
