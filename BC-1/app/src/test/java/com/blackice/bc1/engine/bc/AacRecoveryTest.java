package com.blackice.bc1.engine.bc;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;

public class AacRecoveryTest {
    @Test public void normalCompletionRunsOnce() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        String result = AacRecovery.run(() -> false, p -> {}, e -> fail(), progress -> {
            calls.incrementAndGet();
            return "complete";
        });
        assertEquals("complete", result);
        assertEquals(1, calls.get());
    }

    @Test public void restartAfterCleanupDoesNotRegressProgress() throws Exception {
        List<Integer> updates = new ArrayList<>();
        AtomicBoolean released = new AtomicBoolean();
        AtomicInteger calls = new AtomicInteger();
        String result = AacRecovery.run(() -> false, updates::add, e -> assertTrue(released.get()), p -> {
            p.accept(10);
            if (calls.incrementAndGet() == 1) {
                try {
                    p.accept(60);
                    throw new AacRecovery.Stall(10240, 7, false);
                } finally {
                    released.set(true);
                }
            }
            assertTrue(released.get());
            p.accept(100);
            return "complete";
        });
        assertEquals("complete", result);
        assertEquals(2, calls.get());
        assertEquals(Arrays.asList(10, 60, 100), updates);
    }

    @Test public void persistentStallFailsWithBothDiagnostics() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        try {
            AacRecovery.run(() -> false, p -> {}, e -> {}, p -> {
                throw new AacRecovery.Stall(1024, calls.incrementAndGet(), true);
            });
            fail();
        } catch (AacRecovery.Stall failure) {
            assertEquals(2, calls.get());
            assertEquals(1, failure.getSuppressed().length);
            assertTrue(failure.getSuppressed()[0] instanceof AacRecovery.Stall);
        }
    }

    @Test public void cancellationAtStallPreventsRetry() throws Exception {
        AtomicBoolean cancelled = new AtomicBoolean();
        try {
            AacRecovery.run(cancelled::get, p -> {}, e -> fail(), p -> {
                cancelled.set(true);
                throw new AacRecovery.Stall(1024, 0, false);
            });
            fail();
        } catch (CancellationException expected) {
            assertTrue(cancelled.get());
        }
    }

    @Test public void unrelatedFailureIsNeverRetried() throws Exception {
        IOException error = new IOException("No space");
        try {
            AacRecovery.run(() -> false, p -> {}, e -> fail(), p -> { throw error; });
            fail();
        } catch (IOException expected) {
            assertSame(error, expected);
        }
    }
}
