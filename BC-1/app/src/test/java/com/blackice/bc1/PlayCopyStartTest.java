package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayCopyStartTest {
    private static final long MS = 1_000_000L;

    private static PlayFrameReceipt receipt() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 70*MS);
        return q;
    }

    @Test public void preparationCannotSpendReleaseAgeBudget() {
        PlayFrameReceipt q = receipt();
        assertEquals(400000, q.captureReadyResult(400, 300, 880, 104*MS));
        PlayFrameReceipt.CopyStart start = q.captureStart(410, 300, 880, () -> 114*MS);
        assertEquals(PlayFrameReceipt.RELEASE_TOO_OLD, start.pts);
        assertEquals(-1, start.releasedPts);
        // The unchanged frame alone would not detect a too-late native start.
        assertTrue(q.sameFrameDuring(400000, 104*MS, 118*MS));
    }

    @Test public void newUnsettledBufferDuringPreparationIsRejected() {
        PlayFrameReceipt q = receipt();
        assertEquals(400000, q.captureReadyResult(400, 300, 880, 104*MS));
        q.record(433333, 133*MS, 106*MS);
        assertEquals(PlayFrameReceipt.QUEUE_IDENTITY_MISMATCH,
                q.captureStart(405, 300, 880, () -> 108*MS).pts);
    }

    @Test public void nextReleaseSlackIsRecheckedAfterPreparation() {
        PlayFrameReceipt q = receipt();
        q.record(433333, 122*MS, 90*MS);
        assertEquals(433333, q.captureReadyResult(400, 300, 880, 104*MS));
        assertEquals(PlayFrameReceipt.QUEUED_AHEAD,
                q.captureStart(405, 300, 880, () -> 109*MS).pts);
    }

    @Test public void acceptedStampNamesBothBuffersAtOneFreshTime() {
        PlayFrameReceipt q = receipt();
        q.record(433333, 133*MS, 90*MS);
        PlayFrameReceipt.CopyStart start = q.captureStart(400, 300, 880, () -> {
            assertTrue(Thread.holdsLock(q));
            return 106*MS;
        });
        assertEquals(106*MS, start.requestNs);
        assertEquals(433333, start.pts);
        assertEquals(400000, start.releasedPts);
        assertTrue(q.sameFrameDuring(start.pts, start.requestNs, 118*MS));
    }

    @Test public void finalClockAndPtsStillUseOriginalWindow() {
        PlayFrameReceipt q = receipt();
        assertEquals(PlayFrameReceipt.OUTSIDE_CLOCK_WINDOW,
                q.captureStart(881, 300, 880, () -> 104*MS).pts);
        q.record(900000, 133*MS, 90*MS);
        assertEquals(PlayFrameReceipt.OUTSIDE_CLOCK_WINDOW,
                q.captureStart(400, 300, 880, () -> 104*MS).pts);
    }
}
