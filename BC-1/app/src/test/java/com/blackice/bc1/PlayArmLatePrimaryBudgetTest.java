package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayArmLatePrimaryBudgetTest {
    private static final long MS = 1_000_000L;

    @Test public void lateCallbackRetainsRecoveryInsideOriginalAgeBudget() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 104*MS);
        assertEquals(400000L, q.captureReadyResult(400, 300, 880, 110*MS));
        assertEquals(400000L, q.captureReadyResult(402, 300, 880, 112*MS));
        assertEquals(PlayFrameReceipt.RELEASE_TOO_OLD,
                q.captureReadyResult(404, 300, 880, 114*MS));
        assertArrayEquals(new long[] {6, 8},
                q.captureCheckDelaysWithRecoveryMs(100*MS, 104*MS));
    }

    @Test public void noRecoveryAfterLastEligibleMillisecond() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 106*MS);
        assertArrayEquals(new long[] {6},
                q.captureCheckDelaysWithRecoveryMs(100*MS, 106*MS));
    }

    @Test public void shortenedRecoveryCannotCrossNextReleaseSlack() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 104*MS);
        q.record(433333, 126*MS, 104*MS);
        assertEquals(433333L, q.captureReadyResult(400, 300, 880, 110*MS));
        assertEquals(433333L, q.captureReadyResult(401, 300, 880, 111*MS));
        assertEquals(PlayFrameReceipt.QUEUED_AHEAD,
                q.captureReadyResult(402, 300, 880, 112*MS));
        assertArrayEquals(new long[] {6, 7},
                q.captureCheckDelaysWithRecoveryMs(100*MS, 104*MS));
    }

    @Test public void shortenedRecoveryCannotReuseAnUnsettledReplacementBuffer() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 104*MS);
        q.record(433333, 140*MS, 111*MS);
        assertEquals(PlayFrameReceipt.QUEUE_IDENTITY_MISMATCH,
                q.captureReadyResult(402, 300, 880, 112*MS));
        assertArrayEquals(new long[] {6},
                q.captureCheckDelaysWithRecoveryMs(100*MS, 104*MS));
    }

    @Test public void onTimeCallbackDoesNotInventCompressedWake() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 70*MS);
        q.record(433333, 116*MS, 90*MS);
        assertArrayEquals(new long[] {30},
                q.captureCheckDelaysWithRecoveryMs(100*MS, 70*MS));
    }

    @Test public void lateCallbackWithOneMillisecondAgeRemainder() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 105*MS);
        q.record(433333, 140*MS, 105*MS);
        assertArrayEquals(new long[] {6},
                q.captureCheckDelaysWithRecoveryMs(100*MS, 105*MS));
    }
}
