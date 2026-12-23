package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayArmIntermediateSettleTest {
    private static final long MS = 1_000_000L;

    private static PlayFrameReceipt frames(long primaryRelease, long lateCallback) {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(666_666, 90*MS, 60*MS);
        q.record(700_000, 108*MS, 95*MS);
        q.record(733_333, primaryRelease*MS, 100*MS);
        q.record(766_666, 155*MS, lateCallback*MS);
        return q;
    }

    @Test public void intermediateReleaseCanWaitForKnownBufferSettlement() {
        PlayFrameReceipt q = frames(139, 105);
        assertEquals(PlayFrameReceipt.QUEUE_IDENTITY_MISMATCH,
                q.captureReadyResult(710, 600, 880, 108*MS));
        assertArrayEquals(new long[] {11, 15, 39},
                q.captureCheckDelaysWithRecoveryMs(139*MS, 100*MS));
        assertEquals(766_666L, q.captureReadyResult(711, 600, 880, 111*MS));
    }

    @Test public void fractionalSettlementRoundsUpWithinSameRelease() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(666_666, 90*MS, 60*MS);
        q.record(700_000, 108*MS, 95*MS);
        q.record(733_333, 139*MS, 100*MS);
        q.record(766_666, 155*MS, 105*MS+1);
        assertArrayEquals(new long[] {12, 16, 39},
                q.captureCheckDelaysWithRecoveryMs(139*MS, 100*MS));
        assertEquals(766_666L, q.captureReadyResult(712, 600, 880, 112*MS));
    }

    @Test public void settlementCannotCrossNextReleaseSlack() {
        PlayFrameReceipt q = frames(125, 105);
        assertArrayEquals(new long[] {25, 29}, q.captureCheckDelaysWithRecoveryMs(125*MS, 100*MS));
        assertEquals(PlayFrameReceipt.QUEUED_AHEAD,
                q.captureReadyResult(711, 600, 880, 111*MS));
    }

    @Test public void nativeWindowAndIdentityStillRejectInvalidCapture() {
        PlayFrameReceipt q = frames(139, 105);
        assertEquals(PlayFrameReceipt.OUTSIDE_CLOCK_WINDOW,
                q.captureReadyResult(711, 600, 750, 111*MS));
        assertEquals(PlayFrameReceipt.RELEASE_TOO_OLD,
                q.captureReadyResult(721, 600, 880, 121*MS));
        q.record(800_000, 162*MS, 112*MS);
        assertFalse(q.sameFrameDuring(766_666, 111*MS, 113*MS));
    }
}
