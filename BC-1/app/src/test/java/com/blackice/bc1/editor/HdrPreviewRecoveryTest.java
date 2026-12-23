package com.blackice.bc1.editor;

import java.io.IOException;
import org.junit.Test;
import static org.junit.Assert.*;

public final class HdrPreviewRecoveryTest {
    private final Object hdr = new Object(), sdr = new Object(), unknown = new Object();

    @Test public void preparedHdrRecoversUsingConvertedSource() throws IOException {
        assertSame(sdr, HdrPreviewRecovery.select(hdr, p -> p == hdr, p -> sdr, p -> p == sdr));
    }

    @Test public void originalSdrDoesNotRequireIntermediate() throws IOException {
        assertSame(sdr, HdrPreviewRecovery.select(sdr, p -> false,
                p -> { throw new AssertionError("Unexpected substitution"); },
                p -> { throw new AssertionError("Unexpected metadata probe"); }));
    }

    @Test public void missingIntermediateCannotUseOriginalHdr() throws IOException {
        rejected(() -> HdrPreviewRecovery.select(hdr, p -> true, p -> p, p -> true));
    }

    @Test public void nullIntermediateCannotRecover() throws IOException {
        rejected(() -> HdrPreviewRecovery.select(hdr, p -> true, p -> null, p -> true));
    }

    @Test public void unknownOrHdrTransferCannotRecover() throws IOException {
        rejected(() -> HdrPreviewRecovery.select(hdr, p -> true, p -> unknown, p -> false));
    }

    @Test public void verifiesConvertedSourceNotOriginal() throws IOException {
        assertSame(sdr, HdrPreviewRecovery.select(hdr, p -> p == hdr, p -> sdr, p -> {
            assertSame(sdr, p);
            return true;
        }));
    }

    private interface Action { void run() throws IOException; }
    private static void rejected(Action action) throws IOException {
        try { action.run(); fail("Unsafe HDR recovery accepted"); }
        catch (IOException expected) { assertTrue(expected.getMessage().contains("HDR preview stalled")); }
    }
}
