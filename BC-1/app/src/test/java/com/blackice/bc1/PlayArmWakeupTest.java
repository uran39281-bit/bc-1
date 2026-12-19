package com.blackice.bc1;

import java.util.ArrayDeque;
import org.junit.Test;
import static org.junit.Assert.*;

public class PlayArmWakeupTest {
    // Handler.postDelayed uses integer uptimeMillis, not a precise relative
    // nanosecond deadline. Model dispatch at that earliest permissible tick.
    private static final class Timer {
        long now, due;
        int posted, checks;
        final ArrayDeque<Runnable> tasks = new ArrayDeque<>();
        Timer(long now) { this.now = now; }
        void post(Runnable r, long delay) {
            assertTrue(tasks.isEmpty());
            assertTrue(delay >= 0);
            due = Math.max(now, (now / 1_000_000L + delay) * 1_000_000L);
            tasks.add(r);
            posted++;
        }
        void drain() {
            while (!tasks.isEmpty()) {
                assertTrue("Early wakeup must not spin", posted <= 3);
                now = Math.max(now, due);
                tasks.removeFirst().run();
            }
        }
    }

    @Test public void fractionalReleaseTickMustNotLoseCaptureOpportunity() {
        PlayFrameReceipt r = new PlayFrameReceipt();
        r.record(400_000, 100_250_000, 70_250_000);
        Timer t = new Timer(70_400_000);
        long[] result = {-99};
        PlayFrameReceipt.scheduleArmCheck(70_250_000, 30, () -> t.now, t::post, () -> {
            t.checks++;
            result[0] = r.captureReadyResult(400, 300, 880, t.now);
        });
        t.drain();
        assertEquals(400_000L, result[0]);
        assertEquals(1, t.checks);
        assertEquals(2, t.posted);
    }

    @Test public void fractionalSettleTickMustNotLosePriorReleaseOpportunity() {
        PlayFrameReceipt r = new PlayFrameReceipt();
        r.record(400_000, 100_000_000, 70_000_000);
        r.record(433_333, 133_250_000, 99_250_000);
        Timer t = new Timer(99_400_000);
        long[] result = {-99};
        PlayFrameReceipt.scheduleArmCheck(99_250_000, 6, () -> t.now, t::post, () -> {
            t.checks++;
            result[0] = r.captureReadyResult(410, 300, 880, t.now);
        });
        t.drain();
        assertEquals(433_333L, result[0]);
        assertEquals(1, t.checks);
        assertEquals(2, t.posted);
    }

    @Test public void exactTickDoesNotRearm() {
        Timer t = new Timer(70_000_000);
        PlayFrameReceipt.scheduleArmCheck(70_000_000, 30, () -> t.now, t::post, () -> t.checks++);
        t.drain();
        assertEquals(100_000_000L, t.now);
        assertEquals(1, t.posted);
        assertEquals(1, t.checks);
    }

    @Test public void lateWakeStillRejectedByOriginalAgeGate() {
        PlayFrameReceipt r = new PlayFrameReceipt();
        r.record(400_000, 100_250_000, 70_250_000);
        Timer t = new Timer(70_400_000);
        long[] result = {-99};
        PlayFrameReceipt.scheduleArmCheck(70_250_000, 30, () -> t.now, t::post, () -> {
            t.checks++;
            result[0] = r.captureReadyResult(400, 300, 880, t.now);
        });
        t.now = 113_000_000;
        t.drain();
        assertEquals(PlayFrameReceipt.RELEASE_TOO_OLD, result[0]);
        assertEquals(1, t.posted);
        assertEquals(1, t.checks);
    }

    @Test public void overduePlannerDoesNotQueueBehindMorePlanningWork() {
        PlayFrameReceipt r = new PlayFrameReceipt();
        r.record(400_000, 100_000_000, 70_000_000);
        Timer t = new Timer(109_000_000);
        long[] result = {-99};
        PlayFrameReceipt.scheduleArmCheck(70_000_000, 30, () -> t.now, t::post, () -> {
            t.checks++;
            result[0] = r.captureReadyResult(409, 300, 880, t.now);
        });
        // Model another planner occupying the handler for four milliseconds.
        t.now += 4_000_000;
        t.drain();
        assertEquals(400_000L, result[0]);
        assertEquals(0, t.posted);
        assertEquals(1, t.checks);
    }

    @Test public void deadlineAlreadyReachedDispatchesWithoutSecondQueueHop() {
        Timer t = new Timer(100_000_000);
        PlayFrameReceipt.scheduleArmCheck(70_000_000, 30, () -> t.now, t::post, () -> t.checks++);
        assertEquals(1, t.checks);
        assertEquals(0, t.posted);
    }

    @Test public void overduePlannerStillCannotAcceptAnExpiredReceipt() {
        PlayFrameReceipt r = new PlayFrameReceipt();
        r.record(400_000, 100_000_000, 70_000_000);
        Timer t = new Timer(113_000_000);
        long[] result = {-99};
        PlayFrameReceipt.scheduleArmCheck(70_000_000, 30, () -> t.now, t::post, () -> {
            t.checks++;
            result[0] = r.captureReadyResult(413, 300, 880, t.now);
        });
        assertEquals(PlayFrameReceipt.RELEASE_TOO_OLD, result[0]);
        assertEquals(0, t.posted);
        assertEquals(1, t.checks);
    }
}
