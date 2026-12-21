package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public class EditorPulseScheduleTest {
    @Test public void launchHasAStableIntervalBeforePeriodicWorkStarts() {
        assertTrue("Activity launch needs a stable idle interval",
                EditorPulseSchedule.START_DELAY_MS >= 1000);
    }

    @Test public void steadyStateCadenceIsUnchanged() {
        assertEquals(33, EditorPulseSchedule.nextDelayMs(true));
        assertEquals(100, EditorPulseSchedule.nextDelayMs(false));
    }
}
