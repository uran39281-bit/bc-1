package com.blackice.bc1.editor;

import java.util.Locale;

/**
 * Keeps Media3's physical-device stall detection while allowing a bounded software-emulator gap.
 *
 * <p>Run #487 recorded a healthy 1080p recovery graph whose next video sample arrived after
 * 35.97 seconds on ranchu/SwiftShader. Media3's 30-second default reported error 7002 even though
 * decoder, frame-processor and muxer formats were valid. Physical devices retain Media3's exact
 * default; only the known software-emulator bridges receive a two-minute ceiling.</p>
 */
public final class ExportMuxerWatchdog {
    public static final long EMULATOR_MAX_DELAY_MS = 120_000;

    private ExportMuxerWatchdog() {}

    public static long maxDelayBetweenSamples(String hardware,long media3DefaultMs) {
        if(media3DefaultMs<=0)throw new IllegalArgumentException("Media3 muxer deadline must be positive");
        String name=hardware==null?"":hardware.toLowerCase(Locale.ROOT);
        if(name.contains("ranchu")||name.contains("goldfish"))
            return Math.max(media3DefaultMs,EMULATOR_MAX_DELAY_MS);
        return media3DefaultMs;
    }
}
