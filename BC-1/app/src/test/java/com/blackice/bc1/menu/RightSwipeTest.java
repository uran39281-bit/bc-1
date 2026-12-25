package com.blackice.bc1.menu;

import org.junit.Test;
import static org.junit.Assert.*;

public final class RightSwipeTest {
    private final RightSwipe swipe=new RightSwipe();
    @Test public void scrollCannotTurnIntoDelete(){
        swipe.start(0,0,8);
        assertFalse(swipe.move(9,11));
        assertFalse(swipe.move(100,11));
        assertFalse(swipe.finish(100,11,72));
    }
    @Test public void horizontalSwipeRequiresDistanceAndSingleCommit(){
        swipe.start(8,30,8);
        assertTrue(swipe.move(25,34));
        assertTrue(swipe.finish(85,35,72));
        assertFalse(swipe.finish(85,35,72));
        swipe.start(8,30,8);swipe.move(25,30);
        assertFalse(swipe.finish(65,30,72));
    }
    @Test public void tapCancelLeftAndDiagonalReleaseAreSafe(){
        swipe.start(0,0,8);assertFalse(swipe.finish(3,3,64));
        swipe.start(0,0,8);swipe.move(100,0);swipe.cancel();assertFalse(swipe.finish(105,0,64));
        swipe.start(0,0,8);assertFalse(swipe.move(-10,1));assertFalse(swipe.finish(100,0,64));
        swipe.start(0,0,8);assertTrue(swipe.move(12,0));assertFalse(swipe.finish(90,65,64));
    }
}
