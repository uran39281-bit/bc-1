package com.blackice.bc1.editor;

import java.io.IOException;
import org.junit.Test;
import static org.junit.Assert.fail;

public class HdrTimestampLedgerTest {
    private static void verify(long[] input, long[] output) throws IOException {
        HdrTimestampLedger ledger = new HdrTimestampLedger();
        for (long pts : input) ledger.submitted(pts);
        for (long pts : output) ledger.encoded(pts);
        HdrFrameIntegrity.complete(input.length, output.length);
        ledger.complete();
    }

    private static void rejects(long[] input, long[] output) throws IOException {
        try {
            verify(input, output);
        } catch (IOException expected) { return; }
        fail("Accepted mismatched timestamps");
    }

    @Test public void emptyLedgerCannotRepresentAUsableIntermediate() throws IOException {
        try { new HdrTimestampLedger().complete(); } catch (IOException expected) { return; }
        fail("Accepted empty HDR intermediate");
    }

    @Test public void acceptsVariableAndReorderedTimestamps() throws IOException {
        verify(new long[]{0, 33333, 90000}, new long[]{0, 90000, 33333});
    }

    @Test public void rejectsEqualCountSubstitution() throws IOException {
        rejects(new long[]{0, 33333, 90000}, new long[]{0, 33334, 90000});
    }

    @Test public void rejectsEqualCountDuplicate() throws IOException {
        rejects(new long[]{0, 33333, 90000}, new long[]{0, 33333, 33333});
    }

    @Test public void preservesMultiplicityAndRejectsMissingSamples() throws IOException {
        verify(new long[]{0, 33333, 33333}, new long[]{0, 33333, 33333});
        rejects(new long[]{0, 33333, 33333}, new long[]{0, 33333});
        HdrTimestampLedger ledger = new HdrTimestampLedger();
        ledger.submitted(10);
        try { ledger.complete(); } catch (IOException expected) { return; }
        fail("Accepted unfinished timestamp ledger");
    }
}
