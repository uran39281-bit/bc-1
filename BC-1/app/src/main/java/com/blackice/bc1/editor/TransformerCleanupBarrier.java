package com.blackice.bc1.editor;

import android.os.Handler;
import android.os.Looper;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Delivers a Transformer result only after the callback looper has drained.
 *
 * Media3 releases codecs around its listener callback. Exposing completion from
 * inside that callback lets a back-to-back export start while old Codec2 buffer
 * pools are still unwinding. Keeping the export session active until the main
 * queue is idle prevents the new graph from racing that cleanup.
 */
public final class TransformerCleanupBarrier {
    interface IdleQueue { void whenIdle(Runnable task); }

    private TransformerCleanupBarrier() {}

    static void defer(IdleQueue queue, Runnable completion) {
        Objects.requireNonNull(queue);
        Objects.requireNonNull(completion);
        AtomicBoolean delivered = new AtomicBoolean();
        queue.whenIdle(() -> {
            if (delivered.compareAndSet(false, true)) completion.run();
        });
    }

    public static void afterCallback(Runnable completion) {
        Objects.requireNonNull(completion);
        Handler main = new Handler(Looper.getMainLooper());
        Runnable register = () -> defer(task -> Looper.myQueue().addIdleHandler(() -> {
            task.run();
            return false;
        }), completion);
        if (Looper.myLooper() == Looper.getMainLooper()) register.run();
        else main.post(register);
    }
}
