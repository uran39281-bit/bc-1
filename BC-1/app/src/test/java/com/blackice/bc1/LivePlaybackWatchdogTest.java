package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class LivePlaybackWatchdogTest {
    @Test public void run631BufferingAfterTwoPlaySamplesRequestsOneRecovery() {
        // Tinted vignette had running captures at 321 and 1507–1518 ms, then
        // timed out buffering at 1788 ms before the third window (3120 ms).
        // Use a synthetic monotonic clock to exercise that terminal state.
        LivePlaybackWatchdog watch = new LivePlaybackWatchdog(3000);
        Object player = new Object();
        watch.running(player);
        assertFalse(watch.stalled(player, false, 321, 1000));
        watch.running(player);
        assertFalse(watch.stalled(player, false, 1518, 2200));
        watch.running(player);
        assertFalse(watch.stalled(player, true, 1788, 2500));
        assertFalse(watch.stalled(player, true, 1788, 5499));
        assertTrue(watch.stalled(player, true, 1788, 5500));
        assertFalse(watch.stalled(player, true, 1788, 5501));
        assertFalse(watch.stalled(player, true, 1788, 22500));
        watch.running(player);
        assertFalse(watch.stalled(player, true, 1800, 23000));
        assertTrue(watch.stalled(player, true, 1800, 26000));
    }

    @Test public void initialPreparationAndRetiredPlayersCannotTriggerRecovery() {
        LivePlaybackWatchdog watch = new LivePlaybackWatchdog(100);
        Object player = new Object();
        assertFalse(watch.stalled(player, true, 0, 1000));
        assertFalse(watch.stalled(player, true, 0, 5000));
        watch.running(player);
        assertFalse(watch.stalled(player, true, 700, 5100));
        watch.reset();
        assertFalse(watch.stalled(player, true, 700, 6000));
        assertFalse(watch.stalled(player, true, 700, 7000));
    }

    @Test public void differentPlayerAtSamePositionCannotInheritRunningOrDeadline() {
        LivePlaybackWatchdog watch = new LivePlaybackWatchdog(100);
        Object old = new String("same"), replacement = new String("same");
        watch.running(old);
        assertFalse(watch.stalled(old, true, 450, 1000));
        assertFalse(watch.stalled(replacement, true, 450, 1100));
        assertFalse(watch.stalled(replacement, true, 450, 2000));
        watch.running(replacement);
        assertFalse(watch.stalled(replacement, true, 450, 2010));
        assertTrue(watch.stalled(replacement, true, 450, 2110));
    }

    @Test public void pauseSeekOrLossOfEligibilityRestartsTheWholeInterval() {
        LivePlaybackWatchdog watch = new LivePlaybackWatchdog(100);
        Object player = new Object();
        watch.running(player);
        assertFalse(watch.stalled(player, true, 800, 900));
        assertFalse(watch.stalled(player, false, 800, 1000));
        assertFalse(watch.stalled(player, true, 800, 2500));
        assertFalse(watch.stalled(player, true, 800, 2599));
        assertTrue(watch.stalled(player, true, 800, 2600));
    }

    @Test public void positionChangesAndAResumedPlayerResetTheDeadline() {
        LivePlaybackWatchdog watch = new LivePlaybackWatchdog(100);
        Object player = new Object();
        watch.running(player);
        assertFalse(watch.stalled(player, true, 900, 1000));
        assertFalse(watch.stalled(player, true, 901, 1100));
        assertFalse(watch.stalled(player, true, 500, 1200));
        watch.running(player);
        assertFalse(watch.stalled(player, true, 500, 1400));
        assertFalse(watch.stalled(player, true, 500, 1499));
        assertTrue(watch.stalled(player, true, 500, 1510));
    }

    @Test public void interruptionsBetweenPollsDoNotCountAgainstTheTimeout() {
        LivePlaybackWatchdog watch = new LivePlaybackWatchdog(100);
        Object player = new Object();
        watch.running(player);
        assertFalse(watch.stalled(player, true, 450, 1000));
        watch.interrupt();
        assertFalse(watch.stalled(player, true, 450, 1600));
        assertFalse(watch.stalled(player, true, 450, 1699));
        assertTrue(watch.stalled(player, true, 450, 1700));
    }

    @Test public void invalidPositionsAndClockRollbackCannotCreateAStall() {
        LivePlaybackWatchdog watch = new LivePlaybackWatchdog(100);
        Object player = new Object();
        watch.running(player);
        assertFalse(watch.stalled(player, true, -1, 1000));
        assertFalse(watch.stalled(player, true, -1, 2000));
        assertFalse(watch.stalled(player, true, 100, 2100));
        assertFalse(watch.stalled(player, true, 100, 10));
        assertFalse(watch.stalled(player, true, 100, 109));
        assertTrue(watch.stalled(player, true, 100, 110));
    }
}
