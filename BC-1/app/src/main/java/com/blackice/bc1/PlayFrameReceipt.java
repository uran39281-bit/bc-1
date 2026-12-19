package com.blackice.bc1;

import java.util.ArrayDeque;

/**
 * Tracks decoder frames for Play captures. Media3 reports each frame just before
 * queueing it to the Surface, up to ~50 ms ahead of its scheduled release, and
 * PixelCopy of a Surface reads the last queued buffer. A copy is attributed to a
 * frame only when that frame is both the last queued and the released one for the
 * whole copy: no later frame may be queued at its start or during it.
 */
final class PlayFrameReceipt {
    private static final int HISTORY = 16;
    private static final long MAX_CLOCK_ERROR_US = 100_000;
    private static final long COPY_START_AGE_NS = 12_000_000;
    private static final class Frame {
        final long pts, releaseNs, queuedNs;
        Frame(long pts, long releaseNs, long queuedNs) {
            this.pts = pts; this.releaseNs = releaseNs; this.queuedNs = queuedNs;
        }
    }
    private final ArrayDeque<Frame> frames = new ArrayDeque<>();

    synchronized void record(long pts, long releaseNs, long callbackNs) {
        // Media3 TIME_UNSET is negative: immediate release, not a future timestamp.
        frames.addLast(new Frame(pts, releaseNs < 0 ? callbackNs : releaseNs, callbackNs));
        while (frames.size() > HISTORY) frames.removeFirst();
    }

    private Frame frameAt(long nowNs) {
        Frame selected = null;
        for (Frame f : frames) {
            if (f.queuedNs <= nowNs && f.releaseNs <= nowNs
                    && (selected == null || f.releaseNs >= selected.releaseNs))
                selected = f;
        }
        return selected;
    }

    synchronized long releasedAt(long nowNs) {
        Frame frame = frameAt(nowNs);
        return frame == null ? -1 : frame.pts;
    }

    /** Start a native copy just after a release, and never while a later frame is already queued. */
    synchronized boolean copyStartReady(long pts, long nowNs) {
        Frame first = frameAt(nowNs);
        if (first == null || first.pts != pts || nowNs - first.releaseNs > COPY_START_AGE_NS) return false;
        for (Frame f : frames) {
            // Run 377: a frame queued for a later release is what PixelCopy reads.
            if (f.releaseNs > nowNs || f.queuedNs > nowNs) return false;
        }
        return true;
    }

    /** Select and validate the receipt atomically at the native request site. */
    synchronized long captureReadyPts(long clockMs, long startMs, long limitMs, long nowNs) {
        long pts = releasedAt(nowNs);
        return inWindow(pts, clockMs, startMs, limitMs) && copyStartReady(pts, nowNs) ? pts : -1;
    }

    /**
     * Only accept a copy whose complete request-to-completion interval belongs to one
     * frame, both released and last queued. Any frame reported after the request, or
     * still awaiting release at it, may have been queued before the copy read the
     * Surface and is rejected, whatever its release time. Reports strictly after
     * completion cannot have queued a buffer during this copy.
     */
    synchronized boolean sameFrameDuring(long pts, long beginNs, long endNs) {
        if (pts < 0 || endNs < beginNs) return false;
        Frame first = frameAt(beginNs);
        if (first == null || first.pts != pts || first != frameAt(endNs)) return false;
        for (Frame f : frames) {
            if (f.queuedNs <= endNs && (f.queuedNs > beginNs || f.releaseNs > beginNs)) return false;
        }
        return true;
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
