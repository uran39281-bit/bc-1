package com.blackice.bc1.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;
import static org.junit.Assert.*;

public final class TransformerCleanupBarrierTest {
    @Test public void completionStaysHiddenUntilTheCallbackQueueIsIdle() {
        List<Runnable> idle = new ArrayList<>();
        AtomicInteger completed = new AtomicInteger();
        TransformerCleanupBarrier.defer(idle::add, completed::incrementAndGet);
        assertEquals("A new export must not see the old session as complete", 0, completed.get());
        assertEquals(1, idle.size());
        idle.remove(0).run();
        assertEquals(1, completed.get());
    }

    @Test public void anIdleCallbackCannotPublishCompletionTwice() {
        List<Runnable> idle = new ArrayList<>();
        AtomicInteger completed = new AtomicInteger();
        TransformerCleanupBarrier.defer(idle::add, completed::incrementAndGet);
        Runnable callback = idle.remove(0);
        callback.run();
        callback.run();
        assertEquals(1, completed.get());
    }
}
