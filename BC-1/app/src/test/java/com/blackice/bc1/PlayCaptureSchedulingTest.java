package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayCaptureSchedulingTest {
    private static final long MS = 1_000_000L;

    @Test public void settledFutureBufferCanRestoreMissedReleaseOpportunity() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 70*MS);
        q.record(433333, 133*MS, 99*MS);
        // The existing release wakeup is too early for the newest queued buffer.
        assertEquals(PlayFrameReceipt.QUEUE_IDENTITY_MISMATCH,
                q.captureReadyResult(400, 300, 880, 100*MS));
        long[] delays = q.captureCheckDelaysMs(133*MS, 99*MS);
        assertArrayEquals(new long[] {6, 34}, delays);
        long first = 99*MS + delays[0]*MS;
        assertEquals(433333L, q.captureReadyResult(405, 300, 880, first));
        assertTrue(q.sameFrameDuring(433333, first, first+5*MS));
        assertEquals(433333L, q.captureReadyResult(433, 300, 880, 99*MS+delays[1]*MS));
    }

    @Test public void extraWakeupDoesNotOverrideWindowOrChangedBuffer() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 70*MS);
        q.record(433333, 133*MS, 99*MS);
        long first = 99*MS + q.captureCheckDelaysMs(133*MS, 99*MS)[0]*MS;
        assertEquals(105*MS, first);
        assertEquals(PlayFrameReceipt.OUTSIDE_CLOCK_WINDOW,
                q.captureReadyResult(405, 300, 420, first));
        q.record(466666, 166*MS, 104*MS);
        assertEquals(PlayFrameReceipt.QUEUE_IDENTITY_MISMATCH,
                q.captureReadyResult(405, 300, 880, first));
    }

    @Test public void noRedundantWakeupWhenPreviousReleaseCannotBeUsed() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 70*MS);
        assertArrayEquals(new long[] {30}, q.captureCheckDelaysMs(100*MS, 70*MS));
        q.record(433333, 112*MS, 99*MS);
        assertArrayEquals(new long[] {13}, q.captureCheckDelaysMs(112*MS, 99*MS));
        PlayFrameReceipt old = new PlayFrameReceipt();
        old.record(400000, 80*MS, 70*MS);
        old.record(433333, 133*MS, 99*MS);
        assertArrayEquals(new long[] {34}, old.captureCheckDelaysMs(133*MS, 99*MS));
    }

    @Test public void immediateAndAlreadyDueReleasesKeepSingleSettledWakeup() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, Long.MIN_VALUE+1, 100*MS);
        assertArrayEquals(new long[] {6}, q.captureCheckDelaysMs(Long.MIN_VALUE+1, 100*MS));
        assertArrayEquals(new long[] {6}, q.captureCheckDelaysMs(100*MS, 100*MS));
        assertEquals(400000L, q.captureReadyResult(400, 300, 880, 106*MS));
    }
}
