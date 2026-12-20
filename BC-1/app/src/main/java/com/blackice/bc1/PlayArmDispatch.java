package com.blackice.bc1;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

/** Coalesces release wakeups that have not yet reached the application thread. */
final class PlayArmDispatch {
    private final Predicate<Runnable> post;
    private final Runnable check;
    private final AtomicBoolean pending = new AtomicBoolean();

    PlayArmDispatch(Predicate<Runnable> post, Runnable check) {
        this.post = post;
        this.check = check;
    }

    void request() {
        request(pending, post, check);
    }

    static void request(AtomicBoolean pending, Predicate<Runnable> post, Runnable check) {
        if (!pending.compareAndSet(false, true)) return;
        boolean accepted = false;
        try {
            accepted = post.test(() -> {
                // A wakeup received during the check can schedule another one.
                // The check reads the current player/receipt, never a saved frame.
                pending.set(false);
                check.run();
            });
        } finally {
            if (!accepted) pending.set(false);
        }
    }
}
