package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicInteger;

public final class PlayArmDispatchTest {
    @Test public void stalledUiDoesNotAccumulateRedundantPriorityChecks() {
        ArrayDeque<Runnable> queue = new ArrayDeque<>();
        AtomicInteger checks = new AtomicInteger(), ui = new AtomicInteger();
        queue.addLast(ui::incrementAndGet);
        PlayArmDispatch dispatch = new PlayArmDispatch(queue::offerFirst, checks::incrementAndGet);
        for (int i = 0; i < 64; i++) dispatch.request();
        assertEquals(2, queue.size());
        queue.removeFirst().run();
        queue.removeFirst().run();
        assertEquals(1, checks.get());
        assertEquals(1, ui.get());
        assertTrue(queue.isEmpty());
    }

    @Test public void coalescedCheckReadsLatestStateAndNextReleaseStillDispatches() {
        ArrayDeque<Runnable> queue = new ArrayDeque<>();
        AtomicInteger latest = new AtomicInteger(), observed = new AtomicInteger();
        PlayArmDispatch dispatch = new PlayArmDispatch(queue::offerFirst, () -> observed.set(latest.get()));
        latest.set(10);
        dispatch.request();
        latest.set(20);
        dispatch.request();
        assertEquals(1, queue.size());
        queue.removeFirst().run();
        assertEquals(20, observed.get());
        latest.set(30);
        dispatch.request();
        queue.removeFirst().run();
        assertEquals(30, observed.get());
        assertTrue(queue.isEmpty());
    }

    @Test public void wakeupDuringCheckIsNotLost() {
        ArrayDeque<Runnable> queue = new ArrayDeque<>();
        AtomicInteger checks = new AtomicInteger();
        PlayArmDispatch[] dispatch = new PlayArmDispatch[1];
        dispatch[0] = new PlayArmDispatch(queue::offerFirst, () -> {
            if (checks.incrementAndGet() == 1) dispatch[0].request();
        });
        dispatch[0].request();
        queue.removeFirst().run();
        assertEquals(1, queue.size());
        queue.removeFirst().run();
        assertEquals(2, checks.get());
        assertTrue(queue.isEmpty());
    }

    @Test public void rejectedPostDoesNotPreventNextWakeup() {
        ArrayDeque<Runnable> queue = new ArrayDeque<>();
        AtomicInteger posts = new AtomicInteger(), checks = new AtomicInteger();
        PlayArmDispatch dispatch = new PlayArmDispatch(
                r -> posts.incrementAndGet() > 1 && queue.offerFirst(r), checks::incrementAndGet);
        dispatch.request();
        assertTrue(queue.isEmpty());
        dispatch.request();
        queue.removeFirst().run();
        assertEquals(1, checks.get());
    }
}
