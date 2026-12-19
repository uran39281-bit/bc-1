package com.blackice.bc1.editor;

import org.junit.Test;
import org.json.*;
import static org.junit.Assert.*;

public class EffectParameterMotionTest {
    @Test public void wheelAtKeyLimitDoesNotCommitHalfOfAGesture()throws Exception{
        for(boolean primary:new boolean[]{true,false}){
            EditProject.Clip clip=new EditProject.Clip();
            if(!primary)clip.addEffect(25);
            String id=clip.addEffect(78);
            EffectInstance e=clip.effect(id);
            e.toggleParameter(78,0,0,0);
            for(int i=0;i<200;i++)e.parameterMotion().put(1,new Motion.Key(10L*i,.2f));
            String before=clip.effectsJson().toString();
            try{clip.editParameters(id,3000,0,.9f,.4f);fail();}catch(IllegalArgumentException expected){}
            assertEquals(before,clip.effectsJson().toString());
            clip.editParameters(id,1000,0,.8f,.3f);
            assertEquals(.8f,clip.effect(id).resolvedAt(1000)[0],0);
            assertEquals(.3f,clip.effect(id).resolvedAt(1000)[1],0);
        }
    }
    @Test public void rulerEditsRemainStaticUntilKeyedAndKeepTheLastAuthoredValue(){
        EffectInstance e=new EffectInstance(66);
        e.editParameter(66,0,1000,16,.2f);
        assertEquals(Keyframes.STATIC,e.parameterState(66,0,1000,16));
        e.toggleParameter(66,0,1000,16);
        assertEquals(Keyframes.ON_KEY,e.parameterState(66,0,1016,16));
        assertEquals(Keyframes.ANIMATED,e.parameterState(66,0,1017,16));
        e.editParameter(66,0,3000,16,.8f);
        assertEquals(.5f,e.resolvedAt(2000)[0],1e-6);
        e.editParameter(66,1,2000,16,.7f);
        assertEquals(.7f,e.resolvedAt(0)[1],0);
        assertFalse(e.parameterMotion().animated(1));
        assertTrue(e.motion.curves.get(Motion.INTENSITY).isEmpty());
        e.toggleParameter(66,0,1001,16);
        e.toggleParameter(66,0,2999,16);
        assertFalse(e.parameterMotion().animated());
        assertEquals(.8f,e.resolved()[0],0);
    }
    @Test public void nearbyEditsKeepTheClosestKeysIdentityAndEasing(){
        EffectInstance e=new EffectInstance(13);
        Motion.Key first=new Motion.Key(1000,.1f),second=new Motion.Key(1001,.8f);
        Keyframes.ease(second,2);
        e.parameterMotion().put(0,first);e.parameterMotion().put(0,second);
        e.editParameter(13,0,1001,16,.6f);
        e.editParameter(13,0,1005,16,.7f);
        assertEquals(2,e.parameterMotion().keys(0).size());
        assertEquals(.1f,e.resolvedAt(1000)[0],0);
        Motion.Key updated=e.parameterMotion().keys(0).get(1);
        assertEquals(second.id,updated.id);
        assertEquals(2,Keyframes.easingOf(updated));
        assertEquals(1001,updated.timeMs);
        assertEquals(.7f,updated.value,0);
    }
    @Test public void siblingKeysDoNotChangeOtherControlsOrCreateModesWhenRead()throws Exception{
        EffectInstance e=new EffectInstance(67);
        assertEquals(Keyframes.STATIC,e.parameterState(68,0,0,0));
        assertFalse(e.hasOtherModes());
        e.toggleParameter(68,0,0,0);
        assertEquals(.5f,e.modeParamsAt(68,0)[0],0);
        assertEquals(.5f,e.modeParamsAt(68,0)[1],0);
        e.editParameter(68,0,1000,0,.9f);
        e=EffectInstance.read(e.json());
        assertEquals(.7f,e.modeParamsAt(68,500)[0],1e-6);
        assertEquals(.7f,e.resolvedAt(500)[0],0);
        assertFalse(e.parameterMotion().animated());
        assertFalse(e.reset().hasParameterAnimation());
        EffectInstance crt=new EffectInstance(44);
        crt.toggleParameter(43,0,0,0);
        crt.editParameter(43,0,2000,0,.9f);
        assertEquals(.7f,crt.modeParamsAt(43,1000)[0],1e-6);
        assertEquals(.7f,crt.switched(43).resolvedAt(1000)[0],1e-6);
    }
    @Test public void invalidAndOverCapacityEditsAreAtomic(){
        EffectInstance e=new EffectInstance(66);
        for(int i=0;i<200;i++)e.parameterMotion().put(0,new Motion.Key(10L*i,.1f));
        try{e.editParameter(66,0,3000,0,.8f);fail();}catch(IllegalArgumentException expected){}
        try{e.editParameter(66,0,0,0,Float.NaN);fail();}catch(IllegalArgumentException expected){}
        assertEquals(200,e.parameterMotion().keys(0).size());
        assertEquals(.1f,e.resolvedAt(0)[0],0);
        e.editParameter(66,0,0,0,.25f);
        assertEquals(.25f,e.resolvedAt(0)[0],0);
    }
    @Test public void independentControlsInterpolateAtSourceTime(){
        EffectParameterMotion motion=new EffectParameterMotion(13);
        motion.put(0,new Motion.Key(1000,.2f));
        motion.put(0,new Motion.Key(3000,.8f));
        motion.put(1,new Motion.Key(1000,.75f));
        assertEquals(.2f,motion.resolve(null,0)[0],0);
        assertEquals(.5f,motion.resolve(null,2000)[0],1e-6f);
        assertEquals(.75f,motion.resolve(null,2000)[1],0);
        assertEquals(.8f,motion.resolve(null,4000)[0],0);
    }
    @Test public void copiedKeysAreDetachedAndInvalidEditsAreAtomic(){
        EffectParameterMotion motion=new EffectParameterMotion(13);
        Motion.Key input=new Motion.Key(100,.4f);
        motion.put(0,input);
        input.value=.8f;
        motion.keys(0).get(0).value=.9f;
        assertEquals(.4f,motion.resolve(null,100)[0],0);
        EffectParameterMotion copy=motion.copy();
        copy.put(0,new Motion.Key(100,.1f));
        assertEquals(.4f,motion.resolve(null,100)[0],0);
        try{motion.put(0,new Motion.Key(100,Float.NaN));fail();}catch(IllegalArgumentException expected){}
        try{motion.put(2,new Motion.Key(100,.5f));fail();}catch(IllegalArgumentException expected){}
        assertEquals(.4f,motion.resolve(null,100)[0],0);
        motion.remove(0,100);
        assertFalse(motion.animated());
        assertEquals(.3f,motion.resolve(new float[]{.3f},100)[0],0);
    }
    @Test public void effectRoundTripAndModeSwitchKeepSeparateCurves() throws Exception {
        EffectInstance first=new EffectInstance(13);
        assertFalse(first.json().has("parameterMotion"));
        Motion.Key key=new Motion.Key(0,0);Keyframes.ease(key,1);
        first.parameterMotion().put(0,key);
        first.parameterMotion().put(0,new Motion.Key(1000,1));
        EffectInstance second=first.switched(14);
        second.parameterMotion().put(0,new Motion.Key(0,.6f));
        EffectInstance restored=EffectInstance.read(new JSONObject(second.json().toString())).switched(13);
        assertEquals(.25f,restored.resolvedAt(500)[0],1e-6f);
        assertEquals(key.id,restored.parameterMotion().keys(0).get(0).id);
        assertEquals(.6f,restored.switched(14).resolvedAt(500)[0],0);
        assertFalse(restored.reset().parameterMotion().animated());
    }
    @Test public void malformedImportRejectsUnknownControl()throws Exception{
        try{EffectParameterMotion.read(13,new JSONObject().put("2",new JSONArray()));fail();}catch(JSONException expected){}
    }
}
