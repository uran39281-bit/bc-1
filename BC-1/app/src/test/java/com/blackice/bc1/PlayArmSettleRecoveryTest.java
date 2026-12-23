package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayArmSettleRecoveryTest {
    private static final long MS = 1_000_000L;

    private static PlayFrameReceipt frames(long nextRelease, long nextCallback) {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(700_000, 100*MS, 70*MS);
        q.record(733_333, nextRelease*MS, nextCallback*MS);
        return q;
    }

    @Test public void recoverAfterEarlySettleWakeBeforeNextRelease() {
        PlayFrameReceipt q = frames(133, 99);
        // Earlier release recovery at 104ms still sees an unsettled new buffer.
        assertEquals(PlayFrameReceipt.QUEUE_IDENTITY_MISMATCH,
                q.captureReadyResult(700, 700, 880, 104*MS));
        // The settle wake at 105ms is too early for the real player clock.
        assertEquals(PlayFrameReceipt.OUTSIDE_CLOCK_WINDOW,
                q.captureReadyResult(697, 700, 880, 105*MS));
        long result = -1;
        // Model no other UI opportunity before the previous release expires.
        for (long delay : q.captureCheckDelaysWithRecoveryMs(133*MS, 99*MS)) {
            long now = 99 + delay;
            if (now > 112) break;
            result = q.captureReadyResult(697 + now - 105, 700, 880, now*MS);
            if (result >= 0) break;
        }
        assertEquals(733_333L, result);
    }

    @Test public void recoveryFollowsBothEligiblePrimaryWakesInOrder() {
        PlayFrameReceipt q = frames(133, 99);
        assertArrayEquals(new long[] {6, 10, 34, 38},
                q.captureCheckDelaysWithRecoveryMs(133*MS, 99*MS));
    }

    @Test public void noEarlierRecoveryWhenReleaseWouldBeTooOld() {
        PlayFrameReceipt q = frames(133, 104);
        assertArrayEquals(new long[] {6, 29, 33},
                q.captureCheckDelaysWithRecoveryMs(133*MS, 104*MS));
        assertEquals(PlayFrameReceipt.RELEASE_TOO_OLD,
                q.captureReadyResult(714, 700, 880, 114*MS));
    }

    @Test public void noEarlierRecoveryInsideNextReleaseSlack() {
        PlayFrameReceipt q = frames(123, 99);
        assertArrayEquals(new long[] {6, 24, 28},
                q.captureCheckDelaysWithRecoveryMs(123*MS, 99*MS));
        assertEquals(PlayFrameReceipt.QUEUED_AHEAD,
                q.captureReadyResult(701, 700, 880, 109*MS));
    }

    @Test public void recoveryStillRejectsChangedBufferOrOutOfWindowPts() {
        PlayFrameReceipt q = frames(133, 99);
        assertEquals(PlayFrameReceipt.OUTSIDE_CLOCK_WINDOW,
                q.captureReadyResult(701, 700, 720, 109*MS));
        assertEquals(733_333L, q.captureReadyResult(701, 700, 880, 109*MS));
        q.record(766_666, 166*MS, 110*MS);
        assertFalse(q.sameFrameDuring(733_333, 109*MS, 111*MS));
        assertEquals(PlayFrameReceipt.QUEUE_IDENTITY_MISMATCH,
                q.captureReadyResult(702, 700, 880, 110*MS));
    }
}
