package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayCopyReceiptTest {
    private static final long MS = 1_000_000L;

    @Test public void releaseChangesWithoutAnotherBufferBeingQueued() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 70*MS);
        q.record(433333, 133*MS, 95*MS);
        assertEquals(PlayFrameReceipt.CopyState.STABLE, q.copyState(433333, 104*MS, 133*MS-1));
        assertEquals(PlayFrameReceipt.CopyState.RELEASE_CHANGED, q.copyState(433333, 104*MS, 133*MS));
        assertFalse(q.sameFrameDuring(433333, 104*MS, 133*MS));
    }

    @Test public void queueAndReleaseChangesAreDistinctEvenWhenPtsRepeats() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 70*MS);
        q.record(400000, 133*MS, 110*MS);
        assertEquals(PlayFrameReceipt.CopyState.QUEUE_CHANGED, q.copyState(400000, 104*MS, 110*MS));
        assertEquals(PlayFrameReceipt.CopyState.BOTH_CHANGED, q.copyState(400000, 104*MS, 133*MS));
        assertFalse(q.sameFrameDuring(400000, 104*MS, 110*MS));
        assertFalse(q.sameFrameDuring(400000, 104*MS, 133*MS));
    }

    @Test public void missingHistoryWrongIdentityAndReversedClocksFailClosed() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 70*MS);
        assertEquals(PlayFrameReceipt.CopyState.INVALID, q.copyState(400000, 99*MS, 104*MS));
        assertEquals(PlayFrameReceipt.CopyState.INVALID, q.copyState(433333, 104*MS, 110*MS));
        assertEquals(PlayFrameReceipt.CopyState.INVALID, q.copyState(400000, 110*MS, 104*MS));
        assertEquals(PlayFrameReceipt.CopyState.INVALID, q.copyState(-1, 104*MS, 110*MS));
    }

    @Test public void callbackAfterCopyCannotRewriteEarlierRelease() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 90*MS);
        q.record(433333, 103*MS, 121*MS);
        assertEquals(400000, q.releasedAt(104*MS));
        assertTrue(q.sameFrameDuring(400000, 104*MS, 117*MS));
        assertEquals(433333, q.releasedAt(121*MS));
    }

    @Test public void lateCallbackWithRepeatedPtsStillBreaksTheInterval() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 90*MS);
        q.record(400000, 103*MS, 110*MS);
        assertFalse(q.sameFrameDuring(400000, 104*MS, 117*MS));
    }

    @Test public void reportAfterNativeCompletionCannotInvalidateCompletedCopy() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 70*MS);
        q.record(433333, 133*MS, 88*MS);
        assertEquals(433333, q.captureReadyResult(400, 300, 880, 104*MS));
        // The validation thread resumes after this late report arrives.
        q.record(466666, 110*MS, 121*MS);
        assertTrue(q.sameFrameDuring(433333, 104*MS, 117*MS));
        assertFalse(q.sameFrameDuring(433333, 104*MS, 121*MS));
    }

    @Test public void readinessUsesOnlyReportsKnownAtRequestTime() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100*MS, 70*MS);
        q.record(433333, 116*MS, 105*MS);
        assertEquals(400000, q.captureReadyResult(400, 300, 880, 104*MS));
        assertEquals(PlayFrameReceipt.QUEUED_AHEAD, q.captureReadyResult(400, 300, 880, 105*MS));
        assertFalse(q.sameFrameDuring(400000, 104*MS, 105*MS));
    }
}
