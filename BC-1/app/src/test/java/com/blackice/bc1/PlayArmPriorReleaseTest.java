package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayArmPriorReleaseTest {
    private static final long MS = 1_000_000L;

    @Test public void retryArmedAfterPriorCallbackStillWakesAtPriorRelease() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        // The 700ms callback occurred before this sample was armed. Its release
        // is still pending when the next callback arrives and its buffer settles.
        q.record(700_000, 100*MS, 70*MS);
        q.record(733_333, 133*MS, 90*MS);
        assertEquals(PlayFrameReceipt.NO_RELEASED_FRAME,
                q.captureReadyResult(700, 700, 880, 96*MS));
        long result = -1;
        // No ordinary poll before the prior release's original age budget ends.
        for (long delay : q.captureCheckDelaysWithRecoveryMs(133*MS, 90*MS)) {
            long now = 90 + delay;
            if (now > 112) break;
            result = q.captureReadyResult(700 + now - 100, 700, 880, now*MS);
            if (result >= 0) break;
        }
        assertEquals(733_333L, result);
        assertArrayEquals(new long[] {10, 14, 43, 47},
                q.captureCheckDelaysWithRecoveryMs(133*MS, 90*MS));
    }

    @Test public void priorReleaseWithInsufficientSlackDoesNotArm() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(700_000, 100*MS, 70*MS);
        q.record(733_333, 112*MS, 90*MS);
        assertArrayEquals(new long[] {22, 26}, q.captureCheckDelaysWithRecoveryMs(112*MS, 90*MS));
        assertEquals(PlayFrameReceipt.QUEUED_AHEAD,
                q.captureReadyResult(700, 700, 880, 100*MS));
    }

    @Test public void intermediateWakeCannotAcceptOutsideWindowOrChangedQueue() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(700_000, 100*MS, 70*MS);
        q.record(733_333, 133*MS, 90*MS);
        assertEquals(PlayFrameReceipt.OUTSIDE_CLOCK_WINDOW,
                q.captureReadyResult(700, 700, 720, 100*MS));
        assertEquals(733_333L, q.captureReadyResult(700, 700, 880, 100*MS));
        q.record(766_666, 166*MS, 101*MS);
        assertFalse(q.sameFrameDuring(733_333, 100*MS, 102*MS));
        assertEquals(PlayFrameReceipt.QUEUE_IDENTITY_MISMATCH,
                q.captureReadyResult(702, 700, 880, 102*MS));
    }

    @Test public void fractionalPriorReleaseRoundsUpWithoutExtendingAge() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(700_000, 100*MS+1, 70*MS);
        q.record(733_333, 133*MS, 90*MS);
        assertArrayEquals(new long[] {11, 15, 43, 47},
                q.captureCheckDelaysWithRecoveryMs(133*MS, 90*MS));
        assertEquals(733_333L, q.captureReadyResult(701, 700, 880, 101*MS));
        assertEquals(PlayFrameReceipt.RELEASE_TOO_OLD,
                q.captureReadyResult(713, 700, 880, 113*MS));
    }
}
