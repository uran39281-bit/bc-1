package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.ArrayDeque;
import java.util.function.BiConsumer;

public final class PlayArmTimerTest {
    private static final class Fixture {
        final ArrayDeque<Runnable> queue = new ArrayDeque<>();
        final PlayArmWindow first = new PlayArmWindow(300, 880, () -> {});
        final PlayArmWindow retry = new PlayArmWindow(300, 880, () -> {});
        PlayArmWindow active = first;
        int wakes;
        long delay;
        BiConsumer<Runnable, Long> post(PlayArmWindow sample) {
            BiConsumer<Runnable, Long> raw = (r, d) -> { delay = d; queue.add(r); };
            return sample.timerPost(() -> active, raw);
        }
    }

    @Test public void retiredCannotPost() {
        Fixture f = new Fixture();
        f.active = f.retry;
        f.post(f.first).accept(() -> f.wakes++, 6L);
        assertTrue(f.queue.isEmpty());
    }

    @Test public void retiredEarlyWakeCannotRearm() {
        Fixture f = new Fixture();
        BiConsumer<Runnable, Long> post = f.post(f.first);
        post.accept(() -> { f.wakes++; post.accept(() -> f.wakes++, 1L); }, 6L);
        f.active = f.retry;
        f.queue.remove().run();
        assertEquals(0, f.wakes);
        assertTrue(f.queue.isEmpty());
    }

    @Test public void endedAttemptCannotRun() {
        Fixture f = new Fixture();
        f.post(f.first).accept(() -> f.wakes++, 6L);
        f.active = null;
        f.queue.remove().run();
        assertEquals(0, f.wakes);
    }

    @Test public void currentEarlyWakeCanRearm() {
        Fixture f = new Fixture();
        BiConsumer<Runnable, Long> post = f.post(f.first);
        post.accept(() -> post.accept(() -> f.wakes++, 1L), 6L);
        assertEquals(6L, f.delay);
        f.queue.remove().run();
        assertEquals(1L, f.delay);
        assertEquals(1, f.queue.size());
        f.queue.remove().run();
        assertEquals(1, f.wakes);
    }

    @Test public void retryTimerRemainsIndependent() {
        Fixture f = new Fixture();
        f.post(f.first).accept(() -> f.wakes += 100, 6L);
        f.active = f.retry;
        f.post(f.retry).accept(() -> f.wakes++, 4L);
        while (!f.queue.isEmpty()) f.queue.remove().run();
        assertEquals(1, f.wakes);
        assertEquals(4L, f.delay);
    }
}
