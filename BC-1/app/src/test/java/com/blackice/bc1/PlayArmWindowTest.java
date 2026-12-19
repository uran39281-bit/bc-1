package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public class PlayArmWindowTest {
    @Test public void preWindowFramesDoNotFillPriorityQueue() {
        PlayArmWindow window = new PlayArmWindow(700, 880, () -> {});
        int wakes = 0;
        for (long pts = 0; pts < 700_000; pts += 33_333)
            if (window.accepts(pts)) wakes++;
        assertEquals(0, wakes);
    }

    @Test public void onlyOriginalInclusivePtsBoundsCanArm() {
        PlayArmWindow window = new PlayArmWindow(700, 880, () -> {});
        assertFalse(window.accepts(699_999));
        assertTrue(window.accepts(700_000));
        assertTrue(window.accepts(866_666));
        assertTrue(window.accepts(880_000));
        assertFalse(window.accepts(880_001));
    }

    @Test public void staleAndEndedAttemptCannotDispatch() {
        PlayArmWindow first = new PlayArmWindow(700, 880, () -> {});
        PlayArmWindow retry = new PlayArmWindow(700, 880, () -> {});
        int[] wakes = {0};
        first.dispatchIfCurrent(retry, () -> wakes[0]++);
        first.dispatchIfCurrent(null, () -> wakes[0]++);
        assertEquals(0, wakes[0]);
        retry.dispatchIfCurrent(retry, () -> wakes[0]++);
        assertEquals(1, wakes[0]);
    }

    @Test public void eligibleFramesStillArmWithoutChangingCaptureTolerance() {
        PlayArmWindow window = new PlayArmWindow(700, 880, () -> {});
        int[] wakes = {0};
        for (long pts : new long[]{733_333, 766_666, 800_000, 833_333, 866_666})
            if (window.accepts(pts)) window.dispatchIfCurrent(window, () -> wakes[0]++);
        assertEquals(5, wakes[0]);
    }
}
