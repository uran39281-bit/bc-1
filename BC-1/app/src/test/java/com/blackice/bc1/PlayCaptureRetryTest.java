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

    @Test public void run415LateCompletionKeepsTheValidatedInWindowBuffer() {
        // Run #415 requested effect 12's second copy at 738 ms. PixelCopy
        // completed while the player clock was 921 ms, but the independently
        // tracked Surface receipt was the 800 ms buffer and did not change
        // during native source selection. Completion latency must not relabel
        // that already-selected frame as an out-of-window sample.
        assertTrue(PlayCaptureRetry.validCompletedWindow(738, 921, 800000, 300, 880));

        // The original clock and receipt bounds remain mandatory.
        assertFalse(PlayCaptureRetry.validCompletedWindow(738, 921, 900000, 300, 880));
        assertFalse(PlayCaptureRetry.validCompletedWindow(881, 921, 800000, 300, 880));
        assertFalse(PlayCaptureRetry.validCompletedWindow(738, 700, 800000, 300, 880));
    }

    @Test public void compositionPlayerWithoutAReceiptKeepsTheOriginalClockRule() {
        // CompositionPlayer is not ExoPlayer, so video-static cases have no
        // frame-metadata receipt. Run #420 rejected these previously valid
        // captures after the receipt-aware rule was applied unconditionally.
        assertTrue(PlayCaptureRetry.validCompletedWindow(302, 375, -1, 300, 880));
        assertFalse(PlayCaptureRetry.validCompletedWindow(302, 921, -1, 300, 880));
        assertFalse(PlayCaptureRetry.validCompletedWindow(299, 375, -1, 300, 880));
    }
}
