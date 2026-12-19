package com.blackice.bc1;

import java.util.function.Consumer;
import java.util.function.Predicate;

/** Enclose a completed native copy with the first available application-thread clock read. */
final class PlayCopyCompletion {
    static void finish(boolean onApplicationThread, Predicate<Runnable> post,
            Runnable readClock, Consumer<Throwable> failure, Runnable signal) {
        Runnable sample = () -> {
            try {
                readClock.run();
            } catch (RuntimeException | Error e) {
                failure.accept(e);
            } finally {
                signal.run();
            }
        };
        if (onApplicationThread) sample.run();
        else if (!post.test(sample)) {
            failure.accept(new IllegalStateException("Copy completion clock dispatch rejected"));
            signal.run();
        }
    }
}
