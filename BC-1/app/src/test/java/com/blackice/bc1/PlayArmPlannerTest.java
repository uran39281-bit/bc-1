package com.blackice.bc1;

import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayArmPlannerTest {
    @Test public void callbackQueuesExactlyOnePlannerWithoutRunningItInline() {
        PlayArmWindow w = new PlayArmWindow(700, 880, () -> {});
        ArrayDeque<Runnable> work = new ArrayDeque<>();
        AtomicInteger plans = new AtomicInteger();
        assertTrue(w.deferPlan(733_333, () -> w, work::offerLast, plans::incrementAndGet));
        assertEquals(0, plans.get());
        assertEquals(1, work.size());
        work.removeFirst().run();
        assertEquals(1, plans.get());
    }

    @Test public void stalePlannerCannotStartTimersForAnotherAttempt() {
        PlayArmWindow w = new PlayArmWindow(700, 880, () -> {});
        AtomicReference<PlayArmWindow> active = new AtomicReference<>(w);
        ArrayDeque<Runnable> work = new ArrayDeque<>();
        AtomicInteger plans = new AtomicInteger();
        assertTrue(w.deferPlan(733_333, active::get, work::offerLast, plans::incrementAndGet));
        assertEquals(1, work.size());
        active.set(new PlayArmWindow(700, 880, () -> {}));
        work.removeFirst().run();
        assertEquals(0, plans.get());
        assertFalse(w.deferPlan(733_333, active::get, work::offerLast, plans::incrementAndGet));
        assertTrue(work.isEmpty());
    }

    @Test public void rejectedPlannerNeverRunsOnPlaybackThread() {
        PlayArmWindow w = new PlayArmWindow(700, 880, () -> {});
        AtomicInteger plans = new AtomicInteger();
        assertFalse(w.deferPlan(733_333, () -> w, r -> false, plans::incrementAndGet));
        assertEquals(0, plans.get());
    }

    @Test public void outsideOriginalPtsWindowNeverPosts() {
        PlayArmWindow w = new PlayArmWindow(700, 880, () -> {});
        ArrayDeque<Runnable> work = new ArrayDeque<>();
        AtomicInteger plans = new AtomicInteger();
        assertFalse(w.deferPlan(699_999, () -> w, work::offerLast, plans::incrementAndGet));
        assertFalse(w.deferPlan(880_001, () -> w, work::offerLast, plans::incrementAndGet));
        assertTrue(work.isEmpty());
        assertEquals(0, plans.get());
    }
}
