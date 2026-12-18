package com.blackice.bc1.core;

import org.junit.Test;
import static org.junit.Assert.*;

public class FrameSourceClockTest {
    @Test public void sourceFrameBoundariesDoNotDuplicateFrames() {
        for (int fps : new int[]{24,25,30,50,60,120})
            for (int n=0;n<fps*4;n++)
                assertEquals((n*1_000_000L+fps-1)/fps,
                        FrameClock.sourceSampleTimeUs(n,fps,0,0,0,4000,1));
    }
    @Test public void oldMillisecondClockMissesEightyOf120Boundaries() {
        int missed=0;
        for(int n=0;n<120;n++)
            if(FrameClock.frameTimeMs(n,30)*1000<FrameClock.frameTimeUs(n,30))missed++;
        assertEquals(80,missed);
    }
    @Test public void sourceClockHonorsSpanPlacementTrimAndSpeed() {
        assertEquals(866667,FrameClock.sourceSampleTimeUs(1,30,1000,800,400,2000,2));
        assertEquals(400000,FrameClock.sourceSampleTimeUs(0,30,100,200,400,2000,.5f));
        assertEquals(416667,FrameClock.sourceSampleTimeUs(1,30,0,0,400,2000,.5f));
        assertEquals(999999,FrameClock.sourceSampleTimeUs(30,30,0,0,0,1000,1));
    }
}
