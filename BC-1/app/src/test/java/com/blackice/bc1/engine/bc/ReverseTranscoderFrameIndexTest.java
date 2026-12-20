package com.blackice.bc1.engine.bc;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class ReverseTranscoderFrameIndexTest {
    @Test public void trimmedProxyKeepsAbsoluteFrameIdentityForIndexedFallback() {
        List<Long> times = List.of(0L, 33_333L, 66_666L, 100_000L, 133_333L);
        assertEquals(0, ReverseTranscoder.firstAtOrAfter(times, 0));
        assertEquals(1, ReverseTranscoder.firstAtOrAfter(times, 1));
        assertEquals(2, ReverseTranscoder.firstAtOrAfter(times, 50_000));
        assertEquals(3, ReverseTranscoder.firstAtOrAfter(times, 100_000));
        assertEquals(5, ReverseTranscoder.firstAtOrAfter(times, 200_000));
    }
    @Test public void missingFrameRetriesExactIdentityWithFreshDecoderState() {
        assertEquals(true, FrameReadRetry.indexedAvailable(35, 11));
        assertEquals(false, FrameReadRetry.indexedAvailable(27, 11));
        assertEquals(5, FrameReadRetry.attempts(true));
        assertEquals(false, FrameReadRetry.fresh(0, true));
        assertEquals(false, FrameReadRetry.indexed(0, true));
        assertEquals(true, FrameReadRetry.indexed(1, true));
        assertEquals(true, FrameReadRetry.fresh(2, true));
        assertEquals(false, FrameReadRetry.indexed(2, true));
        assertEquals(true, FrameReadRetry.fresh(3, true));
        assertEquals(true, FrameReadRetry.indexed(3, true));
        assertEquals(true, FrameReadRetry.fresh(4, true));
        assertEquals(false, FrameReadRetry.indexed(4, true));
        assertEquals(true, FrameReadRetry.overlap(4, true));
        assertEquals(10, FrameReadRetry.overlapStart(11));
        assertEquals(2, FrameReadRetry.overlapCount(11));
        assertEquals(1, FrameReadRetry.overlapSelection(11));
        assertEquals(0, FrameReadRetry.overlapStart(0));
        assertEquals(1, FrameReadRetry.overlapCount(0));
        assertEquals(0, FrameReadRetry.overlapSelection(0));
        assertEquals(2, FrameReadRetry.attempts(false));
        assertEquals(true, FrameReadRetry.fresh(1, false));
        assertEquals(false, FrameReadRetry.indexed(1, false));
    }

    @Test public void smallHdrProxyUsesOneBoundedExactSequence() {
        assertEquals(true, FrameReadRetry.sequentialBatchFits(135, 320, 180));
        assertEquals(true, FrameReadRetry.sequentialBatchFits(145, 320, 180));
        assertEquals(false, FrameReadRetry.sequentialBatchFits(146, 320, 180));
        assertEquals(true, FrameReadRetry.sequentialBatchFits(4, 1920, 1080));
        assertEquals(false, FrameReadRetry.sequentialBatchFits(5, 1920, 1080));
        assertEquals(false, FrameReadRetry.sequentialBatchFits(0, 320, 180));
        assertEquals(false, FrameReadRetry.sequentialBatchFits(135, 0, 180));
    }

    @Test public void emulatorHdrProxyRepairsOnlyBrightPaleNeutralAxisBias() {
        // Run 470 evidence: Play's ramp sample was (125,107,125), which exceeded the
        // unchanged 15-level neutrality limit. The full-strength decoded export was
        // (250,219,250), proving the tint was already present in the prepared proxy.
        assertEquals(true, 125 - 107 > 15); // reproduce the unchanged QC failure
        assertEquals(250, HdrNeutralRecovery.correctedGreen(250, 219, 250));
        assertEquals(true, Math.max(250, HdrNeutralRecovery.correctedGreen(250, 219, 250))
                - Math.min(250, HdrNeutralRecovery.correctedGreen(250, 219, 250)) <= 15);

        // Do not desaturate actual magenta, dark colour, or a non-neutral asymmetric colour.
        assertEquals(40, HdrNeutralRecovery.correctedGreen(250, 40, 250));
        assertEquals(85, HdrNeutralRecovery.correctedGreen(100, 85, 100));
        assertEquals(210, HdrNeutralRecovery.correctedGreen(245, 210, 190));
        assertEquals(230, HdrNeutralRecovery.correctedGreen(230, 230, 230));
    }

}
