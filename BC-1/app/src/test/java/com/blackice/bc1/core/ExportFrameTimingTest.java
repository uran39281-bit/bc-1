package com.blackice.bc1.core;

import com.blackice.bc1.editor.EditProject;
import org.junit.Test;
import static org.junit.Assert.*;

/** A source frame and its animation instant are different clocks at fractional FPS/speed. */
public final class ExportFrameTimingTest {
    @Test public void animationDoesNotActivateAClipAtAFutureMillisecondBoundary(){
        EditProject p=new EditProject();
        EditProject.Clip main=new EditProject.Clip();main.uri="file:///main";main.name="main";
        main.sourceDurationMs=main.outMs=1000;p.clips.add(main);
        EditProject.Clip top=new EditProject.Clip();top.uri="file:///top";top.name="top";top.track=1;top.startMs=34;
        top.sourceDurationMs=top.outMs=900;p.clips.add(top);
        RenderPlan plan=new RenderPlan(p,false);
        ExportSpan span=ExportSpan.of(p.durationMs(),-1,-1);
        assertEquals(33,span.animationMs(1,30));
        assertEquals(1,plan.layersAt(span.animationMs(1,30)).size());
        assertEquals(2,plan.layersAt(span.animationMs(2,30)).size());
    }

    @Test public void fractionalSpeedMustNotRoundIntoTheNextSourceFrame(){
        ExportSpan span=ExportSpan.of(4000,-1,-1);
        // Source has 30fps PTS 166667 and 200000. At output frame 1,
        // 100ms trim + 2.99 * 33.333ms belongs to source frame 5, not 6.
        long requested=span.decoderSourceUs(1,30,0,100,3100,2.99f);
        assertEquals(199667,requested);
        assertTrue(requested<200000);
        assertEquals(41667,span.decoderSourceUs(1,30,0,0,1000,1.25f));
        assertEquals(33334,span.decoderSourceUs(2,30,0,0,1000,.5f));
    }

    @Test public void selectedRangeTrimAndLayerOffsetUseExactSourceClock(){
        ExportSpan span=ExportSpan.of(5000,1250,2250);
        // At 16.666... ms on the output clock, layer clock is 283.666... ms.
        assertEquals(825500,span.decoderSourceUs(1,60,983,400,2000,1.5f));
        assertEquals(400000,span.decoderSourceUs(0,60,1300,400,2000,1.5f));
        assertEquals(1999999,span.decoderSourceUs(120,60,983,400,2000,1.5f));
        assertEquals(16666,FrameClock.frameTimeUs(1,60));
    }

    @Test public void decoderSampleIsExclusiveAtOutPointAndKeepsExistingCadenceApi(){
        ExportSpan span=ExportSpan.of(4000,-1,-1);
        assertEquals(199999,span.decoderSourceUs(12,60,0,100,200,1));
        assertEquals(33334,span.decoderSourceUs(1,30,0,0,2000,1));
        assertEquals(34,span.sourceMs(1,30)); // compatibility: whole-ms decoder helper unchanged
        assertEquals(33333,FrameClock.frameTimeUs(1,30));
    }
}
