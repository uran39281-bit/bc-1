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

    @Test public void decodedWindowsCannotSubstituteZerosForMissingInRangeAudio() {
        float[] expected = noise(FRAMES, 234);
        int margin = 5760, all = FRAMES + 2 * margin;
        float[] aligned = new float[2 * all];
        System.arraycopy(expected, 0, aligned, 2 * margin, expected.length);
        for (int lag : new int[]{0, 2048, -1600}) {
            float[] actual = new float[2 * all];
            System.arraycopy(expected, 0, actual, 2 * (margin + lag), expected.length);
            assertEquals(lag, SyncMatcher.lagDecoded(expected, actual, margin, all, all, 0L));
        }
        // At either export edge, the required count already excludes deliberate padding.
        int edge = FRAMES + margin;
        assertEquals(0, SyncMatcher.lagDecoded(expected, aligned, margin, edge, edge, 0L));
        for (int missing : new int[]{1, 480, 960}) {
            float[] truncated = aligned.clone();
            java.util.Arrays.fill(truncated, 2 * (edge - missing), truncated.length, 0);
            // The old correlation alone mistakes the partial waveform for a match.
            assertEquals(0, SyncMatcher.lag(expected, truncated, margin));
            assertEquals(SyncMatcher.UNKNOWN, SyncMatcher.lagDecoded(
                    expected, truncated, margin, edge, edge - missing, 0L));
        }
        assertEquals(SyncMatcher.UNKNOWN, SyncMatcher.lagDecoded(expected, aligned, margin, all, edge, 0L));
        assertEquals(SyncMatcher.UNKNOWN, SyncMatcher.lagDecoded(expected, aligned, margin, edge, FRAMES, 0L));
        assertEquals(SyncMatcher.UNKNOWN, SyncMatcher.lagDecoded(expected, new float[2 * all], margin, all, 0, 0L));
        assertEquals(SyncMatcher.UNKNOWN, SyncMatcher.lagDecoded(new float[expected.length],
                new float[2 * all], margin, all, all, 0L));
    }

    @Test public void timestampGapFillCannotMasqueradeAsDecodedPcm() {
        float[] expected = noise(FRAMES, 234);
        int margin = 5760, all = FRAMES + 2 * margin;
        for (int lag : new int[]{0, 2048, -1600}) {
            for (int hole : new int[]{0, 1, 48, 480, 960}) {
                for (int at : new int[]{1000, 7200, 13000}) {
                    float[] actual = new float[2 * all];
                    System.arraycopy(expected, 0, actual, 2 * (margin + lag), expected.length);
                    java.util.Arrays.fill(actual, 2 * (margin + lag + at),
                            2 * (margin + lag + at + hole), 0f);
                    assertEquals(hole == 0 ? lag : SyncMatcher.UNKNOWN,
                            SyncMatcher.lagDecoded(expected, actual, margin, all, all, hole));
                }
            }
        }
        // Genuine silent PCM is not a timestamp gap.
        java.util.Arrays.fill(expected, 2000, 2960, 0f);
        float[] actual = new float[2 * all];
        System.arraycopy(expected, 0, actual, 2 * margin, expected.length);
        assertEquals(0, SyncMatcher.lagDecoded(expected, actual, margin, all, all, 0L));
    }

    private static float[] splitShift(float[] expected, int left, int right) {
        float[] actual = new float[expected.length + 4 * MARGIN];
        for (int i = 0; i < expected.length / 2; i++) {
            actual[2 * (MARGIN + left + i)] = expected[2 * i];
            actual[2 * (MARGIN + right + i) + 1] = expected[2 * i + 1];
        }
        return actual;
    }

    @Test public void louderChannelCannotHideConflictingQuietChannelTiming() {
        for (int quiet = 0; quiet < 2; quiet++) {
            for (float gain : new float[]{.05f, .1f, .2f, .3f, 1f}) {
                for (int[] pair : new int[][]{{2048,0},{-1600,0},{0,1600},{2048,2144}}) {
                    float[] expected = noise(FRAMES, 23);
                    for (int i = quiet; i < expected.length; i += 2) expected[i] *= gain;
                    int left = quiet == 0 ? pair[1] : pair[0];
                    int right = quiet == 1 ? pair[1] : pair[0];
                    assertEquals(SyncMatcher.CONFLICT, SyncMatcher.lag(
                            expected, splitShift(expected, left, right), MARGIN));
                }
            }
        }
    }

    @Test public void equalChannelTimingSurvivesUnequalGainOrSilence() {
        for (int quiet = 0; quiet < 2; quiet++) {
            for (float gain : new float[]{0, .05f, .2f, 1}) {
                for (int lag : new int[]{-4800,-1600,0,1,2048,4800}) {
                    float[] expected = noise(FRAMES, 27);
                    for (int i = quiet; i < expected.length; i += 2) expected[i] *= gain;
                    assertEquals(lag, SyncMatcher.lag(
                            expected, splitShift(expected, lag, lag), MARGIN));
                }
            }
        }
    }

    @Test public void missingActiveChannelCannotMasqueradeAsVerifiedTiming() {
        for (int channel = 0; channel < 2; channel++) {
            for (float gain : new float[]{.05f, .2f, 1f}) {
                for (int lag : new int[]{-1600, 0, 2048, 4800}) {
                    float[] expected = noise(FRAMES, 27);
                    for (int i = channel; i < expected.length; i += 2) expected[i] *= gain;
                    float[] actual = shifted(expected, lag);
                    int all = actual.length / 2;
                    assertEquals(lag, SyncMatcher.lagDecoded(expected, actual, MARGIN, all, all, 0));
                    for (int i = channel; i < actual.length; i += 2) actual[i] = 0;
                    assertEquals(SyncMatcher.CONFLICT, SyncMatcher.lagDecoded(expected, actual, MARGIN, all, all, 0));
                    Random random = new Random(45);
                    for (int i = channel; i < actual.length; i += 2) actual[i] = (random.nextFloat() - .5f) * .00001f;
                    assertEquals(SyncMatcher.CONFLICT, SyncMatcher.lagDecoded(expected, actual, MARGIN, all, all, 0));
                    for (int i = channel; i < expected.length; i += 2) expected[i] = 0;
                    assertEquals(lag, SyncMatcher.lagDecoded(expected, shifted(expected, lag), MARGIN, all, all, 0));
                    for (int i = channel; i < expected.length; i += 2) expected[i] = .00001f;
                    assertEquals(lag, SyncMatcher.lagDecoded(expected, shifted(expected, lag), MARGIN, all, all, 0));
                    assertEquals(SyncMatcher.UNKNOWN, SyncMatcher.lagDecoded(expected, actual, MARGIN, all, all - 1, 0));
                }
            }
        }
        float[] expected = noise(FRAMES, 27), silent = new float[expected.length + 4 * MARGIN];
        int all = silent.length / 2;
        assertEquals(SyncMatcher.CONFLICT, SyncMatcher.lagDecoded(expected, silent, MARGIN, all, all, 0));
        assertEquals(SyncMatcher.UNKNOWN, SyncMatcher.lagDecoded(new float[expected.length], silent, MARGIN, all, all, 0));
    }

    @Test public void invertedActiveChannelCannotMasqueradeAsVerifiedTiming() {
        int all = FRAMES + 2 * MARGIN;
        for (int channel = 0; channel < 2; channel++) {
            for (float gain : new float[]{.025f, .05f, .1f, .2f}) {
                for (int lag : new int[]{-MARGIN, -1600, 0, 2048, MARGIN}) {
                    float[] expected = noise(FRAMES, 87);
                    for (int i = channel; i < expected.length; i += 2) expected[i] *= gain;
                    float[] actual = shifted(expected, lag);
                    assertEquals(lag, SyncMatcher.lagDecoded(expected, actual, MARGIN, all, all, 0));
                    float[] inverted = actual.clone();
                    for (int i = channel; i < inverted.length; i += 2) inverted[i] = -inverted[i];
                    assertEquals(SyncMatcher.CONFLICT, SyncMatcher.lagDecoded(expected, inverted, MARGIN, all, all, 0));
                    for (int i = channel; i < inverted.length; i += 2) inverted[i] = inverted[i] * .8f + .002f;
                    assertEquals(SyncMatcher.CONFLICT, SyncMatcher.lagDecoded(expected, inverted, MARGIN, all, all, 0));
                    assertEquals(SyncMatcher.UNKNOWN, SyncMatcher.lagDecoded(expected, inverted, MARGIN, all, all - 1, 0));
                    for (int i = channel; i < actual.length; i += 2) actual[i] = actual[i] * .8f + .002f;
                    assertEquals(lag, SyncMatcher.lagDecoded(expected, actual, MARGIN, all, all, 0));
                    for (int i = channel; i < expected.length; i += 2) expected[i] = 0;
                    assertEquals(lag, SyncMatcher.lagDecoded(expected, shifted(expected, lag), MARGIN, all, all, 0));
                }
            }
        }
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
