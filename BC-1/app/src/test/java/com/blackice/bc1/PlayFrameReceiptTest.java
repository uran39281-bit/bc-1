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
    @Test public void rejectAmbiguousCopyAndNewPlayerHasNoOldReceipt() {
        assertTrue(PlayFrameReceipt.sameFrame(333333, 333333));
        assertFalse(PlayFrameReceipt.sameFrame(333333, 366666));
        assertFalse(PlayFrameReceipt.sameFrame(-1, -1));
        assertEquals(-1L, new PlayFrameReceipt().releasedAt(9999));
    }
}
