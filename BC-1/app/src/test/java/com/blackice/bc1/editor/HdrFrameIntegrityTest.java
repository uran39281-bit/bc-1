package com.blackice.bc1.editor;

import java.io.IOException;
import java.nio.ByteBuffer;
import org.junit.Test;
import static org.junit.Assert.*;

public final class HdrFrameIntegrityTest {
    @Test public void missingDecoderInputCannotMasqueradeAsEndOfStream() throws Exception {
        try { HdrFrameIntegrity.requireInput(null); fail("Missing input treated as end of stream"); }
        catch (IOException expected) {}
        ByteBuffer data = ByteBuffer.allocateDirect(16);
        assertSame(data, HdrFrameIntegrity.requireInput(data));
    }

    @Test public void rejectedPresentationTimestampMustAbortSubmission() throws Exception {
        HdrFrameIntegrity.requireTimestamp(true, 0);
        HdrFrameIntegrity.requireTimestamp(true, 33333);
        try { HdrFrameIntegrity.requireTimestamp(false, 33333); fail("Rejected timestamp accepted"); }
        catch (IOException expected) {}
    }

    @Test public void nonemptyDecoderOutputMustHaveAnImage() throws Exception {
        try { HdrFrameIntegrity.useImage(4096, false); fail("Missing frame accepted"); }
        catch (IOException expected) {}
        assertFalse(HdrFrameIntegrity.useImage(0, false));
        assertTrue(HdrFrameIntegrity.useImage(4096, true));
        assertTrue(HdrFrameIntegrity.useImage(0, true));
    }

    @Test public void rejectTruncatedOrExtendedIntermediateEvenIfItHasReadableFrames() {
        assertTrue(HdrFrameIntegrity.matchesDuration(164_000, 164_000));
        assertTrue(HdrFrameIntegrity.matchesDuration(164_000, 163_999));
        assertFalse(HdrFrameIntegrity.matchesDuration(164_000, 182_333));
        assertFalse(HdrFrameIntegrity.matchesDuration(10_000, 33_333));
        assertFalse(HdrFrameIntegrity.matchesDuration(164_000, 100_000));
        assertFalse(HdrFrameIntegrity.matchesDuration(164_000, 0));
    }

    @Test public void incompleteEncoderOutputMustNotBeCached() throws Exception {
        for (int[] counts : new int[][]{{3, 2}, {3, 4}, {0, 0}}) {
            try { HdrFrameIntegrity.complete(counts[0], counts[1]); fail("Invalid frame counts accepted"); }
            catch (IOException expected) {}
        }
        HdrFrameIntegrity.complete(3, 3);
    }
}
