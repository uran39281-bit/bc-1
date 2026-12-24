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

    @Test public void releasedDuringConfigureRestartsAfterCleanupBeforePcm() throws Exception {
        AtomicInteger calls = new AtomicInteger(), starts = new AtomicInteger(), pcm = new AtomicInteger();
        AtomicBoolean released = new AtomicBoolean();
        IllegalStateException reclaimed = new IllegalStateException("configure() is valid only at Initialized state; currently at Released state");
        String result = AacRecovery.run(() -> false, p -> {}, e -> {
            assertSame(reclaimed, e.getCause());
            assertTrue(released.get());
            assertEquals(0, pcm.get());
        }, p -> {
            int n = calls.incrementAndGet();
            try {
                AacRecovery.startCodec(() -> { if (n == 1) throw reclaimed; }, starts::incrementAndGet);
                pcm.incrementAndGet();
                return "complete";
            } finally { released.set(true); }
        });
        assertEquals("complete", result);
        assertEquals(2, calls.get());
        assertEquals(1, starts.get());
        assertEquals(1, pcm.get());
    }

    @Test public void persistentStartFailureRetainsBothCausesAndStopsAfterTwoAttempts() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        IllegalStateException first = new IllegalStateException("first start"), second = new IllegalStateException("second start");
        try {
            AacRecovery.run(() -> false, p -> {}, e -> {}, p -> {
                int n = calls.incrementAndGet();
                AacRecovery.startCodec(() -> {}, () -> { throw n == 1 ? first : second; });
                return null;
            });
            fail();
        } catch (IllegalStateException failure) {
            assertEquals(2, calls.get());
            assertSame(second, failure.getCause());
            assertEquals(1, failure.getSuppressed().length);
            assertSame(first, failure.getSuppressed()[0].getCause());
        }
    }

    @Test public void startupAndStallShareOneRetryBudget() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        IllegalStateException reclaimed = new IllegalStateException("released");
        try {
            AacRecovery.run(() -> false, p -> {}, e -> {}, p -> {
                if (calls.incrementAndGet() == 1) AacRecovery.startCodec(() -> { throw reclaimed; }, () -> {});
                throw new AacRecovery.Stall(1024, 0, false);
            });
            fail();
        } catch (AacRecovery.Stall failure) {
            assertEquals(2, calls.get());
            assertEquals(1, failure.getSuppressed().length);
            assertSame(reclaimed, failure.getSuppressed()[0].getCause());
        }
    }

    @Test public void cancelledByRetryObserverDoesNotCreateAnotherCodec() throws Exception {
        AtomicBoolean cancelled = new AtomicBoolean();
        AtomicInteger calls = new AtomicInteger();
        try {
            AacRecovery.run(cancelled::get, p -> {}, e -> cancelled.set(true), p -> {
                calls.incrementAndGet();
                throw new AacRecovery.Stall(1024, 0, false);
            });
            fail();
        } catch (CancellationException expected) {
            assertEquals(1, calls.get());
        }
    }

    @Test public void invalidFormatAndPostStartStateErrorAreNotRetried() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        IllegalArgumentException format = new IllegalArgumentException("invalid format");
        IllegalStateException output = new IllegalStateException("post-start output failure");
        try {
            AacRecovery.run(() -> false, p -> {}, e -> fail(), p -> {
                calls.incrementAndGet();
                AacRecovery.startCodec(() -> { throw format; }, () -> fail());
                return null;
            });
            fail();
        } catch (IllegalArgumentException failure) { assertSame(format, failure); }
        try {
            AacRecovery.run(() -> false, p -> {}, e -> fail(), p -> {
                calls.incrementAndGet();
                AacRecovery.startCodec(() -> {}, () -> {});
                throw output;
            });
            fail();
        } catch (IllegalStateException failure) { assertSame(output, failure); }
        assertEquals(2, calls.get());
    }
    @Test public void codecStartupCancellationIsNeverRetried() throws Exception {
        CancellationException cancelled = new CancellationException("cancelled");
        AtomicInteger calls = new AtomicInteger();
        try {
            AacRecovery.run(() -> false, p -> {}, e -> fail(), p -> {
                calls.incrementAndGet();
                AacRecovery.startCodec(() -> {}, () -> { throw cancelled; });
                return null;
            });
            fail();
        } catch (CancellationException failure) { assertSame(cancelled, failure); }
        assertEquals(1, calls.get());
    }

    @Test public void releaseFailureCannotMaskPrimaryFailureOrRetryUnsafeCodec() throws Exception {
        for (boolean startup : new boolean[]{false, true}) {
            AtomicInteger attempts = new AtomicInteger(), releases = new AtomicInteger();
            IllegalStateException primary = startup
                    ? new AacRecovery.StartupFailure("start", new IllegalStateException("reclaimed"))
                    : new AacRecovery.Stall(1024, 0, false);
            IllegalStateException cleanup = new IllegalStateException("release failed");
            try {
                AacRecovery.run(() -> false, p -> {}, e -> fail(), p -> {
                    attempts.incrementAndGet();
                    try (AutoCloseable owned = AacRecovery.ownCodec(() -> {},
                            () -> { releases.incrementAndGet(); throw cleanup; })) {
                        throw primary;
                    }
                });
                fail();
            } catch (IllegalStateException failure) {
                assertSame(primary, failure);
                assertArrayEquals(new Throwable[]{cleanup}, failure.getSuppressed());
                assertEquals(1, attempts.get());
                assertEquals(1, releases.get());
            }
        }
    }

    @Test public void codecOwnerReleasesAfterStopFailureAndPropagatesReleaseFailure() throws Exception {
        AtomicInteger releases = new AtomicInteger();
        try (AutoCloseable owned = AacRecovery.ownCodec(
                () -> { throw new IllegalStateException("not started"); }, releases::incrementAndGet)) {
            assertEquals(0, releases.get());
        }
        assertEquals(1, releases.get());
        IllegalStateException cleanup = new IllegalStateException("release failed");
        try (AutoCloseable owned = AacRecovery.ownCodec(() -> {}, () -> { throw cleanup; })) {
            assertEquals(1, releases.get());
        } catch (IllegalStateException failure) {
            assertSame(cleanup, failure);
            return;
        }
        fail("release failure must be visible even after successful encoding");
    }

    @Test public void cancellationWithCleanupFailureNeverRetries() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        AtomicBoolean cancelled = new AtomicBoolean();
        try {
            AacRecovery.run(cancelled::get, p -> {}, e -> fail(), p -> {
                calls.incrementAndGet();
                cancelled.set(true);
                try (AutoCloseable owned = AacRecovery.ownCodec(() -> {},
                        () -> { throw new IllegalStateException("release failed"); })) {
                    throw new AacRecovery.Stall(0, 0, false);
                }
            });
            fail();
        } catch (CancellationException expected) {
            assertEquals(1, calls.get());
        }
    }
    @Test public void suppressedCleanupFailureDoesNotRetryAStalledCodec() throws Exception {
        AtomicInteger calls=new AtomicInteger();
        IllegalStateException cleanup=new IllegalStateException("release failed");
        try {
            AacRecovery.run(()->false,p->{},e->{},p->{
                calls.incrementAndGet();
                try(AutoCloseable owned=()->{throw cleanup;}) {
                    throw new AacRecovery.Stall(1024,0,false);
                }
            });
            fail();
        } catch(AacRecovery.Stall failure) {
            assertEquals(1,calls.get());
            assertSame(cleanup,failure.getSuppressed()[0]);
        }
    }
}
