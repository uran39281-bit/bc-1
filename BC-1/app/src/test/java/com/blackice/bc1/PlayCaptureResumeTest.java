package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayCaptureResumeTest {
    @Test public void completedCopyDefersExactlyOneResumeUntilEvidenceIsCaptured() {
        PlayCaptureHold hold = new PlayCaptureHold();
        PlayCaptureResume resume = new PlayCaptureResume();
        assertTrue(hold.begin(true));
        resume.defer(hold.complete());
        assertTrue(resume.pending());
        assertTrue(resume.consume());
        assertFalse(resume.pending());
        assertFalse("A finally block cannot resume Play twice", resume.consume());
    }

    @Test public void run472EvidenceDelayCannotConsumeTheFollowingWindow() {
        long capturedMs = 466;
        long evidenceDelayMs = 2126;
        assertEquals(PlayCaptureWindow.State.MISSED,
                PlayCaptureWindow.evaluate(true, false, true,
                        capturedMs + evidenceDelayMs, 1500, 2060));

        PlayCaptureResume resume = new PlayCaptureResume();
        resume.defer(true);
        assertTrue("Play remains held while the UI screenshot is collected", resume.pending());
        assertEquals(PlayCaptureWindow.State.WAIT,
                PlayCaptureWindow.evaluate(false, false, false, capturedMs, 1500, 2060));
        assertTrue(resume.consume());
        assertEquals(PlayCaptureWindow.State.READY,
                PlayCaptureWindow.evaluate(true, false, true, 1500, 1500, 2060));
    }
}
