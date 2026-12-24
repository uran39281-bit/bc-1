package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class WorkspaceGeometryTest {
    @Test public void defaultDimensionsRemainUnchangedWhenTheyFit() {
        WorkspaceGeometry.Columns c=WorkspaceGeometry.columns(1280,16,282,300,false,false,1,false);
        assertEquals(282,c.left);assertEquals(300,c.right);assertEquals(682,c.center);
    }

    @Test public void leftResizeRetainsTheInspectorAndPreviewMinimum() {
        WorkspaceGeometry.Columns c=WorkspaceGeometry.columns(910,72,900,216,false,false,1,false);
        assertEquals(216,c.right);assertEquals(160,c.center);assertEquals(462,c.left);
    }

    @Test public void rightResizeRetainsTheLibraryAndPreviewMinimum() {
        WorkspaceGeometry.Columns c=WorkspaceGeometry.columns(910,72,216,900,false,false,1,true);
        assertEquals(216,c.left);assertEquals(462,c.right);assertEquals(160,c.center);
    }

    @Test public void collapsingExpandsThePreviewWithoutChangingTheOtherPanel() {
        WorkspaceGeometry.Columns c=WorkspaceGeometry.columns(1280,32,400,300,true,false,1,false);
        assertEquals(0,c.left);assertEquals(300,c.right);assertEquals(948,c.center);
        c=WorkspaceGeometry.columns(1280,48,400,300,true,true,1,false);
        assertEquals(1232,c.center);assertEquals(0,c.left+c.right);
    }

    @Test public void largeFontsRaiseThePanelMinimums() {
        WorkspaceGeometry.Columns c=WorkspaceGeometry.columns(900,72,1,1,false,false,2,false);
        assertEquals(208,c.left);assertEquals(216,c.right);assertEquals(404,c.center);
    }

    @Test public void resizedAndIntermediateWindowsNeverOverlapOrLosePreviewSpace() {
        for(int width=40;width<=3840;width+=47)for(float font:new float[]{1,1.3f,2})
            for(boolean left:new boolean[]{false,true})for(boolean right:new boolean[]{false,true}){
                WorkspaceGeometry.Columns c=WorkspaceGeometry.columns(width,72,800,900,left,right,font,true);
                int available=Math.max(1,width-72);
                assertTrue(c.left>=0);assertTrue(c.right>=0);assertTrue(c.center>0);
                assertEquals(available,c.left+c.right+c.center);
                assertTrue(c.center>=Math.min(160,available));
                if(left)assertEquals(0,c.left);if(right)assertEquals(0,c.right);
            }
    }

    @Test public void timelineBoundsReservePreviewAndKeepAUsableScrollableTrack() {
        assertEquals(240,WorkspaceGeometry.timeline(240,872,180));
        assertEquals(692,WorkspaceGeometry.timeline(10000,872,180));
        assertEquals(88,WorkspaceGeometry.timeline(1,872,180));
        assertEquals(71,WorkspaceGeometry.timeline(240,251,180));
        assertEquals(1,WorkspaceGeometry.timeline(240,90,180));
    }

    @Test public void portraitTimelineAtCurrentDpKeepsExactMeasuredPixels() {
        // 420dpi: native six-row viewport is 805 px, which rounds to 307dp.
        // Converting that dp back gives 806px, stealing a pixel from preview.
        assertEquals(805,WorkspaceGeometry.portraitTimelinePixels(307,805,500,2.625f));
        assertEquals(883,WorkspaceGeometry.portraitTimelinePixels(294,883,497,3f));
        assertEquals(805,WorkspaceGeometry.portraitTimelinePixels(0,805,500,2.625f));
    }

    @Test public void customPortraitTimelineNeverConsumesPreviewThroughRounding() {
        for(float density:new float[]{1f,1.5f,2f,2.625f,2.75f,3f,3.5f}) {
            int minimum=Math.round(90*density);
            for(int preview=minimum;preview<minimum+20;preview++)
                for(int timeline=350;timeline<370;timeline++) {
                    int result=WorkspaceGeometry.portraitTimelinePixels(10000,timeline,preview,density);
                    assertEquals("Pixel budget must retain the full 90dp preview",timeline+preview-minimum,result);
                }
        }
    }

}
