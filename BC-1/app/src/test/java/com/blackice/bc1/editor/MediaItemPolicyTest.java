package com.blackice.bc1.editor;

import org.junit.Test;
import static org.junit.Assert.*;

public final class MediaItemPolicyTest {
    @Test public void unitySpeedDoesNotInstallNoOpProvider() {
        assertFalse(MediaItemPolicy.needsSpeedProvider(1f));
    }

    @Test public void realSpeedChangesStillUseProvider() {
        assertTrue(MediaItemPolicy.needsSpeedProvider(.5f));
        assertTrue(MediaItemPolicy.needsSpeedProvider(2f));
    }

    @Test public void smallIntentionalSpeedChangeIsNotRoundedAway() {
        assertTrue(MediaItemPolicy.needsSpeedProvider(1.0001f));
    }
}
