package com.blackice.bc1;

/** Limits priority wakeups to a single actual Play sample, not the whole timeline. */
final class PlayArmWindow {
    final long startMs, limitMs;
    final Runnable check;
    final PlayArmDeadlines deadlines = new PlayArmDeadlines();
    private final java.util.IdentityHashMap<Object, java.util.concurrent.atomic.AtomicBoolean> priorityPending =
            new java.util.IdentityHashMap<>();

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
        return () -> {
            if (currentReceipt.get() != receipt) return null;
            PlayArmWindow sample = active.get();
            // Replacement may occur between the receipt and sample reads. Do not
            // let an old decoder observe or dispatch against the new sample.
            return currentReceipt.get() == receipt ? sample : null;
        };
    }

    /** Keep timer planning off Media3's playback thread, which still has to queue the buffer. */
    boolean deferPlan(long ptsUs, java.util.function.Supplier<PlayArmWindow> active,
            java.util.function.Predicate<Runnable> post, Runnable plan) {
        if (!accepts(ptsUs) || active.get() != this) return false;
        // The attempt may finish while the planner waits on its own looper.
        // A rejected post is not executed inline; ordinary polling still runs.
        return post.test(() -> dispatchIfCurrent(active.get(), plan));
    }

    // A retry seed can race the live metadata listener. Keep one plan per
    // callback, per receipt and attempt, without preventing later callbacks.
    private final java.util.IdentityHashMap<Object, Long> latestPlan = new java.util.IdentityHashMap<>();

    synchronized boolean deferLatestPlan(Object receipt, long ptsUs, long callbackNs,
            java.util.function.Supplier<PlayArmWindow> active,
            java.util.function.Predicate<Runnable> post, Runnable plan) {
        Long previous = latestPlan.get(receipt);
        if (previous != null && callbackNs <= previous) return false;
        if (!deferPlan(ptsUs, active, post, plan)) return false;
        latestPlan.put(receipt, callbackNs);
        return true;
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

    /** Existing sample-only callers use the sample itself as the scope. */
    void requestPriority(java.util.function.Supplier<PlayArmWindow> active,
            java.util.function.Predicate<Runnable> post) {
        requestPriority(this, active, post);
    }

    /** A retired decoder must not suppress or clear a replacement decoder's wakeup. */
    void requestPriority(Object receipt, java.util.function.Supplier<PlayArmWindow> active,
            java.util.function.Predicate<Runnable> post) {
        final java.util.concurrent.atomic.AtomicBoolean pending;
        synchronized (priorityPending) {
            if (active.get() != this) return;
            pending = priorityPending.computeIfAbsent(receipt,
                    ignored -> new java.util.concurrent.atomic.AtomicBoolean());
        }
        PlayArmDispatch.request(pending, post, () -> dispatchIfCurrent(active.get(), check));
    }

    void dispatchIfCurrent(PlayArmWindow active, Runnable dispatch) {
        // A delayed timer from a previous attempt cannot arm the next attempt.
        if (active == this) dispatch.run();
    }
}
