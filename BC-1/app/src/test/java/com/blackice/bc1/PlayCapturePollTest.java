package com.blackice.bc1;

import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayCapturePollTest {
    @Test public void priorityDecisionCanFinishBeforeOrdinaryPollRuns() throws Exception {
        ArrayDeque<Runnable> ui = new ArrayDeque<>();
        AtomicBoolean active = new AtomicBoolean(true), decided = new AtomicBoolean();
        AtomicInteger checks = new AtomicInteger();
        long[] clock = {0};
        Runnable poll = PlayCaptureDecision.coalescedPoll(ui::offerLast, active::get,
                checks::incrementAndGet);
        assertTrue(PlayCaptureDecision.await(90, () -> clock[0], decided::get, poll, ms -> {
            // The priority check runs while the ordinary check is still queued.
            assertEquals(1, ui.size());
            clock[0]++;
            decided.set(true);
            return true;
        }));
        assertEquals(1L, clock[0]);
        assertEquals(0, checks.get());
        active.set(false);
        ui.removeFirst().run();
        assertEquals(0, checks.get());
    }

    @Test public void stalledUiDoesNotAccumulateOrdinaryPolls() {
        ArrayDeque<Runnable> ui = new ArrayDeque<>();
        AtomicInteger checks = new AtomicInteger();
        Runnable poll = PlayCaptureDecision.coalescedPoll(ui::offerLast, () -> true,
                checks::incrementAndGet);
        for (int i = 0; i < 64; i++) poll.run();
        assertEquals(1, ui.size());
        ui.removeFirst().run();
        assertEquals(1, checks.get());
        poll.run();
        ui.removeFirst().run();
        assertEquals(2, checks.get());
    }

    @Test public void retiredAttemptCannotPollNewAttempt() {
        ArrayDeque<Runnable> ui = new ArrayDeque<>();
        AtomicBoolean active = new AtomicBoolean(true);
        AtomicInteger checks = new AtomicInteger();
        Runnable old = PlayCaptureDecision.coalescedPoll(ui::offerLast, active::get,
                checks::incrementAndGet);
        old.run();
        active.set(false);
        old.run();
        assertEquals(1, ui.size());
        ui.removeFirst().run();
        assertEquals(0, checks.get());
        old.run();
        assertTrue(ui.isEmpty());
        Runnable next = PlayCaptureDecision.coalescedPoll(ui::offerLast, () -> true,
                checks::incrementAndGet);
        next.run();
        ui.removeFirst().run();
        assertEquals(1, checks.get());
    }

    @Test public void fallbackStillPollsWithoutAnyPriorityWakeup() throws Exception {
        ArrayDeque<Runnable> ui = new ArrayDeque<>();
        AtomicBoolean decided = new AtomicBoolean();
        AtomicInteger checks = new AtomicInteger();
        long[] clock = {0};
        Runnable poll = PlayCaptureDecision.coalescedPoll(ui::offerLast, () -> !decided.get(),
                () -> { if (checks.incrementAndGet() == 3) decided.set(true); });
        assertTrue(PlayCaptureDecision.await(90, () -> clock[0], decided::get, poll, ms -> {
            clock[0] += ms;
            ui.removeFirst().run();
            return decided.get();
        }));
        assertEquals(3, checks.get());
        assertEquals(12L, clock[0]);
        assertTrue(ui.isEmpty());
    }

    @Test public void rejectedPostDoesNotDisableFallback() {
        ArrayDeque<Runnable> ui = new ArrayDeque<>();
        AtomicInteger posts = new AtomicInteger(), checks = new AtomicInteger();
        Runnable poll = PlayCaptureDecision.coalescedPoll(
                r -> posts.incrementAndGet() > 1 && ui.offerLast(r), () -> true,
                checks::incrementAndGet);
        poll.run();
        assertTrue(ui.isEmpty());
        poll.run();
        ui.removeFirst().run();
        assertEquals(1, checks.get());
    }
}
