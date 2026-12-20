package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public class PlayCaptureHoldTest {
    @Test public void submittedRunningCaptureResumesExactlyOnce() {
        PlayCaptureHold hold = new PlayCaptureHold();
        assertTrue(hold.begin(true));
        assertTrue(hold.active());
        assertTrue(hold.complete());
        assertFalse(hold.active());
        assertFalse("A late duplicate callback must not replay Play", hold.complete());
    }

    @Test public void rejectedNonrunningCaptureDoesNotStartPlayback() {
        PlayCaptureHold hold = new PlayCaptureHold();
        assertFalse(hold.begin(false));
        assertFalse(hold.complete());
    }

    @Test(expected=IllegalStateException.class)
    public void overlappingCopiesCannotShareAHold() {
        PlayCaptureHold hold = new PlayCaptureHold();
        hold.begin(true);
        hold.begin(true);
    }
}
