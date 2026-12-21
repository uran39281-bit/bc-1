package com.blackice.bc1;

import java.util.function.Consumer;
import java.util.function.Predicate;

/** Enclose a completed native copy with the first available application-thread clock read. */
final class PlayCopyCompletion {
    static void finish(boolean onApplicationThread, Predicate<Runnable> post,
            Runnable readClock, Consumer<Throwable> failure, Runnable signal) {
        finish(onApplicationThread, post, readClock, () -> {}, failure, signal);
    }

    static void finish(boolean onApplicationThread, Predicate<Runnable> post,
            Runnable readClock, Runnable validateReceipt, Consumer<Throwable> failure, Runnable signal) {
        Runnable sample = () -> {
            try {
                readClock.run();
                // Receipt history can contend with the release planner. Read the
                // player clock first, then validate the original copy timestamps.
                validateReceipt.run();
            } catch (RuntimeException | Error e) {
                failure.accept(e);
            } finally {
                signal.run();
            }
        };
        if (onApplicationThread) { sample.run(); return; }
        boolean accepted;
        try {
            accepted = post.test(sample);
        } catch (RuntimeException | Error e) {
            try { failure.accept(e); } finally { signal.run(); }
            return;
        }
        if (!accepted) {
            try { failure.accept(new IllegalStateException("Copy completion clock dispatch rejected")); }
            finally { signal.run(); }
        }
    }
}
