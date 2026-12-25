package com.blackice.bc1.engine.bc;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public final class HdrProxyTimelineTest {
    @Test public void betweenSamplesKeepsTheHeldFrameAndOriginalClock() {
        List<Long> frames=List.of(0L,33333L,66667L,100000L,133333L,166667L,200000L,233333L,266667L,300000L);
        int first=HdrProxyTimeline.firstIndex(frames,151000);
        assertEquals(4,first);
        assertEquals(0,HdrProxyTimeline.outputUs(frames.get(first),151000,true));
        assertEquals(15667,HdrProxyTimeline.outputUs(frames.get(first+1),151000,false));
        assertEquals(49000,HdrProxyTimeline.outputUs(frames.get(first+2),151000,false));
        assertEquals(149000,HdrProxyTimeline.outputUs(frames.get(9),151000,false));
    }
    @Test public void rangeWithOnlyAHeldFrameIsNotEmpty() {
        assertEquals(2,HdrProxyTimeline.firstIndex(List.of(0L,40000L,80000L),92000));
        assertEquals(0,HdrProxyTimeline.outputUs(80000,92000,true));
    }
    @Test public void exactTrimRetainsItsOwnFrameAndVfrIntervals() {
        List<Long> frames=List.of(0L,25000L,90000L,190000L);
        assertEquals(2,HdrProxyTimeline.firstIndex(frames,90000));
        assertEquals(0,HdrProxyTimeline.outputUs(90000,90000,true));
        assertEquals(100000,HdrProxyTimeline.outputUs(190000,90000,false));
        assertEquals(0,HdrProxyTimeline.firstIndex(frames,0));
    }
    @Test public void firstSourceSampleAfterInFillsStartWithoutShiftingLaterFrames() {
        List<Long> frames=List.of(12000L,45000L,120000L);
        assertEquals(0,HdrProxyTimeline.firstIndex(frames,5000));
        assertEquals(0,HdrProxyTimeline.outputUs(12000,5000,true));
        assertEquals(40000,HdrProxyTimeline.outputUs(45000,5000,false));
        assertEquals(115000,HdrProxyTimeline.outputUs(120000,5000,false));
    }
}
