package com.blackice.bc1;

import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/** Coalesces only identical outstanding timer deadlines for the same decoder and sample. */
final class PlayArmDeadlines {
    private final IdentityHashMap<Object, HashSet<Long>> pending = new IdentityHashMap<>();

    private synchronized boolean claim(Object receipt, long deadline) {
        return pending.computeIfAbsent(receipt, ignored -> new HashSet<>()).add(deadline);
    }

    private synchronized void retire(Object receipt, long deadline) {
        HashSet<Long> deadlines = pending.get(receipt);
        if (deadlines == null) return;
        deadlines.remove(deadline);
        if (deadlines.isEmpty()) pending.remove(receipt);
    }

    void schedule(Object receipt, long callbackNs, long delayMs, BooleanSupplier active,
            LongSupplier clock, BiFunction<Runnable, Long, Boolean> post, Runnable check) {
        long deadline = callbackNs + delayMs * 1_000_000L;
        if (!active.getAsBoolean() || !claim(receipt, deadline)) return;
        new Runnable() {
            @Override public void run() {
                if (!active.getAsBoolean()) { retire(receipt, deadline); return; }
                long remaining = deadline - clock.getAsLong();
                if (remaining > 0) {
                    boolean accepted = false;
                    try {
                        accepted = post.apply(this, (remaining + 999_999L) / 1_000_000L);
                    } finally {
                        if (!accepted) retire(receipt, deadline);
                    }
                    return;
                }
                retire(receipt, deadline);
                if (active.getAsBoolean()) check.run();
            }
        }.run();
    }
}
