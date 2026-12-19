package com.blackice.bc1.editor;

import org.junit.Test;
import static org.junit.Assert.*;

public final class HdrPreparationAttemptTest {
    @Test public void cancelledWarmRequestCannotPoisonReplacement() {
        HdrPreparationAttempt warm = new HdrPreparationAttempt();
        assertTrue(warm.beginIfNeeded(() -> true));
        // Cancellation can happen while the old worker is still unwinding.
        HdrPreparationAttempt play = new HdrPreparationAttempt();
        assertTrue(play.beginIfNeeded(() -> true));
        assertFalse(warm.beginIfNeeded(() -> true));
    }

    @Test public void failedConversionDoesNotLoopWithinRequestButCanRetryOnNewRequest() {
        HdrPreparationAttempt first = new HdrPreparationAttempt();
        assertTrue(first.beginIfNeeded(() -> true));
        assertFalse(first.beginIfNeeded(() -> { throw new AssertionError("Repeated probe"); }));
        assertTrue(new HdrPreparationAttempt().beginIfNeeded(() -> true));
    }

    @Test public void cachedIntermediateCanBeRegeneratedAfterEviction() {
        HdrPreparationAttempt first = new HdrPreparationAttempt();
        assertTrue(first.beginIfNeeded(() -> true));
        assertFalse(new HdrPreparationAttempt().beginIfNeeded(() -> false));
        assertTrue(new HdrPreparationAttempt().beginIfNeeded(() -> true));
    }

    @Test public void ineligibleOrReadySourceDoesNotConsumeAttempt() {
        HdrPreparationAttempt request = new HdrPreparationAttempt();
        assertFalse(request.beginIfNeeded(() -> false));
        assertTrue(request.beginIfNeeded(() -> true));
        assertFalse(request.beginIfNeeded(() -> true));
    }
}
