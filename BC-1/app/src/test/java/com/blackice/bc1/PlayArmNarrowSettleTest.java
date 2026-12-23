package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayArmNarrowSettleTest {
    private static final long MS = 1_000_000L;

    private static PlayFrameReceipt frames(long nextRelease, long callbackNs) {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(700_000, 96*MS, 100*MS);
        q.record(733_333, nextRelease*MS, callbackNs);
        return q;
    }

    @Test public void settlementBetweenPrimaryAndExpiredRecoveryIsNotLost() {
        PlayFrameReceipt q = frames(140, 101*MS);
        assertEquals(PlayFrameReceipt.QUEUE_IDENTITY_MISMATCH,
                q.captureReadyResult(706, 700, 880, 106*MS));
        assertArrayEquals(new long[] {6, 7},
                q.captureCheckDelaysWithRecoveryMs(96*MS, 100*MS));
        assertEquals(733_333L, q.captureReadyResult(707, 700, 880, 107*MS));
        assertEquals(PlayFrameReceipt.RELEASE_TOO_OLD,
                q.captureReadyResult(710, 700, 880, 110*MS));
    }

    @Test public void fractionalSettlementAtAgeBoundaryIsEligible() {
        PlayFrameReceipt q = frames(140, 101*MS+1);
        assertArrayEquals(new long[] {6, 8},
                q.captureCheckDelaysWithRecoveryMs(96*MS, 100*MS));
        assertEquals(733_333L, q.captureReadyResult(708, 700, 880, 108*MS));
    }

    @Test public void settlementCannotExceedAgeOrNextReleaseSlack() {
        assertArrayEquals(new long[] {6}, frames(140, 102*MS+1)
                .captureCheckDelaysWithRecoveryMs(96*MS, 100*MS));
        assertArrayEquals(new long[] {6}, frames(121, 101*MS)
                .captureCheckDelaysWithRecoveryMs(96*MS, 100*MS));
    }

    @Test public void nativePtsAndCompletionIdentityRemainMandatory() {
        PlayFrameReceipt q = frames(140, 101*MS);
        assertEquals(PlayFrameReceipt.OUTSIDE_CLOCK_WINDOW,
                q.captureReadyResult(707, 700, 720, 107*MS));
        q.record(766_666, 170*MS, 108*MS);
        assertFalse(q.sameFrameDuring(733_333, 107*MS, 109*MS));
    }
}
