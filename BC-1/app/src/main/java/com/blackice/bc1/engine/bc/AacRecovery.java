package com.blackice.bc1.engine.bc;

import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** Restarts a stalled or failed-to-start AAC pass once, after the first attempt has released all resources. */
final class AacRecovery {
    private AacRecovery() {}

    static final class Stall extends IllegalStateException {
        Stall(long frames, int samples, boolean inputDone) {
            super("AAC encoder stalled for 10s, frames queued=" + frames
                    + ", samples written=" + samples + ", input EOS=" + inputDone);
        }
    }

    /** A codec may be reclaimed between creation and configure/start. No PCM has been consumed. */
    static final class StartupFailure extends IllegalStateException {
        StartupFailure(String stage, IllegalStateException cause) {
            super("AAC encoder " + stage + " failed before PCM input", cause);
        }
    }

    static void startCodec(Runnable configure, Runnable start) {
        try { configure.run(); }
        catch (CancellationException cancelled) { throw cancelled; }
        catch (IllegalStateException failure) { throw new StartupFailure("configure", failure); }
        try { start.run(); }
        catch (CancellationException cancelled) { throw cancelled; }
        catch (IllegalStateException failure) { throw new StartupFailure("start", failure); }
    }

    /** Use with try-with-resources so cleanup cannot replace the primary encode failure. */
    static AutoCloseable ownCodec(Runnable stop, Runnable release) {
        return () -> {
            try { stop.run(); }
            catch (RuntimeException ignored) { }
            finally { release.run(); }
        };
    }

    interface Attempt<T> {
        T encode(IntConsumer progress) throws Exception;
    }

    static <T> T run(BooleanSupplier cancelled, IntConsumer progress,
                     Consumer<IllegalStateException> onRetry, Attempt<T> attempt) throws Exception {
        int[] highest = {-1};
        IntConsumer report = percent -> {
            if (percent > highest[0]) {
                highest[0] = percent;
                progress.accept(percent);
            }
        };
        if (cancelled.getAsBoolean()) throw new CancellationException();
        try {
            return attempt.encode(report);
        } catch (Stall | StartupFailure first) {
            if (cancelled.getAsBoolean()) throw new CancellationException();
            // A failed cleanup means the old resources may still be live.
            if (first.getSuppressed().length != 0) throw first;
            onRetry.accept(first);
            if (cancelled.getAsBoolean()) throw new CancellationException();
            try {
                return attempt.encode(report);
            } catch (Exception failure) {
                if (failure != first) failure.addSuppressed(first);
                throw failure;
            }
        }
    }
}
