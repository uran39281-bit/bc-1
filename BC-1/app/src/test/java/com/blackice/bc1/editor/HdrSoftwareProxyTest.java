package com.blackice.bc1.editor;

import org.junit.Test;
import static org.junit.Assert.*;

public final class HdrSoftwareProxyTest {
    @Test public void unsupportedDecoderToneMapUsesProxyOnlyOnAffectedEmulators() {
        assertTrue(HdrRoutePolicy.softwareSdrProxyUsable(36, "ranchu"));
        assertTrue(HdrRoutePolicy.softwareSdrProxyUsable(35, "goldfish_x86_64"));
        assertFalse(HdrRoutePolicy.softwareSdrProxyUsable(23, "ranchu"));
        assertFalse(HdrRoutePolicy.softwareSdrProxyUsable(36, "qcom"));
    }
}
