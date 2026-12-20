package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayArmLateRecoverySettleTest {
    private static final long MS = 1_000_000L;

    private static PlayFrameReceipt frames(long nextRelease, long nextCallback) {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(700_000, 100*MS, 70*MS);
        q.record(733_333, nextRelease*MS, nextCallback);
        return q;
    }

    @Test public void recoveryWaitsForKnownLateQueueSettlement() {
        PlayFrameReceipt q = frames(140, 99*MS);
        assertEquals(PlayFrameReceipt.QUEUE_IDENTITY_MISMATCH,
                q.captureReadyResult(704, 700, 880, 104*MS));
        assertArrayEquals(new long[] {30, 35},
                q.captureCheckDelaysWithRecoveryMs(100*MS, 70*MS));
        assertEquals(733_333L, q.captureReadyResult(705, 700, 880, 105*MS));
    }

    @Test public void fractionalSettlementRoundsUp() {
        PlayFrameReceipt q = frames(140, 99*MS+1);
        assertArrayEquals(new long[] {30, 36},
                q.captureCheckDelaysWithRecoveryMs(100*MS, 70*MS));
        assertEquals(733_333L, q.captureReadyResult(706, 700, 880, 106*MS));
    }

    @Test public void shiftedRecoveryMustRespectNextReleaseSlack() {
        PlayFrameReceipt q = frames(119, 99*MS);
        assertArrayEquals(new long[] {30},
                q.captureCheckDelaysWithRecoveryMs(100*MS, 70*MS));
        assertEquals(PlayFrameReceipt.QUEUED_AHEAD,
                q.captureReadyResult(705, 700, 880, 105*MS));
    }

    @Test public void shiftedRecoveryCannotAcceptChangedQueueOrOutsidePts() {
        PlayFrameReceipt q = frames(140, 99*MS);
        assertEquals(PlayFrameReceipt.OUTSIDE_CLOCK_WINDOW,
                q.captureReadyResult(705, 700, 720, 105*MS));
        q.record(766_666, 170*MS, 106*MS);
        assertFalse(q.sameFrameDuring(733_333, 105*MS, 107*MS));
        assertEquals(PlayFrameReceipt.RELEASE_TOO_OLD,
                q.captureReadyResult(713, 700, 880, 113*MS));
    }
}
