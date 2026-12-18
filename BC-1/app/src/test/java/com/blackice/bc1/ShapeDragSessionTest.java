package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public class ShapeDragSessionTest {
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
