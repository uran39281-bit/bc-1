package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayArmLatePlannerTest {
    private static final long MS = 1_000_000L;

    @Test public void newerUnsettledBufferCannotHideIntermediateRelease() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(666_666, 98*MS, 70*MS);
        q.record(700_000, 122*MS, 95*MS);
        q.record(733_333, 139*MS, 100*MS);
        // The deferred planner for the 100ms callback runs after this callback.
        q.record(766_666, 155*MS, 105*MS);
        assertEquals(PlayFrameReceipt.QUEUE_IDENTITY_MISMATCH,
                q.captureReadyResult(700, 600, 880, 106*MS));
        assertEquals(PlayFrameReceipt.RELEASE_TOO_OLD,
                q.captureReadyResult(700, 600, 880, 111*MS));
        assertArrayEquals(new long[] {22, 39},
                q.captureCheckDelaysWithRecoveryMs(139*MS, 100*MS));
        assertEquals(766_666L, q.captureReadyResult(725, 600, 880, 122*MS));
    }

    @Test public void newerBufferSettlementCanStillUsePreviousRelease() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(700_000, 100*MS, 70*MS);
        q.record(733_333, 139*MS, 100*MS);
        q.record(766_666, 155*MS, 105*MS);
        assertArrayEquals(new long[] {11, 39},
                q.captureCheckDelaysWithRecoveryMs(139*MS, 100*MS));
        assertEquals(766_666L, q.captureReadyResult(711, 700, 880, 111*MS));
        assertEquals(PlayFrameReceipt.RELEASE_TOO_OLD,
                q.captureReadyResult(713, 700, 880, 113*MS));
    }

    @Test public void shiftedWakeStillRejectsOutsideWindowAndChangedBuffer() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(700_000, 100*MS, 70*MS);
        q.record(733_333, 139*MS, 100*MS);
        q.record(766_666, 155*MS, 105*MS);
        assertEquals(PlayFrameReceipt.OUTSIDE_CLOCK_WINDOW,
                q.captureReadyResult(711, 700, 750, 111*MS));
        assertEquals(766_666L, q.captureReadyResult(711, 700, 880, 111*MS));
        q.record(800_000, 162*MS, 112*MS);
        assertFalse(q.sameFrameDuring(766_666, 111*MS, 113*MS));
    }
}
