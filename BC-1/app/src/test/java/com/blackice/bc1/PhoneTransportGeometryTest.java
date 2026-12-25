package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PhoneTransportGeometryTest {
    @Test public void normalPhoneWidthsCenterPlayWithoutMovingItForHistory(){
        for(int width:new int[]{336,344,360,384,396,412,736,1280}){
            PhoneTransportGeometry.Layout p=PhoneTransportGeometry.arrange(width,48,54,8);
            assertEquals(1,p.rows);assertEquals(54,p.height);
            assertContract(p,48);
            for(int i=0;i<PhoneTransportGeometry.COUNT;i++)assertEquals(3,p.controls[i].top);
            assertEquals("Play is on the preview center",width,
                p.controls[PhoneTransportGeometry.PLAY].left+p.controls[PhoneTransportGeometry.PLAY].right);
        }
    }

    @Test public void narrowPreviewKeepsFullTargetsAndWrapsHistoryAboveCenteredPlayback(){
        for(int width:new int[]{144,160,180,240,280,320,335}){
            PhoneTransportGeometry.Layout p=PhoneTransportGeometry.arrange(width,48,54,8);
            assertEquals(2,p.rows);assertEquals(108,p.height);assertContract(p,48);
            assertEquals(p.controls[0].top,p.controls[1].top);
            assertTrue(p.controls[1].bottom<=p.controls[2].top);
            assertEquals(p.controls[2].top,p.controls[3].top);
            assertEquals(p.controls[3].top,p.controls[4].top);
        }
    }

    @Test public void anExtremeWindowRetainsAllSixActionsInReadingOrder(){
        PhoneTransportGeometry.Layout one=PhoneTransportGeometry.arrange(48,48,54,8);
        assertEquals(6,one.rows);assertContract(one,48);
        for(int i=1;i<PhoneTransportGeometry.COUNT;i++)assertTrue(one.controls[i-1].bottom<=one.controls[i].top);
        PhoneTransportGeometry.Layout two=PhoneTransportGeometry.arrange(120,48,54,8);
        assertEquals(5,two.rows);assertContract(two,48);
        assertEquals(two.controls[0].top,two.controls[1].top);
        for(int i=2;i<PhoneTransportGeometry.COUNT;i++)assertTrue(two.controls[i-1].bottom<=two.controls[i].top);
    }

    @Test public void everyIntermediatePixelWidthKeepsControlsContainedSeparatedAndPlayCentered(){
        // Covers odd pixels, fractional-density rounding, and each reflow boundary.
        for(int target:new int[]{36,48,63,72,96,132}){
            int rowHeight=target+Math.max(1,target/8),gap=Math.max(1,target/6);
            for(int width=target;width<=1920;width++){
                PhoneTransportGeometry.Layout p=PhoneTransportGeometry.arrange(width,target,rowHeight,gap);
                assertContract(p,target);
                assertEquals(PhoneTransportGeometry.height(width,target,rowHeight),p.height);
            }
        }
    }

    @Test public void previousAndNextAreSymmetricAroundPlayWhenTheyShareARow(){
        for(int width=144;width<900;width++){
            PhoneTransportGeometry.Layout p=PhoneTransportGeometry.arrange(width,48,54,8);
            PhoneTransportGeometry.Bounds previous=p.controls[2],play=p.controls[3],next=p.controls[4];
            assertEquals(previous.top,play.top);assertEquals(play.top,next.top);
            assertEquals(play.left-previous.left,next.left-play.left);
        }
    }

    @Test public void extraVerticalRoomDoesNotChangeHorizontalAlignmentOrTargetSize(){
        for(int width:new int[]{160,240,344,412}){
            PhoneTransportGeometry.Layout compact=PhoneTransportGeometry.arrange(width,48,54,8);
            PhoneTransportGeometry.Layout roomy=PhoneTransportGeometry.arrange(width,48,80,8);
            assertContract(roomy,48);
            for(int i=0;i<PhoneTransportGeometry.COUNT;i++){
                assertEquals(compact.controls[i].left,roomy.controls[i].left);
                assertEquals(compact.controls[i].right,roomy.controls[i].right);
            }
        }
    }

    private static void assertContract(PhoneTransportGeometry.Layout p,int target){
        assertEquals(6,p.controls.length);
        assertEquals(PhoneTransportGeometry.COUNT,p.controls.length);
        assertEquals("Marker anchored to right",p.width,p.controls[PhoneTransportGeometry.MARKER].right);
        PhoneTransportGeometry.Bounds play=p.controls[PhoneTransportGeometry.PLAY];
        assertTrue("Play center differs by at most half a physical pixel",
            Math.abs(play.left+play.right-p.width)<=1);
        for(int i=0;i<p.controls.length;i++){
            PhoneTransportGeometry.Bounds b=p.controls[i];
            assertNotNull(b);assertEquals(target,b.right-b.left);assertEquals(target,b.bottom-b.top);
            assertTrue(b.left>=0);assertTrue(b.right<=p.width);assertTrue(b.top>=0);assertTrue(b.bottom<=p.height);
            for(int j=0;j<i;j++){
                PhoneTransportGeometry.Bounds a=p.controls[j];
                assertFalse("Complete touch targets must not overlap",
                    a.left<b.right&&a.right>b.left&&a.top<b.bottom&&a.bottom>b.top);
            }
        }
    }
}
