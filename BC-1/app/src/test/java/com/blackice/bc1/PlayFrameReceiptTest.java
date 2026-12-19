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
            long fire = now + PlayFrameReceipt.armDelayMs(release, now) * ms;
            assertTrue(fire >= release && fire - release < ms);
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
    @Test public void reproducesRun377QueuedAheadFrameMismatch() {
        // Effect 8/37/42 Play samples matched the proxy frame after the receipt,
        // not the receipt (play vs proxy RMS 11-39, against 0.9 when identity held).
        // Media3 had already queued the next frame for a release over 15 ms away.
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(1500000, 100 * ms, 70 * ms);
        q.record(1533333, 133 * ms, 102 * ms);
        assertEquals(-1L, q.captureReadyPts(1501, 300, 3820, 103 * ms));
        assertFalse(q.sameFrameDuring(1500000, 103 * ms, 110 * ms));
        assertEquals(1533333L, q.captureReadyPts(1534, 300, 3820, 134 * ms));
    }
    @Test public void frameQueuedDuringCopyIsRejectedWhateverItsReleaseTime() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(1500000, 100 * ms, 70 * ms);
        assertEquals(1500000L, q.captureReadyPts(1501, 300, 3820, 101 * ms));
        q.record(1533333, 140 * ms, 105 * ms);
        assertFalse(q.sameFrameDuring(1500000, 101 * ms, 112 * ms));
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
        assertTrue(q.sameFrameDuring(333333, 120, 180));
        q.record(366666, 200, 190);
        assertFalse(q.sameFrameDuring(333333, 120, 230));
        assertFalse(q.sameFrameDuring(366666, 120, 180));
        assertFalse(q.sameFrameDuring(333333, 180, 120));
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
        assertTrue(q.copyStartReady(300000, 104_000_000));
        assertFalse(q.copyStartReady(300000, 120_000_000));
        q.record(333333, 133_333_333, 110_000_000);
        // Frame 333333 is queued: PixelCopy would read it, not 300000.
        assertFalse(q.copyStartReady(300000, 111_000_000));
        assertFalse(q.copyStartReady(333333, 111_000_000));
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
        assertEquals(300000L, q.captureReadyPts(304,300,880,104_000_000));
        assertEquals(-1L, q.captureReadyPts(299,300,880,104_000_000));
        assertEquals(-1L, q.captureReadyPts(500,300,880,104_000_000));
        q.record(333333,133_333_333,108_000_000);
        // Reproduce the missed opportunity after a second main-thread dispatch.
        assertEquals(-1L, q.captureReadyPts(322,300,880,122_000_000));
        assertEquals(333333L, q.captureReadyPts(334,300,880,134_000_000));
        assertTrue(q.sameFrameDuring(333333,134_000_000,143_000_000));
        assertFalse(q.sameFrameDuring(300000,104_000_000,134_000_000));
        assertEquals(-1L, q.captureReadyPts(881,300,880,134_000_000));
        q.record(366666,141_000_000,134_000_000);
        assertEquals(-1L, q.captureReadyPts(334,300,880,134_000_000));
        assertEquals(366666L, q.captureReadyPts(342,300,880,142_000_000));
        assertFalse(q.sameFrameDuring(333333,134_000_000,142_000_000));
    }

    @Test public void rejectAmbiguousCopyAndNewPlayerHasNoOldReceipt() {
        assertTrue(PlayFrameReceipt.sameFrame(333333, 333333));
        assertFalse(PlayFrameReceipt.sameFrame(333333, 366666));
        assertFalse(PlayFrameReceipt.sameFrame(-1, -1));
        assertEquals(-1L, new PlayFrameReceipt().releasedAt(9999));
    }
}
