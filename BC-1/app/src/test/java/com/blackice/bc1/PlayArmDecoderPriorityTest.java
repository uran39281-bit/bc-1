package com.blackice.bc1;

import java.util.ArrayDeque;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayArmDecoderPriorityTest {
    private static final class Fixture {
        final Object oldReceipt = new Object(), newReceipt = new Object();
        Object current = oldReceipt;
        final ArrayDeque<Runnable> queue = new ArrayDeque<>();
        int checks;
        final PlayArmWindow sample = new PlayArmWindow(300, 880, () -> checks++);
        void request(Object receipt) {
            sample.requestPriority(receipt,
                    PlayArmWindow.receiptScope(() -> sample, () -> current, receipt), queue::offerFirst);
        }
    }

    @Test public void pendingOldDecoderDoesNotSuppressReplacement() {
        Fixture f = new Fixture();
        f.request(f.oldReceipt);
        f.current = f.newReceipt;
        f.request(f.newReceipt);
        assertEquals(2, f.queue.size());
        f.queue.removeFirst().run();
        assertEquals(1, f.checks);
        f.queue.removeFirst().run();
        assertEquals(1, f.checks);
    }

    @Test public void retiredCallbackCannotClearReplacementPendingFlag() {
        Fixture f = new Fixture();
        f.request(f.oldReceipt);
        f.current = f.newReceipt;
        f.request(f.newReceipt);
        assertEquals(2, f.queue.size());
        f.queue.removeLast().run();
        assertEquals(0, f.checks);
        f.request(f.newReceipt);
        assertEquals(1, f.queue.size());
        f.queue.removeFirst().run();
        assertEquals(1, f.checks);
    }

    @Test public void replacementStillCoalescesAndCanWakeAgain() {
        Fixture f = new Fixture();
        f.request(f.oldReceipt);
        f.current = f.newReceipt;
        for (int i = 0; i < 64; i++) f.request(f.newReceipt);
        assertEquals(2, f.queue.size());
        f.queue.removeFirst().run();
        f.request(f.newReceipt);
        f.queue.removeFirst().run();
        f.queue.removeFirst().run();
        assertEquals(2, f.checks);
    }

    @Test public void obsoleteDecoderCannotRequestMoreWork() {
        Fixture f = new Fixture();
        f.current = f.newReceipt;
        f.request(f.oldReceipt);
        assertTrue(f.queue.isEmpty());
        f.request(f.newReceipt);
        f.queue.removeFirst().run();
        assertEquals(1, f.checks);
    }

    @Test public void rejectedReplacementPostDoesNotPoisonItsNextWake() {
        Fixture f = new Fixture();
        f.request(f.oldReceipt);
        f.current = f.newReceipt;
        f.sample.requestPriority(f.newReceipt,
                PlayArmWindow.receiptScope(() -> f.sample, () -> f.current, f.newReceipt), r -> false);
        f.request(f.newReceipt);
        assertEquals(2, f.queue.size());
        f.queue.removeFirst().run();
        assertEquals(1, f.checks);
    }
}
