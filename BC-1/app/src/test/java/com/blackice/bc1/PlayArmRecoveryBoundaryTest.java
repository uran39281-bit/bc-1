package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayArmRecoveryBoundaryTest {
    private static final long MS = 1_000_000L;

    private PlayFrameReceipt burst(long secondRelease) {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 70*MS);
        q.record(433333, secondRelease*MS, 97*MS);
        q.record(466666, 150*MS, 104*MS);
        q.record(500000, 183*MS, 109*MS);
        q.record(533333, 216*MS, 114*MS);
        return q;
    }

    @Test public void earlierSettlementSurvivesLaterBurstCrossingRelease() {
        PlayFrameReceipt q = burst(119);
        assertEquals(PlayFrameReceipt.QUEUE_IDENTITY_MISMATCH,
                q.captureReadyResult(400, 300, 880, 100*MS));
        assertEquals(433333L, q.captureReadyResult(403, 300, 880, 103*MS));
        assertTrue(q.sameFrameDuring(433333, 103*MS, 103*MS));
        assertArrayEquals(new long[] {30, 33},
                q.captureCheckDelaysWithRecoveryMs(100*MS, 70*MS));
    }

    @Test public void earlierSettlementMustRetainOriginalReleaseSlack() {
        PlayFrameReceipt q = burst(117);
        assertEquals(PlayFrameReceipt.QUEUED_AHEAD,
                q.captureReadyResult(403, 300, 880, 103*MS));
        assertArrayEquals(new long[] {30},
                q.captureCheckDelaysWithRecoveryMs(100*MS, 70*MS));
    }
}
