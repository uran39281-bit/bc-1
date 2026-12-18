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
        assertTrue(q.sameFrameDuring(333333, 120, 180));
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
        assertEquals(300000L, q.captureReadyPts(304,300,880,104_000_000));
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

    @Test public void rejectAmbiguousCopyAndNewPlayerHasNoOldReceipt() {
        assertTrue(PlayFrameReceipt.sameFrame(333333, 333333));
        assertFalse(PlayFrameReceipt.sameFrame(333333, 366666));
        assertFalse(PlayFrameReceipt.sameFrame(-1, -1));
        assertEquals(-1L, new PlayFrameReceipt().releasedAt(9999));
    }
}
