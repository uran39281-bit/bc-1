package com.blackice.bc1.engine.bc;

import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** Restarts a stalled AAC pass once, after the first attempt has released all resources. */
final class AacRecovery {
    private AacRecovery() {}

    static final class Stall extends IllegalStateException {
        Stall(long frames, int samples, boolean inputDone) {
            super("AAC encoder stalled for 10s, frames queued=" + frames
                    + ", samples written=" + samples + ", input EOS=" + inputDone);
        }
    }

    interface Attempt<T> {
        T encode(IntConsumer progress) throws Exception;
    }

    static <T> T run(BooleanSupplier cancelled, IntConsumer progress,
                     Consumer<Stall> onRetry, Attempt<T> attempt) throws Exception {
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
        } catch (Stall first) {
            if (cancelled.getAsBoolean()) throw new CancellationException();
            onRetry.accept(first);
            try {
                return attempt.encode(report);
            } catch (Exception failure) {
                if (failure != first) failure.addSuppressed(first);
                throw failure;
            }
        }
    }
}
