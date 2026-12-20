package com.blackice.bc1.editor;

import java.util.Locale;

/** Selects HDR texture routes without trusting emulator-advertised GL extensions. */
public final class HdrRoutePolicy {
    private HdrRoutePolicy() {}

    static boolean externalYuvUsable(int sdk, boolean extensionAdvertised, String hardware) {
        if (sdk < 31 || !extensionAdvertised) return false;
        String name = hardware == null ? "" : hardware.toLowerCase(Locale.ROOT);
        // Goldfish/ranchu may expose GL_EXT_YUV_target while its P010 surface bridge
        // returns repeated or cross-plane rows. The explicit PQ shader consumes the
        // software AV1 decoder's unmodified code values and avoids that bridge.
        return !name.contains("goldfish") && !name.contains("ranchu");
    }
}
