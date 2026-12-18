package com.blackice.bc1.editor;

import org.junit.Test;
import org.json.*;
import static org.junit.Assert.*;

public class EffectParameterMotionTest {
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
