package com.blackice.bc1.engine.bc;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class SyncEvidenceTest {
    private static final int X = SyncMatcher.UNKNOWN;
    private final SyncEvidence evidence = new SyncEvidence(3500, new long[]{1500, 2000});

    @Test public void correctionNeedsTwoSeparatedSharedCheckpoints() {
        // Enumerate every combination of measured/missing anchors at a constant delay.
        for (int a = 0; a < 32; a++) for (int b = 0; b < 32; b++) {
            int[] first = new int[5], second = new int[5];
            for (int i = 0; i < 5; i++) {
                first[i] = (a & (1 << i)) != 0 ? 2048 : X;
                second[i] = (b & (1 << i)) != 0 ? 2048 : X;
            }
            int shared = a & b;
            boolean expected = false;
            for (int i = 0; i < 5; i++) for (int j = i + 1; j < 5; j++) {
                if ((shared & (1 << i)) != 0 && (shared & (1 << j)) != 0
                        && evidence.windows.get(j).startMs - evidence.windows.get(i).startMs
                        >= Math.max(300, evidence.durationMs / 8)) expected = true;
            }
            assertEquals("anchor masks " + a + "/" + b, expected,
                    evidence.corroborates(evidence.assess(first), evidence.assess(second)));
        }
    }

    @Test public void correctionRejectsConflictingIndependentMeasurements() {
        SyncEvidence.Measurement completed = evidence.assess(new int[]{X,2048,X,2048,X});
        int[][] candidates = {
                {X,2000,X,2000,X}, {X,1999,X,1999,X}, {X,2048,X,2097,X},
                {X,0,X,0,X}, {X,-2048,X,-2048,X}, {X,2048,X,2049,X},
                {2000,2048,X,X,2048}
        };
        boolean[] expected = {true,false,false,false,false,true,false};
        for (int i = 0; i < candidates.length; i++) {
            assertEquals("offset vector " + i, expected[i],
                    evidence.corroborates(evidence.assess(candidates[i]), completed));
        }
        assertFalse(evidence.corroborates(evidence.assess(new int[]{2000,2048,X,X,2048}),
                evidence.assess(new int[]{2096,2048,X,X,2048})));
        assertFalse(evidence.corroborates(null, completed));
    }

    @Test public void allMeasuredAnchorsAcrossBothReadsMustAgree() {
        for (int base : new int[]{250, 2048, 3700}) {
            for (int low : new int[]{0,1,12,24,36,47,48}) {
                for (int high : new int[]{0,1,12,24,36,47,48}) {
                    SyncEvidence.Measurement first = evidence.assess(new int[]{base-low,base,X,base,X});
                    SyncEvidence.Measurement second = evidence.assess(new int[]{X,base,X,base,base+high});
                    assertTrue(first.correctable());
                    assertTrue(second.correctable());
                    boolean expected = low + high <= SyncEvidence.PER_MS;
                    assertEquals(expected, evidence.corroborates(first, second));
                    assertEquals(expected, evidence.corroborates(second, first));
                }
            }
        }
    }

    @Test public void acrossTwoDistinctCutsOnlyConsistentLateAudioCanMove() {
        SyncEvidence.Measurement delay = evidence.assess(new int[]{X,2048,X,2049,X});
        assertTrue(delay.correctable());
        assertEquals(2, delay.count);
        assertFalse(evidence.assess(new int[]{X,2048,X,X,X}).correctable());
        assertFalse(evidence.assess(new int[]{0,2048,X,2048,X}).correctable());
        assertFalse(evidence.assess(new int[]{X,2484,X,2048,X}).correctable());
        assertFalse(evidence.assess(new int[]{X,-2048,X,-2048,X}).correctable());
        assertFalse(evidence.assess(new int[]{X,4000,X,4000,X}).correctable());
        assertFalse(evidence.assess(new int[]{X,X,X,X,X}).aligned());
        assertFalse(evidence.assess(new int[]{-220,-182,X,-180,X}).aligned());
        assertFalse(evidence.assess(new int[]{X,3800,X,3841,X}).correctable());
    }

    @Test public void verificationMustRecoverEveryPreviouslyMeasuredCheckpoint() {
        SyncEvidence.Measurement before = evidence.assess(new int[]{X,2880,X,2880,X});
        assertTrue(evidence.assess(new int[]{X,-1,X,1,X}).verifies(before));
        assertFalse(evidence.assess(new int[]{0,X,0,0,X}).verifies(before));
        assertFalse(evidence.assess(new int[]{X,2880,X,2880,X}).verifies(before));
        assertFalse(evidence.assess(new int[]{0,0,X,400,0}).verifies(before));
    }

    @Test public void correctedCopyRechecksUnionOfPreviouslyMeasuredAnchors() {
        int cases = 0;
        for (int a = 0; a < 32; a++) for (int b = 0; b < 32; b++) {
            SyncEvidence.Measurement first = evidence.assess(checkpointMask(a, 2048));
            SyncEvidence.Measurement before = evidence.assess(checkpointMask(b, 2048));
            if (!evidence.corroborates(first, before)) continue;
            for (int c = 0; c < 32; c++) {
                boolean expected = (c & (a | b)) == (a | b);
                assertEquals("anchor masks " + a + "/" + b + "/" + c, expected,
                        evidence.assess(checkpointMask(c, 0)).verifiesCorrection(first, before));
                cases++;
            }
        }
        assertEquals(10304, cases);
    }

    private static int[] checkpointMask(int mask, int lag) {
        int[] values = new int[5];
        for (int i = 0; i < values.length; i++) values[i] = (mask & (1 << i)) != 0 ? lag : X;
        return values;
    }

    @Test public void correctedCopyRejectsMissingOrConflictingPriorEvidence() {
        SyncEvidence.Measurement first = evidence.assess(new int[]{2048,2048,X,2048,X});
        SyncEvidence.Measurement before = evidence.assess(new int[]{X,2048,X,2048,2048});
        int[][] vectors = {
                {0,0,X,0,0}, {X,0,X,0,0}, {0,0,X,0,X}, {0,0,0,0,0},
                {192,192,X,192,192}, {193,193,X,193,193},
                {-192,-192,X,-192,-192}, {-193,-193,X,-193,-193},
                {0,0,X,0,49}, {0,0,X,0,48}
        };
        boolean[] expected = {true,false,false,true,true,false,true,false,false,true};
        for (int i = 0; i < vectors.length; i++) {
            assertEquals("residual vector " + i, expected[i],
                    evidence.assess(vectors[i]).verifiesCorrection(first, before));
        }
        SyncEvidence.Measurement aligned = evidence.assess(vectors[0]);
        assertFalse(aligned.verifiesCorrection(null, before));
        assertFalse(aligned.verifiesCorrection(first, null));
    }

    @Test public void localizedErrorKeepsTheTimelineAndMarksOnlyTheProblem() {
        SyncEvidence.Measurement m = evidence.assess(new int[]{0,2880,0,0,0});
        assertFalse(m.correctable());
        assertFalse(m.aligned());
        assertEquals(1500, m.markerMs);
    }

    @Test public void overlappingWindowsAreNotIndependentEvidence() {
        assertFalse(evidence.assess(new int[]{X,2880,2880,X,X}).correctable());
        SyncEvidence shortClip = new SyncEvidence(100, new long[]{-1200,5000});
        assertEquals(1, shortClip.windows.size());
        assertFalse(shortClip.assess(new int[]{2880}).correctable());
    }

    @Test public void retryCannotUseAbandonedOrUncapturedReferenceFrames() {
        for (int duration : new int[]{100,300,1000,3500}) {
            for (int block : new int[]{1,127,1024,4096}) {
                SyncEvidence s = new SyncEvidence(duration, new long[]{150,500,1500,2000});
                int frames = duration * 48;
                assertTrue(s.firstIncompleteMs() >= 0);
                captureConstant(s, 0, frames, block, .25f);
                assertEquals(-1L, s.firstIncompleteMs());
                assertTrue(s.windows.stream().allMatch(w -> w.audible()));
                s.resetCapture();
                assertTrue(s.firstIncompleteMs() >= 0);
                assertTrue(s.windows.stream().noneMatch(w -> w.audible()));
                SyncEvidence.Window last = s.windows.get(s.windows.size()-1);
                int gap = (int)(last.startMs * 48 + last.reference.length / 2 - 1);
                captureConstant(s, 0, gap, block, 0f);
                assertTrue(s.firstIncompleteMs() >= 0);
                assertTrue(s.windows.stream().noneMatch(w -> w.audible()));
                captureConstant(s, gap, gap + 1, block, 0f);
                assertEquals(-1L, s.firstIncompleteMs());
                assertTrue(s.windows.stream().noneMatch(w -> w.audible()));
                s.resetCapture();
                captureConstant(s, 0, frames, block, -.5f);
                assertEquals(-1L, s.firstIncompleteMs());
                assertTrue(s.windows.stream().allMatch(w -> w.reference[0] == -.5f
                        && w.reference[w.reference.length-1] == -.5f));
                s.resetCapture();
                for (SyncEvidence.Window w : s.windows) {
                    Arrays.fill(w.reference, 0f);
                    w.markComplete();
                }
                assertEquals(-1L, s.firstIncompleteMs());
            }
        }
    }

    private static void captureConstant(SyncEvidence s, int start, int end, int block, float value) {
        float[] pcm = new float[2*block];
        Arrays.fill(pcm, value);
        for (int frame = start; frame < end; frame += block) {
            s.capture(frame, pcm, Math.min(block, end-frame));
        }
    }

    @Test public void measuredMixRetainsSilenceRangeAndBlockBoundaries() {
        SyncEvidence s = new SyncEvidence(1000, new long[]{-2000,500,1000,4500});
        float[] block = new float[2048];
        for (int frame=0; frame<48000; frame+=1024) {
            int count=Math.min(1024,48000-frame);
            for (int i=0; i<count; i++) {
                int t=frame+i;
                block[2*i] = t < 24000 ? 0f : (t-24000)/24000f;
                block[2*i+1] = -block[2*i];
            }
            s.capture(frame,block,count);
        }
        assertEquals(3, s.windows.size());
        assertFalse(s.windows.get(0).audible());
        assertEquals(500, s.windows.get(1).atMs);
        for (SyncEvidence.Window w : s.windows) {
            for (int i=0; i<w.reference.length/2; i++) {
                long t = w.startMs*48+i;
                float expected = t < 24000 ? 0f : (t-24000)/24000f;
                assertTrue(w.reference[2*i] == expected && w.reference[2*i+1] == -expected);
            }
        }
    }

    @Test public void measuredCorrectionDoesNotHideOtherAudibleAmbiguousPoints() {
        int[] beforeLags = waveformLags(2048);
        int[] afterLags = waveformLags(0);
        assertArrayEquals(new int[]{X,2048,X,2048,X}, beforeLags);
        assertArrayEquals(new int[]{X,0,X,0,X}, afterLags);
        SyncEvidence.Measurement before = evidence.assess(beforeLags);
        SyncEvidence.Measurement after = evidence.assess(afterLags);
        assertTrue(before.correctable());
        assertEquals(2, before.count);
        assertTrue(after.aligned());
        assertTrue(after.verifies(before));
        assertEquals(2, after.count);
        assertEquals(0L, after.uncertainMs);
        assertEquals(1750L, evidence.assess(new int[]{0,0,X,0,0}).uncertainMs);
        assertEquals(-1L, evidence.assess(new int[]{0,0,0,0,0}).uncertainMs);
        assertFalse(evidence.assess(new int[]{0,X,0,0,X}).verifies(before));
        assertFalse(evidence.assess(new int[]{0,2048,0,0,0}).correctable());
        assertFalse(evidence.assess(new int[]{X,X,X,X,X}).aligned());
    }

    @Test public void measuredStereoConflictVetoesGlobalCorrectionEvenWithTwoSharedAnchors() {
        for (int quiet = 0; quiet < 2; quiet++) {
            for (float gain : new float[]{.05f, .2f, 1f}) {
                for (int[] pair : new int[][]{{2048,0},{-1600,0},{0,1600},{2048,2144}}) {
                    float[] ref = new float[28800];
                    java.util.Random random = new java.util.Random(23);
                    for (int i = 0; i < ref.length; i++) ref[i] = random.nextFloat() - .5f;
                    for (int i = quiet; i < ref.length; i += 2) ref[i] *= gain;
                    int margin = SyncEvidence.MARGIN;
                    float[] actual = new float[ref.length + 4 * margin];
                    for (int i = 0; i < ref.length / 2; i++) {
                        actual[2 * (margin + pair[quiet] + i)] = ref[2 * i];
                        actual[2 * (margin + pair[1-quiet] + i) + 1] = ref[2 * i + 1];
                    }
                    int value = SyncMatcher.lagDecoded(ref, actual, margin,
                            actual.length / 2, actual.length / 2, 0);
                    assertEquals(SyncMatcher.CONFLICT, value);
                    SyncEvidence.Measurement clean = evidence.assess(new int[]{X,2048,X,2048,X});
                    SyncEvidence.Measurement late = evidence.assess(new int[]{X,2048,value,2048,X});
                    assertFalse(late.correctable());
                    assertFalse(evidence.corroborates(clean, late));
                    assertFalse(evidence.corroborates(late, clean));
                    assertEquals(1750L, late.markerMs);
                    SyncEvidence.Measurement after = evidence.assess(new int[]{X,0,value,0,X});
                    assertFalse(after.aligned());
                    assertFalse(after.verifies(clean));
                }
            }
        }
    }

    @Test public void conflictAtAnyCheckpointMustNotBeTreatedAsMissingOrAligned() {
        for (int i = 0; i < 5; i++) {
            int[] late = {2048,2048,2048,2048,2048}, after = {0,0,0,0,0};
            late[i] = SyncMatcher.CONFLICT;
            assertFalse(evidence.assess(late).correctable());
            assertFalse(evidence.assess(after).verifies(evidence.assess(late)));
            after[i] = SyncMatcher.CONFLICT;
            assertFalse(evidence.assess(after).aligned());
            assertEquals(evidence.windows.get(i).atMs, evidence.assess(after).markerMs);
        }
    }

    @Test public void intentionalSilenceDoesNotCreateAnUncertainReviewMarker() {
        Arrays.fill(evidence.windows.get(1).reference, .1f);
        Arrays.fill(evidence.windows.get(3).reference, .1f);
        SyncEvidence.Measurement aligned = evidence.assess(new int[]{X,0,X,0,X});
        assertTrue(aligned.aligned());
        assertEquals(-1L, aligned.uncertainMs);
    }

    // Two unique stereo waveforms interspersed with audible periodic tones.
    private int[] waveformLags(int lag) {
        int[] values = new int[evidence.windows.size()];
        for (int j = 0; j < values.length; j++) {
            float[] ref = evidence.windows.get(j).reference;
            int margin = SyncEvidence.MARGIN;
            float[] actual = new float[ref.length + 4 * margin];
            if (j == 1 || j == 3) {
                java.util.Random random = new java.util.Random(j);
                for (int i = 0; i < ref.length; i++) ref[i] = random.nextFloat() - .5f;
                System.arraycopy(ref, 0, actual, 2 * (margin + lag), ref.length);
            } else {
                for (int i = 0; i < ref.length / 2; i++) {
                    float value = (float)(.08 * Math.sin(2 * Math.PI * 440 * (i - ref.length / 4) / 48000));
                    ref[2*i] = ref[2*i+1] = value;
                }
                for (int i = 0; i < actual.length / 2; i++) {
                    float value = (float)(.08 * Math.sin(2 * Math.PI * 440 * (i - actual.length / 4 - lag) / 48000));
                    actual[2*i] = actual[2*i+1] = value;
                }
            }
            values[j] = SyncMatcher.lag(ref, actual, margin);
        }
        return values;
    }

    @Test public void checkpointsBoundedForThousandsOfLoopedClips() {
        long[] edits=new long[2000];
        for (int i=0; i<edits.length; i++) edits[i]=(i+1)*1000L;
        SyncEvidence longProject=new SyncEvidence(2_001_000, edits);
        assertTrue(longProject.windows.size() <= 9);
        int[] lags=new int[longProject.windows.size()];
        Arrays.fill(lags, 0);
        assertTrue(longProject.assess(lags).aligned());
        assertFalse(longProject.assess(lags).correctable());
    }
}
