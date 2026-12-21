package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public final class PlayArmDeadlinesTest {
    private static final long MS = 1_000_000L;
    @Test public void overlappingPlansKeepOnlyOneOutstandingIdenticalDeadline() {
        PlayArmDeadlines timers = new PlayArmDeadlines();
        Object receipt = new Object();
        AtomicLong clock = new AtomicLong(85*MS);
        AtomicInteger checks = new AtomicInteger();
        ArrayList<Runnable> tasks = new ArrayList<>();
        ArrayList<Long> delays = new ArrayList<>();
        java.util.function.BiFunction<Runnable, Long, Boolean> post = (task, delay) -> {
            tasks.add(task); delays.add(delay); return true;
        };
        timers.schedule(receipt, 70*MS, 30, () -> true, clock::get, post, checks::incrementAndGet);
        timers.schedule(receipt, 85*MS, 15, () -> true, clock::get, post, checks::incrementAndGet);
        timers.schedule(receipt, 85*MS, 16, () -> true, clock::get, post, checks::incrementAndGet);
        assertEquals(2, tasks.size());
        assertEquals(java.util.Arrays.asList(15L, 16L), delays);
        clock.set(100*MS-1); tasks.remove(0).run();
        assertEquals(0, checks.get());
        assertEquals(Long.valueOf(1), delays.get(2));
        // Duplicate while the early wake is rearmed must also be coalesced.
        timers.schedule(receipt, 85*MS, 15, () -> true, clock::get, post, checks::incrementAndGet);
        assertEquals(2, tasks.size());
        clock.set(100*MS); tasks.remove(1).run();
        assertEquals(1, checks.get());
        clock.set(101*MS); tasks.remove(0).run();
        assertEquals(2, checks.get());
    }
    @Test public void failedPostsRetiredSamplesAndDistinctReceiptsDoNotSuppressValidChecks() {
        PlayArmDeadlines timers = new PlayArmDeadlines();
        Object a = new Object(), b = new Object();
        AtomicBoolean active = new AtomicBoolean(true);
        AtomicLong clock = new AtomicLong(90*MS);
        AtomicInteger checks = new AtomicInteger();
        ArrayList<Runnable> tasks = new ArrayList<>();
        java.util.function.BiFunction<Runnable, Long, Boolean> post = (task, delay) -> { tasks.add(task); return true; };
        timers.schedule(a, 90*MS, 10, active::get, clock::get, (task, delay) -> false, checks::incrementAndGet);
        timers.schedule(a, 90*MS, 10, active::get, clock::get, post, checks::incrementAndGet);
        timers.schedule(b, 90*MS, 10, () -> true, clock::get, post, checks::incrementAndGet);
        assertEquals(2, tasks.size());
        active.set(false); clock.set(100*MS);
        tasks.get(0).run(); tasks.get(1).run();
        assertEquals(1, checks.get());
        // A deadline is not permanently consumed, and an overdue check is immediate.
        timers.schedule(b, 90*MS, 10, () -> true, clock::get, post, checks::incrementAndGet);
        assertEquals(2, checks.get());
        assertEquals(2, tasks.size());
    }
}
