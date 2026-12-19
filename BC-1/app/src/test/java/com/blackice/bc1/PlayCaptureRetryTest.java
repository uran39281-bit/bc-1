package com.blackice.bc1;

import org.junit.Test;

import static org.junit.Assert.*;

public class PlayCaptureRetryTest {
    @Test public void negativeNativeErrorIsCompletedAndRetriedWithinWindow() {
        assertTrue(PlayCaptureRetry.completed(-1));
        assertTrue(PlayCaptureRetry.shouldRetry(false, -1, 0, 3,
                0, 310, 314, 900));
        assertTrue(PlayCaptureRetry.shouldRetry(false, -1, 0, 3,
                1, 420, 424, 900));
        assertFalse(PlayCaptureRetry.shouldRetry(false, -1, 0, 3,
                2, 520, 524, 900));
    }

    @Test public void pendingSentinelIsNotACompletedCopyOrTransientError() {
        assertFalse(PlayCaptureRetry.completed(PlayCaptureRetry.PENDING));
        assertFalse(PlayCaptureRetry.shouldRetry(false, PlayCaptureRetry.PENDING,
                0, 3, 0, 310, 314, 900));
    }

    @Test public void retryNeverEscapesOriginalSampleWindow() {
        assertFalse(PlayCaptureRetry.shouldRetry(false, -1, 0, 3,
                0, 310, -1, 900));
        assertFalse(PlayCaptureRetry.shouldRetry(false, -1, 0, 3,
                0, 890, 896, 900));
    }

    @Test public void documentedMissingBufferAndTimingRulesRemainBounded() {
        assertTrue(PlayCaptureRetry.shouldRetry(false, 3, 0, 3,
                1, 310, 314, 900));
        assertFalse(PlayCaptureRetry.shouldRetry(false, 3, 0, 3,
                2, 310, 314, 900));
        assertTrue(PlayCaptureRetry.shouldRetry(true, 0, 0, 3,
                30, 310, 314, 900));
        assertFalse(PlayCaptureRetry.shouldRetry(true, 0, 0, 3,
                31, 310, 314, 900));
    }
}
