package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public class PlayCapturePreflightTest {
    @Test public void rejectedPollDoesNotReadSurfaceGeometryOrSubmit() {
        int[] geometry = {0}, submissions = {0};
        long[] rejected = {0};
        assertFalse(PlayCapturePreflight.capture(new Object(), () -> -3,
                value -> rejected[0] = value, () -> { submissions[0]++; return true; },
                () -> geometry[0]++));
        assertEquals(-3L, rejected[0]);
        assertEquals(0, geometry[0]);
        assertEquals(0, submissions[0]);
    }

    @Test public void timeIsReadUnderReceiptLockAndSubmissionAndGeometryOutsideIt() {
        Object receipt = new Object();
        int[] geometry = {0};
        assertTrue(PlayCapturePreflight.capture(receipt,
                () -> Thread.holdsLock(receipt) ? 866666L : -3L,
                value -> fail("stale release time: " + value), () -> {
                    assertFalse(Thread.holdsLock(receipt)); return true;
                }, () -> {
                    assertFalse(Thread.holdsLock(receipt));
                    geometry[0]++;
                }));
        assertEquals(1, geometry[0]);
    }

    @Test public void acceptedPollSubmitsBeforeReadingScreenshotGeometryExactlyOnce() {
        StringBuilder order = new StringBuilder();
        assertTrue(PlayCapturePreflight.capture(new Object(), () -> {
            order.append("ready"); return 400000L;
        }, value -> fail("unexpected rejection"), () -> {
            order.append("submit"); return true;
        }, () -> order.append("geometry")));
        assertEquals("readysubmitgeometry", order.toString());
    }

    @Test public void untrackedPlayerDoesNotReadReceipt() {
        int[] geometry = {0};
        assertTrue(PlayCapturePreflight.capture(null, () -> {
            fail("no receipt"); return -1;
        }, value -> fail("unexpected rejection"), () -> true, () -> geometry[0]++));
        assertEquals(1, geometry[0]);
    }

    @Test public void screenshotGeometryCannotConsumeTheLastTwoMillisecondsOfReleaseBudget() {
        long[] elapsedMs = {10}, submittedAt = {-1};
        assertTrue(PlayCapturePreflight.capture(new Object(), () -> 866666L,
                value -> fail("unexpected rejection"), () -> {
                    if (elapsedMs[0] > 12) return false;
                    submittedAt[0] = elapsedMs[0]; return true;
                }, () -> elapsedMs[0] += 3));
        assertEquals(10L, submittedAt[0]);
        assertEquals(13L, elapsedMs[0]);
    }

    @Test public void finalGateRejectionNeverReadsGeometryOrPretendsToSubmit() {
        int[] geometry = {0};
        assertFalse(PlayCapturePreflight.capture(new Object(), () -> 866666L,
                value -> fail("unexpected preliminary rejection"), () -> false,
                () -> geometry[0]++));
        assertEquals(0, geometry[0]);
    }
}
