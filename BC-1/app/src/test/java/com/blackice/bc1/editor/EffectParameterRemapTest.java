package com.blackice.bc1.editor;

import org.junit.Test;
import static org.junit.Assert.*;

public class EffectParameterRemapTest {
    @Test public void ordinaryCopyRetimesEachControlPreservingEndpointIdentityAndEasing() {
        EffectParameterMotion m=new EffectParameterMotion(13);
        Motion.Key first=new Motion.Key(-1000,.2f),last=new Motion.Key(3000,.8f);
        Keyframes.ease(first,2);
        m.put(0,first);m.put(0,last);m.put(1,new Motion.Key(1000,.7f));
        m.remap(1000,2500,.5);
        assertEquals(1500,m.keys(0).get(0).timeMs);
        assertEquals(3500,m.keys(0).get(1).timeMs);
        assertEquals(first.id,m.keys(0).get(0).id);
        assertEquals(last.id,m.keys(0).get(1).id);
        assertEquals(2,Keyframes.easingOf(m.keys(0).get(0)));
        assertEquals(2500,m.keys(1).get(0).timeMs);
        assertEquals(.65f,m.resolve(null,2500)[0],1e-6f);
    }

    @Test public void remapLargeSourceDifferenceBeforeScalingWithoutWrapping() {
        EffectParameterMotion m=new EffectParameterMotion(13);
        Motion.Key first=new Motion.Key(Long.MAX_VALUE-4,.2f),last=new Motion.Key(Long.MAX_VALUE-2,.8f);
        m.put(0,first);m.put(0,last);
        // A retained source interval crosses the signed-long boundary in its
        // distance, but the halved offsets are representable in this clip.
        m.remap(Long.MIN_VALUE+3,-Long.MAX_VALUE,.5);
        assertEquals(-3,m.keys(0).get(0).timeMs);
        assertEquals(-2,m.keys(0).get(1).timeMs);
        assertEquals(first.id,m.keys(0).get(0).id);
        assertEquals(last.id,m.keys(0).get(1).id);
    }

    @Test public void overflowingShiftIsRejectedWithoutMutatingAnyControl() {
        EffectParameterMotion m=new EffectParameterMotion(13);
        m.put(0,new Motion.Key(100,.2f));m.put(1,new Motion.Key(Long.MAX_VALUE,.8f));
        try { m.remap(0,1,1); fail("Overflowing destination is invalid"); }
        catch(IllegalArgumentException expected) {}
        assertEquals(100,m.keys(0).get(0).timeMs);
        assertEquals(Long.MAX_VALUE,m.keys(1).get(0).timeMs);
        assertEquals(.2f,m.resolve(null,100)[0],0);
        assertEquals(.8f,m.resolve(null,Long.MAX_VALUE)[1],0);
    }

    @Test public void invalidRatioRejectedAtomicallyAndShorteningKeepsLastAuthoredKey() {
        EffectParameterMotion m=new EffectParameterMotion(13);
        Motion.Key first=new Motion.Key(100,.2f),last=new Motion.Key(101,.8f);
        m.put(0,first);m.put(0,last);
        try { m.remap(100,200,Double.NaN);fail("Invalid scale"); }
        catch(IllegalArgumentException expected) {}
        assertEquals(2,m.keys(0).size());
        m.remap(100,200,.1);
        assertEquals(1,m.keys(0).size());
        assertEquals(last.id,m.keys(0).get(0).id);
        assertEquals(200,m.keys(0).get(0).timeMs);
    }

    @Test public void wideClockCanLandOnBothSignedLongBoundaries() {
        // The intermediate difference itself does not fit in a long.
        assertEquals(Long.MAX_VALUE,SourceClock.time(Long.MAX_VALUE,-1,-1,1d));
        assertEquals(Long.MIN_VALUE,SourceClock.time(Long.MIN_VALUE,1,1,1d));
        // Scaling the entire signed domain must preserve the half-up tie rule
        // at both ends, even when the elapsed source time cannot fit.
        assertEquals(0,SourceClock.time(Long.MAX_VALUE,Long.MIN_VALUE,Long.MIN_VALUE,.5));
        assertEquals(0,SourceClock.time(Long.MIN_VALUE,Long.MAX_VALUE,Long.MAX_VALUE,.5));
    }

    @Test public void wideClockRejectsBothAdjacentOutOfRangeResults() {
        try {SourceClock.time(Long.MAX_VALUE,-1,0,1d);fail("Beyond MAX_VALUE");}
        catch(IllegalArgumentException expected) {}
        try {SourceClock.time(Long.MIN_VALUE,1,0,1d);fail("Below MIN_VALUE");}
        catch(IllegalArgumentException expected) {}
    }
}
