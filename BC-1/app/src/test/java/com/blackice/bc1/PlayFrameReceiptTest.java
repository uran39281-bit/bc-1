package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayFrameReceiptTest {
    @Test public void overdueCallbackCannotRewriteEarlierReleaseHistory() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100, 90);
        q.record(433333, 120, 150);
        assertEquals(400000L, q.releasedAt(149));
        assertEquals(433333L, q.releasedAt(150));
    }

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
    @Test public void releaseArmedCheckLabelsTheSettledQueuedBuffer() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100 * ms, 90 * ms);
        q.record(433333, 110 * ms, 95 * ms);
        long fire = 95 * ms + PlayFrameReceipt.armDelayMs(100 * ms, 95 * ms) * ms;
        assertEquals(433333L, q.captureReadyPts(400, 300, 880, fire));
        assertEquals(433333L, q.captureReadyPts(433, 300, 880, 111 * ms));
    }
    @Test public void futureMetadataCallbackMustSettleBeforeNamingTheSurfaceBuffer() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(1533333, 1533 * ms, 1500 * ms);
        q.record(1566667, 1566 * ms, 1533 * ms);

        // Run #403 Film Grain: PixelCopy still returned the 1.533 s proxy frame
        // when the metadata callback had just announced 1.567 s. The callback
        // precedes the codec's actual Surface queue, so do not label the copy
        // with that future frame during this short handoff.
        assertEquals(PlayFrameReceipt.QUEUED_AHEAD,
                q.captureReadyResult(1534, 1500, 2060, 1534 * ms));
        assertEquals(1566667L,
                q.captureReadyResult(1535, 1500, 2060, 1535 * ms));
        assertEquals(1566667L,
                q.captureReadyResult(1567, 1500, 2060, 1567 * ms));
    }
    @Test public void run501FilmGrainWaitsForTheExactSurfaceHandoff() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(300000, 300 * ms, 270 * ms);
        q.record(333333, 333 * ms, 310 * ms);

        // Run #501 accepted the 333333 metadata receipt three milliseconds
        // after its callback, but PixelCopy still returned a different grain
        // frame (13.50 RMS against a 9.69 bypass). Smooth effects retain the
        // proven short gate; exact per-frame noise waits for the Surface handoff.
        assertEquals(333333L,
                q.captureReadyResult(313, 300, 880, 313 * ms, false));
        assertEquals(PlayFrameReceipt.QUEUED_AHEAD,
                q.captureReadyResult(313, 300, 880, 313 * ms, true));
        assertEquals(333333L,
                q.captureReadyResult(322, 300, 880, 322 * ms, true));
    }
    @Test public void classifiesRejectionsWithTheRestoredReleaseRule() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        assertEquals(PlayFrameReceipt.NO_RELEASED_FRAME, q.captureReadyResult(400, 300, 880, 90 * ms));
        q.record(400000, 100 * ms, 90 * ms);
        assertEquals(PlayFrameReceipt.OUTSIDE_CLOCK_WINDOW, q.captureReadyResult(299, 300, 880, 101 * ms));
        assertEquals(400000L, q.captureReadyResult(400, 300, 880, 113 * ms));
        assertEquals(400000L, q.captureReadyResult(400, 300, 880, 101 * ms));
        // A future presentation becomes the PixelCopy source once the
        // callback-to-Surface handoff settles.
        q.record(433333, 133 * ms, 102 * ms);
        assertEquals(433333L,
                q.captureReadyResult(400, 300, 880, 116 * ms));
        assertEquals(PlayFrameReceipt.QUEUED_AHEAD,
                q.captureReadyResult(400, 300, 880, 103 * ms));
        assertEquals(433333L,
                q.captureReadyResult(400, 300, 880, 104 * ms));
        q.record(466666, 112 * ms, 104 * ms);
        assertEquals(PlayFrameReceipt.QUEUED_AHEAD,
                q.captureReadyResult(400, 300, 880, 105 * ms));
        assertEquals(466666L, q.captureReadyResult(400, 300, 880, 106 * ms));
        assertEquals(466666L, q.captureReadyPts(400, 300, 880, 106 * ms));
    }
    @Test public void immediateReleaseUsesCallbackTime() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(500000, 200, 110);
        q.record(600000, Long.MIN_VALUE + 1, 300);
        assertEquals(500000L, q.releasedAt(299));
        assertEquals(600000L, q.releasedAt(300));
    }
    @Test public void copyCompletionTracksQueueIdentityNotDelayedPresentation() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(333333, 100, 90);
        q.record(366666, 200, 110);
        assertFalse(q.sameFrameDuring(333333, 120, 180));
        assertFalse(q.sameFrameDuring(333333, 120, 230));
        assertTrue(q.sameFrameDuring(366666, 120, 180));
        assertTrue(q.sameFrameDuring(366666, 120, 230));
        q.record(400000, 240, 181);
        assertFalse(q.sameFrameDuring(366666, 120, 230));
        assertFalse(q.sameFrameDuring(333333, 180, 120));
    }

    @Test public void readbackIdentityGuardsSelectionAndBoundedCompletionDrift() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(366666, 366 * ms, 330 * ms);

        // A new frame queued one millisecond after the request can still race
        // the RenderThread's source acquisition and must reject the copy.
        q.record(400000, 400 * ms, 341 * ms);
        assertFalse(q.sameFrameAtReadbackStart(366666, 340 * ms, 420 * ms));

        PlayFrameReceipt slowGpu = new PlayFrameReceipt();
        slowGpu.record(366666, 366 * ms, 330 * ms);
        // A one-frame queue advance after the selection guard does not prove
        // that the already-retained source changed during slow GPU completion.
        slowGpu.record(400000, 400 * ms, 370 * ms);
        assertTrue(slowGpu.sameFrameAtReadbackStart(366666, 340 * ms, 420 * ms));
        assertFalse(slowGpu.sameFrameDuring(366666, 340 * ms, 420 * ms));

        // A short completion still guards its entire request interval.
        PlayFrameReceipt shortCopy = new PlayFrameReceipt();
        shortCopy.record(366666, 366 * ms, 330 * ms);
        shortCopy.record(400000, 400 * ms, 347 * ms);
        assertFalse(shortCopy.sameFrameAtReadbackStart(366666, 340 * ms, 349 * ms));
        assertFalse(new PlayFrameReceipt().sameFrameAtReadbackStart(0, 1, 2));
        assertFalse(shortCopy.sameFrameAtReadbackStart(366666, 350, 349));
    }

    @Test public void run407DelayedPixelCopyCannotKeepAnEarlierReceipt() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(666667, 666 * ms, 580 * ms);

        // Run #407 requested the first Anchor X copy at 585 ms but the native
        // callback did not return until 802 ms. The pixels came from the much
        // newer 1.333 s proxy frame, proving that source acquisition had not
        // completed inside the former 12 ms guard.
        q.record(1333333, 1333 * ms, 700 * ms);
        assertFalse(q.sameFrameAtReadbackStart(666667, 585 * ms, 802 * ms));
    }

    @Test public void run411ShakeRejectsQueueAdvanceAfterFormerTwelveMsGuard() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(666667, 666 * ms, 620 * ms);

        // Run #411 requested the first Shake copy at 634 ms and completed at
        // 663 ms, but the pixels match the proxy's 700 ms frame. Media3 queued
        // that future buffer after the old 12 ms guard and before native source
        // selection, so keeping the 666.667 ms receipt compared unlike frames.
        q.record(700000, 700 * ms, 650 * ms);
        assertFalse(q.sameFrameAtReadbackStart(666667, 634 * ms, 663 * ms));

        // A queue change after the bounded acquisition interval still permits
        // slow GPU completion; this avoids Run #409's whole-copy identity rule.
        PlayFrameReceipt retained = new PlayFrameReceipt();
        retained.record(666667, 666 * ms, 620 * ms);
        retained.record(700000, 700 * ms, 660 * ms);
        assertTrue(retained.sameFrameAtReadbackStart(666667, 634 * ms, 700 * ms));
    }

    @Test public void run415FilmGrainRequiresTheExactCompletionBuffer() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(366667, 366 * ms, 300 * ms);
        // Run #415 requested at 308 ms and returned at 468 ms. The pixels match
        // the proxy's 400 ms frame, while the reference used the 366.667 ms
        // receipt. The later buffer arrived after the ordinary 25 ms guard.
        q.record(400000, 400 * ms, 350 * ms);
        assertTrue("Smooth effects retain the bounded acquisition rule",
                q.sameFrameForReadback(366667, 308 * ms, 468 * ms, false));
        assertFalse("Stochastic grain must retry instead of comparing unlike noise",
                q.sameFrameForReadback(366667, 308 * ms, 468 * ms, true));
    }

    @Test public void completionDriftUsesTheExistingClockBound() {
        long ms = 1_000_000L;
        PlayFrameReceipt within = new PlayFrameReceipt();
        within.record(500000, 500 * ms, 480 * ms);
        within.record(600000, 600 * ms, 530 * ms);
        assertTrue(within.sameFrameAtReadbackStart(500000, 500 * ms, 650 * ms));

        PlayFrameReceipt beyond = new PlayFrameReceipt();
        beyond.record(500000, 500 * ms, 480 * ms);
        beyond.record(600001, 600 * ms, 530 * ms);
        assertFalse(beyond.sameFrameAtReadbackStart(500000, 500 * ms, 650 * ms));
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

    @Test public void heldSurfaceFrameRemainsCapturableAfterTheReleaseBudget() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        // Run 395 image/effect failures held two Surface buffers while the
        // player clock continued. The last buffer is still what PixelCopy reads,
        // and its exact PTS remains inside the original 100 ms clock tolerance.
        q.record(800000, 800 * ms, 790 * ms);
        assertEquals(800000L, q.captureReadyResult(875, 300, 880, 875 * ms));
        assertTrue(q.copyStartReady(800000, 875 * ms));
        assertTrue(q.sameFrameDuring(800000, 875 * ms, 879 * ms));

        // A settled future presentation is the current PixelCopy source even
        // when it was announced more than the former 12 ms budget ago.
        q.record(833333, 900 * ms, 820 * ms);
        assertEquals(833333L,
                q.captureReadyResult(833, 300, 880, 833 * ms));
    }

    @Test public void settledFutureSurfaceFrameRemainsCapturableUntilSuperseded() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(800000, 800 * ms, 790 * ms);
        q.record(833333, 900 * ms, 850 * ms);
        // Run #428 hit both sides of the former 2..12 ms queue-age slot and
        // missed the whole Film Grain window. The newest settled Surface
        // buffer remains PixelCopy's source until another buffer is queued.
        assertEquals(833333L,
                q.captureReadyResult(855, 300, 980, 855 * ms));
        assertTrue(q.copyStartReady(833333, 855 * ms));
        assertEquals(833333L,
                q.captureReadyResult(863, 300, 880, 863 * ms));
        assertEquals(833333L, q.captureReadyResult(901, 300, 980, 901 * ms));
        assertTrue(q.copyStartReady(833333, 901 * ms));
        assertTrue(q.sameFrameDuring(833333, 901 * ms, 905 * ms));
    }

    @Test public void run430ContinuouslyQueuedSurfaceMustNotDeadlock() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(800000, 800 * ms, 760 * ms);
        q.record(833333, 900 * ms, 850 * ms);

        // Run #430 rejected every shard's first window because Media3 always
        // had a future Surface buffer queued. Once the callback-to-Surface
        // handoff has settled, PixelCopy reads that newest queued buffer; name
        // it directly instead of waiting for a queue-empty state that never
        // occurs during continuous playback.
        assertEquals(833333L,
                q.captureReadyResult(870, 300, 880, 870 * ms));
        assertTrue(q.copyStartReady(833333, 870 * ms));
        assertTrue(q.sameFrameDuring(833333, 870 * ms, 875 * ms));
    }
    @Test public void scheduleCopyEarlyWithoutAcceptingAnAmbiguousFrame() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        assertFalse(q.copyStartReady(300000, 100_000_000));
        q.record(300000, 100_000_000, 98_000_000);
        q.record(333333, 133_333_333, 101_000_000);
        assertFalse(q.copyStartReady(300000, 104_000_000));
        assertFalse(q.copyStartReady(300000, 120_000_000));
        assertTrue(q.copyStartReady(333333, 104_000_000));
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
        q.record(333333,133_333_333,108_000_000);
        // A settled queued frame remains available after the former 12 ms cap.
        assertEquals(333333L, q.captureReadyPts(322,300,880,122_000_000));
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

    @Test public void reproducesRun390QueuedFilmGrainFrameAndRejectsAQueueChange() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(333333, 333 * ms, 300 * ms);
        q.record(366666, 366 * ms, 330 * ms);
        assertEquals(333333L, q.releasedAt(340 * ms));
        assertEquals(366666L, q.captureReadyPts(340, 300, 880, 340 * ms));
        assertEquals(366666L, q.captureReadyPts(367, 300, 880, 367 * ms));
        assertTrue(q.sameFrameDuring(366666, 367 * ms, 368 * ms));
        q.record(400000, 400 * ms, 368 * ms + 1);
        assertFalse(q.sameFrameDuring(366666, 367 * ms, 370 * ms));
    }

    @Test public void rejectAmbiguousCopyAndNewPlayerHasNoOldReceipt() {
        assertTrue(PlayFrameReceipt.sameFrame(333333, 333333));
        assertFalse(PlayFrameReceipt.sameFrame(333333, 366666));
        assertFalse(PlayFrameReceipt.sameFrame(-1, -1));
        assertEquals(-1L, new PlayFrameReceipt().releasedAt(9999));
    }
}
