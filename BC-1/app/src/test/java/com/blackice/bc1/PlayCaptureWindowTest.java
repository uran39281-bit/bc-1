package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;
import static com.blackice.bc1.PlayCaptureWindow.State.*;

public class PlayCaptureWindowTest {
    @Test public void originalWindowRequiresVisiblePlay() {
        assertEquals(WAIT, PlayCaptureWindow.evaluate(true,false,true,299,300,880));
        assertEquals(READY, PlayCaptureWindow.evaluate(true,false,true,300,300,880));
        assertEquals(WAIT, PlayCaptureWindow.evaluate(true,false,false,450,300,880));
        assertEquals(READY, PlayCaptureWindow.evaluate(true,false,true,880,300,880));
        assertEquals(MISSED, PlayCaptureWindow.evaluate(true,false,true,881,300,880));
    }

    @Test public void endedOrInvisiblePastDeadlineIsNotAnEndlessWait() {
        assertEquals(MISSED, PlayCaptureWindow.evaluate(true,true,false,4005,300,880));
        assertEquals(MISSED, PlayCaptureWindow.evaluate(true,false,false,881,300,880));
        assertEquals(WAIT, PlayCaptureWindow.evaluate(false,true,false,4005,300,880));
        assertEquals(WAIT, PlayCaptureWindow.evaluate(true,false,false,0,300,880));
    }

    @Test public void firstWindowStartsOnlyFromPausedPreparedOrigin() {
        assertTrue(PlayCaptureWindow.preRollReady(true,false,false,true,0));
        assertTrue(PlayCaptureWindow.preRollReady(true,false,false,true,1));
        assertFalse("Run #413 started playback while proxy preparation consumed window 0",
                PlayCaptureWindow.preRollReady(false,true,false,false,0));
        assertFalse(PlayCaptureWindow.preRollReady(true,false,true,true,0));
        assertFalse(PlayCaptureWindow.preRollReady(true,false,false,false,0));
        assertFalse(PlayCaptureWindow.preRollReady(true,false,false,true,2));
        assertFalse(PlayCaptureWindow.preRollReady(true,false,false,true,-1));
    }
}
