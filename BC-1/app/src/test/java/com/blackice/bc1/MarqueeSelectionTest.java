package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public class MarqueeSelectionTest {
    @Test public void mouseRequiresPrimaryAndTouchWaitsForTheConfiguredHold() {
        assertFalse(MarqueeSelection.canStart(false, true, 499, 500));
        assertTrue(MarqueeSelection.canStart(false, false, 500, 500));
        assertTrue(MarqueeSelection.canStart(true, true, 0, 500));
        assertFalse(MarqueeSelection.canStart(true, false, 600, 500));
    }

    @Test public void backwardDragIncludesPartialBarsAndClearsContractedHits() {
        MarqueeSelection s = new MarqueeSelection(200, 190, 2, 2);
        s.bar(false, 0, 120, 230, 170, 34);
        s.bar(false, 1, 100, 130, 110, 34);
        s.bar(true, 0, 140, 160, 40, 34);
        s.bar(true, 1, 201, 300, 40, 34);
        s.update(80, 60);
        assertTrue(s.includesClip(0)); assertTrue(s.includesClip(1));
        assertTrue(s.includesOverlay(0)); assertFalse(s.includesOverlay(1));
        s.update(135, 90);
        assertTrue(s.includesClip(0)); assertFalse(s.includesClip(1));
        assertFalse(s.includesOverlay(0));
    }

    @Test public void adjacentTitlesAndGapOnlySweepsDoNotSelectNeighbors() {
        MarqueeSelection s = new MarqueeSelection(40, 60, 0, 4);
        s.bar(true, 0, 50, 100, 42, 34);
        s.bar(true, 1, 100, 140, 42, 34);
        s.bar(true, 2, 50, 100, 84, 34);
        s.update(100, 60);
        assertTrue(s.includesOverlay(0)); assertFalse(s.includesOverlay(1));
        s.update(101, 83);
        assertTrue(s.includesOverlay(1)); assertFalse(s.includesOverlay(2));
        s.update(100, 85);
        assertTrue(s.includesOverlay(2)); assertFalse(s.includesOverlay(3));
        s.update(20, 120);
        assertFalse(s.includesOverlay(0)); assertFalse(s.includesOverlay(2));
    }

    @Test public void stationaryPointerCoversNewContentWhileAnchorStaysFixed() {
        MarqueeSelection s = new MarqueeSelection(100, 60, 1, 1);
        s.bar(false, 0, 205, 270, 160, 35);
        s.bar(true, 0, 120, 160, 60, 34);
        s.update(190, 140); assertFalse(s.includesClip(0));
        s.update(190 + 24, 140 + 24);
        assertTrue(s.includesClip(0)); assertTrue(s.includesOverlay(0));
        assertEquals(100f, s.left, 0f); assertEquals(60f, s.top, 0f);
    }

    @Test public void edgeStepsRespectHeadersShortLanesAndOffscreenPointers() {
        assertEquals(-8, MarqueeSelection.step(12, 56, 340, 36, 8));
        assertEquals(-4, MarqueeSelection.step(74, 56, 340, 36, 8));
        assertEquals(0, MarqueeSelection.step(100, 56, 340, 36, 8));
        assertEquals(8, MarqueeSelection.step(400, 56, 340, 36, 8));
        assertEquals(0, MarqueeSelection.step(20, 0, 40, 36, 8));
        assertTrue(MarqueeSelection.step(32, 0, 40, 36, 8) > 0);
        assertEquals(0, MarqueeSelection.step(1, 0, 0, 36, 8));
    }
}
