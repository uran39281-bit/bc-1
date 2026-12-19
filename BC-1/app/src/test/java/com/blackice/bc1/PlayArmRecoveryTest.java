package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayArmRecoveryTest {
    private static final long MS = 1_000_000L;

    @Test public void clockEnteringOriginalWindowAfterPrimaryWakeIsCaptured() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(700_000, 100*MS, 70*MS);
        long result = -1;
        // The player clock is 697 at release and crosses the sample start 3ms later.
        // No ordinary UI poll is available during this release's copy-start budget.
        for (long delay : q.captureCheckDelaysWithRecoveryMs(100*MS, 70*MS)) {
            long now = 70*MS + delay*MS;
            result = q.captureReadyResult(697 + (now-100*MS)/MS, 700, 880, now);
            if (result >= 0) break;
        }
        assertEquals(700_000L, result);
    }

    @Test public void recoveryWakeIsBoundedAndKeepsOriginalReceiptChecks() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(700_000, 100*MS, 70*MS);
        assertArrayEquals(new long[] {30, 34}, q.captureCheckDelaysWithRecoveryMs(100*MS, 70*MS));
        assertEquals(700_000L, q.captureReadyResult(704, 700, 880, 104*MS));
        assertEquals(PlayFrameReceipt.OUTSIDE_CLOCK_WINDOW, q.captureReadyResult(699, 700, 880, 104*MS));
        assertEquals(PlayFrameReceipt.RELEASE_TOO_OLD, q.captureReadyResult(714, 700, 880, 114*MS));
        q.record(733_333, 133*MS, 103*MS);
        assertEquals(PlayFrameReceipt.QUEUE_IDENTITY_MISMATCH, q.captureReadyResult(704, 700, 880, 104*MS));
        assertFalse(q.sameFrameDuring(700_000, 100*MS, 104*MS));
    }

    @Test public void noRecoveryWhenKnownNextReleaseWouldViolateSlack() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(700_000, 100*MS, 70*MS);
        q.record(733_333, 117*MS, 90*MS);
        assertArrayEquals(new long[] {30}, q.captureCheckDelaysWithRecoveryMs(100*MS, 70*MS));
        assertEquals(PlayFrameReceipt.QUEUED_AHEAD, q.captureReadyResult(704, 700, 880, 104*MS));
    }

    @Test public void lateCallbackDoesNotScheduleRecoveryBeyondAgeBudget() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(700_000, 100*MS, 105*MS);
        assertArrayEquals(new long[] {6}, q.captureCheckDelaysWithRecoveryMs(100*MS, 105*MS));
        assertEquals(700_000L, q.captureReadyResult(711, 700, 880, 111*MS));
        assertEquals(PlayFrameReceipt.RELEASE_TOO_OLD, q.captureReadyResult(715, 700, 880, 115*MS));
    }
}
