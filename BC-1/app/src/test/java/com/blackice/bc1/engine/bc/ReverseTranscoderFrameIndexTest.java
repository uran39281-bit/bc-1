package com.blackice.bc1.engine.bc;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public final class ReverseTranscoderFrameIndexTest {
    @Test public void trimmedProxyKeepsAbsoluteFrameIdentityForIndexedFallback() {
        List<Long> times = List.of(0L, 33_333L, 66_666L, 100_000L, 133_333L);
        assertEquals(0, ReverseTranscoder.firstAtOrAfter(times, 0));
        assertEquals(1, ReverseTranscoder.firstAtOrAfter(times, 1));
        assertEquals(2, ReverseTranscoder.firstAtOrAfter(times, 50_000));
        assertEquals(3, ReverseTranscoder.firstAtOrAfter(times, 100_000));
        assertEquals(5, ReverseTranscoder.firstAtOrAfter(times, 200_000));
    }
}
