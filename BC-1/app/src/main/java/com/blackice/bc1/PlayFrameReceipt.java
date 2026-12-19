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

    // Reasons a capture may not start, reported by the media QC harness. Run 381/388
    // showed the queued-ahead rule starving almost every window; it was reverted,
    // so QUEUE_IDENTITY_MISMATCH is no longer produced (kept for stable reporting).
    static final int NO_RELEASED_FRAME = -1, OUTSIDE_CLOCK_WINDOW = -2,
            RELEASE_TOO_OLD = -3, QUEUED_AHEAD = -4, QUEUE_IDENTITY_MISMATCH = -5;

    /**
     * Return the ready PTS or a negative reason, atomically at the native request site.
     * Same decision as {@link #captureReadyPts}; QUEUED_AHEAD means the next known
     * release is inside the copy slack.
     */
    synchronized long captureReadyResult(long clockMs, long startMs, long limitMs, long nowNs) {
        Frame first = frameAt(nowNs);
        if (first == null || first.pts < 0) return NO_RELEASED_FRAME;
        if (!inWindow(first.pts, clockMs, startMs, limitMs)) return OUTSIDE_CLOCK_WINDOW;
        if (nowNs - first.releaseNs > COPY_START_AGE_NS) return RELEASE_TOO_OLD;
        return copyStartReady(first.pts, nowNs) ? first.pts : QUEUED_AHEAD;
    }

    /** Select and validate the receipt atomically at the native request site. */
    synchronized long captureReadyPts(long clockMs, long startMs, long limitMs, long nowNs) {
        long result = captureReadyResult(clockMs, startMs, limitMs, nowNs);
        return result < 0 ? -1 : result;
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
