package com.blackice.bc1;

import org.junit.Test;
import java.util.ArrayDeque;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

public class PlayCopyCompletionTest {
    @Test public void completionClockPrecedesOrdinaryUiBacklog() {
        ArrayDeque<Runnable> ui = new ArrayDeque<>();
        AtomicLong clock = new AtomicLong(860), after = new AtomicLong(-1), signaled = new AtomicLong(-1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        ui.add(() -> clock.set(905));
        PlayCopyCompletion.finish(false, r -> { ui.addFirst(r); return true; },
                () -> after.set(clock.get()), failure::set, () -> signaled.set(after.get()));
        assertEquals(-1, after.get());
        while (!ui.isEmpty()) ui.removeFirst().run();
        assertEquals(860, after.get());
        assertEquals(860, signaled.get());
        assertNull(failure.get());
    }

    @Test public void alreadyOnApplicationThreadReadsBeforeSignaling() {
        AtomicLong after = new AtomicLong(-1), signaled = new AtomicLong(-1);
        PlayCopyCompletion.finish(true, r -> { throw new AssertionError("unexpected dispatch"); },
                () -> after.set(860), e -> { throw new AssertionError(e); }, () -> signaled.set(after.get()));
        assertEquals(860, signaled.get());
    }

    @Test public void rejectedDispatchIsFailureAndUnblocksWaiter() {
        AtomicLong signaled = new AtomicLong(), reads = new AtomicLong();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        PlayCopyCompletion.finish(false, r -> false, reads::incrementAndGet,
                failure::set, signaled::incrementAndGet);
        assertEquals(0, reads.get());
        assertEquals(1, signaled.get());
        assertTrue(failure.get() instanceof IllegalStateException);
    }

    @Test public void clockExceptionCannotBecomeSuccessfulCapture() {
        AtomicLong signaled = new AtomicLong();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        IllegalStateException error = new IllegalStateException("player gone");
        PlayCopyCompletion.finish(true, r -> false, () -> { throw error; },
                failure::set, signaled::incrementAndGet);
        assertSame(error, failure.get());
        assertEquals(1, signaled.get());
    }

    @Test public void receiptContentionCannotDelayClockDispatch() {
        ArrayDeque<Runnable> ui = new ArrayDeque<>();
        AtomicLong clock = new AtomicLong(860), after = new AtomicLong(-1), validated = new AtomicLong();
        AtomicLong signaled = new AtomicLong();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        PlayCopyCompletion.finish(false, r -> { ui.addFirst(r); return true; },
                () -> after.set(clock.get()), () -> { clock.addAndGet(45); validated.incrementAndGet(); },
                failure::set, signaled::incrementAndGet);
        assertEquals(0, validated.get());
        assertEquals(0, signaled.get());
        ui.removeFirst().run();
        assertEquals(860, after.get());
        assertEquals(905, clock.get());
        assertEquals(1, validated.get());
        assertEquals(1, signaled.get());
        assertNull(failure.get());
    }

    @Test public void failedReceiptValidationIsNotSuccessfulClockRead() {
        AtomicLong reads = new AtomicLong(), signaled = new AtomicLong();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        AssertionError error = new AssertionError("receipt unavailable");
        PlayCopyCompletion.finish(true, r -> false, reads::incrementAndGet,
                () -> { throw error; }, failure::set, signaled::incrementAndGet);
        assertEquals(1, reads.get());
        assertSame(error, failure.get());
        assertEquals(1, signaled.get());
    }

    @Test public void thrownDispatchIsFailureAndUnblocksWaiter() {
        AtomicLong reads = new AtomicLong(), validations = new AtomicLong(), signaled = new AtomicLong();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        IllegalStateException error = new IllegalStateException("looper unavailable");
        PlayCopyCompletion.finish(false, r -> { throw error; }, reads::incrementAndGet,
                validations::incrementAndGet, failure::set, signaled::incrementAndGet);
        assertEquals(0, reads.get());
        assertEquals(0, validations.get());
        assertSame(error, failure.get());
        assertEquals(1, signaled.get());
    }
}
