package com.blackice.bc1;

import java.util.ArrayDeque;

/** Tracks scheduled decoder releases without treating a future frame as visible. */
final class PlayFrameReceipt {
    private static final int HISTORY = 16;
    private static final long MAX_CLOCK_ERROR_US = 100_000;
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

    /** Only accept a copy whose complete request-to-completion interval belongs to one release. */
    synchronized boolean sameFrameDuring(long pts, long beginNs, long endNs) {
        if (pts < 0 || endNs < beginNs) return false;
        Frame first = frameAt(beginNs);
        return first != null && first.pts == pts && first == frameAt(endNs);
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
