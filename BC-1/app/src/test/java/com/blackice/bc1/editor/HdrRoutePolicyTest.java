package com.blackice.bc1.editor;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class HdrRoutePolicyTest {
    @Test public void emulatorCannotSelectTheCorruptExternalP010Route() {
        assertFalse(HdrRoutePolicy.externalYuvUsable(36, true, "ranchu"));
        assertFalse(HdrRoutePolicy.externalYuvUsable(36, true, "goldfish"));
        assertFalse(HdrRoutePolicy.externalYuvUsable(30, true, "qcom"));
        assertFalse(HdrRoutePolicy.externalYuvUsable(36, false, "qcom"));
        assertTrue(HdrRoutePolicy.externalYuvUsable(36, true, "qcom"));
    }

    @Test public void emulatorUsesFrameDecodedSdrProxyInsteadOfUnsupportedDecoderToneMapping() {
        assertTrue(HdrRoutePolicy.softwareSdrProxyUsable(36, "ranchu"));
        assertTrue(HdrRoutePolicy.softwareSdrProxyUsable(36, "goldfish"));
        assertFalse(HdrRoutePolicy.softwareSdrProxyUsable(23, "ranchu"));
        assertFalse(HdrRoutePolicy.softwareSdrProxyUsable(36, "qcom"));
    }

    @Test public void emulatorToneMapsBeforeTheCorruptP010SurfaceBridge() {
        assertFalse(HdrRoutePolicy.explicitPqAfterDecodeUsable("ranchu"));
        assertFalse(HdrRoutePolicy.explicitPqAfterDecodeUsable("goldfish"));
        assertTrue(HdrRoutePolicy.explicitPqAfterDecodeUsable("qcom"));
    }
}
