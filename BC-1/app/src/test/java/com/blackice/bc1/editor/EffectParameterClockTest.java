package com.blackice.bc1.editor;

import org.junit.Test;
import static org.junit.Assert.*;

/** Source clocks may retain negative trim endpoints and imported long timestamps. */
public class EffectParameterClockTest {
    @Test public void overflowCannotTurnAnUnrelatedEffectKeyIntoAHit(){
        EffectParameterMotion m=new EffectParameterMotion(13);
        Motion.Key a=new Motion.Key(-4,.2f),b=new Motion.Key(Long.MAX_VALUE,.8f);
        m.put(0,a);m.put(0,b);
        assertNull("Long.MIN distance must not be a near hit",m.near(0,Long.MIN_VALUE+3,16));
        assertNull("A negative tolerance is never a hit",m.near(0,Long.MIN_VALUE+3,-1));
        assertEquals(a.id,m.near(0,-4,16).id);
        assertEquals(b.id,m.near(0,Long.MAX_VALUE,16).id);
        assertNull("A distant key can't be selected after overflow",m.near(0,0,3));
    }

    @Test public void effectKeyHitUsesTheSameNearestAndTieRulesAsMotion(){
        EffectParameterMotion m=new EffectParameterMotion(13);
        Motion.Key first=new Motion.Key(1000,.2f),second=new Motion.Key(1010,.8f);
        Keyframes.ease(second,2);
        m.put(0,first);m.put(0,second);
        assertEquals(first.id,m.near(0,1005,16).id);
        Motion.Key exact=m.near(0,1010,16);
        assertEquals(second.id,exact.id);
        assertEquals(2,Keyframes.easingOf(exact));
        exact.value=.1f;
        assertEquals(.8f,m.resolve(null,1010)[0],0);
        assertEquals(second.id,m.near(0,1009,16).id);
    }

    @Test public void wideImportedEffectCurveInterpolatesInsteadOfHoldingAnEndpoint(){
        EffectParameterMotion m=new EffectParameterMotion(13);
        m.put(0,new Motion.Key(Long.MIN_VALUE+1,0));
        m.put(0,new Motion.Key(Long.MAX_VALUE,1));
        assertEquals(0f,m.resolve(null,Long.MIN_VALUE+1)[0],0);
        assertEquals(.25f,m.resolve(null,Long.MIN_VALUE/2)[0],1e-6f);
        assertEquals(.5f,m.resolve(null,0)[0],1e-6f);
        assertEquals(.75f,m.resolve(null,Long.MAX_VALUE/2)[0],1e-6f);
        assertEquals(1f,m.resolve(null,Long.MAX_VALUE)[0],0);
    }

    @Test public void nearbyLargeTimestampsDoNotLoseMillisecondResolution(){
        EffectParameterMotion m=new EffectParameterMotion(13);
        m.put(0,new Motion.Key(Long.MAX_VALUE-2,0));
        m.put(0,new Motion.Key(Long.MAX_VALUE,1));
        assertEquals(.5f,m.resolve(null,Long.MAX_VALUE-1)[0],0);
    }
}
