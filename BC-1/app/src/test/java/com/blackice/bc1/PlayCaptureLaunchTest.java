package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayCaptureLaunchTest {
    @Test public void firstDecoderCallbackSeesArmedWindow() {
        boolean[] armed = {false}, observed = {false};
        PlayCaptureDecision.startArmed(() -> armed[0] = true,
                () -> observed[0] = armed[0], () -> {});
        assertTrue(observed[0]);
    }

    @Test public void firstCheckRunsBeforeInstrumentationCanMissWindow() {
        long[] clock = {0}, checkedAt = {-1};
        PlayCaptureDecision.startArmed(() -> {}, () -> clock[0] = 0,
                () -> checkedAt[0] = clock[0]);
        assertEquals(0L, checkedAt[0]);
    }

    @Test public void failedPreparationDoesNotStartPlayback() {
        boolean[] started = {false};
        try {
            PlayCaptureDecision.startArmed(() -> { throw new IllegalStateException("arm"); },
                    () -> started[0] = true, () -> {});
            fail("Expected failed arm");
        } catch (IllegalStateException expected) {
            assertFalse(started[0]);
        }
    }

    @Test public void checkDoesNotRunIfPlaybackStartFails() {
        boolean[] checked = {false};
        try {
            PlayCaptureDecision.startArmed(() -> {}, () -> { throw new IllegalStateException("start"); },
                    () -> checked[0] = true);
            fail("Expected failed start");
        } catch (IllegalStateException expected) {
            assertFalse(checked[0]);
        }
    }
}
