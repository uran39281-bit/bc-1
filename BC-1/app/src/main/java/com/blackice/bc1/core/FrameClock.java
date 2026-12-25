package com.blackice.bc1.core;

/** Exact frame timing. Frame n starts at n / fps seconds; rounding never accumulates drift. */
public final class FrameClock {
    private FrameClock() {}

    public static long frameTimeUs(long frame, int fps) {
        check(fps);
        return Math.floorDiv(frame * 1_000_000L, fps);
    }

    /** Timeline millisecond containing the frame start (rounded down for display). */
    public static long frameTimeMs(long frame, int fps) { return frameTimeUs(frame, fps) / 1000; }

    /**
     * Whole-millisecond decoder sample at or after the exact frame boundary.
     *
     * A 30 fps frame starts at 33.333 ms. Sampling a decoder at the display
     * label 33 ms selects the preceding source frame, so output frames 1 and 2
     * duplicate their predecessors before the clocks meet again at 100 ms.
     * Ceil only the decoder sample; encoded presentation timestamps remain on
     * the exact microsecond clock returned by {@link #frameTimeUs}.
     */
    public static long sampleTimeMs(long frame, int fps) {
        long timeUs = frameTimeUs(frame, fps);
        return Math.floorDiv(timeUs + 999, 1000);
    }

    /** Source decoder sampling at the exact rational output frame boundary, not the
     * millisecond animation clock. Round up to the next microsecond so a source PTS
     * rounded to microseconds does not lose its own frame; keep the out-point exclusive. */
    public static long sourceSampleTimeUs(long frame, int fps, long spanStartMs,
                                          long layerStartMs, long inMs, long outMs, float speed) {
        check(fps);
        double elapsedUs = Math.max(0d, (spanStartMs - layerStartMs) * 1000d
                + frame * 1_000_000d / fps);
        long sourceUs = inMs * 1000L + (long)Math.ceil(elapsedUs * speed);
        return Math.min(outMs * 1000L - 1, sourceUs);
    }

    public static int frameCount(long durationMs, int fps) {
        check(fps);
        if (durationMs <= 0) return 0;
        // ceil(duration * fps / 1000): frames whose start time lies inside [0, duration).
        long frames = (durationMs * fps + 999) / 1000;
        if (frames > Integer.MAX_VALUE) throw new IllegalArgumentException("Timeline is too long.");
        return (int) frames;
    }

    /** Index of the frame showing a timeline instant. */
    public static long frameAt(long timeMs, int fps) {
        check(fps);
        return Math.floorDiv(Math.max(0, timeMs) * fps, 1000);
    }

    private static void check(int fps) {
        if (fps <= 0 || fps > 240) throw new IllegalArgumentException("Unsupported frame rate: " + fps);
    }
}
