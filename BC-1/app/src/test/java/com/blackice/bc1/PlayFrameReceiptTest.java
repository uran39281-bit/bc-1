package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayFrameReceiptTest {
    @Test public void futureReleaseDoesNotReplaceCurrentFrame() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        assertEquals(-1L, q.releasedAt(100));
        q.record(333333, 100, 90);
        q.record(500000, 200, 110);
        assertEquals(333333L, q.releasedAt(150));
        assertEquals(500000L, q.releasedAt(200));
    }
    @Test public void reproducesRun363ClockFailuresWithoutRelaxingTolerance() {
        assertFalse(PlayFrameReceipt.inWindow(500000, 353, 300, 880));
        assertFalse(PlayFrameReceipt.inWindow(533333, 407, 300, 880));
        assertTrue(PlayFrameReceipt.inWindow(333333, 353, 300, 880));
    }
    @Test public void originalSampleWindowRemainsMandatory() {
        assertFalse(PlayFrameReceipt.inWindow(900000, 870, 300, 880));
        assertFalse(PlayFrameReceipt.inWindow(333333, 299, 300, 880));
    }
    @Test public void releaseArmedCheckLandsInsideCopyStartBudget() {
        // Run 377 window-0 misses: 4 ms main-thread polls rarely landed within
        // 12 ms of a 30 fps release. A check armed from the release itself must.
        long ms = 1_000_000L;
        long[] early = {0, 1, 999_999, 7 * ms + 1, 49 * ms};
        for (long ahead : early) {
            PlayFrameReceipt q = new PlayFrameReceipt();
            long now = 10_000 * ms, release = now + ahead;
            q.record(400000, now - 33 * ms, now - 40 * ms);
            q.record(433333, release, now);
            long target = Math.max(release, now + PlayFrameReceipt.QUEUE_SETTLE_NS);
            long fire = now + PlayFrameReceipt.armDelayMs(target, now) * ms;
            assertTrue(fire >= target && fire - target < ms);
            assertEquals(433333L, q.captureReadyPts(433, 300, 880, fire));
        }
        assertEquals(0L, PlayFrameReceipt.armDelayMs(5, 10));
    }
    @Test public void releaseArmedCheckStillRefusesAnImminentNextRelease() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100 * ms, 90 * ms);
        q.record(433333, 110 * ms, 95 * ms);
        long fire = 95 * ms + PlayFrameReceipt.armDelayMs(100 * ms, 95 * ms) * ms;
        assertEquals(-1L, q.captureReadyPts(400, 300, 880, fire));
    }
    @Test public void classifiesRejectionsWithTheRestoredReleaseRule() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        assertEquals(PlayFrameReceipt.NO_RELEASED_FRAME, q.captureReadyResult(400, 300, 880, 90 * ms));
        q.record(400000, 100 * ms, 90 * ms);
        assertEquals(PlayFrameReceipt.OUTSIDE_CLOCK_WINDOW, q.captureReadyResult(299, 300, 880, 101 * ms));
        assertEquals(PlayFrameReceipt.RELEASE_TOO_OLD, q.captureReadyResult(400, 300, 880, 113 * ms));
        assertEquals(400000L, q.captureReadyResult(400, 300, 880, 101 * ms));
        // A frame queued for a release 32 ms away does not block the copy (run 388),
        // but it is what the copy reads, once the codec has had time to queue it.
        q.record(433333, 133 * ms, 102 * ms);
        assertEquals(PlayFrameReceipt.QUEUE_IDENTITY_MISMATCH, q.captureReadyResult(400, 300, 880, 103 * ms));
        assertEquals(433333L, q.captureReadyResult(400, 300, 880, 108 * ms));
        q.record(466666, 112 * ms, 104 * ms);
        assertEquals(PlayFrameReceipt.QUEUED_AHEAD, q.captureReadyResult(400, 300, 880, 105 * ms));
        assertEquals(-1L, q.captureReadyPts(400, 300, 880, 105 * ms));
    }
    @Test public void copyIsIdentifiedByTheLastQueuedBufferRun389() {
        // Media3 queues a frame up to 50 ms before its release, and PixelCopy of a
        // SurfaceView reads the last queued buffer, not the released one.
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100 * ms, 60 * ms);
        q.record(433333, 133 * ms, 84 * ms);
        assertEquals(400000L, q.releasedAt(101 * ms));
        assertEquals(433333L, q.lastQueuedPts(101 * ms));
        assertEquals(433333L, q.captureReadyResult(400, 300, 880, 101 * ms));
        assertTrue(q.sameFrameDuring(433333, 101 * ms, 106 * ms));
        // Another buffer queued during the copy makes it ambiguous: retry, never guess.
        q.record(466666, 166 * ms, 104 * ms);
        assertFalse(q.sameFrameDuring(433333, 101 * ms, 106 * ms));
        assertFalse(q.sameFrameDuring(466666, 101 * ms, 106 * ms));
        // The copied frame must itself be in the original sample window.
        PlayFrameReceipt edge = new PlayFrameReceipt();
        edge.record(866666, 100 * ms, 60 * ms);
        edge.record(900000, 133 * ms, 84 * ms);
        assertEquals(PlayFrameReceipt.OUTSIDE_CLOCK_WINDOW, edge.captureReadyResult(866, 300, 880, 101 * ms));
    }
    @Test public void immediateReleaseUsesCallbackTime() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(500000, 200, 110);
        q.record(600000, Long.MIN_VALUE + 1, 300);
        assertEquals(500000L, q.releasedAt(299));
        assertEquals(600000L, q.releasedAt(300));
    }
    @Test public void copyCompletionIsIndependentOfDelayedUiObservation() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(333333, 100, 90);
        q.record(366666, 200, 110);
        // 366666 was queued at 110: the copy reads it although 333333 is still released.
        assertTrue(q.sameFrameDuring(366666, 120, 180));
        assertFalse(q.sameFrameDuring(333333, 120, 180));
        assertFalse(q.sameFrameDuring(366666, 120, 230));
        assertFalse(q.sameFrameDuring(366666, 180, 120));
    }
    @Test public void repeatedPtsDoesNotHideAnotherReleaseOrMissingHistory() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(366666, 200, 110);
        q.record(366666, 300, 280);
        assertFalse(q.sameFrameDuring(366666, 220, 310));
        assertTrue(q.sameFrameDuring(366666, 300, 320));
        assertFalse(q.sameFrameDuring(-1, 300, 320));
        assertFalse(new PlayFrameReceipt().sameFrameDuring(0, 100, 120));
        for (int i = 0; i < 20; i++) q.record(500000 + i, 400 + i, 390 + i);
        assertFalse(q.sameFrameDuring(366666, 220, 240));
    }
    @Test public void scheduleCopyEarlyWithoutAcceptingAnAmbiguousFrame() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        assertFalse(q.copyStartReady(300000, 100_000_000));
        q.record(300000, 100_000_000, 98_000_000);
        q.record(333333, 133_333_333, 101_000_000);
        assertTrue(q.copyStartReady(300000, 104_000_000));
        assertFalse(q.copyStartReady(300000, 120_000_000));
        assertFalse(q.copyStartReady(333333, 104_000_000));
        assertTrue(q.copyStartReady(333333, 134_000_000));
        assertTrue(q.sameFrameDuring(333333, 134_000_000, 143_000_000));
        assertFalse(q.sameFrameDuring(300000, 111_000_000, 134_000_000));
        q.record(366666, 141_000_000, 134_000_000);
        assertFalse(q.copyStartReady(333333, 134_000_000));
        assertTrue(q.copyStartReady(366666, 142_000_000));
        assertFalse(q.sameFrameDuring(333333, 134_000_000, 142_000_000));
        assertFalse(PlayFrameReceipt.inWindow(900000, 870, 300, 880));
        assertFalse(PlayFrameReceipt.inWindow(500000, 353, 300, 880));
        assertTrue(PlayFrameReceipt.inWindow(333333, 353, 300, 880));
    }

    @Test public void atomicCaptureReadinessRetainsOriginalWindowAndReleaseBudget() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        assertEquals(-1L, q.captureReadyPts(300,300,880,104_000_000));
        q.record(300000,100_000_000,98_000_000);
        q.record(333333,133_333_333,101_000_000);
        // 333333 was queued 3 ms earlier: too soon to know the surface holds it.
        assertEquals(-1L, q.captureReadyPts(304,300,880,104_000_000));
        assertEquals(333333L, q.captureReadyPts(308,300,880,108_000_000));
        // Reproduce the missed opportunity after a second main-thread dispatch.
        assertEquals(-1L, q.captureReadyPts(322,300,880,122_000_000));
        assertEquals(333333L, q.captureReadyPts(334,300,880,134_000_000));
        assertTrue(q.sameFrameDuring(333333,134_000_000,143_000_000));
        assertFalse(q.sameFrameDuring(300000,104_000_000,134_000_000));
        assertEquals(-1L, q.captureReadyPts(299,300,880,104_000_000));
        assertEquals(-1L, q.captureReadyPts(881,300,880,134_000_000));
        assertEquals(-1L, q.captureReadyPts(500,300,880,104_000_000));
        q.record(366666,141_000_000,134_000_000);
        assertEquals(-1L, q.captureReadyPts(334,300,880,134_000_000));
        assertEquals(366666L, q.captureReadyPts(342,300,880,142_000_000));
        assertFalse(q.sameFrameDuring(333333,134_000_000,142_000_000));
    }

    @Test public void delayedMetadataCannotRewriteActualCopyStartWithRepeatedPts() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100 * ms, 90 * ms);
        PlayFrameReceipt.CopyStart start = q.captureStart(400, 300, 880, () -> 105 * ms);
        assertEquals(400000L, start.pts);
        // The listener sampled its timestamp before the request but could not
        // publish the frame until after the request acquired the monitor.
        q.record(400000, 102 * ms, 101 * ms);
        assertEquals(PlayFrameReceipt.CopyState.INVALID, q.copyState(start, 110 * ms));
    }

    @Test public void delayedMetadataCannotRewriteQueuedIdentityEvenIfReleaseIsUnchanged() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100 * ms, 90 * ms);
        q.record(433333, 133 * ms, 96 * ms);
        PlayFrameReceipt.CopyStart start = q.captureStart(400, 300, 880, () -> 105 * ms);
        assertEquals(433333L, start.pts);
        q.record(433333, 134 * ms, 104 * ms);
        assertEquals(PlayFrameReceipt.CopyState.INVALID, q.copyState(start, 110 * ms));
    }

    @Test public void actualStartSnapshotStillAcceptsStableAndRejectsChangingFrames() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100 * ms, 90 * ms);
        PlayFrameReceipt.CopyStart start = q.captureStart(400, 300, 880, () -> 105 * ms);
        assertEquals(PlayFrameReceipt.CopyState.STABLE, q.copyState(start, 110 * ms));
        assertEquals(PlayFrameReceipt.CopyState.INVALID, q.copyState(start, 104 * ms));
        q.record(433333, 133 * ms, 108 * ms);
        assertEquals(PlayFrameReceipt.CopyState.QUEUE_CHANGED, q.copyState(start, 110 * ms));
        assertEquals(PlayFrameReceipt.CopyState.STABLE, q.copyState(start, 107 * ms));
        assertEquals(PlayFrameReceipt.RELEASE_TOO_OLD,
                q.captureStart(400, 300, 880, () -> 120 * ms).pts);
    }

    @Test public void rejectAmbiguousCopyAndNewPlayerHasNoOldReceipt() {
        assertTrue(PlayFrameReceipt.sameFrame(333333, 333333));
        assertFalse(PlayFrameReceipt.sameFrame(333333, 366666));
        assertFalse(PlayFrameReceipt.sameFrame(-1, -1));
        assertEquals(-1L, new PlayFrameReceipt().releasedAt(9999));
    }
}
