package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayFrameReceiptTest {
    @Test public void run584TrimmedSkewCannotAcceptUncorroboratedFutureBuffer() {
        // Real run 584: Play matched decoded frame 63 (2100000 us);
        // the receipt named frame 47 (1566666 us) at clock 1569 ms.
        // Both proxy and export matched the independent frame-47 reference.
        // Synthetic callback timings model that mismatch, not CI telemetry.
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(1566666, 1540 * ms, 1510 * ms);
        long requested = q.captureReadyResult(1569, 1500, 2060, 1569 * ms);
        assertEquals(1566666L, requested);
        assertTrue(q.sameFrameForReadback(requested, 1569 * ms, 1571 * ms, false));
        assertTrue(PlayCaptureRetry.validCompletedWindow(1569, 1569, requested, 1500, 2060));

        boolean exact = PlayFrameReceipt.requiresHeldConfirmation("keyframe/Skew Y/trim-seek-resume");
        // A held copy with different pixels cannot corroborate the running copy.
        long confirmed = exact ? q.confirmedReadbackPts(requested, 1572 * ms, 1575 * ms, false) : requested;
        assertEquals(-1L, confirmed);
        assertTrue(PlayCaptureRetry.shouldRetry(confirmed < 0, 0, 0, 3,
                0, 1569, 1569, requested, 1500, 2060));
        // Even matching pixels cannot name a settled frame outside the original
        // receipt/clock bound or sample window.
        q.record(2100000, 2100 * ms, 2090 * ms);
        assertEquals(-1L, q.confirmedReadbackPts(requested, 2120 * ms, 2125 * ms, true));
        assertFalse(PlayCaptureRetry.validCompletedWindow(1569, 1569, 2100000, 1500, 2060));
        assertFalse(PlayCaptureRetry.shouldRetry(true, 0, 0, 3,
                31, 1569, 1569, requested, 1500, 2060));
        // Ordinary valid running captures still retain their own exact receipt.
        PlayFrameReceipt stable = new PlayFrameReceipt();
        stable.record(1566666, 1540 * ms, 1510 * ms);
        assertEquals(1566666L, stable.confirmedReadbackPts(requested, 1572 * ms, 1575 * ms, true));
        for (String type : new String[]{"Position", "Scale", "Rotation", "Skew X", "Skew Y"}) {
            for (String mode : new String[]{"image", "video", "trim-seek-resume"}) {
                assertTrue(PlayFrameReceipt.requiresHeldConfirmation("keyframe/" + type + "/" + mode));
            }
        }
    }

    @Test public void temporalMotionTileRequiresHeldConfirmationEvenAtStaticIntensity() {
        // Motion Tile drifts in source time independently of keyframed intensity.
        for (String media : new String[]{"image", "video"}) {
            for (String mode : new String[]{"static", "intensity-keys"}) {
                assertTrue(PlayFrameReceipt.requiresHeldConfirmation("effect/81/" + media + "/" + mode));
            }
        }
        assertFalse(PlayFrameReceipt.requiresHeldConfirmation("effect/80/video/static"));
    }

    @Test public void run576MotionTileCannotKeepFourFrameOldReceipt() {
        // Run 576: real Play and compositor pixels matched decoded frame 16,
        // while the saved receipt was frame 12 (400000 us), request clock
        // 368 ms and completion clock 491 ms. Model that observed lag with
        // a synthetic release schedule, not invented real callback telemetry.
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 345 * ms, 330 * ms);
        q.record(433333, 390 * ms, 365 * ms);
        q.record(466666, 423 * ms, 398 * ms);
        q.record(500000, 456 * ms, 431 * ms);
        q.record(533333, 489 * ms, 464 * ms);
        long requested = q.captureReadyResult(368, 300, 880, 368 * ms);
        assertEquals(400000L, requested);
        assertTrue(q.sameFrameForReadback(requested, 368 * ms, 491 * ms, false));
        assertTrue(PlayCaptureRetry.validCompletedWindow(368, 491, requested, 300, 880));

        // An apparently successful native copy can name a later buffer.
        // The settled corroborating copy cannot validate this four-frame
        // jump: it exceeds the unchanged 100 ms receipt/request bound.
        boolean exact = PlayFrameReceipt.requiresHeldConfirmation("effect/81/video/static");
        long confirmed = exact ? q.confirmedReadbackPts(requested, 510 * ms, 514 * ms, true) : requested;
        assertEquals(-1L, confirmed);
        assertTrue(PlayCaptureRetry.shouldRetry(confirmed < 0, 0, 0, 3,
                0, 368, 491, requested, 300, 880));
        assertFalse(PlayCaptureRetry.shouldRetry(true, 0, 0, 3,
                31, 368, 491, requested, 300, 880));

        // A later real running copy in the same original window can pass
        // only with the same held pixels and a correctly named buffer.
        long retried = q.captureReadyResult(536, 300, 880, 536 * ms);
        assertEquals(533333L, retried);
        assertEquals(533333L, q.confirmedReadbackPts(retried, 540 * ms, 544 * ms, true));
        assertEquals(-1L, q.confirmedReadbackPts(retried, 540 * ms, 544 * ms, false));
        assertTrue(PlayCaptureRetry.validCompletedWindow(536, 544, retried, 300, 880));
        assertFalse(PlayCaptureRetry.validCompletedWindow(368, 544, retried, 300, 880));
    }

    @Test public void motionLabUsesHeldConfirmationOnBothMediaRoutes() {
        for (String preset : new String[]{"zoom-pulse", "push-in", "pull-out", "drift-up"}) {
            for (String media : new String[]{"image", "video"}) {
                assertTrue(PlayFrameReceipt.requiresHeldConfirmation("motion-lab/" + preset + "/" + media));
            }
        }
        assertTrue(PlayFrameReceipt.requiresHeldConfirmation("effect/42/video/static"));
        assertTrue(PlayFrameReceipt.requiresHeldConfirmation("effect/8/image/static"));
        assertTrue(PlayFrameReceipt.requiresHeldConfirmation("effect/37/video/intensity-keys"));
        assertFalse(PlayFrameReceipt.requiresHeldConfirmation("effect/25/video/static"));
    }

    @Test public void run575ZoomPulseCannotUseTheEarlierBoundedReceipt() {
        // Actual CI pixels match frame 47 (1566666 us), not reference frame
        // 45 (1500000 us). The following synthetic receipt schedule models
        // two pending buffers at the 1508 ms Play readback.
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(1500000, 1489 * ms, 1460 * ms);
        q.record(1533333, 1522 * ms, 1495 * ms);
        q.record(1566666, 1555 * ms, 1503 * ms);
        long pts = q.captureReadyResult(1508, 1500, 2060, 1508 * ms);
        assertEquals(1500000L, pts);
        assertTrue(q.sameFrameForReadback(pts, 1508 * ms, 1511 * ms, false));
        boolean exact = PlayFrameReceipt.requiresHeldConfirmation("motion-lab/zoom-pulse/video");
        // No reference score participates in identification. Pending buffers
        // cannot confirm a PTS until settled; unequal copies must retry.
        assertEquals(-1L, q.settledReadbackPts(pts, 1511 * ms, 1511 * ms));
        long accepted = exact ? q.confirmedReadbackPts(pts, 1580 * ms, 1583 * ms, true) : pts;
        assertEquals(1566666L, accepted);
        assertTrue(PlayFrameReceipt.inWindow(accepted, 1508, 1500, 2060));
        assertEquals(-1L, q.confirmedReadbackPts(pts, 1580 * ms, 1583 * ms, false));
        assertFalse(PlayFrameReceipt.inWindow(accepted, 1508, 1500, 1540));
    }

    @Test public void run561WaitsOneVsyncForTheSurfaceLatch() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(333333, 300 * ms, 270 * ms);
        q.record(366666, 317 * ms, 287 * ms);

        // Run #561 recorded the 366666 release at the 317..323 ms copy,
        // while Play, the compositor, prepared proxy and export all decoded
        // frame 333333. SurfaceFlinger had not latched the scheduled buffer.
        assertEquals(366666L, q.releasedAt(323 * ms));
        assertEquals(333333L,
                q.captureReadyResult(323, 300, 880, 323 * ms, true));
        assertEquals(366666L, q.releasedAt(335 * ms));
    }

    @Test public void run558LabelsTheReleasedFrameShownByPlayAndExport() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(1533333, 1500 * ms, 1490 * ms);
        q.record(1566666, 1540 * ms, 1520 * ms);
        // Run #558 copied and independently decoded frame 46 from Play,
        // the compositor, prepared proxy and export at 1521..1524 ms.
        assertEquals(1533333L,
                q.captureReadyResult(1521, 1500, 2060, 1521 * ms, true));
        assertTrue(q.sameFrameForReadback(1533333, 1521 * ms, 1524 * ms, true));
    }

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
            assertEquals(400000L, q.captureReadyPts(400, 300, 880, fire));
            assertEquals(433333L, q.captureReadyPts(433, 300, 880, fire + 18 * ms));
        }
        assertEquals(0L, PlayFrameReceipt.armDelayMs(5, 10));
    }
    @Test public void releaseArmedCheckLabelsTheVisibleFrame() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 100 * ms, 90 * ms);
        q.record(433333, 110 * ms, 95 * ms);
        long fire = 95 * ms + PlayFrameReceipt.armDelayMs(100 * ms, 95 * ms) * ms;
        assertEquals(400000L, q.captureReadyPts(400, 300, 880, fire + 18 * ms));
        assertEquals(433333L, q.captureReadyPts(433, 300, 880, 129 * ms));
    }
    @Test public void futureMetadataCallbackMustSettleBeforeNamingTheSurfaceBuffer() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(1533333, 1533 * ms, 1500 * ms);
        q.record(1566667, 1566 * ms, 1533 * ms);

        // The future callback does not replace the released frame.
        assertEquals(1533333L,
                q.captureReadyResult(1551, 1500, 2060, 1551 * ms));
        assertEquals(1533333L,
                q.captureReadyResult(1567, 1500, 2060, 1567 * ms));
        assertEquals(1566667L,
                q.captureReadyResult(1584, 1500, 2060, 1584 * ms));
    }
    @Test public void run501FilmGrainWaitsForTheExactSurfaceHandoff() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(300000, 266 * ms, 240 * ms);
        q.record(333333, 300 * ms, 270 * ms);
        q.record(366666, 333 * ms, 310 * ms);

        // Run #501 accepted the 333333 metadata receipt three milliseconds
        // after its callback, but PixelCopy still returned a different grain
        // frame (13.50 RMS against a 9.69 bypass). Smooth effects retain the
        // proven short gate; exact per-frame noise waits for the Surface handoff.
        assertEquals(300000L,
                q.captureReadyResult(313, 300, 880, 313 * ms, false));
        assertEquals(300000L,
                q.captureReadyResult(313, 300, 880, 313 * ms, true));
        assertEquals(333333L,
                q.captureReadyResult(322, 300, 880, 322 * ms, true));
    }
    @Test public void classifiesRejectionsWithTheRestoredReleaseRule() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        assertEquals(PlayFrameReceipt.NO_RELEASED_FRAME, q.captureReadyResult(400, 300, 880, 90 * ms));
        q.record(400000, 100 * ms, 90 * ms);
        assertEquals(PlayFrameReceipt.OUTSIDE_CLOCK_WINDOW, q.captureReadyResult(299, 300, 880, 118 * ms));
        assertEquals(400000L, q.captureReadyResult(400, 300, 880, 120 * ms));
        // A future presentation does not become visible before release.
        q.record(433333, 133 * ms, 102 * ms);
        assertEquals(400000L,
                q.captureReadyResult(400, 300, 880, 134 * ms));
        q.record(466666, 150 * ms, 134 * ms);
        assertEquals(400000L,
                q.captureReadyResult(400, 300, 880, 149 * ms));
        assertEquals(466666L, q.captureReadyResult(468, 300, 880, 168 * ms));
        assertEquals(466666L, q.captureReadyPts(468, 300, 880, 168 * ms));
    }
    @Test public void immediateReleaseUsesCallbackTime() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(500000, 200, 110);
        q.record(600000, Long.MIN_VALUE + 1, 300);
        assertEquals(500000L, q.releasedAt(299));
        assertEquals(600000L, q.releasedAt(300));
    }
    @Test public void copyCompletionTracksVisiblePresentation() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        long ms = 1_000_000L;
        q.record(333333, 100 * ms, 90 * ms);
        q.record(366666, 200 * ms, 110 * ms);
        assertTrue(q.sameFrameDuring(333333, 120 * ms, 180 * ms));
        assertFalse(q.sameFrameDuring(333333, 120 * ms, 230 * ms));
        assertFalse(q.sameFrameDuring(366666, 120 * ms, 180 * ms));
        assertFalse(q.sameFrameDuring(366666, 120 * ms, 230 * ms));
        q.record(400000, 240 * ms, 181 * ms);
        assertTrue(q.sameFrameDuring(366666, 220 * ms, 230 * ms));
        assertFalse(q.sameFrameDuring(333333, 180, 120));
    }

    @Test public void readbackIdentityGuardsSelectionAndBoundedCompletionDrift() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(366666, 350 * ms, 330 * ms);

        // A new frame queued one millisecond after the request can still race
        // the RenderThread's source acquisition and must reject the copy.
        q.record(400000, 377 * ms, 341 * ms);
        assertFalse(q.sameFrameAtReadbackStart(366666, 370 * ms, 420 * ms));

        PlayFrameReceipt slowGpu = new PlayFrameReceipt();
        slowGpu.record(366666, 350 * ms, 330 * ms);
        // A one-frame queue advance after the selection guard does not prove
        // that the already-retained source changed during slow GPU completion.
        slowGpu.record(400000, 400 * ms, 370 * ms);
        assertTrue(slowGpu.sameFrameAtReadbackStart(366666, 370 * ms, 420 * ms));
        assertFalse(slowGpu.sameFrameDuring(366666, 370 * ms, 420 * ms));

        // A short completion still guards its entire request interval.
        PlayFrameReceipt shortCopy = new PlayFrameReceipt();
        shortCopy.record(366666, 350 * ms, 330 * ms);
        shortCopy.record(400000, 370 * ms, 347 * ms);
        assertFalse(shortCopy.sameFrameAtReadbackStart(366666, 370 * ms, 389 * ms));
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
        q.record(666667, 640 * ms, 620 * ms);

        // Run #411 requested the first Shake copy at 634 ms and completed at
        // 663 ms, but the pixels match the proxy's 700 ms frame. Media3 queued
        // that future buffer after the old 12 ms guard and before native source
        // selection, so keeping the 666.667 ms receipt compared unlike frames.
        q.record(700000, 677 * ms, 650 * ms);
        assertFalse(q.sameFrameAtReadbackStart(666667, 670 * ms, 700 * ms));

        // A queue change after the bounded acquisition interval still permits
        // slow GPU completion; this avoids Run #409's whole-copy identity rule.
        PlayFrameReceipt retained = new PlayFrameReceipt();
        retained.record(666667, 640 * ms, 620 * ms);
        retained.record(700000, 700 * ms, 660 * ms);
        assertTrue(retained.sameFrameAtReadbackStart(666667, 670 * ms, 730 * ms));
    }

    @Test public void run415FilmGrainRequiresTheExactCompletionBuffer() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(366667, 340 * ms, 300 * ms);
        // Run #415 requested at 308 ms and returned at 468 ms. The pixels match
        // the proxy's 400 ms frame, while the reference used the 366.667 ms
        // receipt. The later buffer arrived after the ordinary 25 ms guard.
        q.record(400000, 400 * ms, 350 * ms);
        assertTrue("Smooth effects retain the bounded acquisition rule",
                q.sameFrameForReadback(366667, 368 * ms, 468 * ms, false));
        assertFalse("Stochastic grain must retry instead of comparing unlike noise",
                q.sameFrameForReadback(366667, 368 * ms, 468 * ms, true));
    }

    @Test public void run570ExactReadbackNamesTheBufferPixelCopyActuallyAcquired()
            throws Exception {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(333333, 300 * ms, 270 * ms);
        q.record(366666, 333 * ms, 310 * ms);
        q.record(400000, 366 * ms, 344 * ms);

        // Run #570's encoded-frame probe proved that PixelCopy acquired frame
        // 12 while the request-time Surface receipt still named frame 10.
        // Exact effects must render their reference at the completion buffer,
        // while retaining the existing 100 ms clock-drift bound.
        java.lang.reflect.Method method = PlayFrameReceipt.class.getDeclaredMethod(
                "exactReadbackPts", long.class, long.class, long.class);
        method.setAccessible(true);
        assertEquals(400000L, ((Long) method.invoke(
                q, 333333L, 318 * ms, 370 * ms)).longValue());

        q.record(466667, 433 * ms, 390 * ms);
        assertEquals(-1L, ((Long) method.invoke(
                q, 333333L, 318 * ms, 450 * ms)).longValue());
    }

    @Test public void completionDriftUsesTheExistingClockBound() {
        long ms = 1_000_000L;
        PlayFrameReceipt within = new PlayFrameReceipt();
        within.record(500000, 480 * ms, 460 * ms);
        within.record(600000, 600 * ms, 530 * ms);
        assertTrue(within.sameFrameAtReadbackStart(500000, 500 * ms, 650 * ms));

        PlayFrameReceipt beyond = new PlayFrameReceipt();
        beyond.record(500000, 480 * ms, 460 * ms);
        beyond.record(600001, 600 * ms, 530 * ms);
        assertFalse(beyond.sameFrameAtReadbackStart(500000, 500 * ms, 650 * ms));
    }

    @Test public void run572FutureBufferCannotBeNamedByCompletionTimeAlone() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(3133333, 3133 * ms, 3100 * ms);
        q.record(3166667, 3166 * ms, 3150 * ms);
        // Run 572 independently decoded Play frame 95 but the completion
        // timestamp labeled frame 94. A future queued buffer can be the
        // native copy source even before its scheduled presentation.
        assertEquals(-1L, q.confirmedReadbackPts(3133333, 3157 * ms, 3161 * ms, true));
        // Once paused and settled, a second *identical* native readback
        // may establish the newer identity, within the original 100 ms bound.
        assertEquals(3166667L, q.confirmedReadbackPts(3133333, 3184 * ms, 3188 * ms, true));
        assertEquals(-1L, q.confirmedReadbackPts(3133333, 3184 * ms, 3188 * ms, false));
    }

    @Test public void confirmationRejectsQueueChangesEvenBeforeScheduledRelease() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(400000, 400 * ms, 370 * ms);
        q.record(433333, 433 * ms, 419 * ms);
        assertEquals(-1L, q.confirmedReadbackPts(400000, 418 * ms, 420 * ms, true));
        assertEquals(433333L, q.confirmedReadbackPts(400000, 451 * ms, 452 * ms, true));
        q.record(433333, 480 * ms, 453 * ms);
        // A repeated PTS is still a different buffer.
        assertEquals(-1L, q.confirmedReadbackPts(400000, 452 * ms, 454 * ms, true));
    }

    @Test public void confirmationRetainsClockBoundAndRequiresHistory() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        assertEquals(-1L, q.confirmedReadbackPts(400000, 418 * ms, 420 * ms, true));
        q.record(500001, 500 * ms, 470 * ms);
        assertEquals(-1L, q.confirmedReadbackPts(400000, 518 * ms, 520 * ms, true));
        assertEquals(-1L, q.confirmedReadbackPts(500001, 520 * ms, 518 * ms, true));
    }
    @Test public void repeatedPtsDoesNotHideAnotherReleaseOrMissingHistory() {
        PlayFrameReceipt q = new PlayFrameReceipt();
        long ms = 1_000_000L;
        q.record(366666, 200 * ms, 110 * ms);
        q.record(366666, 300 * ms, 280 * ms);
        assertFalse(q.sameFrameDuring(366666, 220 * ms, 320 * ms));
        assertTrue(q.sameFrameDuring(366666, 318 * ms, 320 * ms));
        assertFalse(q.sameFrameDuring(-1, 318 * ms, 320 * ms));
        assertFalse(new PlayFrameReceipt().sameFrameDuring(0, 100, 120));
        for (int i = 0; i < 20; i++) q.record(500000 + i, (400 + i) * ms, (390 + i) * ms);
        assertFalse(q.sameFrameDuring(366666, 220 * ms, 240 * ms));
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

        // A future presentation remains pending until release.
        q.record(833333, 900 * ms, 820 * ms);
        assertEquals(800000L,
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
        assertEquals(800000L,
                q.captureReadyResult(855, 300, 980, 855 * ms));
        assertTrue(q.copyStartReady(800000, 855 * ms));
        assertEquals(800000L,
                q.captureReadyResult(863, 300, 880, 863 * ms));
        assertEquals(833333L, q.captureReadyResult(919, 300, 980, 919 * ms));
        assertTrue(q.copyStartReady(833333, 919 * ms));
        assertTrue(q.sameFrameDuring(833333, 919 * ms, 925 * ms));
    }

    @Test public void run430ContinuouslyQueuedSurfaceMustNotDeadlock() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(800000, 800 * ms, 760 * ms);
        q.record(833333, 900 * ms, 850 * ms);

        // Run #430 rejected every shard's first window because Media3 always
        // had a future callback pending. The released frame remains visible.
        assertEquals(800000L,
                q.captureReadyResult(870, 300, 880, 870 * ms));
        assertTrue(q.copyStartReady(800000, 870 * ms));
        assertTrue(q.sameFrameDuring(800000, 870 * ms, 875 * ms));
    }
    @Test public void scheduleCopyEarlyWithoutAcceptingAnAmbiguousFrame() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        assertFalse(q.copyStartReady(300000, 100 * ms));
        q.record(300000, 80 * ms, 70 * ms);
        q.record(333333, 133 * ms, 101 * ms);
        assertTrue(q.copyStartReady(300000, 104 * ms));
        assertTrue(q.copyStartReady(300000, 120 * ms));
        assertFalse(q.copyStartReady(333333, 104 * ms));
        assertTrue(q.copyStartReady(333333, 151 * ms));
        assertTrue(q.sameFrameDuring(333333, 151 * ms, 160 * ms));
        assertFalse(q.sameFrameDuring(300000, 111 * ms, 151 * ms));
        q.record(366666, 171 * ms, 150 * ms);
        assertTrue(q.copyStartReady(333333, 160 * ms));
        assertTrue(q.copyStartReady(366666, 189 * ms));
        assertFalse(q.sameFrameDuring(333333, 151 * ms, 189 * ms));
        assertFalse(PlayFrameReceipt.inWindow(900000, 870, 300, 880));
        assertFalse(PlayFrameReceipt.inWindow(500000, 353, 300, 880));
        assertTrue(PlayFrameReceipt.inWindow(333333, 353, 300, 880));
    }

    @Test public void atomicCaptureReadinessRetainsOriginalWindowAndReleaseBudget() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        assertEquals(-1L, q.captureReadyPts(300,300,880,104 * ms));
        q.record(300000,80 * ms,70 * ms);
        assertEquals(300000L, q.captureReadyPts(304,300,880,104 * ms));
        q.record(333333,133 * ms,108 * ms);
        // A settled queued frame remains available after the former 12 ms cap.
        assertEquals(300000L, q.captureReadyPts(322,300,880,122 * ms));
        assertEquals(333333L, q.captureReadyPts(334,300,880,151 * ms));
        assertTrue(q.sameFrameDuring(333333,151 * ms,160 * ms));
        assertFalse(q.sameFrameDuring(300000,104 * ms,151 * ms));
        assertEquals(-1L, q.captureReadyPts(299,300,880,104 * ms));
        assertEquals(-1L, q.captureReadyPts(881,300,880,151 * ms));
        assertEquals(-1L, q.captureReadyPts(500,300,880,104 * ms));
        q.record(366666,171 * ms,134 * ms);
        assertEquals(333333L, q.captureReadyPts(334,300,880,160 * ms));
        assertEquals(366666L, q.captureReadyPts(366,300,880,189 * ms));
        assertFalse(q.sameFrameDuring(333333,151 * ms,189 * ms));
    }

    @Test public void reproducesRun390QueuedFilmGrainFrameAndRejectsAQueueChange() {
        long ms = 1_000_000L;
        PlayFrameReceipt q = new PlayFrameReceipt();
        q.record(333333, 320 * ms, 300 * ms);
        q.record(366666, 366 * ms, 330 * ms);
        assertEquals(333333L, q.releasedAt(340 * ms));
        assertEquals(333333L, q.captureReadyPts(340, 300, 880, 340 * ms));
        assertEquals(366666L, q.captureReadyPts(384, 300, 880, 384 * ms));
        assertTrue(q.sameFrameDuring(366666, 384 * ms, 385 * ms));
        q.record(400000, 400 * ms, 385 * ms + 1);
        assertTrue(q.sameFrameDuring(366666, 384 * ms, 416 * ms));
        assertFalse(q.sameFrameDuring(366666, 384 * ms, 418 * ms));
    }

    @Test public void rejectAmbiguousCopyAndNewPlayerHasNoOldReceipt() {
        assertTrue(PlayFrameReceipt.sameFrame(333333, 333333));
        assertFalse(PlayFrameReceipt.sameFrame(333333, 366666));
        assertFalse(PlayFrameReceipt.sameFrame(-1, -1));
        assertEquals(-1L, new PlayFrameReceipt().releasedAt(9999));
    }
}
