package com.blackice.bc1;

/** Limits priority wakeups to a single actual Play sample, not the whole timeline. */
final class PlayArmWindow {
    final long startMs, limitMs;
    final Runnable check;
    private final java.util.concurrent.atomic.AtomicBoolean priorityPending =
            new java.util.concurrent.atomic.AtomicBoolean();

    PlayArmWindow(long startMs, long limitMs, Runnable check) {
        this.startMs = startMs;
        this.limitMs = limitMs;
        this.check = check;
    }

    boolean accepts(long ptsUs) {
        // The newly queued buffer itself must be in the original PTS window.
        // The live request still validates both released and queued identities.
        return ptsUs >= startMs * 1000L && ptsUs <= limitMs * 1000L;
    }

    /** A queued callback is valid only for the observed decoder receipt as well as its sample. */
    static java.util.function.Supplier<PlayArmWindow> receiptScope(
            java.util.function.Supplier<PlayArmWindow> active,
            java.util.function.Supplier<?> currentReceipt, Object receipt) {
        return () -> currentReceipt.get() == receipt ? active.get() : null;
    }

    /** Keep timer planning off Media3's playback thread, which still has to queue the buffer. */
    boolean deferPlan(long ptsUs, java.util.function.Supplier<PlayArmWindow> active,
            java.util.function.Predicate<Runnable> post, Runnable plan) {
        if (!accepts(ptsUs) || active.get() != this) return false;
        // The attempt may finish while the planner waits on its own looper.
        // A rejected post is not executed inline; ordinary polling still runs.
        return post.test(() -> dispatchIfCurrent(active.get(), plan));
    }

    /** Do not let retired timers re-arm or contend with the next sample's planner. */
    java.util.function.BiConsumer<Runnable, Long> timerPost(
            java.util.function.Supplier<PlayArmWindow> active,
            java.util.function.BiConsumer<Runnable, Long> post) {
        return (wake, delay) -> {
            if (active.get() != this) return;
            post.accept(() -> dispatchIfCurrent(active.get(), wake), delay);
        };
    }

    /** Scope both the pending flag and the queued callback to this attempt. */
    void requestPriority(java.util.function.Supplier<PlayArmWindow> active,
            java.util.function.Predicate<Runnable> post) {
        if (active.get() != this) return;
        PlayArmDispatch.request(priorityPending, post, () -> dispatchIfCurrent(active.get(), check));
    }

    void dispatchIfCurrent(PlayArmWindow active, Runnable dispatch) {
        // A delayed timer from a previous attempt cannot arm the next attempt.
        if (active == this) dispatch.run();
    }
}
