package com.blackice.bc1.editor;
import org.junit.Test;
import static org.junit.Assert.*;
public class TimelineEditsTest {
    private EditProject project(boolean image){EditProject p=new EditProject();EditProject.Clip c=new EditProject.Clip();c.uri="file:///media";c.name="test";c.image=image;c.sourceDurationMs=5000;c.inMs=500;c.outMs=3500;p.clips.add(c);return p;}
    @Test public void mediaDropsNeverStageThroughLockedTracks(){
        EditProject p=project(true);EditProject.Clip asset=p.clips.get(0);
        asset.gapMs=2000;p.tracks[0].locked=true;
        int at=TimelineEdits.insertMedia(p,asset,0,650);
        assertEquals(1,p.clips.get(at).track);assertEquals(650,p.clips.get(at).startMs);
        assertEquals(0,p.clips.get(at).gapMs);assertNotEquals(asset.id,p.clips.get(at).id);
        assertSame(asset,p.clips.get(0));assertEquals(2000,p.placements().get(0).startMs);
        assertTrue(p.tracks[0].locked);p.tracks[2].locked=true;
        int next=TimelineEdits.insertMedia(p,asset,1,1000);
        assertEquals(3,p.clips.get(next).track);
        try{TimelineEdits.place(p,0,1,7000);fail("Moving an existing locked clip must fail");}
        catch(IllegalArgumentException expected){}
        assertEquals(2000,p.placements().get(0).startMs);
    }
    @Test public void lockedVisualTracksRejectWithoutMutationAndAudioStaysSeparate() throws Exception {
        EditProject p=project(false);EditProject.Clip asset=p.clips.get(0);
        for(int t=0;t<=EditProject.LAST_LAYER;t++)p.tracks[t].locked=true;
        String before=ProjectStore.encode(p);
        try{TimelineEdits.insertMedia(p,asset,0,100);fail("All visual tracks are locked");}
        catch(IllegalArgumentException expected){}
        assertEquals(before,ProjectStore.encode(p));
        EditProject.Clip audio=asset.copy();audio.audioOnly=true;p.tracks[EditProject.AUDIO_FIRST].locked=true;
        int pos=TimelineEdits.insertMedia(p,audio,0,550);
        assertEquals(EditProject.AUDIO_FIRST+1,p.clips.get(pos).track);assertEquals(550,p.clips.get(pos).startMs);
    }
    @Test public void mainDropRetainsItsGapWhenNoFallbackIsNeeded(){
        EditProject p=project(true);
        int i=TimelineEdits.insertMedia(p,p.clips.get(0),0,8000);
        assertEquals(0,p.clips.get(i).track);assertEquals(8000,p.placements().get(i).startMs);
    }
    @Test public void imagesExtendPastSyntheticSourceLimit(){EditProject p=project(true);TimelineEdits.duration(p,0,900_000);assertEquals(900_000,p.durationMs());assertEquals(900_500,p.clips.get(0).sourceDurationMs);p.validate();}
    @Test public void videoExtensionAndNegativeDurationFailWithoutMutation(){EditProject p=project(false);for(long duration:new long[]{0,-500,5000}){try{TimelineEdits.duration(p,0,duration);fail();}catch(IllegalArgumentException expected){}assertEquals(500,p.clips.get(0).inMs);assertEquals(3500,p.clips.get(0).outMs);}}
    @Test public void slipPreservesPlacementDurationAndFades(){EditProject p=project(false);EditProject.Clip c=p.clips.get(0);c.track=1;c.startMs=1000;c.fadeInMs=400;TimelineEdits.slip(p,0,1200);assertEquals(3000,c.durationMs());assertEquals(1000,p.placements().get(0).startMs);assertEquals(4200,c.outMs);assertEquals(400,c.fadeInMs);}
    @Test public void stillImageSlipIsRejected(){try{TimelineEdits.slip(project(true),0,0);fail();}catch(IllegalArgumentException expected){}}
    @Test public void independentLeftTrimKeepsRightEdgeAndSource(){EditProject p=project(false);EditProject.Clip c=p.clips.get(0);c.track=1;c.startMs=1000;TimelineEdits.edge(p,0,true,500);assertEquals(1500,c.startMs);assertEquals(1000,c.inMs);assertEquals(4000,p.placements().get(0).endMs);}
    @Test public void invalidOverlapAndNegativeStartRollBack(){EditProject p=project(false);EditProject.Clip c=p.clips.get(0);c.track=1;c.startMs=1000;EditProject.Clip next=c.copy();next.startMs=4000;p.clips.add(next);try{TimelineEdits.edge(p,0,false,100);fail();}catch(IllegalArgumentException expected){}assertEquals(3500,c.outMs);try{TimelineEdits.edge(p,0,true,-1100);fail();}catch(IllegalArgumentException expected){}assertEquals(1000,c.startMs);assertEquals(500,c.inMs);p.validate();}
    @Test public void snapExcludesSelfAndIncludesPlayhead(){EditProject p=project(false);p.playheadMs=1500;assertEquals(1500,TimelineEdits.snap(p,0,1510,20));assertEquals(2990,TimelineEdits.snap(p,0,2990,20));EditProject.Clip next=p.clips.get(0).copy();p.clips.add(next);assertEquals(3000,TimelineEdits.snap(p,0,2990,20));assertEquals(3010,TimelineEdits.snap(p,0,3010,5));}
    @Test public void rulerSupportsHalfSecondsAndFrameDetails(){assertEquals(.5,TimelineEdits.rulerStep(120,52),0);assertEquals(1d/30,TimelineEdits.rulerStep(2400,52),.000001);assertEquals(2,TimelineEdits.rulerStep(48,52),0);}
    @Test public void speedSplitTrimAndSlipUseSourceTime(){EditProject p=project(false);TimelineEdits.speed(p,0,2);assertEquals(1500,p.durationMs());p.split(0,500);assertEquals(1500,p.clips.get(1).inMs);assertEquals(1500,p.durationMs());TimelineEdits.slip(p,1,2000);assertEquals(4000,p.clips.get(1).outMs);assertEquals(1000,p.clips.get(1).durationMs());TimelineEdits.duration(p,1,500);assertEquals(3000,p.clips.get(1).outMs);p.validate();}
    @Test public void invalidSpeedPreservesSourceAndFades(){EditProject p=project(false);for(float speed:new float[]{0,Float.NaN,5}){try{TimelineEdits.speed(p,0,speed);fail();}catch(IllegalArgumentException expected){}assertEquals(1,p.clips.get(0).speed,0);}p.clips.get(0).image=true;try{TimelineEdits.speed(p,0,2);fail();}catch(IllegalArgumentException expected){}}
    @Test public void rulerMovesFromSecondsToHalfSecondsToFrames() {
        assertEquals(1,TimelineEdits.rulerStep(60,56,30),1e-9);assertEquals("4.0s",TimelineEdits.rulerLabel(4000,1,30));
        double half=TimelineEdits.rulerStep(120,56,30);assertEquals(.5,half,1e-9);assertEquals("1.5s",TimelineEdits.rulerLabel(1500,half,30));assertEquals("2.0s",TimelineEdits.rulerLabel(2000,half,30));
        double frames=TimelineEdits.rulerStep(1200,56,24);assertEquals(2d/24,frames,1e-9);assertEquals("1s 12f",TimelineEdits.rulerLabel(1500,frames,24));assertEquals("2s",TimelineEdits.rulerLabel(2000,frames,24));
        assertEquals("1:30",TimelineEdits.rulerLabel(90000,60,30));
    }
    @Test public void longDurationsPreserveMillisecondsAndDoNotSaturate() {
        EditProject p=project(true);
        for(long duration:new long[]{16_777_217L,3_000_000_001L}) {
            TimelineEdits.duration(p,0,duration);
            assertEquals(duration,p.clips.get(0).durationMs());
        }
        p.split(0,2_500_000_001L);
        assertEquals(2_500_000_501L,p.clips.get(1).inMs);
        assertEquals(3_000_000_001L,p.durationMs());
        p.validate();
    }
    @Test public void longVideoHandleUsesLongSourceDelta() {
        EditProject p=project(false);EditProject.Clip c=p.clips.get(0);
        c.sourceDurationMs=7_000_000_000L;
        TimelineEdits.edge(p,0,false,3_000_000_001L);
        assertEquals(3_000_003_501L,c.outMs);
        p.validate();
    }

    @Test public void frameSteppingFromGridHasNoAccumulatedErrorAtAnyRateOrSlipSpeed() {
        for (int fps : new int[]{24,25,30,50,60,120}) {
            for (double speed : new double[]{.25,.5,1,1.5,2,4}) {
                long ms=0;
                for(int step=1;step<=10*fps;step++) {
                    ms=TimelineEdits.stepFrames(ms,fps,1,speed);
                    assertEquals(Math.round(step*1000d*speed/fps),ms);
                }
                for(int step=0;step<fps;step++)ms=TimelineEdits.stepFrames(ms,fps,-10,speed);
                assertEquals(0,ms);
            }
        }
    }

    @Test public void fitScaleAccommodatesLongClipsOnEitherSideOfCenter() {
        for(long end:new long[]{300_000L,3_600_000L,7_200_000_000L}){
            for(long at:new long[]{0,end/10,end/2,end}){
                float scale=TimelineEdits.fitScale(0,end,at,145,180);
                assertTrue(scale>0 && scale<8);
                assertTrue(at/1000d*scale<=145.001);
                assertTrue((end-at)/1000d*scale<=180.001);
            }
        }
    }

    @Test public void verticalDragKeepsTimeIdentityAndDoesNotBypassLocks() {
        EditProject p=project(false); EditProject.Clip first=p.clips.get(0);
        first.gapMs=750;first.addEffect(1);p.playheadMs=1270;
        first.motion.put(Motion.OPACITY,new Motion.Key(900,.4f));
        EditProject.Clip next=first.copy(); next.gapMs=0; p.clips.add(next);
        assertEquals(3750,p.placements().get(1).startMs);
        p.tracks[1].locked=true;
        assertNotNull(LayerOrder.clipMoveReason(p,0,2));
        try { LayerOrder.moveClip(p,0,1);fail(); } catch(IllegalArgumentException expected) { }
        assertEquals(0,first.track);p.tracks[1].locked=false;
        int moved=LayerOrder.moveClip(p,0,1);
        assertSame(first,p.clips.get(moved));assertEquals(1,first.track);
        assertEquals(750,p.placements().get(moved).startMs);
        assertEquals(3750,p.placements().get(p.clips.indexOf(next)).startMs);
        assertEquals(1270,p.playheadMs);assertEquals(1,first.effects().size());
        assertEquals(1,first.motion.curves.get(Motion.OPACITY).size());
        assertNotNull(LayerOrder.clipMoveReason(p,moved,EditProject.AUDIO_FIRST));
        moved=LayerOrder.moveClip(p,moved,0);
        assertSame(first,p.clips.get(moved));assertEquals(0,first.track);
        assertEquals(750,p.placements().get(moved).startMs);
        assertEquals(3750,p.placements().get(p.clips.indexOf(next)).startMs);
    }

    @Test public void verticalOverlapReordersIndependentLayersWithoutRipple() {
        EditProject p=project(false);EditProject.Clip first=p.clips.get(0);
        first.track=1;first.startMs=700;EditProject.Clip second=first.copy();second.track=2;
        p.clips.add(second);p.validate();
        assertEquals(0,LayerOrder.moveClip(p,0,2));
        assertEquals(2,first.track);assertEquals(1,second.track);
        assertEquals(700,first.startMs);assertEquals(700,second.startMs);
        first.track=0; first.startMs=0;
        assertNotNull(LayerOrder.clipMoveReason(p,0,1));
        assertNotNull(LayerOrder.clipMoveReason(p,1,0));
    }

    @Test public void lockedClipCannotBeSplitByAnyCommand() {
        EditProject p=project(false);p.tracks[0].locked=true;
        try { p.split(0,1000);fail(); } catch(IllegalArgumentException expected) { }
        assertEquals(1,p.clips.size());assertEquals(3000,p.durationMs());
    }
}
