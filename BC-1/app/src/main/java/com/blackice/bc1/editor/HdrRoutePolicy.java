package com.blackice.bc1.editor;

import java.util.Locale;

/** Selects HDR texture routes without trusting emulator-advertised GL extensions. */
public final class HdrRoutePolicy {
    private HdrRoutePolicy() {}

    static boolean externalYuvUsable(int sdk, boolean extensionAdvertised, String hardware) {
        if (sdk < 31 || !extensionAdvertised) return false;
        String name = normalized(hardware);
        // Goldfish/ranchu may expose GL_EXT_YUV_target while its P010 surface bridge
        // returns repeated or cross-plane rows. The explicit PQ shader consumes the
        // software AV1 decoder's unmodified code values and avoids that bridge.
        return !name.contains("goldfish") && !name.contains("ranchu");
    }

    static boolean softwareSdrProxyUsable(int sdk, String hardware) {
        if (sdk < 24) return false;
        String name = normalized(hardware);
        return name.contains("goldfish") || name.contains("ranchu");
    }

    static boolean explicitPqAfterDecodeUsable(String hardware) {
        String name = normalized(hardware);
        // On these emulator bridges the decoded P010 rows are already corrupt before
        // the first GL effect. Request decoder-side SDR output instead, so no P010
        // surface is handed to the frame processor.
        return !name.contains("goldfish") && !name.contains("ranchu");
    }

    private static String normalized(String hardware) {
        return hardware == null ? "" : hardware.toLowerCase(Locale.ROOT);
    }
}
