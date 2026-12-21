package com.blackice.bc1;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayReceiptPlanningTest {
    @Test public void snapshotsUnderMonitorButPlansOutsideIt() {
        Object monitor = new Object();
        assertEquals(17L, (long) PlayReceiptPlanning.compute(monitor, () -> {
            assertTrue(Thread.holdsLock(monitor));
            return 17L;
        }, state -> {
            assertFalse(Thread.holdsLock(monitor));
            return state;
        }));
    }

    @Test public void decoderCanPublishWhilePlannerIsBusy() throws Exception {
        Object monitor = new Object();
        List<Long> live = new ArrayList<>(Arrays.asList(100L));
        CountDownLatch planning = new CountDownLatch(1), recorded = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread decoder = new Thread(() -> {
            try {
                if (!planning.await(5, TimeUnit.SECONDS)) throw new AssertionError("planner never started");
                synchronized (monitor) { live.add(200L); }
            } catch (Throwable e) { failure.set(e); }
            finally { recorded.countDown(); }
        });
        decoder.start();
        try {
            List<Long> planned = PlayReceiptPlanning.compute(monitor,
                    () -> new ArrayList<>(live), state -> {
                        planning.countDown();
                        try {
                            assertTrue("decoder blocked by planning", recorded.await(2, TimeUnit.SECONDS));
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new AssertionError(e);
                        }
                        assertNull(failure.get());
                        return state;
                    });
            assertEquals(Arrays.asList(100L), planned);
            synchronized (monitor) { assertEquals(Arrays.asList(100L, 200L), live); }
        } finally {
            planning.countDown();
            decoder.join(5000);
            assertFalse(decoder.isAlive());
        }
    }

    @Test public void eachPlanUsesItsOwnSnapshot() {
        Object monitor = new Object();
        List<Integer> live = new ArrayList<>(Arrays.asList(1));
        List<Integer> first = PlayReceiptPlanning.compute(monitor, () -> new ArrayList<>(live), state -> state);
        synchronized (monitor) { live.add(2); }
        List<Integer> second = PlayReceiptPlanning.compute(monitor, () -> new ArrayList<>(live), state -> state);
        assertEquals(Arrays.asList(1), first);
        assertEquals(Arrays.asList(1, 2), second);
    }

    @Test public void planningExceptionIsNotSwallowed() {
        Object monitor = new Object();
        IllegalStateException failure = new IllegalStateException("planner failed");
        try {
            PlayReceiptPlanning.compute(monitor, () -> 1, state -> { throw failure; });
            fail("expected planning failure");
        } catch (IllegalStateException actual) {
            assertSame(failure, actual);
        }
        assertFalse(Thread.holdsLock(monitor));
    }
}
