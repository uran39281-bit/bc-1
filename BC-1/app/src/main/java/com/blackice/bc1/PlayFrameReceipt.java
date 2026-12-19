package com.blackice.bc1;

import java.util.ArrayDeque;

/** Tracks scheduled decoder releases without treating a future frame as visible. */
final class PlayFrameReceipt {
    private static final int HISTORY = 16;
    private static final long MAX_CLOCK_ERROR_US = 100_000;
    private static final long COPY_START_AGE_NS = 12_000_000;
    private static final long COPY_NEXT_SLACK_NS = 15_000_000;
    private static final class Frame {
        final long pts, releaseNs;
        Frame(long pts, long releaseNs) { this.pts = pts; this.releaseNs = releaseNs; }
    }
    private final ArrayDeque<Frame> frames = new ArrayDeque<>();

    synchronized void record(long pts, long releaseNs, long callbackNs) {
        // Media3 TIME_UNSET is negative: immediate release, not a future timestamp.
        frames.addLast(new Frame(pts, releaseNs < 0 ? callbackNs : releaseNs));
        while (frames.size() > HISTORY) frames.removeFirst();
    }

    private Frame frameAt(long nowNs) {
        Frame selected = null;
        for (Frame f : frames) {
            if (f.releaseNs <= nowNs && (selected == null || f.releaseNs >= selected.releaseNs))
                selected = f;
        }
        return selected;
    }

    synchronized long releasedAt(long nowNs) {
        Frame frame = frameAt(nowNs);
        return frame == null ? -1 : frame.pts;
    }

    /** Prefer starting a native copy just after a release, never near the next known release. */
    synchronized boolean copyStartReady(long pts, long nowNs) {
        Frame first = frameAt(nowNs);
        if (first == null || first.pts != pts || nowNs - first.releaseNs > COPY_START_AGE_NS) return false;
        for (Frame f : frames) {
            if (f.releaseNs > nowNs && f.releaseNs - nowNs < COPY_NEXT_SLACK_NS) return false;
        }
        return true;
    }

    /** Select and validate the receipt atomically at the native request site. */
    synchronized long captureReadyPts(long clockMs, long startMs, long limitMs, long nowNs) {
        long pts = releasedAt(nowNs);
        return inWindow(pts, clockMs, startMs, limitMs) && copyStartReady(pts, nowNs) ? pts : -1;
    }

    /** Only accept a copy whose complete request-to-completion interval belongs to one release. */
    synchronized boolean sameFrameDuring(long pts, long beginNs, long endNs) {
        if (pts < 0 || endNs < beginNs) return false;
        Frame first = frameAt(beginNs);
        return first != null && first.pts == pts && first == frameAt(endNs);
    }

    /**
     * Whole milliseconds to wait from {@code nowNs} so that a check scheduled on a
     * millisecond timer runs at or just after {@code releaseNs}, inside the copy
     * start budget. This only chooses when to look; every receipt check still applies.
     */
    static long armDelayMs(long releaseNs, long nowNs) {
        long waitNs = releaseNs - nowNs;
        return waitNs <= 0 ? 0 : (waitNs + 999_999) / 1_000_000;
    }

    static boolean inWindow(long pts, long clockMs, long startMs, long limitMs) {
        return clockMs >= startMs && clockMs <= limitMs
                && pts >= startMs * 1000L && pts <= limitMs * 1000L
                && Math.abs(pts - clockMs * 1000L) <= MAX_CLOCK_ERROR_US;
    }

    static boolean sameFrame(long beforePts, long afterPts) {
        return beforePts >= 0 && beforePts == afterPts;
    }
}
