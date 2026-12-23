package com.blackice.bc1.core;

import org.junit.Test;
import static org.junit.Assert.*;

public final class FrameClockCadenceTest {
    @Test public void thirtyFpsDecoderSamplesNeverSelectThePreviousSourceFrame() {
        for (int frame = 0; frame < 120; frame++) {
            long sampleMs = FrameClock.sampleTimeMs(frame, 30);
            assertEquals("frame " + frame + " sampled at " + sampleMs + " ms",
                    frame, FrameClock.frameAt(sampleMs, 30));
        }
    }

    @Test public void decoderSamplingDoesNotMoveExactEncodedPresentationTime() {
        assertEquals(33_333, FrameClock.frameTimeUs(1, 30));
        assertEquals(33, FrameClock.frameTimeMs(1, 30));
        assertEquals(34, FrameClock.sampleTimeMs(1, 30));
        assertEquals(67, FrameClock.sampleTimeMs(2, 30));
        assertEquals(100, FrameClock.sampleTimeMs(3, 30));
    }

    @Test public void finalSixtyFpsRangeSampleSelectsItsOwnSourceFrame() {
        long sampleMs = FrameClock.sampleTimeMs(1799, 60);
        assertEquals(29_984, sampleMs);
        assertEquals(1799, FrameClock.frameAt(sampleMs, 60));
        assertEquals(29_983_333, FrameClock.frameTimeUs(1799, 60));
    }
}
