package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public class PlayCaptureDecisionTest {
    private static final class Harness {
        long now;
        int polls, waits;
        boolean done;
        void poll() { polls++; }
        boolean waitTick(long ms) { waits++; now += ms; return done; }
    }

    @Test public void alreadyArmedDecisionNeedsNoSynchronousUiPoll() throws Exception {
        Harness h = new Harness();
        h.done = true;
        assertTrue(PlayCaptureDecision.await(90, () -> h.now, () -> h.done,
                h::poll, h::waitTick));
        assertEquals(0, h.polls);
        assertEquals(0, h.waits);
    }

    @Test public void armedDecisionDuringWaitDoesNotQueueAnotherUiPoll() throws Exception {
        Harness h = new Harness();
        assertTrue(PlayCaptureDecision.await(90, () -> h.now, () -> h.done,
                h::poll, ms -> { h.waits++; h.now++; h.done = true; return true; }));
        assertEquals(1, h.polls);
        assertEquals(1, h.waits);
        assertEquals(1L, h.now);
    }

    @Test public void normalPollDecisionReturnsWithoutWaiting() throws Exception {
        Harness h = new Harness();
        assertTrue(PlayCaptureDecision.await(90, () -> h.now, () -> h.done,
                () -> { h.poll(); h.done = true; }, h::waitTick));
        assertEquals(1, h.polls);
        assertEquals(0, h.waits);
    }

    @Test public void noDecisionKeepsPollingAndTimesOut() throws Exception {
        Harness h = new Harness();
        assertFalse(PlayCaptureDecision.await(10, () -> h.now, () -> h.done,
                h::poll, h::waitTick));
        assertEquals(3, h.polls);
        assertEquals(3, h.waits);
        assertEquals(10L, h.now);
    }

    @Test public void normalPollingStillWorksAfterTwoEmptyWakeups() throws Exception {
        Harness h = new Harness();
        assertTrue(PlayCaptureDecision.await(90, () -> h.now, () -> h.done,
                () -> { h.poll(); if (h.polls == 3) h.done = true; }, h::waitTick));
        assertEquals(3, h.polls);
        assertEquals(2, h.waits);
        assertEquals(8L, h.now);
    }

    @Test public void interruptIsNotMistakenForDecision() throws Exception {
        Harness h = new Harness();
        try {
            PlayCaptureDecision.await(90, () -> h.now, () -> h.done,
                    h::poll, ms -> { throw new InterruptedException("fixture"); });
            fail("Expected interrupt");
        } catch (InterruptedException expected) {
            assertFalse(h.done);
            assertEquals(1, h.polls);
        }
    }
}
