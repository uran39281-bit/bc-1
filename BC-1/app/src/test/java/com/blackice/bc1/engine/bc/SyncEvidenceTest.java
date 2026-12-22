package com.blackice.bc1.engine.bc;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public final class SyncEvidenceTest {
    private static final int X = SyncMatcher.UNKNOWN;
    private final SyncEvidence evidence = new SyncEvidence(3500, new long[]{1500, 2000});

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
