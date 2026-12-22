package com.blackice.bc1.engine.bc;

import static org.junit.Assert.assertEquals;

import java.util.Random;
import org.junit.Test;

public final class SyncMatcherTest {
    private static final int FRAMES = 14400, MARGIN = 4800;

    private static float[] noise(int frames, int seed) {
        Random random = new Random(seed);
        float[] samples = new float[2 * frames];
        for (int i = 0; i < samples.length; i++) samples[i] = random.nextFloat() - .5f;
        return samples;
    }

    private static float[] shifted(float[] expected, int lag) {
        float[] actual = new float[expected.length + 4 * MARGIN];
        System.arraycopy(expected, 0, actual, 2 * (MARGIN + lag), expected.length);
        return actual;
    }

    @Test public void signedLagIsInStereoFramesIncludingSearchLimits() {
        float[] expected = noise(FRAMES, 23);
        for (int lag : new int[]{-MARGIN, -1600, -1, 0, 1, 2880, MARGIN}) {
            assertEquals(lag, SyncMatcher.lag(expected, shifted(expected, lag), MARGIN));
        }
    }

    @Test public void antiphaseStereoSurvivesGainDcNoiseAndSmoothing() {
        float[] expected = noise(FRAMES, 30);
        for (int i = 0; i < expected.length; i += 2) expected[i + 1] = -expected[i];
        float[] actual = shifted(expected, 1024);
        Random random = new Random(39);
        for (int i = actual.length - 1; i >= 2; i--) {
            actual[i] = .4f * actual[i] + .13f * actual[i - 2]
                    + (random.nextFloat() - .5f) * .025f + .02f;
        }
        assertEquals(1024, SyncMatcher.lag(expected, actual, MARGIN));
    }

    @Test public void isolatedTransientPreservesIntentionalLeadingSilence() {
        float[] expected = new float[2 * FRAMES];
        expected[2 * 8751 + 1] = .6f;
        assertEquals(-577, SyncMatcher.lag(expected, shifted(expected, -577), MARGIN));
    }

    @Test public void silenceConstantPowerAndUnrelatedAudioAreInconclusive() {
        float[] expected = new float[2 * FRAMES];
        assertEquals(SyncMatcher.UNKNOWN, SyncMatcher.lag(expected, shifted(expected, 0), MARGIN));
        java.util.Arrays.fill(expected, .125f);
        assertEquals(SyncMatcher.UNKNOWN, SyncMatcher.lag(expected, shifted(expected, 1), MARGIN));
        assertEquals(SyncMatcher.UNKNOWN, SyncMatcher.lag(
                noise(FRAMES, 25), noise(FRAMES + 2 * MARGIN, 26), MARGIN));
    }

    @Test public void periodicToneIsAmbiguousEvenWithZeroPaddedEdges() {
        float[] expected = tones(FRAMES, false);
        assertEquals(SyncMatcher.UNKNOWN, SyncMatcher.lag(expected, shifted(expected, 2056), MARGIN));
        assertEquals(SyncMatcher.UNKNOWN,
                SyncMatcher.lag(expected, tones(FRAMES + 2 * MARGIN, false), MARGIN));
    }

    @Test public void toneTransitionResolvesPeriodAmbiguity() {
        float[] expected = tones(FRAMES, true);
        float[] actual = tones(FRAMES + 2 * MARGIN, true);
        assertEquals(0, SyncMatcher.lag(expected, actual, MARGIN));
        assertEquals(1600, SyncMatcher.lag(expected, shifted(expected, 1600), MARGIN));
    }

    private static float[] tones(int frames, boolean transition) {
        float[] samples = new float[2 * frames];
        for (int i = 0; i < frames; i++) {
            double angle = 2 * Math.PI * (i - frames / 2) / 48000;
            double value = .08 * Math.sin(440 * angle);
            if (transition && i >= frames / 2) value += .08 * Math.sin(660 * angle);
            samples[i * 2] = samples[i * 2 + 1] = (float) value;
        }
        return samples;
    }

    @Test public void malformedAndIncompleteInputsAreInconclusive() {
        assertEquals(SyncMatcher.UNKNOWN, SyncMatcher.lag(null, new float[1024], 0));
        assertEquals(SyncMatcher.UNKNOWN, SyncMatcher.lag(new float[127], new float[127], 0));
        assertEquals(SyncMatcher.UNKNOWN, SyncMatcher.lag(new float[128], new float[256], MARGIN));
        float[] expected = noise(FRAMES, 28);
        expected[15] = Float.NaN;
        assertEquals(SyncMatcher.UNKNOWN, SyncMatcher.lag(expected, shifted(expected, 0), MARGIN));
    }
}
