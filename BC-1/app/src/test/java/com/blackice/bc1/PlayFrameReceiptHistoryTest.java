package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

/** The completion timestamp, not lock acquisition order, bounds a copy. */
public final class PlayFrameReceiptHistoryTest {
    private PlayFrameReceipt initial() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(1500000, 100, 70);
        return q;
    }

    @Test public void reportAfterCompletionCannotInvalidateCompletedCopy() {
        PlayFrameReceipt q = initial();
        q.record(1533333, 140, 111);
        assertTrue(q.sameFrameDuring(1500000, 101, 110));
    }

    @Test public void lateReportCannotRetroactivelyReleaseAFrame() {
        PlayFrameReceipt q = initial();
        q.record(1533333, 105, 111);
        assertEquals(1500000L, q.releasedAt(110));
        assertTrue(q.sameFrameDuring(1500000, 101, 110));
        assertEquals(1533333L, q.releasedAt(111));
    }

    @Test public void reportAtCompletionOrEarlierRemainsAmbiguous() {
        for (long queued : new long[]{101, 105, 110}) {
            PlayFrameReceipt q = initial();
            q.record(1533333, 140, queued);
            assertFalse(q.sameFrameDuring(1500000, 101, 110));
        }
    }

    @Test public void missingOriginalReceiptStillFailsClosed() {
        PlayFrameReceipt q = initial();
        for (int i = 0; i < 20; i++) q.record(1600000 + i, 200 + i, 190 + i);
        assertFalse(q.sameFrameDuring(1500000, 101, 110));
    }
}
