package com.blackice.bc1.editor;

import java.io.IOException;
import org.junit.Test;
import static org.junit.Assert.*;

public class ExportWatchdogEvidenceTest {
    private static Throwable failure(String trace) {
        return new IOException("Muxer error", new IllegalStateException(
                "Abort: no output sample written in the last 25000 milliseconds. DebugTrace: " + trace));
    }

    @Test public void preservesLongOriginalSnapshotInsteadOfLogcatOrTeardown() {
        String trace = "{\"AudioGraph\":{\"padding\":\"" + "x".repeat(12000)
                + "\"},\"Muxer\":{\"AcceptedInput\":{\"count\":17}}}";
        ExportWatchdogEvidence evidence = new ExportWatchdogEvidence();
        evidence.record(true, failure(trace));
        assertEquals(trace, evidence.take());
        assertNull(evidence.take());
    }

    @Test public void disabledCaptureClearsPreviousTrace() {
        ExportWatchdogEvidence evidence = new ExportWatchdogEvidence();
        evidence.record(true, failure("{}"));
        evidence.record(false, failure("{\"private\":true}"));
        assertNull(evidence.take());
    }

    @Test public void newExportAndNonWatchdogDoNotReuseOldEvidence() {
        ExportWatchdogEvidence evidence = new ExportWatchdogEvidence();
        evidence.record(true, failure("{}"));
        evidence.clear();
        assertNull(evidence.take());
        evidence.record(true, failure("{}"));
        evidence.record(true, new IOException("Unrelated DebugTrace: {}"));
        assertNull(evidence.take());
    }

    @Test public void disabledAndCyclicCauseChainsDoNotInventEvidence() {
        ExportWatchdogEvidence evidence = new ExportWatchdogEvidence();
        evidence.record(true, failure("Tracing disabled"));
        assertNull(evidence.take());
        IOException first = new IOException(), second = new IOException(first);
        first.initCause(second);
        evidence.record(true, first);
        assertNull(evidence.take());
    }
}
