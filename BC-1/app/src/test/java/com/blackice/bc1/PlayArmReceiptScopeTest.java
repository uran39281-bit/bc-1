package com.blackice.bc1;

import java.util.ArrayDeque;
import java.util.function.Supplier;
import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayArmReceiptScopeTest {
    private static final class Fixture {
        final Object oldReceipt = new Object(), newReceipt = new Object();
        Object current = oldReceipt;
        final ArrayDeque<Runnable> queue = new ArrayDeque<>();
        int checks, plans;
        final PlayArmWindow sample = new PlayArmWindow(300, 880, () -> checks++);
        PlayArmWindow active = sample;
        Supplier<PlayArmWindow> scope(Object receipt) {
            return PlayArmWindow.receiptScope(() -> active, () -> current, receipt);
        }
    }

    @Test public void obsoleteDecoderCannotEnqueuePlanner() {
        Fixture f = new Fixture();
        f.current = f.newReceipt;
        assertFalse(f.sample.deferPlan(500_000, f.scope(f.oldReceipt), f.queue::offer, () -> f.plans++));
        assertTrue(f.queue.isEmpty());
    }

    @Test public void replacementBetweenEnqueueAndPlanningInvalidatesOldWork() {
        Fixture f = new Fixture();
        assertTrue(f.sample.deferPlan(500_000, f.scope(f.oldReceipt), f.queue::offer, () -> f.plans++));
        f.current = f.newReceipt;
        f.queue.remove().run();
        assertEquals(0, f.plans);
    }

    @Test public void replacementBetweenTimerAndWakeInvalidatesOldWork() {
        Fixture f = new Fixture();
        f.sample.timerPost(f.scope(f.oldReceipt), (r, d) -> f.queue.add(r)).accept(() -> f.checks++, 6L);
        f.current = f.newReceipt;
        f.queue.remove().run();
        assertEquals(0, f.checks);
    }

    @Test public void oldPriorityCannotExecuteAfterDecoderReplacement() {
        Fixture f = new Fixture();
        f.sample.requestPriority(f.scope(f.oldReceipt), f.queue::offer);
        f.current = f.newReceipt;
        f.queue.remove().run();
        assertEquals(0, f.checks);
        f.sample.requestPriority(f.scope(f.newReceipt), f.queue::offer);
        f.queue.remove().run();
        assertEquals(1, f.checks);
    }

    @Test public void matchingReceiptAndSampleStillDispatchAndCoalesce() {
        Fixture f = new Fixture();
        f.sample.requestPriority(f.scope(f.oldReceipt), f.queue::offer);
        f.sample.requestPriority(f.scope(f.oldReceipt), f.queue::offer);
        assertEquals(1, f.queue.size());
        f.queue.remove().run();
        assertEquals(1, f.checks);
        f.active = null;
        f.sample.requestPriority(f.scope(f.oldReceipt), f.queue::offer);
        assertTrue(f.queue.isEmpty());
    }

    @Test public void replacementDuringSampleReadCannotBindOldReceiptToNewSample() {
        Fixture f = new Fixture();
        PlayArmWindow replacement = new PlayArmWindow(900, 1500, () -> f.checks++);
        Supplier<PlayArmWindow> scope = PlayArmWindow.receiptScope(() -> {
            f.current = f.newReceipt;
            f.active = replacement;
            return f.active;
        }, () -> f.current, f.oldReceipt);
        assertNull(scope.get());
        assertSame(replacement, f.scope(f.newReceipt).get());
    }

    @Test public void replacementDuringPriorityDispatchCannotRunRetiredCheck() {
        Fixture f = new Fixture();
        boolean[] replace = {false};
        Supplier<PlayArmWindow> scope = PlayArmWindow.receiptScope(() -> {
            PlayArmWindow snapshot = f.active;
            if (replace[0]) {
                f.current = f.newReceipt;
                f.active = new PlayArmWindow(900, 1500, () -> {});
            }
            return snapshot;
        }, () -> f.current, f.oldReceipt);
        f.sample.requestPriority(f.oldReceipt, scope, f.queue::offer);
        replace[0] = true;
        f.queue.remove().run();
        assertEquals(0, f.checks);
    }
}
