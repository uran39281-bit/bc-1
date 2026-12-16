package com.blackice.bc1.editor;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;

public class SpeedRampTest {
    private EditProject project() {
        EditProject p=new EditProject();
        EditProject.Clip c=new EditProject.Clip();
        c.uri="file:///source"; c.name="Source"; c.track=1; c.startMs=1467;
        c.sourceDurationMs=7000; c.inMs=793; c.outMs=6041;
        c.addEffect(1); c.audio.preservePitch=true;
        c.motion.put(Motion.OPACITY,new Motion.Key(1000,.4f));
        p.clips.add(c);
        return p;
    }

    @Test public void rampsKeepExactTrimAndContinuousSourceAndTimelineRangesAfterReopening() throws Exception {
        for(SpeedRamp.Curve curve:SpeedRamp.Curve.values()) for(float from:new float[]{.25f,4}) {
            EditProject p=project(); EditProject.Clip original=p.clips.get(0);
            float to=from==4?.25f:4;
            String snapshot=ProjectStore.encode(p);
            SpeedRamp.Plan preview=SpeedRamp.plan(p,0,from,to,curve);
            assertEquals(snapshot,ProjectStore.encode(p));
            SpeedRamp.apply(p,0,from,to,curve);
            p=ProjectStore.decode(ProjectStore.encode(p));
            assertEquals(preview.size(),p.clips.size());
            assertEquals(original.id,p.clips.get(0).id);
            assertEquals(from,p.clips.get(0).speed,0);
            assertEquals(to,p.clips.get(p.clips.size()-1).speed,0);
            Set<String> ids=new HashSet<>();
            long source=original.inMs,timeline=original.startMs;
            for(EditProject.Placement at:p.placements()) {
                EditProject.Clip segment=at.clip;
                assertTrue(ids.add(segment.id));
                assertEquals(original.uri,segment.uri);
                assertEquals(source,segment.inMs);
                assertTrue(segment.outMs>segment.inMs);
                assertEquals(timeline,at.startMs);
                assertTrue(segment.durationMs()>=EditProject.MIN_CLIP_MS);
                assertEquals(preview.speed(at.index),segment.speed,0);
                assertTrue(segment.audio.preservePitch);
                assertEquals(1,segment.effects().size());
                assertEquals(.4f,segment.motion.value(Motion.OPACITY,1000,1),.0001);
                if(at.index>0) {
                    float previous=p.clips.get(at.index-1).speed;
                    assertTrue(from<to?previous<segment.speed:previous>segment.speed);
                }
                source=segment.outMs; timeline=at.endMs;
            }
            assertEquals(original.outMs,source);
            assertEquals(original.startMs+preview.durationMs,timeline);
        }
    }

    @Test public void curvesChangeRatesAndSegmentsCanBeEditedIndependently() {
        EditProject p=project();
        SpeedRamp.Plan linear=SpeedRamp.plan(p,0,1,2,SpeedRamp.Curve.LINEAR);
        SpeedRamp.Plan slowStart=SpeedRamp.plan(p,0,1,2,SpeedRamp.Curve.EASE_IN);
        SpeedRamp.Plan fastStart=SpeedRamp.plan(p,0,1,2,SpeedRamp.Curve.EASE_OUT);
        assertTrue(slowStart.speed(1)<linear.speed(1));
        assertTrue(fastStart.speed(1)>linear.speed(1));
        SpeedRamp.apply(p,0,1,2,SpeedRamp.Curve.EASE_IN_OUT);
        EditProject.Clip first=p.clips.get(0),second=p.clips.get(1);
        assertNotSame(first.motion,second.motion); assertNotSame(first.audio,second.audio);
        assertNotEquals(first.effects().get(0).id,second.effects().get(0).id);
        first.audio.preservePitch=false; first.motion.curves.get(Motion.OPACITY).clear();
        assertTrue(second.audio.preservePitch);
        assertEquals(1,second.motion.curves.get(Motion.OPACITY).size());
    }

    @Test public void preservesMainGapsTransitionsAndOuterFadesOnly() {
        EditProject p=project(); EditProject.Clip current=p.clips.get(0);
        current.track=0; current.startMs=0; current.gapMs=350;
        EditProject.Clip previous=current.copy(), next=current.copy(); next.gapMs=0;
        current.transition=2; current.transitionMs=240;
        current.fadeInMs=400; current.fadeOutMs=350;
        p.clips.add(0,previous); p.clips.add(next);
        long originalStart=p.placements().get(1).startMs;
        SpeedRamp.apply(p,1,1,2,SpeedRamp.Curve.EASE_IN_OUT);
        List<EditProject.Placement> positions=p.placements();
        int last=p.clips.size()-2;
        assertTrue(last>=2); assertEquals(originalStart,positions.get(1).startMs);
        for(int i=1;i<=last;i++) {
            EditProject.Clip part=p.clips.get(i);
            assertEquals(i==1?350:0,part.gapMs);
            assertEquals(i==1?400:0,part.fadeInMs);
            assertEquals(i==last?350:0,part.fadeOutMs);
            assertEquals(i==last?2:-1,part.transition);
            assertEquals(i==last?240:0,positions.get(i).outgoingMs);
        }
        assertSame(next,p.clips.get(last+1));
        assertEquals(240,positions.get(last+1).incomingMs);
        p.validate();
    }

    private void rejected(EditProject p) throws Exception {
        String before=ProjectStore.encode(p);
        try { SpeedRamp.apply(p,0,1,.25f,SpeedRamp.Curve.EASE_IN); fail(); }
        catch(IllegalArgumentException expected) { }
        assertEquals(before,ProjectStore.encode(p));
    }

    @Test public void rejectsOverlapLocksStillsAndShortClipsWithoutMutation() throws Exception {
        EditProject p=project(); p.tracks[1].locked=true; rejected(p);
        p=project(); p.clips.get(0).image=true; rejected(p);
        p=project(); EditProject.Clip c=p.clips.get(0); c.outMs=c.inMs+110; rejected(p);
        p=project(); EditProject.Clip next=p.clips.get(0).copy(); next.startMs=p.durationMs();
        p.clips.add(next); rejected(p);
    }

    @Test public void maximumClipCountLimitsSegmentCountAndBlocksAtCapacity() throws Exception {
        EditProject p=project();
        while(p.clips.size()<99) {
            EditProject.Clip c=p.clips.get(0).copy(); c.track=0; c.startMs=0; p.clips.add(c);
        }
        SpeedRamp.apply(p,0,1,2,SpeedRamp.Curve.LINEAR);
        assertEquals(100,p.clips.size());
        rejected(p);
    }
}
