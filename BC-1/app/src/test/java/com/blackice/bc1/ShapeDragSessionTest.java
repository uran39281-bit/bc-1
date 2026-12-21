package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public class ShapeDragSessionTest {
    @Test public void delayedLongClickStillAllowsVerticalDesktopDrag() {
        assertTrue(ShapeDragSession.shouldStartOnMove(true,false,700,500,2,30,8));
    }
    @Test public void delayedLongClickStillAllowsPhoneDrag() {
        assertTrue(ShapeDragSession.shouldStartOnMove(false,false,700,500,2,30,8));
        assertTrue(ShapeDragSession.shouldStartOnMove(false,false,700,500,30,2,8));
    }
    @Test public void earlyScrollAndTapRemainDistinctFromDrag() {
        assertFalse(ShapeDragSession.shouldStartOnMove(true,false,100,500,2,30,8));
        assertFalse(ShapeDragSession.shouldStartOnMove(false,false,100,500,30,2,8));
        assertFalse(ShapeDragSession.shouldStartOnMove(true,false,700,500,2,2,8));
        assertTrue(ShapeDragSession.shouldStartOnMove(true,false,100,500,30,2,8));
        assertTrue(ShapeDragSession.shouldStartOnMove(true,true,100,500,2,30,8));
    }
    @Test public void longPressAndMoveLaunchOnlyOnce() {
        ShapeDragSession s = new ShapeDragSession(); int[] calls = {0};
        s.down(); assertTrue(s.start(() -> {calls[0]++; return true;}));
        assertTrue(s.start(() -> {calls[0]++; return true;}));
        assertTrue(s.started()); assertEquals(1, calls[0]);
    }
    @Test public void rejectedNativeStartDoesNotConsumeRetry() {
        ShapeDragSession s = new ShapeDragSession(); s.down();
        assertFalse(s.start(() -> false)); assertFalse(s.started());
        assertTrue(s.start(() -> true)); assertTrue(s.started());
    }
    @Test public void nextGestureCanStartAfterCancel() {
        ShapeDragSession s = new ShapeDragSession(); s.down();
        assertTrue(s.start(() -> true)); s.end(); assertFalse(s.active());
        s.down(); assertFalse(s.started()); assertTrue(s.start(() -> true));
    }
    @Test public void reentrantStartIsNotDispatchedTwice() {
        ShapeDragSession s = new ShapeDragSession(); s.down();
        assertTrue(s.start(() -> {assertFalse(s.start(() -> {fail("Nested launch"); return true;})); return true;}));
    }
    @Test public void nativeCancellationDuringStartDoesNotReviveGesture() {
        ShapeDragSession s = new ShapeDragSession(); s.down();
        assertTrue(s.start(() -> {s.end(); return true;})); assertFalse(s.active());
        s.down(); assertFalse(s.started()); assertTrue(s.start(() -> true));
    }
}
