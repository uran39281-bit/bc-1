package com.blackice.bc1.editor;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;

public class SplitScreenLayoutTest {
    private static EditProject project(int count,String ratio){
        EditProject p=new EditProject();p.setCanvasRatio(ratio);
        for(int i=0;i<count;i++){
            EditProject.Clip c=new EditProject.Clip();c.track=i;c.uri="content://source/"+i;c.name="Clip "+i;
            c.image=i%2==0;c.width=i%2==0?1920:720;c.height=i%2==0?1080:1280;
            c.sourceDurationMs=5000;c.inMs=500;c.outMs=4500;c.startMs=i==0?0:200;
            p.clips.add(c);
        }
        return p;
    }
    private static List<Integer> indices(int count){
        List<Integer> out=new ArrayList<>();for(int i=0;i<count;i++)out.add(i);return out;
    }
    private static float[] bounds(EditProject p,EditProject.Clip clip){
        float A=p.canvasAspect();
        double[] half=TransformMath.fittedHalf(A,clip.width/(double)clip.height);
        return TransformMath.bounds(TransformMath.corners(TransformMath.of(clip,clip.inMs),A,1,half[0],half[1]));
    }
    private static void inside(float[] r,float l,float t,float right,float bottom){
        assertTrue(r[0]>=l-1e-6f);assertTrue(r[1]>=t-1e-6f);
        assertTrue(r[2]<=right+1e-6f);assertTrue(r[3]<=bottom+1e-6f);
    }
    private static void noOverlap(float[] a,float[] b){
        assertTrue(Math.min(a[2],b[2])-Math.max(a[0],b[0])<=1e-6f||
                Math.min(a[3],b[3])-Math.max(a[1],b[1])<=1e-6f);
    }
    private static void rejected(Runnable operation){
        try{operation.run();fail("Invalid Split Screen edit must be rejected");}
        catch(IllegalArgumentException expected){}
    }

    @Test public void everyLayoutFitsDistinctSourcesAcrossCanvasRatios(){
        for(String ratio:new String[]{"16:9","9:16","1:1","4:5","4:3"}){
            for(SplitScreenLayout.Layout layout:SplitScreenLayout.Layout.values()){
                EditProject p=project(layout.count(),ratio);float A=p.canvasAspect();
                SplitScreenLayout.apply(p,indices(layout.count()),layout);
                p.validate();
                List<float[]> all=new ArrayList<>();
                for(EditProject.Clip c:p.clips){
                    float[] box=bounds(p,c);inside(box,0,0,A,1);
                    assertEquals(c.width/(double)c.height,(box[2]-box[0])/(box[3]-box[1]),1e-5);
                    for(float[] other:all)noOverlap(other,box);
                    all.add(box);
                }
            }
        }
    }

    @Test public void layoutCentersAndOrderingAreExplicit(){
        EditProject p=project(4,"16:9");
        SplitScreenLayout.apply(p,Arrays.asList(3,2,1,0),SplitScreenLayout.Layout.GRID);
        assertEquals(-.5f,p.clips.get(3).x,0);assertEquals(.5f,p.clips.get(3).y,0);
        assertEquals(.5f,p.clips.get(2).x,0);assertEquals(.5f,p.clips.get(2).y,0);
        assertEquals(-.5f,p.clips.get(1).x,0);assertEquals(-.5f,p.clips.get(1).y,0);
        assertEquals(.5f,p.clips.get(0).x,0);assertEquals(-.5f,p.clips.get(0).y,0);
        assertEquals(2,SplitScreenLayout.choices(2).length);
        assertEquals(2,SplitScreenLayout.choices(3).length);
        assertEquals(1,SplitScreenLayout.choices(4).length);
        assertEquals(0,SplitScreenLayout.choices(5).length);
    }

    @Test public void staticLayoutPreservesTimingMediaEffectsAndNonSpatialKeys(){
        EditProject p=project(3,"9:16");
        EditProject.Clip a=p.clips.get(0),b=p.clips.get(1),untouched=p.clips.get(2);
        a.x=.9f;a.y=.7f;a.rotation=37;a.skewX=15;a.anchorY=.8f;a.flipH=true;
        a.motion.put(Motion.OPACITY,new Motion.Key(500,.25f));
        a.motion.put(Motion.VOLUME,new Motion.Key(1500,.6f));
        a.addEffect(13);
        EffectInstance effect=a.effects().get(0);
        effect.parameterMotion().put(0,new Motion.Key(700,.8f));
        String aid=a.id,bid=b.id,uri=a.uri,effectId=effect.id;
        List<EditProject.Placement> before=p.placements();
        SplitScreenLayout.apply(p,Arrays.asList(0,1),SplitScreenLayout.Layout.STACKED);
        assertEquals(aid,a.id);assertEquals(bid,b.id);assertEquals(uri,a.uri);
        assertEquals(effectId,a.effects().get(0).id);
        assertEquals(.8f,a.effects().get(0).resolvedAt(700)[0],0);
        assertEquals(.25f,a.motion.value(Motion.OPACITY,500,1),0);
        assertEquals(.6f,a.motion.value(Motion.VOLUME,1500,1),0);
        assertEquals(0,a.rotation,0);assertEquals(0,a.skewX,0);assertEquals(0,a.anchorY,0);
        assertTrue(a.flipH);
        assertEquals(1,untouched.scale,0);assertEquals(0,untouched.x,0);
        for(int i=0;i<3;i++){
            assertEquals(before.get(i).startMs,p.placements().get(i).startMs);
            assertEquals(before.get(i).endMs,p.placements().get(i).endMs);
        }
        p.validate();
    }

    @Test public void badLastInputNeverMutatesEarlierClipOrAnimation(){
        EditProject p=project(3,"16:9");EditProject.Clip first=p.clips.get(0),last=p.clips.get(2);
        first.x=.75f;first.rotation=33;first.scale=1.5f;
        last.motion.put(Motion.X,new Motion.Key(800,.2f));
        rejected(()->SplitScreenLayout.apply(p,indices(3),SplitScreenLayout.Layout.THREE_LEFT));
        assertEquals(.75f,first.x,0);assertEquals(33,first.rotation,0);assertEquals(1.5f,first.scale,0);
        assertEquals(.2f,last.motion.value(Motion.X,800,0),0);
    }

    @Test public void rejectsNonConcurrentSameTrackLockedHiddenAndUnknownMedia(){
        EditProject p=project(2,"16:9");EditProject.Clip b=p.clips.get(1);
        Runnable apply=()->SplitScreenLayout.apply(p,indices(2),SplitScreenLayout.Layout.SIDE_BY_SIDE);
        b.startMs=4100;rejected(apply);b.startMs=100;
        b.track=0;rejected(apply);b.track=1;
        p.tracks[1].locked=true;rejected(apply);p.tracks[1].locked=false;
        p.tracks[1].hidden=true;rejected(apply);p.tracks[1].hidden=false;
        p.tracks[0].solo=true;rejected(apply);p.tracks[0].solo=false;
        b.width=0;rejected(apply);b.width=720;
        b.track=EditProject.AUDIO_FIRST;rejected(apply);b.track=1;
        rejected(()->SplitScreenLayout.apply(p,Arrays.asList(0,0),SplitScreenLayout.Layout.SIDE_BY_SIDE));
        assertEquals(1,p.clips.get(0).scale,0);
        assertEquals(0,p.clips.get(0).x,0);
        apply.run();assertEquals(-.5f,p.clips.get(0).x,0);
    }

    @Test public void linkedClipOrParentWithOtherChildrenIsNotMoved(){
        EditProject p=project(3,"16:9");EditProject.Clip a=p.clips.get(0),b=p.clips.get(1),c=p.clips.get(2);
        c.parentId=a.id;c.attach=ParentTransforms.IDENTITY.clone();
        rejected(()->SplitScreenLayout.apply(p,Arrays.asList(0,1),SplitScreenLayout.Layout.SIDE_BY_SIDE));
        rejected(()->SplitScreenLayout.apply(p,Arrays.asList(1,2),SplitScreenLayout.Layout.SIDE_BY_SIDE));
        assertEquals(a.id,c.parentId);assertEquals(0,a.x,0);assertEquals(0,b.x,0);assertEquals(0,c.x,0);
    }

    @Test public void deferredRequestNeverRetargetsOnSelectionOrClipReplacement(){
        EditProject p=project(3,"16:9");
        List<Integer> selected=new ArrayList<>(Arrays.asList(0,1));
        SplitScreenLayout.Request request=SplitScreenLayout.Request.capture(p,selected);
        selected.set(1,2);
        assertFalse(request.matches(p,selected));
        rejected(()->request.apply(p,selected,SplitScreenLayout.Layout.SIDE_BY_SIDE));
        selected.set(1,1);
        assertTrue(request.matches(p,selected));
        assertFalse(request.matches(p,Arrays.asList(1,0)));
        EditProject other=project(3,"16:9");
        assertFalse(request.matches(other,selected));
        rejected(()->request.apply(other,selected,SplitScreenLayout.Layout.SIDE_BY_SIDE));
        EditProject.Clip old=p.clips.set(1,new EditProject.Clip());
        assertFalse(request.matches(p,selected));
        rejected(()->request.apply(p,selected,SplitScreenLayout.Layout.SIDE_BY_SIDE));
        for(EditProject.Clip c:p.clips)assertEquals(0,c.x,0);
        p.clips.set(1,old);
        request.apply(p,selected,SplitScreenLayout.Layout.SIDE_BY_SIDE);
        assertEquals(-.5f,p.clips.get(0).x,0);assertEquals(.5f,p.clips.get(1).x,0);
        assertEquals(0,p.clips.get(2).x,0);
    }

    @Test public void requestRejectsInvalidInputsBeforeOpeningDialog(){
        EditProject p=project(3,"16:9");
        rejected(()->SplitScreenLayout.Request.capture(p,Arrays.asList(0,0)));
        rejected(()->SplitScreenLayout.Request.capture(p,Arrays.asList(0,-1)));
        rejected(()->SplitScreenLayout.Request.capture(p,Arrays.asList(0,3)));
        rejected(()->SplitScreenLayout.Request.capture(p,Arrays.asList(0,null)));
        rejected(()->SplitScreenLayout.Request.capture(p,Arrays.asList(0)));
    }
}
