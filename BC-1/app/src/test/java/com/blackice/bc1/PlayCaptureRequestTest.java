package com.blackice.bc1;

import org.junit.Test;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import static org.junit.Assert.*;

public class PlayCaptureRequestTest {
    @Test public void prewarmDoesNotSpendRemainingReleaseBudget() {
        PlayCaptureRequest<Object, Object> slot = new PlayCaptureRequest<>();
        Object surface = new Object(), player = new Object();
        AtomicInteger elapsed = new AtomicInteger();
        Function<Object, Object> build = s -> { elapsed.addAndGet(5); return new Object(); };
        Object warm = slot.prepare(surface, player, build);
        elapsed.set(10); // Only two ms remain in the existing 12 ms release budget.
        assertSame(warm, slot.prepare(surface, player, build));
        assertTrue(elapsed.get() <= 12);
    }

    @Test public void changedSurfaceOrPlayerGetsNewRequest() {
        PlayCaptureRequest<Object, Object> slot = new PlayCaptureRequest<>();
        Object surface = new Object(), player = new Object(), replacement = new Object();
        Function<Object, Object> build = s -> new Object();
        Object first = slot.prepare(surface, player, build);
        Object second = slot.prepare(replacement, player, build);
        assertNotSame(first, second);
        Object third = slot.prepare(replacement, new Object(), build);
        assertNotSame(second, third);
    }

    @Test public void invalidSurfaceClearsUnusedRequest() {
        PlayCaptureRequest<Object, Object> slot = new PlayCaptureRequest<>();
        Object surface = new Object(), player = new Object();
        Function<Object, Object> build = s -> new Object();
        Object first = slot.prepare(surface, player, build);
        slot.clear();
        assertNotSame(first, slot.prepare(surface, player, build));
    }

    @Test public void failedConstructionDoesNotExposePriorRequest() {
        PlayCaptureRequest<Object, Object> slot = new PlayCaptureRequest<>();
        Object surface = new Object(), player = new Object(), other = new Object();
        Object first = slot.prepare(surface, player, s -> new Object());
        try {
            slot.prepare(other, player, s -> { throw new IllegalArgumentException("invalid surface"); });
            fail("Expected construction failure");
        } catch (IllegalArgumentException expected) {
            assertNotSame(first, slot.prepare(surface, player, s -> new Object()));
        }
    }

    @Test public void independentAttemptsDoNotShareRequests() {
        Object surface = new Object(), player = new Object();
        Function<Object, Object> build = s -> new Object();
        assertNotSame(new PlayCaptureRequest<Object, Object>().prepare(surface, player, build),
                new PlayCaptureRequest<Object, Object>().prepare(surface, player, build));
    }
}
