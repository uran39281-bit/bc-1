package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;

public class PlayCaptureRetriesTest {
    @Test public void retryRearmsBeforeLoggingConsumesReleaseOpportunity() throws Exception {
        long[] now = {8};
        ArrayList<String> logged = new ArrayList<>();
        assertTrue(PlayCaptureRetries.capture((index, diagnostic) -> {
            if (index == 0) {
                diagnostic.accept("ambiguous first copy");
                return false;
            }
            // Only 4 ms remain in the original 12 ms release-age budget.
            assertTrue(now[0] < 12);
            return true;
        }, message -> { now[0] += 5; logged.add(message); }));
        assertEquals(Arrays.asList("ambiguous first copy"), logged);
    }

    @Test public void exhaustionPreservesAttemptLimitAndDiagnostics() throws Exception {
        ArrayList<String> logged = new ArrayList<>();
        int[] calls = {0};
        assertFalse(PlayCaptureRetries.capture((index, diagnostic) -> {
            assertEquals(calls[0]++, index);
            diagnostic.accept("retry " + index);
            return false;
        }, logged::add));
        assertEquals(32, calls[0]);
        assertEquals(32, logged.size());
        assertEquals("retry 31", logged.get(31));
    }

    @Test public void terminalFailureStillFlushesEarlierDiagnostics() throws Exception {
        ArrayList<String> logged = new ArrayList<>();
        Exception expected = new Exception("missed window");
        try {
            PlayCaptureRetries.capture((index, diagnostic) -> {
                if (index == 0) { diagnostic.accept("retry 0"); return false; }
                throw expected;
            }, logged::add);
            fail("failure was swallowed");
        } catch (Exception actual) { assertSame(expected, actual); }
        assertEquals(Arrays.asList("retry 0"), logged);
    }

    @Test public void successfulFirstAttemptDoesNotRetry() throws Exception {
        int[] calls = {0};
        assertTrue(PlayCaptureRetries.capture((index, diagnostic) -> {
            assertEquals(0, index); calls[0]++; return true;
        }, message -> fail("unexpected retry")));
        assertEquals(1, calls[0]);
    }
}
