package com.blackice.bc1;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PlayFocusRecoveryTest {
    @Test public void oneForegroundPromotionIsAllowedButNeverCountsAsFocus() {
        PlayFocusRecovery recovery = new PlayFocusRecovery();
        assertFalse(recovery.ready(false, true));
        assertTrue(recovery.promoteAfterTimeout(false, true));
        assertEquals(1, recovery.promotions());

        // Promotion only asks Android to foreground the existing task. The
        // capture gate must still observe actual window focus and a shown decor.
        assertFalse(recovery.ready(false, true));
        assertFalse(recovery.promoteAfterTimeout(false, true));
        assertFalse(recovery.ready(true, false));
        assertTrue(recovery.ready(true, true));
        assertFalse(recovery.promoteAfterTimeout(true, true));
    }
}
