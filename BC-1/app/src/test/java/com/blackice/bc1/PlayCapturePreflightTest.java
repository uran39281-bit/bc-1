package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public class PlayCapturePreflightTest {
    @Test public void rejectedPollDoesNotReadSurfaceGeometry() {
        int[] geometry = {0};
        long[] rejected = {0};
        assertFalse(PlayCapturePreflight.prepare(new Object(), () -> -3,
                value -> rejected[0] = value, () -> geometry[0]++));
        assertEquals(-3L, rejected[0]);
        assertEquals(0, geometry[0]);
    }

    @Test public void timeIsReadUnderReceiptLockAndGeometryOutsideIt() {
        Object receipt = new Object();
        int[] geometry = {0};
        // Model a release that becomes eligible while acquiring the monitor:
        // an earlier time would still see the previous, expired release.
        assertTrue(PlayCapturePreflight.prepare(receipt,
                () -> Thread.holdsLock(receipt) ? 866666L : -3L,
                value -> fail("stale release time: " + value), () -> {
                    assertFalse(Thread.holdsLock(receipt));
                    geometry[0]++;
                }));
        assertEquals(1, geometry[0]);
    }

    @Test public void acceptedPollPreparesGeometryExactlyOnceAfterReadiness() {
        StringBuilder order = new StringBuilder();
        assertTrue(PlayCapturePreflight.prepare(new Object(), () -> {
            order.append("ready"); return 400000L;
        }, value -> fail("unexpected rejection"), () -> order.append("geometry")));
        assertEquals("readygeometry", order.toString());
    }

    @Test public void untrackedPlayerDoesNotReadReceipt() {
        int[] geometry = {0};
        assertTrue(PlayCapturePreflight.prepare(null, () -> {
            fail("no receipt"); return -1;
        }, value -> fail("unexpected rejection"), () -> geometry[0]++));
        assertEquals(1, geometry[0]);
    }
}
