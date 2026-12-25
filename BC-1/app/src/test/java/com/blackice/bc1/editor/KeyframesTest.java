package com.blackice.bc1.editor;

import org.junit.Test;
import static org.junit.Assert.*;

public class KeyframesTest {
    @Test public void staticEditsUntilAnimationIsEnabled() {
        Motion m=new Motion();assertEquals(Keyframes.STATIC,Keyframes.state(m,Motion.OPACITY,0,16));
        assertTrue("Unanimated edits change the static value",Keyframes.set(m,Motion.OPACITY,500,.5f,16));assertTrue(m.curves.get(Motion.OPACITY).isEmpty());
        Keyframes.enable(m,Motion.OPACITY,0,1);assertEquals(Keyframes.ON_KEY,Keyframes.state(m,Motion.OPACITY,0,16));
        assertFalse(Keyframes.set(m,Motion.OPACITY,1000,.25f,16));assertEquals(2,m.curves.get(Motion.OPACITY).size());
        assertEquals(Keyframes.ANIMATED,Keyframes.state(m,Motion.OPACITY,500,16));
        assertFalse(Keyframes.set(m,Motion.OPACITY,1005,.1f,16));assertEquals("Edits on a key update it",2,m.curves.get(Motion.OPACITY).size());assertEquals(.1f,m.value(Motion.OPACITY,1000,1),1e-6);
    }
    @Test public void moveCopyPasteDeleteAndNavigate() {
        Motion m=new Motion();m.put(Motion.X,new Motion.Key(0,0));m.put(Motion.X,new Motion.Key(1000,1));m.put(Motion.ROTATION,new Motion.Key(600,90));
        assertEquals(600,Keyframes.adjacent(m,0,true,Keyframes.all()));assertEquals(1000,Keyframes.adjacent(m,600,true,Keyframes.all()));assertEquals(600,Keyframes.adjacent(m,1000,false,Keyframes.all()));assertEquals(-1,Keyframes.adjacent(m,1000,true,Keyframes.all()));
        Keyframes.move(m,Motion.X,1000,1500,10);assertEquals(1500,m.curves.get(Motion.X).get(1).timeMs);
        Keyframes.Clip copied=Keyframes.copy(m,1500,10,Motion.X);Keyframes.paste(m,copied,3000);assertEquals(3,m.curves.get(Motion.X).size());assertEquals(1,m.value(Motion.X,3000,0),1e-6);
        Keyframes.delete(m,Motion.X,3000,10);assertEquals(2,m.curves.get(Motion.X).size());
        try{Keyframes.delete(m,Motion.X,2222,10);fail();}catch(IllegalArgumentException expected){}
    }
    @Test public void dialogPreservesNeighboringMillisecondsAndRejectsStaleKeys(){
        Motion m=new Motion();
        Motion.Key a=new Motion.Key(1000,.2f),b=new Motion.Key(1004,.8f);
        m.put(Motion.OPACITY,a);m.put(Motion.OPACITY,b);
        assertEquals("1.000",Keyframes.seconds(a.timeMs));
        assertEquals("1.004",Keyframes.seconds(b.timeMs));
        Keyframes.checkDestination(m,Motion.OPACITY,b,1004);
        Keyframes.checkDestination(m,Motion.OPACITY,null,1001);
        try{Keyframes.checkDestination(m,Motion.OPACITY,null,1000);fail();}
        catch(IllegalArgumentException expected){assertTrue(expected.getMessage().contains("Opacity"));}
        try{Keyframes.checkDestination(m,Motion.OPACITY,b.copy(),1500);fail();}
        catch(IllegalArgumentException expected){assertTrue(expected.getMessage().contains("changed"));}
        assertEquals(2,m.curves.get(Motion.OPACITY).size());
    }

    @Test public void movingOntoAnotherKeyCannotEraseItsValueOrEasing(){
        Motion m=new Motion();
        Motion.Key from=new Motion.Key(1000,.2f),target=new Motion.Key(1010,.8f);
        Keyframes.ease(target,3);
        m.put(Motion.OPACITY,from);m.put(Motion.OPACITY,target);
        try{Keyframes.move(m,Motion.OPACITY,1001,1010,16);fail("Occupied destination");}
        catch(IllegalArgumentException expected){assertTrue(expected.getMessage().contains("Opacity"));}
        assertEquals(2,m.curves.get(Motion.OPACITY).size());
        assertEquals(from.id,Keyframes.keyAt(m,Motion.OPACITY,1000,0).id);
        assertEquals(target.id,Keyframes.keyAt(m,Motion.OPACITY,1010,0).id);
        assertEquals(.8f,m.value(Motion.OPACITY,1010,0),1e-6);
        assertEquals(3,Keyframes.easingOf(Keyframes.keyAt(m,Motion.OPACITY,1010,0)));
        m.validate();
    }
    @Test public void snapChecksEveryPropertyBeforeMovingAnyKey(){
        Motion m=new Motion();
        Motion.Key x=new Motion.Key(490,12),opacity=new Motion.Key(508,.5f);
        Keyframes.ease(x,2);
        m.put(Motion.X,x);m.put(Motion.OPACITY,opacity);
        m.put(Motion.OPACITY,new Motion.Key(900,.9f));
        try{Keyframes.moveAll(m,500,900,16);fail("Late conflict must reject whole snap");}
        catch(IllegalArgumentException expected){assertTrue(expected.getMessage().contains("Opacity"));}
        assertEquals(x.id,Keyframes.keyAt(m,Motion.X,490,0).id);
        assertEquals(2,Keyframes.easingOf(Keyframes.keyAt(m,Motion.X,490,0)));
        assertEquals(opacity.id,Keyframes.keyAt(m,Motion.OPACITY,508,0).id);
        assertEquals(.9f,m.value(Motion.OPACITY,900,0),1e-6);
        m.validate();
    }
    @Test public void snapAllowsNearbyKeysAndUnrelatedPropertiesAtDestination(){
        Motion m=new Motion();
        Motion.Key x=new Motion.Key(500,1),nearby=new Motion.Key(902,2);
        m.put(Motion.X,x);m.put(Motion.X,nearby);m.put(Motion.Y,new Motion.Key(900,3));
        assertEquals(1,Keyframes.moveAll(m,500,900,16));
        assertEquals(2,Keyframes.moveAll(m,900,900,0));
        assertEquals(x.id,Keyframes.keyAt(m,Motion.X,900,0).id);
        assertEquals(nearby.id,Keyframes.keyAt(m,Motion.X,902,0).id);
        assertEquals(3,m.value(Motion.Y,900,0),0);
        m.validate();
    }

    @Test public void closeKeysEditAndCopyTheExactOrNearestAuthoredKey() {
        Motion m=new Motion();
        Motion.Key a=new Motion.Key(1000,.2f),b=new Motion.Key(1010,.8f);
        Keyframes.ease(a,1);Keyframes.ease(b,2);m.put(Motion.OPACITY,a);m.put(Motion.OPACITY,b);
        assertEquals(b.id,Keyframes.keyAt(m,Motion.OPACITY,1010,16).id);
        assertEquals(b.id,Keyframes.keyAt(m,Motion.OPACITY,1008,16).id);
        assertEquals(a.id,Keyframes.keyAt(m,Motion.OPACITY,1005,16).id);
        assertEquals(Keyframes.ON_KEY,Keyframes.state(m,Motion.OPACITY,1008,16));
        assertEquals(Keyframes.ANIMATED,Keyframes.state(m,Motion.OPACITY,1030,16));
        assertFalse(Keyframes.set(m,Motion.OPACITY,1010,.6f,16));
        assertEquals(.2f,a.value,1e-6);assertEquals(.6f,b.value,1e-6);
        assertEquals(1,Keyframes.easingOf(a));assertEquals(2,Keyframes.easingOf(b));
        Keyframes.Clip clip=Keyframes.copy(m,1008,16,Motion.OPACITY);
        assertEquals(b.id,clip.keys.get(Motion.OPACITY).get(0).id);
        Keyframes.paste(m,clip,2000);
        assertEquals(.6f,m.value(Motion.OPACITY,2000,0),1e-6);
        assertEquals(2,Keyframes.easingOf(Keyframes.keyAt(m,Motion.OPACITY,2000,0)));
    }
    @Test public void closeKeysMoveEaseDeleteAndToggleOnlyTheSelectedKey() {
        Motion m=new Motion();
        Motion.Key a=new Motion.Key(1000,.2f),b=new Motion.Key(1010,.8f);
        m.put(Motion.OPACITY,a);m.put(Motion.OPACITY,b);
        assertEquals(1,Keyframes.easeAll(m,1009,16,Keyframes.curve(3)));
        assertEquals(0,Keyframes.easingOf(a));assertEquals(3,Keyframes.easingOf(b));
        assertEquals(1,Keyframes.moveAll(m,1010,1020,16));
        assertEquals(a.id,Keyframes.keyAt(m,Motion.OPACITY,1000,0).id);
        assertEquals(b.id,Keyframes.keyAt(m,Motion.OPACITY,1020,0).id);
        assertEquals(1,Keyframes.deleteAll(m,1018,25));
        assertEquals(a.id,m.curves.get(Motion.OPACITY).get(0).id);
        m.put(Motion.OPACITY,b);
        Keyframes.toggle(m,Motion.OPACITY,1010,1,16);
        assertEquals(a.id,m.curves.get(Motion.OPACITY).get(0).id);
        m.put(Motion.OPACITY,b);
        Keyframes.delete(m,Motion.OPACITY,1009,16);
        assertEquals(a.id,m.curves.get(Motion.OPACITY).get(0).id);
        assertEquals(1,m.curves.get(Motion.OPACITY).size());
    }
    @Test public void extremeTimestampDifferencesDoNotOverflowIntoHitTolerance() {
        Motion m=new Motion();
        Motion.Key a=new Motion.Key(-100,.2f),b=new Motion.Key(1000,.8f);
        m.put(Motion.OPACITY,a);m.put(Motion.OPACITY,b);
        assertTrue(Keyframes.keyAt(m,Motion.OPACITY,Long.MAX_VALUE-99,16)==null);
        assertTrue(Keyframes.keyAt(m,Motion.OPACITY,Long.MIN_VALUE+1000,16)==null);
        assertEquals(Keyframes.ANIMATED,Keyframes.state(m,Motion.OPACITY,Long.MAX_VALUE-99,16));
        assertEquals(a.id,Keyframes.keyAt(m,Motion.OPACITY,-100,0).id);
        assertTrue(Keyframes.keyAt(m,Motion.OPACITY,-100,-1)==null);
    }
    @Test public void easingPresetsAreRecognised() {
        Motion.Key k=new Motion.Key(0,0);for(int i=0;i<Keyframes.EASINGS.length;i++){Keyframes.ease(k,i);assertEquals(i,Keyframes.easingOf(k));}
        k.x1=.3f;assertEquals(-1,Keyframes.easingOf(k));
        Motion m=new Motion();Motion.Key a=new Motion.Key(0,0);Keyframes.ease(a,0);m.put(Motion.X,a);m.put(Motion.X,new Motion.Key(1000,1));
        assertEquals("Linear is linear",.25f,m.value(Motion.X,250,0),1e-3);
    }
    @Test public void newKeysStartLinearWithoutChangingPreviousInterval() {
        Motion m=new Motion();Motion.Key a=new Motion.Key(0,0);Keyframes.ease(a,2);m.put(Motion.X,a);m.put(Motion.X,new Motion.Key(1000,1));
        Keyframes.set(m,Motion.X,500,.4f,10);assertEquals(0,Keyframes.easingOf(m.curves.get(Motion.X).get(1)));assertEquals(2,Keyframes.easingOf(m.curves.get(Motion.X).get(0)));
    }
    @Test public void outOfRangeValuesAreRejected() {
        Motion m=new Motion();try{Keyframes.set(m,Motion.SKEW_X,0,120,10);fail();}catch(IllegalArgumentException expected){}
        assertTrue(Motion.allowed(Motion.ANCHOR_X,-1.5f));assertFalse(Motion.allowed(Motion.ANCHOR_X,3));
    }
    @Test public void quarterSpeedIntrosNeverOverwriteTheKeyAfterOut(){
        for(String preset:new String[]{"Fade In","Slide In Left","Slide In Right","Pop In"}){
            int axis=preset.equals("Pop In")?Motion.SCALE:preset.startsWith("Slide")?Motion.X:Motion.OPACITY;
            Motion m=new Motion();
            Motion.Key outside=new Motion.Key(350,.7f);
            m.put(axis,outside);
            Keyframes.preset(m,preset,300,325,labValues());
            assertEquals(preset,outside.id,Keyframes.keyAt(m,axis,350,0).id);
            assertEquals(.7f,m.value(axis,350,0),0);
            assertNotNull(Keyframes.keyAt(m,axis,312,0));
        }
    }

    @Test public void quarterSpeedFadeOutPreservesTheKeyBeforeIn(){
        Motion m=new Motion();
        Motion.Key before=new Motion.Key(275,.3f);
        m.put(Motion.OPACITY,before);
        Keyframes.preset(m,"Fade Out",300,325,labValues());
        assertEquals(before.id,Keyframes.keyAt(m,Motion.OPACITY,275,0).id);
        assertEquals(.3f,m.value(Motion.OPACITY,275,0),0);
        assertNotNull(Keyframes.keyAt(m,Motion.OPACITY,313,0));
        assertEquals(0,m.value(Motion.OPACITY,325,1),0);
    }

    @Test public void everyPresetStaysInsideSlowMotionSourceBounds(){
        for(String[] names:new String[][]{Keyframes.PRESETS,Keyframes.MOTION_LAB})
            for(String preset:names)for(long span:new long[]{25,26,33,49,50,75,99,100,1200,4000}){
                Motion m=new Motion();
                Keyframes.preset(m,preset,700,700+span,labValues());
                assertTrue(preset,m.animated());
                for(java.util.List<Motion.Key> keys:m.curves)for(Motion.Key key:keys)
                    assertTrue(preset,key.timeMs>=700&&key.timeMs<=700+span);
            }
    }

    @Test public void presetsAnimateTowardCurrentValues() {
        Motion m=new Motion();float[] current={.3f,0,1,0,.8f,.6f,0,0,0,0};
        Keyframes.preset(m,"Fade In",1000,4000,current);assertEquals(0,m.value(Motion.OPACITY,1000,1),1e-6);assertEquals(.8f,m.value(Motion.OPACITY,1600,1),1e-6);
        Keyframes.preset(m,"Slide In Left",1000,4000,current);assertEquals(-2,m.value(Motion.X,1000,0),1e-6);assertEquals(.3f,m.value(Motion.X,2000,0),1e-6);
        Keyframes.preset(m,"Spin",1000,4000,current);assertEquals(360,m.value(Motion.ROTATION,4000,0),1e-6);
        assertEquals("Opacity, X and rotation keys at 1.0 s",3,Keyframes.deleteAll(m,1000,5));assertEquals("Later slide key remains",.3f,m.value(Motion.X,1600,0),1e-6);
    }
    @Test public void keysAtPlayheadMoveAndEaseTogether() {
        Motion m=new Motion();m.put(Motion.X,new Motion.Key(500,0));m.put(Motion.Y,new Motion.Key(500,1));m.put(Motion.X,new Motion.Key(2000,1));
        assertEquals(2,Keyframes.moveAll(m,500,800,10));assertEquals(800,m.curves.get(Motion.Y).get(0).timeMs);
        assertEquals(2,Keyframes.easeAll(m,800,10,Keyframes.curve(1)));assertEquals(1,Keyframes.easingOf(m.curves.get(Motion.X).get(0)));
    }
    @Test public void beatsAreSpacedLocalPeaks() {
        float[] peaks=new float[64];for(int i=0;i<64;i++)peaks[i]=i%8==0?1f:.1f;
        java.util.List<Long> beats=Beats.detect(peaks,6400,250);assertEquals(7,beats.size());assertEquals(850,(long)beats.get(0));
        assertTrue(Beats.detect(peaks,6400,2000).size()<beats.size());assertTrue(Beats.detect(new float[3],1000,100).isEmpty());
    }

    @Test public void fadesSampleEasedOpacityBeforeWritingTheirOwnKeys(){
        for(String preset:new String[]{"Fade In","Fade Out"}){
            Motion m=new Motion();
            Motion.Key first=new Motion.Key(300,.2f);Keyframes.ease(first,1);
            m.put(Motion.OPACITY,first);m.put(Motion.OPACITY,new Motion.Key(4300,1));
            float[] base=labValues();base[Motion.OPACITY]=.9f;
            float[] pose=Keyframes.motionLabValues(m,2300,base,1);
            Keyframes.preset(m,preset,300,4300,pose);
            assertEquals(.4f,m.value(Motion.OPACITY,preset.equals("Fade In")?900:3700,0),1e-6);
            assertEquals(.9f,base[Motion.OPACITY],0);
        }
    }

    @Test public void dollyProjectiveScaleKeepsTrimAndAspect(){
        Motion m=new Motion();
        m.put(Motion.X,new Motion.Key(2000,.2f));
        m.put(Motion.SCALE,new Motion.Key(699,.45f));
        m.put(Motion.HEIGHT,new Motion.Key(4701,.8f));
        Keyframes.preset(m,"Dolly Zoom",700,4700,labValues());
        assertEquals(.45,m.value(Motion.SCALE,699,0),1e-6);
        assertEquals(.8,m.value(Motion.HEIGHT,4701,0),1e-6);
        assertEquals(.2,m.value(Motion.X,2000,0),1e-6);
        assertEquals(.9,m.value(Motion.SCALE,700,0),1e-6);
        assertEquals(.6*45/31,m.value(Motion.SCALE,2200,0),1e-6);
        assertEquals(.6*9/7,m.value(Motion.SCALE,2700,0),1e-6);
        assertEquals(.6,m.value(Motion.SCALE,4700,0),1e-6);
        float prev=1;
        for(long t=700;t<=4700;t+=5){
            float width=m.value(Motion.SCALE,t,0);
            assertTrue(width<=prev);
            assertEquals(width/2,m.value(Motion.HEIGHT,t,0),1e-6);
            prev=width;
        }
    }

    @Test public void dollyKeepsOneCommonFactorAtSizeLimitAndRejectsNoRoom(){
        Motion m=new Motion();
        float[] v=labValues();v[Motion.SCALE]=Motion.MAX_SCALE*.9f;
        Keyframes.preset(m,"Dolly Zoom",300,325,v);
        assertEquals(Motion.MAX_SCALE,m.value(Motion.SCALE,300,0),.001);
        assertEquals(v[Motion.HEIGHT]/.9,m.value(Motion.HEIGHT,300,0),1e-5);
        assertEquals(11,m.curves.get(Motion.SCALE).size());
        Motion.Key first=m.curves.get(Motion.SCALE).get(0);
        v[Motion.SCALE]=Motion.MAX_SCALE;
        try{Keyframes.preset(m,"Dolly Zoom",300,325,v);fail();}
        catch(IllegalArgumentException expected){}
        assertTrue(first==m.curves.get(Motion.SCALE).get(0));
    }

    @Test public void dollyIsAnEditableMotionLabChoice(){
        assertTrue(java.util.Arrays.asList(Keyframes.MOTION_LAB).contains("Dolly Zoom"));
        assertEquals(10,new java.util.HashSet<>(java.util.Arrays.asList(Keyframes.MOTION_LAB)).size());
    }

    private static float[] labValues(){
        float[] values=new float[Motion.COUNT];
        values[Motion.SCALE]=.6f;values[Motion.HEIGHT]=.3f;values[Motion.Y]=.1f;
        return values;
    }
    @Test public void zoomPulseReturnsToBaseAndPreservesAspectAtSourceTime(){
        Motion m=new Motion();
        Keyframes.preset(m,"Zoom Pulse",700,4700,labValues());
        assertEquals(.6f,m.value(Motion.SCALE,1500,0),1e-6);
        assertEquals(.72f,m.value(Motion.SCALE,2200,0),1e-6);
        assertEquals(.84f,m.value(Motion.SCALE,2700,0),1e-6);
        assertEquals(.42f,m.value(Motion.HEIGHT,2700,0),1e-6);
        assertEquals(.72f,m.value(Motion.SCALE,3200,0),1e-6);
        assertEquals(.6f,m.value(Motion.SCALE,3900,0),1e-6);
        assertEquals(.3f,m.value(Motion.HEIGHT,4700,0),1e-6);
        m.validate();
    }
    @Test public void motionLabPushPullDriftHaveDistinctCurves(){
        for(String name:new String[]{"Push In","Pull Out","Drift Up"}){
            Motion m=new Motion();
            Keyframes.preset(m,name,700,4700,labValues());
            if(name.equals("Drift Up")){
                assertEquals(.45f,m.value(Motion.Y,1700,0),1e-6);
                assertEquals(.275f,m.value(Motion.Y,2700,0),1e-6);
                assertEquals(.1f,m.value(Motion.Y,3700,0),1e-6);
                assertTrue(m.curves.get(Motion.SCALE).isEmpty());
            }else{
                float start=name.equals("Push In")?.39f:.84f;
                assertEquals(start,m.value(Motion.SCALE,1700,0),1e-6);
                assertEquals((start+.6f)/2,m.value(Motion.SCALE,2700,0),1e-6);
                assertEquals(.6f,m.value(Motion.SCALE,3700,0),1e-6);
                assertEquals(start/2,m.value(Motion.HEIGHT,700,0),1e-6);
                assertEquals(.3f,m.value(Motion.HEIGHT,4700,0),1e-6);
            }
            m.validate();
        }
    }
    @Test public void directionalMotionLabPresetsUseSourceTimeAndRetainOtherCurves(){
        String[] names={"Drift Down","Pan Left","Pan Right"};
        int[] axes={Motion.Y,Motion.X,Motion.X};
        float[] offsets={-.35f,.35f,-.35f};
        for(int i=0;i<names.length;i++){
            Motion m=new Motion();
            int axis=axes[i],other=axis==Motion.X?Motion.Y:Motion.X;
            Motion.Key before=new Motion.Key(100,.05f),after=new Motion.Key(6000,.2f);
            Motion.Key untouched=new Motion.Key(1600,.3f);
            m.put(axis,before);m.put(axis,new Motion.Key(2300,.42f));m.put(axis,after);
            m.put(other,untouched);
            float[] current=labValues();current[axis]=.1f;
            Keyframes.preset(m,names[i],700,4700,current);
            assertEquals(.1f+offsets[i],m.value(axis,1700,0),1e-6);
            assertEquals(.1f+offsets[i]/2,m.value(axis,2700,0),1e-6);
            assertEquals(.1f,m.value(axis,3700,0),1e-6);
            assertEquals(.1f,m.value(axis,4700,0),1e-6);
            assertEquals(before.id,m.curves.get(axis).get(0).id);
            assertEquals(after.id,m.curves.get(axis).get(5).id);
            assertEquals(untouched.id,m.curves.get(other).get(0).id);
            assertTrue(m.curves.get(Motion.SCALE).isEmpty());
            assertTrue(Keyframes.keyAt(m,axis,2300,0)==null);
        }
    }

    @Test public void directionalMotionLabRejectsPositionOverflowAtomically(){
        Motion m=new Motion();
        Motion.Key original=new Motion.Key(1000,.2f);
        m.put(Motion.X,original);
        float[] current=labValues();current[Motion.X]=100000;
        try{Keyframes.preset(m,"Pan Left",700,4700,current);fail();}
        catch(IllegalArgumentException expected){assertEquals("Position is outside the motion range.",expected.getMessage());}
        assertEquals(1,m.curves.get(Motion.X).size());
        assertEquals(original.id,m.curves.get(Motion.X).get(0).id);
    }

    @Test public void rollInUsesOppositeAnglesAtSourceTimeWithoutChangingOtherChannels(){
        String[] names={"Roll In Left","Roll In Right"};
        float[] offsets={22,-22};
        for(int i=0;i<names.length;i++){
            Motion m=new Motion();
            Motion.Key before=new Motion.Key(100,-8),after=new Motion.Key(6000,15);
            Motion.Key position=new Motion.Key(1600,.3f);
            m.put(Motion.ROTATION,before);m.put(Motion.ROTATION,new Motion.Key(2300,43));
            m.put(Motion.ROTATION,after);m.put(Motion.X,position);
            float[] current=labValues();current[Motion.ROTATION]=12;
            Keyframes.preset(m,names[i],700,4700,current);
            assertEquals(12+offsets[i],m.value(Motion.ROTATION,700,0),1e-6);
            assertEquals(12+offsets[i],m.value(Motion.ROTATION,1700,0),1e-6);
            assertEquals(12+offsets[i]/2,m.value(Motion.ROTATION,2700,0),1e-6);
            assertEquals(12,m.value(Motion.ROTATION,3700,0),1e-6);
            assertEquals(12,m.value(Motion.ROTATION,4700,0),1e-6);
            assertEquals(before.id,m.curves.get(Motion.ROTATION).get(0).id);
            assertEquals(after.id,m.curves.get(Motion.ROTATION).get(5).id);
            assertEquals(position.id,m.curves.get(Motion.X).get(0).id);
            assertTrue(m.curves.get(Motion.SCALE).isEmpty());
            assertTrue(m.curves.get(Motion.HEIGHT).isEmpty());
            assertTrue(Keyframes.keyAt(m,Motion.ROTATION,2300,0)==null);
        }
    }

    @Test public void unrepresentableRollLeavesExistingKeysInPlace(){
        Motion m=new Motion();
        Motion.Key original=new Motion.Key(1000,15);
        m.put(Motion.ROTATION,original);
        float[] current=labValues();current[Motion.ROTATION]=Float.MAX_VALUE;
        try{Keyframes.preset(m,"Roll In Left",700,4700,current);fail();}
        catch(IllegalArgumentException e){assertEquals("Rotation has no room for this preset.",e.getMessage());}
        assertEquals(1,m.curves.get(Motion.ROTATION).size());
        assertEquals(original.id,m.curves.get(Motion.ROTATION).get(0).id);
    }

    @Test public void rollSettlesOnTheVisibleRotationBeforeReplacingKeys(){
        Motion m=new Motion();
        Motion.Key first=new Motion.Key(700,10);
        Keyframes.ease(first,1);
        m.put(Motion.ROTATION,first);
        m.put(Motion.ROTATION,new Motion.Key(4700,90));
        float[] base=labValues();
        float[] pose=Keyframes.motionLabValues(m,2700,base,1);
        Keyframes.preset(m,"Roll In Right",700,4700,pose);
        assertEquals(8f,m.value(Motion.ROTATION,700,0),1e-5);
        assertEquals(30f,m.value(Motion.ROTATION,4700,0),1e-5);
        assertEquals(0,base[Motion.ROTATION],0);
    }

    @Test public void pulseUsesAnimatedWidthAndPreservesLinkedOrIndependentHeight(){
        for(int mode=0;mode<3;mode++){
            Motion m=new Motion();
            m.put(Motion.SCALE,new Motion.Key(0,1));
            m.put(Motion.SCALE,new Motion.Key(4000,3));
            float[] base=labValues();
            base[Motion.HEIGHT]=.75f;
            if(mode==2)m.put(Motion.HEIGHT,new Motion.Key(2000,1.25f));
            float[] pose=Keyframes.motionLabValues(m,2000,base,mode==1?-1:.75f);
            Keyframes.preset(m,"Zoom Pulse",0,4000,pose);
            float expected=mode==0?1.5f:mode==1?.75f:1.25f;
            assertEquals(2,m.value(Motion.SCALE,4000,0),0);
            assertEquals(expected,m.value(Motion.HEIGHT,4000,0),0);
            assertEquals(expected*1.4f,m.value(Motion.HEIGHT,2000,0),1e-6);
        }
    }

    @Test public void directionalPresetsRespectKeyedPositionOnBothAxes(){
        Motion m=new Motion();
        m.put(Motion.X,new Motion.Key(1200,.2f));
        m.put(Motion.Y,new Motion.Key(1200,-.3f));
        float[] pose=Keyframes.motionLabValues(m,1200,labValues(),1);
        Keyframes.preset(m,"Pan Right",0,4000,pose);
        Keyframes.preset(m,"Drift Up",0,4000,pose);
        assertEquals(.2f,m.value(Motion.X,4000,0),0);
        assertEquals(-.3f,m.value(Motion.Y,4000,0),0);
    }

    @Test public void motionLabReplacesOnlyAffectedVisibleKeys(){
        Motion m=new Motion();
        Motion.Key before=new Motion.Key(100,.4f),after=new Motion.Key(5000,.8f),rotation=new Motion.Key(1600,24);
        m.put(Motion.SCALE,before);m.put(Motion.SCALE,new Motion.Key(1600,.2f));m.put(Motion.SCALE,after);
        m.put(Motion.ROTATION,rotation);
        Keyframes.preset(m,"Zoom Pulse",700,4700,labValues());
        assertEquals(before.id,m.curves.get(Motion.SCALE).get(0).id);
        assertEquals(after.id,m.curves.get(Motion.SCALE).get(6).id);
        assertEquals(rotation.id,m.curves.get(Motion.ROTATION).get(0).id);
        assertTrue(Keyframes.keyAt(m,Motion.SCALE,1600,0)==null);
        assertEquals(.6f,m.value(Motion.SCALE,1600,0),1e-6);
    }
    @Test public void motionLabClampsProportionallyAndRejectsAtomically(){
        Motion m=new Motion();
        float[] values=labValues();values[Motion.SCALE]=80;values[Motion.HEIGHT]=100;
        Keyframes.preset(m,"Zoom Pulse",0,4000,values);
        assertEquals(100,m.value(Motion.SCALE,2000,0),1e-6);
        assertEquals(125,m.value(Motion.HEIGHT,2000,0),1e-6);
        values[Motion.SCALE]=Motion.MAX_SCALE;
        String id=m.curves.get(Motion.SCALE).get(2).id;
        try{Keyframes.preset(m,"Zoom Pulse",0,4000,values);fail();}catch(IllegalArgumentException expected){}
        assertEquals(id,m.curves.get(Motion.SCALE).get(2).id);
        assertEquals(100,m.value(Motion.SCALE,2000,0),1e-6);
    }

    @Test public void pushInAtNarrowWidthKeepsValidProportionalKeys(){
        checkSizeAtLimit("Push In",.063296f,1f,700,Motion.SCALE,.05f);
    }
    @Test public void popInAtShortHeightKeepsValidProportionalKeys(){
        checkSizeAtLimit("Pop In",1f,.0041f,700,Motion.HEIGHT,.0025f);
    }
    @Test public void pullOutAtWideWidthKeepsValidProportionalKeys(){
        checkSizeAtLimit("Pull Out",99.88f,1f,700,Motion.SCALE,Motion.MAX_SCALE);
    }
    @Test public void zoomPulseAtTallHeightKeepsValidProportionalKeys(){
        checkSizeAtLimit("Zoom Pulse",1f,1997.85f,2700,Motion.HEIGHT,Motion.MAX_HEIGHT);
    }
    private static void checkSizeAtLimit(String name,float width,float height,long time,int axis,float limit){
        Motion m=new Motion();
        float[] current=labValues();
        current[Motion.SCALE]=width;
        current[Motion.HEIGHT]=height;
        Keyframes.preset(m,name,700,4700,current);
        m.validate();
        assertEquals(limit,m.value(axis,time,0),2*Math.ulp(limit));
        assertEquals(m.value(Motion.SCALE,time,0)/width,m.value(Motion.HEIGHT,time,0)/height,2e-7);
        assertEquals(width,m.value(Motion.SCALE,4700,0),0);
        assertEquals(height,m.value(Motion.HEIGHT,4700,0),0);
    }

    @Test public void copyAndPasteKeepTheEasedIntervalAcrossAnOverlaySplit(){
        EditProject.Overlay right=new EditProject.Overlay();
        for(int property:new int[]{Motion.OPACITY,Motion.INTENSITY}){
            Motion.Key first=new Motion.Key(0,.1f);
            Keyframes.ease(first,1);
            right.motion.put(property,first);
            right.motion.put(property,new Motion.Key(2000,.9f));
        }
        right.trimKeys(500);
        Keyframes.Clip clipboard=Keyframes.copy(right.motion,0,16,Keyframes.all());
        Motion pasted=new Motion();
        Keyframes.paste(pasted,clipboard,0);
        for(int property:new int[]{Motion.OPACITY,Motion.INTENSITY}){
            for(long t:new long[]{0,1,250,750,1499,1500})
                assertEquals(right.motion.value(property,t,0),pasted.value(property,t,0),0);
            Motion.Key retained=pasted.curves.get(property).get(0);
            assertEquals(-500,retained.timeMs);
            assertEquals(1,Keyframes.easingOf(retained));
            assertFalse(retained.id.equals(right.motion.curves.get(property).get(0).id));
        }
        pasted.validate();
    }

    @Test public void copyCannotWrapAnEarlySourceKeyIntoTheFuture(){
        Motion m=new Motion();
        m.put(Motion.X,new Motion.Key(Long.MIN_VALUE,.5f));
        try{Keyframes.copy(m,1,0,Motion.X);fail("Unrepresentable clipboard offset");}
        catch(IllegalArgumentException expected){assertEquals(Long.MIN_VALUE,m.curves.get(Motion.X).get(0).timeMs);}
    }

    @Test public void pasteOverflowRejectsEveryChannelBeforeChangingTheLayer(){
        Motion m=new Motion();
        m.put(Motion.X,new Motion.Key(10,.1f));
        m.put(Motion.Y,new Motion.Key(Long.MAX_VALUE,.2f));
        Keyframes.Clip clip=Keyframes.copy(m,0,0,Keyframes.all());
        Motion dest=new Motion();
        Motion.Key existing=new Motion.Key(11,.8f);
        dest.put(Motion.X,existing);
        try{Keyframes.paste(dest,clip,1);fail("Unrepresentable destination timestamp");}
        catch(IllegalArgumentException expected){
            assertTrue(existing==dest.curves.get(Motion.X).get(0));
            assertEquals(.8f,existing.value,0);
            assertTrue(dest.curves.get(Motion.Y).isEmpty());
        }
    }
}
