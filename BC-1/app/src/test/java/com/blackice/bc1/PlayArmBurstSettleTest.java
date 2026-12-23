package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayArmBurstSettleTest {
    private static final long MS = 1_000_000L;

    private static PlayFrameReceipt burst(long lastCallbackNs, long nextReleaseMs) {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(700_000, 100*MS, 70*MS);
        q.record(733_333, nextReleaseMs*MS, 99*MS);
        q.record(750_000, 150*MS, lastCallbackNs);
        return q;
    }

    @Test public void recoveryFollowsSecondKnownQueueSettlement() {
        PlayFrameReceipt q = burst(104*MS+500_000, 133);
        assertEquals(PlayFrameReceipt.QUEUE_IDENTITY_MISMATCH,
                q.captureReadyResult(704, 700, 880, 104*MS));
        assertEquals(PlayFrameReceipt.QUEUE_IDENTITY_MISMATCH,
                q.captureReadyResult(705, 700, 880, 105*MS));
        assertArrayEquals(new long[] {30, 41}, q.captureCheckDelaysWithRecoveryMs(100*MS, 70*MS));
        assertEquals(750_000L, q.captureReadyResult(711, 700, 880, 111*MS));
    }

    @Test public void exactAgeBoundaryRemainsEligible() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(700_000, 100*MS, 70*MS);
        q.record(733_333, 133*MS, 99*MS+1);
        q.record(750_000, 150*MS, 105*MS+500_000);
        assertArrayEquals(new long[] {30, 42}, q.captureCheckDelaysWithRecoveryMs(100*MS, 70*MS));
        assertEquals(750_000L, q.captureReadyResult(712, 700, 880, 112*MS));
    }

    @Test public void burstCannotCrossSlackOrAgeBudget() {
        assertArrayEquals(new long[] {30}, burst(104*MS+500_000, 125)
                .captureCheckDelaysWithRecoveryMs(100*MS, 70*MS));
        PlayFrameReceipt q = burst(104*MS+500_000, 133);
        assertEquals(PlayFrameReceipt.RELEASE_TOO_OLD,
                q.captureReadyResult(713, 700, 880, 113*MS));
    }

    @Test public void sampleWindowAndCompletionIdentityStillGateCopy() {
        PlayFrameReceipt q = burst(104*MS+500_000, 133);
        assertEquals(PlayFrameReceipt.OUTSIDE_CLOCK_WINDOW,
                q.captureReadyResult(711, 700, 740, 111*MS));
        q.record(766_666, 166*MS, 112*MS);
        assertFalse(q.sameFrameDuring(750_000, 111*MS, 113*MS));
    }
}
