package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public class PlayArmPrimaryBurstTest {
    private static long ns(long ms) { return ms * 1_000_000L; }
    private static PlayFrameReceipt burst(long firstRelease, long firstNewQueue, long secondNewQueue) {
        PlayFrameReceipt r = new PlayFrameReceipt();
        r.record(760_000, ns(firstRelease), ns(60));
        r.record(780_000, ns(133), ns(90));
        r.record(800_000, ns(145), ns(firstNewQueue));
        r.record(820_000, ns(150), ns(secondNewQueue));
        return r;
    }
    @Test public void intermediateReleaseFollowsTwoSettlements() {
        PlayFrameReceipt r = burst(100, 99, 104);
        assertEquals(PlayFrameReceipt.QUEUE_IDENTITY_MISMATCH, r.captureReadyResult(800, 750, 850, ns(105)));
        assertEquals(820_000, r.captureReadyResult(800, 750, 850, ns(110)));
        assertArrayEquals(new long[]{20, 43}, r.captureCheckDelaysMs(ns(133), ns(90)));
    }
    @Test public void previousReleaseFollowsTwoSettlements() {
        PlayFrameReceipt r = burst(95, 95, 100);
        assertEquals(820_000, r.captureReadyResult(800, 750, 850, ns(106)));
        assertArrayEquals(new long[]{16, 43}, r.captureCheckDelaysMs(ns(133), ns(90)));
    }
    @Test public void neverExtendReleaseAge() {
        PlayFrameReceipt r = burst(100, 99, 105);
        r.record(840_000, ns(170), ns(110));
        assertEquals(PlayFrameReceipt.RELEASE_TOO_OLD, r.captureReadyResult(800, 750, 850, ns(116)));
        assertArrayEquals(new long[]{43}, r.captureCheckDelaysMs(ns(133), ns(90)));
    }
    @Test public void neverCrossNextReleaseSlack() {
        PlayFrameReceipt r = new PlayFrameReceipt();
        r.record(760_000, ns(100), ns(60));
        r.record(780_000, ns(120), ns(90));
        r.record(800_000, ns(145), ns(99));
        r.record(820_000, ns(150), ns(104));
        assertEquals(PlayFrameReceipt.QUEUED_AHEAD, r.captureReadyResult(800, 750, 850, ns(110)));
        assertArrayEquals(new long[]{30}, r.captureCheckDelaysMs(ns(120), ns(90)));
    }
}
