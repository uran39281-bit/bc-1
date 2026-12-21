package com.blackice.bc1;

import java.util.function.Function;
import java.util.function.Supplier;

/** Copy receipt history under its monitor, then calculate scheduling hints off-lock. */
final class PlayReceiptPlanning {
    private PlayReceiptPlanning() {}

    static <T, R> R compute(Object monitor, Supplier<T> snapshot, Function<T, R> plan) {
        final T state;
        synchronized (monitor) {
            state = snapshot.get();
        }
        return plan.apply(state);
    }
}
