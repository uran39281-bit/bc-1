package com.blackice.bc1.editor;

import org.junit.Test;
import static org.junit.Assert.*;

public final class InPlaceDuplicateTest {
    private static EditProject.Clip add(EditProject p,int track,long start,String name){
        EditProject.Clip c=new EditProject.Clip();
        c.track=track;c.name=name;c.uri="file:///fixture";c.startMs=start;
        c.sourceDurationMs=c.outMs=4000;c.audioOnly=EditProject.audioTrack(track);
        p.clips.add(c);return c;
    }

    @Test public void gappedSequenceStillRetainsSourceTimeAndIndependentEffectKeys(){
        EditProject p=new EditProject();
        EditProject.Clip source=add(p,0,0,"Photo");source.image=true;source.gapMs=450;
        source.inMs=300;source.outMs=3300;
        String uid=source.addEffect(13);
        source.effect(uid).parameterMotion().put(0,new Motion.Key(750,.25f));
        int index=LayerOps.duplicateInPlace(p,0);
        EditProject.Clip copy=p.clips.get(index);
        assertEquals("Photo-copy",copy.name);assertEquals("Photo",source.name);
        assertEquals(1,copy.track);assertEquals(0,copy.gapMs);
        assertEquals(450,LayerOps.start(p,index));assertEquals(3450,LayerOps.end(p,index));
        assertEquals(3450,p.durationMs());assertEquals(source.inMs,copy.inMs);
        assertFalse(source.id.equals(copy.id));
        EffectInstance effect=copy.effects().get(0);assertFalse(uid.equals(effect.id));
        assertEquals(13,effect.type);assertEquals(750,effect.parameterMotion().keys(0).get(0).timeMs);
        effect.parameterMotion().put(0,new Motion.Key(750,.8f));
        assertEquals(.25f,source.effect(uid).parameterMotion().keys(0).get(0).value,0);
        p.validate();
    }

    @Test public void occupiedNeighborMovesAsARowPreservingItsTimeAndTrackMetadata(){
        EditProject p=new EditProject();EditProject.Clip source=add(p,1,700,"Base");
        EditProject.Clip other=add(p,2,1000,"Upper");p.tracks[2].name="Occluder";
        EditProject.Clip copy=p.clips.get(LayerOps.duplicateInPlace(p,0));
        assertEquals(source.track+1,copy.track);assertEquals("Base-copy",copy.name);
        assertEquals(700,copy.startMs);assertEquals(3,other.track);assertEquals(1000,other.startMs);
        assertEquals("Occluder",p.tracks[3].name);assertEquals(5000,p.durationMs());p.validate();
    }

    @Test public void firstAudioRowAndHighestVideoRowCanMakeRoomBelow(){
        for(int track:new int[]{EditProject.AUDIO_FIRST,EditProject.LAST_LAYER}){
            EditProject p=new EditProject();EditProject.Clip c=add(p,track,135,"Sound");
            EditProject.Clip copy=p.clips.get(LayerOps.duplicateInPlace(p,0));
            assertEquals(track,copy.track);assertEquals(135,copy.startMs);assertEquals(135,c.startMs);
            assertEquals(EditProject.audioTrack(track)?track+1:track-1,c.track);
            assertEquals(c.audioOnly,copy.audioOnly);p.validate();
        }
    }

    @Test public void noRoomNeverShiftsTimeOrOverwritesALockedTrack(){
        EditProject p=new EditProject();add(p,0,0,"Original");
        for(int t=1;t<=EditProject.LAST_LAYER;t++)p.tracks[t].locked=true;
        try{LayerOps.duplicateInPlace(p,0);fail("No writable video layer");}
        catch(IllegalArgumentException expected){}
        assertEquals(1,p.clips.size());assertEquals(4000,p.durationMs());assertEquals(0,p.clips.get(0).track);
    }

    @Test public void retimedCopyPersistsWithoutBreakingItsSourceTransition()throws Exception{
        EditProject p=new EditProject();
        EditProject.Clip source=add(p,0,0,"Video");
        source.speed=2f;source.transition=1;source.transitionMs=300;
        String effect=source.addEffect(13);
        source.effect(effect).parameterMotion().put(0,new Motion.Key(1200,.4f));
        add(p,0,0,"Next");
        int index=LayerOps.duplicateInPlace(p,0);
        EditProject reopened=ProjectStore.decode(ProjectStore.encode(p));
        EditProject.Clip copy=reopened.clips.get(index);
        assertEquals("Video-copy",copy.name);assertEquals(2000,copy.durationMs());
        assertEquals(-1,copy.transition);assertEquals(300,reopened.overlapAfter(0));
        assertEquals(1700,LayerOps.start(reopened,2));assertEquals(5700,reopened.durationMs());
        EffectInstance saved=copy.effects().get(0);
        assertNotEquals(effect,saved.id);assertEquals(13,saved.type);
        assertEquals(1200,saved.parameterMotion().keys(0).get(0).timeMs);
        String before=new PreviewIdentity(reopened).whole();
        saved.parameterMotion().put(0,new Motion.Key(1200,.6f));
        assertNotEquals(before,new PreviewIdentity(reopened).whole());
        assertEquals(.4f,reopened.clips.get(0).effect(effect).parameterMotion().keys(0).get(0).value,0);
    }

    @Test public void nonOverlappingUpperRangeDoesNotReorderWholeTracks(){
        EditProject p=new EditProject();add(p,1,0,"A");
        EditProject.Clip next=add(p,2,4000,"B");p.tracks[2].name="Upper";
        int index=LayerOps.duplicateInPlace(p,0);
        assertEquals(2,p.clips.get(index).track);assertEquals(2,next.track);
        assertEquals(4000,next.startMs);assertEquals("Upper",p.tracks[2].name);p.validate();
    }

    @Test public void shapeCopyImmediatelyAboveUsesItsDisplayNameAndIndependentTransform(){
        EditProject p=new EditProject();EditProject.Overlay shape=new EditProject.Overlay();shape.shape=1;
        shape.startMs=700;shape.endMs=2000;shape.motion.put(Motion.OPACITY,new Motion.Key(600,.6f));
        p.overlays.add(shape);p.overlays.add(new EditProject.Overlay());
        int index=LayerOps.duplicateOverlay(p,0,false);EditProject.Overlay copy=p.overlays.get(index);
        assertEquals(1,index);assertEquals("Square-copy",copy.label());assertEquals("Square",shape.label());
        assertEquals(700,copy.startMs);assertEquals(2000,copy.endMs);assertFalse(shape.id.equals(copy.id));
        copy.motion.curves.get(Motion.OPACITY).clear();
        assertEquals(1,shape.motion.curves.get(Motion.OPACITY).size());p.validate();
    }
}
