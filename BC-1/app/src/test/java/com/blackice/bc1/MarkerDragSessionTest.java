package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public class MarkerDragSessionTest {
    @Test public void rejectedStartCanRetryWithoutTurningSwipeIntoClick() {
        MarkerDragSession s = new MarkerDragSession(); int[] calls = {0};
        s.down();
        assertTrue(s.move(true, () -> { calls[0]++; return false; }));
        assertTrue(s.move(true, () -> { calls[0]++; return true; }));
        assertTrue(s.move(true, () -> { calls[0]++; return true; }));
        assertEquals(2, calls[0]);
        assertTrue(s.end());
    }
    @Test public void ordinaryTapAndCancelledSwipeStaySeparate() {
        MarkerDragSession s = new MarkerDragSession();
        s.down(); assertFalse(s.move(false, () -> { fail("Tap launched drag"); return false; }));
        assertFalse(s.end());
        s.down(); assertTrue(s.move(true, () -> false)); assertTrue(s.end());
        assertFalse(s.move(true, () -> { fail("Retired swipe launched drag"); return false; }));
        s.down(); assertFalse(s.end());
    }
    @Test public void nativeCancelDuringLaunchCannotReviveGesture() {
        MarkerDragSession s = new MarkerDragSession(); s.down();
        assertTrue(s.move(true, () -> { assertTrue(s.end()); return true; }));
        assertFalse(s.move(true, () -> { fail("Cancelled gesture relaunched"); return false; }));
        s.down(); assertTrue(s.move(true, () -> true)); assertTrue(s.end());
    }
    @Test public void nestedMoveDoesNotLaunchTwice() {
        MarkerDragSession s = new MarkerDragSession(); s.down();
        assertTrue(s.move(true, () -> {
            assertTrue(s.move(true, () -> { fail("Nested launch"); return false; }));
            return true;
        }));
        assertTrue(s.end());
    }
}
