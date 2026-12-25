package com.blackice.bc1.engine.bc;

import com.blackice.bc1.core.AudioPlan;
import com.blackice.bc1.core.ExportSpan;
import com.blackice.bc1.editor.EditProject;
import java.util.List;
import java.util.ArrayList;
import org.junit.Test;
import static org.junit.Assert.*;

/** Exercise the accepted evidence code with the live Part 2 selected-range audio plan. */
public class Part2AudioRangeSyncTest {
    private static EditProject.Clip clip(int track,long start,long in,long out,float speed,boolean image) {
        EditProject.Clip c=new EditProject.Clip();
        c.name="QC source";c.uri="file:///qc-"+track;
        c.track=track;c.startMs=start;c.inMs=in;c.outMs=out;c.sourceDurationMs=out;
        c.speed=speed;c.image=image;c.audioOnly=track>=EditProject.AUDIO_FIRST;
        return c;
    }
    @Test public void rangeUsesTimelineCutEdgesNotSourceOffsetsOrExcludedTracks() {
        EditProject p=new EditProject();
        p.clips.add(clip(0,0,0,5000,1,true));
        p.clips.add(clip(EditProject.AUDIO_FIRST,200,500,2300,1.5f,false));
        p.clips.add(clip(EditProject.AUDIO_FIRST+1,2300,900,4500,1.5f,false));
        p.clips.add(clip(EditProject.AUDIO_FIRST+2,1700,0,200,1,false));
        p.tracks[EditProject.AUDIO_FIRST+2].muted=true;
        ExportSpan span=ExportSpan.of(p.durationMs(),1000,4000);
        AudioPlan plan=AudioPlan.of(p,false).range(span);
        assertEquals(2,plan.segments.size());
        SyncEvidence evidence=SyncEvidence.forPlan(plan,span);
        assertNotNull(evidence);
        assertEquals(3000,evidence.durationMs);
        List<Long> anchors=new ArrayList<>();
        for(SyncEvidence.Window w:evidence.windows)anchors.add(w.atMs);
        assertEquals(java.util.Arrays.asList(0L,400L,1300L,1500L,2999L),anchors);
        assertEquals(500,p.clips.get(1).inMs);
        assertEquals(2300,p.clips.get(2).startMs);
        p.tracks[EditProject.AUDIO_FIRST].muted=true;
        p.tracks[EditProject.AUDIO_FIRST+1].muted=true;
        assertNull(SyncEvidence.forPlan(AudioPlan.of(p,false).range(span),span));
    }

    @Test public void missingInRangePcmStillBlocksSyncCorrection() {
        EditProject p=new EditProject();
        p.clips.add(clip(0,0,0,5000,1,true));
        p.clips.add(clip(EditProject.AUDIO_FIRST,1100,0,2800,1,false));
        ExportSpan span=ExportSpan.of(5000,1000,4000);
        SyncEvidence evidence=SyncEvidence.forPlan(AudioPlan.of(p,false).range(span),span);
        // Feed real buffer-sized PCM arrays through capture, leaving one frame uncovered
        // at the first checkpoint. A new encoder attempt must not inherit it.
        float[] stereo=new float[2048];
        int end=(int)evidence.durationMs*SyncEvidence.PER_MS;
        for(int frame=1;frame<end;frame+=1024)evidence.capture(frame,stereo,Math.min(1024,end-frame));
        assertTrue(evidence.firstIncompleteMs()>=0);
        evidence.capture(0,stereo,1);
        assertEquals(-1,evidence.firstIncompleteMs());
        evidence.resetCapture();
        assertTrue(evidence.firstIncompleteMs()>=0);
    }
}
