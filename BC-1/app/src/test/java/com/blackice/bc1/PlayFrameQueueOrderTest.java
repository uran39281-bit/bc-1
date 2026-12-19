package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayFrameQueueOrderTest {
    private static final long MS = 1_000_000L;

    @Test public void lastQueuedMustAlsoBeTheReleasedFrame() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100 * MS, 90 * MS);
        q.record(433333, 99 * MS, 101 * MS);
        assertEquals(400000L, q.releasedAt(102 * MS));
        assertFalse(q.copyStartReady(400000, 102 * MS));
        assertEquals(-1L, q.captureReadyPts(400, 300, 880, 102 * MS));
        assertFalse(q.sameFrameDuring(400000, 102 * MS, 105 * MS));
        q.record(466666, 133 * MS, 120 * MS);
        assertEquals(466666L, q.captureReadyPts(467, 300, 880, 134 * MS));
        assertTrue(q.sameFrameDuring(466666, 134 * MS, 140 * MS));
    }

    @Test public void classifyRejectionsWithoutRelaxingAnyCaptureConstraint() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        assertEquals(PlayFrameReceipt.NO_RELEASED_FRAME, q.captureReadyResult(400, 300, 880, 90 * MS));
        q.record(400000, 100 * MS, 90 * MS);
        assertEquals(PlayFrameReceipt.OUTSIDE_CLOCK_WINDOW, q.captureReadyResult(299, 300, 880, 101 * MS));
        assertEquals(PlayFrameReceipt.RELEASE_TOO_OLD, q.captureReadyResult(400, 300, 880, 113 * MS));
        assertEquals(400000L, q.captureReadyResult(400, 300, 880, 101 * MS));
        q.record(433333, 133 * MS, 102 * MS);
        assertEquals(PlayFrameReceipt.QUEUED_AHEAD, q.captureReadyResult(400, 300, 880, 103 * MS));
        assertEquals(433333L, q.captureReadyResult(434, 300, 880, 134 * MS));
        q.record(466666, 132 * MS, 135 * MS);
        assertEquals(PlayFrameReceipt.QUEUE_IDENTITY_MISMATCH, q.captureReadyResult(434, 300, 880, 136 * MS));
    }

    @Test public void laterReportDoesNotChangeCompletedCopy() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100 * MS, 90 * MS);
        q.record(433333, 99 * MS, 108 * MS);
        assertTrue(q.sameFrameDuring(400000, 101 * MS, 107 * MS));
        assertFalse(q.sameFrameDuring(400000, 101 * MS, 108 * MS));
    }
}
