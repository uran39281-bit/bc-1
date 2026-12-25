package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

/** All dimensions are pixels in the resized stage, excluding system bars. */
public final class CatalogViewportTest {
    @Test public void imeLeavesSpaceForSearchAndTheCompleteModeSelector() {
        // 390dp stage at 2x, with the keyboard visible. The original 42% preview
        // leaves less than the header, search, heading, preview and native chooser.
        int stage=780,preferred=8+Math.round(stage*.42f);
        int required=48+96+104+64+24+96+96;
        int top=CatalogViewport.top(preferred,8+88,stage,required);
        assertTrue("First result must fit above the keyboard",stage-top>=required);
        assertEquals(stage-required,top);
    }

    @Test public void aSelectedTimelineLaneCannotPushLargeLabelsOutOfView() {
        // A wrapped caption and target hint require more than the fixed estimate.
        assertEquals(640,CatalogViewport.top(716,610,1360,720));
    }

    @Test public void spareRoomRetainsPreviewAndSmallWindowsProtectThePlayer() {
        assertEquals(312,CatalogViewport.top(312,96,980,504));
        assertEquals(96,CatalogViewport.top(210,96,450,504));
    }

    @Test public void recreationRecoversTheOriginalOffsetAfterTemporaryClamping() {
        int requested=621;
        for(int range:new int[]{301,450,621}){
            int applied=Math.min(requested,range);
            requested=CatalogViewport.scrollTarget(requested,applied,applied);
        }
        assertEquals(621,requested);
    }

    @Test public void userScrollingAfterRestoreSupersedesTheSavedOffset() {
        assertEquals(90,CatalogViewport.scrollTarget(621,301,90));
        assertEquals(0,CatalogViewport.scrollTarget(621,301,0));
        assertEquals(510,CatalogViewport.scrollTarget(301,301,510));
    }
}
