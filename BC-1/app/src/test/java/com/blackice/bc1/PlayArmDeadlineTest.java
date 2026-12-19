package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayArmDeadlineTest {
    private static final long MS = 1_000_000L;

    private static long fire(long callback, long delay, long post) {
        return post + PlayFrameReceipt.remainingArmDelayMs(callback, delay, post) * MS;
    }

    @Test public void delayedEnqueueDoesNotMoveReleaseWakeupOutsideBudget() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 70*MS);
        long delay = q.captureCheckDelaysMs(100*MS, 70*MS)[0];
        long actual = fire(70*MS, delay, 84*MS);
        assertEquals(400000L, q.captureReadyResult(400, 300, 880, actual));
        assertEquals(100*MS, actual);
    }

    @Test public void lateEnqueueStillChecksRemainingPriorReleaseOpportunity() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 70*MS);
        q.record(433333, 133*MS, 99*MS);
        long[] delays = q.captureCheckDelaysMs(133*MS, 99*MS);
        long actual = fire(99*MS, delays[0], 107*MS);
        assertEquals(433333L, q.captureReadyResult(407, 300, 880, actual));
        assertEquals(107*MS, actual);
        assertEquals(133*MS, fire(99*MS, delays[1], 107*MS));
    }

    @Test public void overdueWakeupNeverBypassesReadiness() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 70*MS);
        long delay = q.captureCheckDelaysMs(100*MS, 70*MS)[0];
        long actual = fire(70*MS, delay, 115*MS);
        assertEquals(PlayFrameReceipt.RELEASE_TOO_OLD,
                q.captureReadyResult(400, 300, 880, actual));
        assertEquals(115*MS, actual);
    }

    @Test public void fractionalElapsedTimeRoundsUpAndNoDelayPreservesPlan() {
        long callback = 70*MS;
        long post = 84*MS + 500_000;
        long actual = fire(callback, 30, post);
        assertTrue(actual >= 100*MS && actual < 101*MS);
        assertEquals(100*MS, fire(callback, 30, callback));
    }
}
