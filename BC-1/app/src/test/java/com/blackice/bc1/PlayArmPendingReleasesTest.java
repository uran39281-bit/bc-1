package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayArmPendingReleasesTest {
    private static final long MS = 1_000_000L;

    @Test public void retrySeedKeepsSecondPendingReleaseWhenFirstWakeIsMissed() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 70*MS);
        q.record(416667, 117*MS, 75*MS);
        q.record(433333, 134*MS, 85*MS);
        long[] delays = q.captureCheckDelaysWithRecoveryMs(134*MS, 85*MS);
        assertArrayEquals(new long[] {15, 32, 49, 53}, delays);
        long captured = -1;
        // Model an unavailable UI during the first and last opportunities.
        for (long delay : delays) {
            if (delay >= 30 && delay <= 40)
                captured = q.captureReadyResult(417, 300, 440, (85+delay)*MS);
        }
        assertEquals(433333L, captured);
        assertEquals(PlayFrameReceipt.QUEUED_AHEAD,
                q.captureReadyResult(420, 300, 440, 121*MS));
    }

    @Test public void eligibleSettlementDoesNotDiscardLaterPendingRelease() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 70*MS);
        q.record(425000, 125*MS, 92*MS);
        q.record(450000, 150*MS, 104*MS);
        assertArrayEquals(new long[] {6, 21, 25, 46, 50},
                q.captureCheckDelaysWithRecoveryMs(150*MS, 104*MS));
        assertEquals(450000L, q.captureReadyResult(410, 300, 480, 110*MS));
        assertEquals(450000L, q.captureReadyResult(425, 300, 480, 125*MS));
        assertEquals(PlayFrameReceipt.OUTSIDE_CLOCK_WINDOW,
                q.captureReadyResult(425, 300, 440, 125*MS));
        assertEquals(PlayFrameReceipt.RELEASE_TOO_OLD,
                q.captureReadyResult(413, 300, 480, 113*MS));
        assertFalse(q.sameFrameDuring(450000, 110*MS, 126*MS));
    }
}
