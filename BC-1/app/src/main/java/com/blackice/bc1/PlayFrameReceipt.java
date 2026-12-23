package com.blackice.bc1;

import java.util.ArrayDeque;

/** Tracks both scheduled presentation and Surface queue identity for decoder frames. */
final class PlayFrameReceipt {
    private static final int HISTORY = 16;
    private static final long MAX_CLOCK_ERROR_US = 100_000;
    private static final long MIN_QUEUE_SETTLE_NS = 2_000_000;
    // A per-frame stochastic effect cannot recover from naming a metadata
    // callback before that buffer reaches the Surface: adjacent grain frames
    // are intentionally unrelated. Keep smooth effects on the short handoff
    // gate, but give exact-identity captures one display-safe handoff budget.
    private static final long EXACT_QUEUE_SETTLE_NS = 12_000_000;
    // PixelCopy's native source acquisition can trail the Java request by more
    // than one display interval under emulator GPU load. Run #411 captured the
    // 700 ms Shake buffer for a request made at 634 ms even though the earlier
    // 12 ms guard still saw the 666.667 ms buffer. Cover that observed selector
    // delay without requiring identity through an arbitrarily slow GPU copy.
    private static final long COPY_SELECTION_GUARD_NS = 25_000_000;
    private static final class Frame {
        final long pts, releaseNs, queuedNs;
        Frame(long pts, long releaseNs, long queuedNs) {
            this.pts = pts;
            this.releaseNs = releaseNs;
            this.queuedNs = queuedNs;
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
            // A late callback may describe an overdue release. It cannot have
            // contributed to a capture made before the callback arrived.
            if (f.queuedNs <= nowNs && f.releaseNs <= nowNs
                    && (selected == null || f.releaseNs >= selected.releaseNs))
                selected = f;
        }
        return selected;
    }

    /** PixelCopy reads the newest buffer submitted to the Surface, including a
     * frame whose scheduled presentation time has not arrived yet. */
    private Frame queuedAt(long nowNs) {
        Frame selected = null;
        for (Frame f : frames) {
            if (f.queuedNs <= nowNs) selected = f;
        }
        return selected;
    }

    synchronized long releasedAt(long nowNs) {
        Frame frame = frameAt(nowNs);
        return frame == null ? -1 : frame.pts;
    }

    /** Name the newest Surface buffer after the metadata-to-Surface handoff.
     * Media3 normally keeps a future buffer queued throughout playback, so
     * waiting for released and queued identity deadlocks. PixelCopy reads the
     * newest queued buffer; the short settle guard avoids the callback race
     * reproduced in Run #403. */
    synchronized boolean copyStartReady(long pts, long nowNs) {
        return copyStartReady(pts, nowNs, false);
    }

    synchronized boolean copyStartReady(long pts, long nowNs, boolean exactQueueIdentity) {
        Frame visible = frameAt(nowNs);
        Frame queued = queuedAt(nowNs);
        long settleNs = exactQueueIdentity ? EXACT_QUEUE_SETTLE_NS : MIN_QUEUE_SETTLE_NS;
        return visible != null && queued != null && queued.pts == pts
                && (exactQueueIdentity
                    ? nowNs - queued.queuedNs >= settleNs
                    : queued == visible || nowNs - queued.queuedNs >= settleNs);
    }

    // Reasons a capture may not start, reported by the media QC harness. The final
    // two values remain stable even though queue identity is now validated at copy
    // completion instead of rejecting a correctly labelled future presentation.
    static final int NO_RELEASED_FRAME = -1, OUTSIDE_CLOCK_WINDOW = -2,
            RELEASE_TOO_OLD = -3, QUEUED_AHEAD = -4, QUEUE_IDENTITY_MISMATCH = -5;

    /**
     * Return the ready PTS or a negative reason, atomically at the native request site.
     * Same decision as {@link #captureReadyPts}; the returned PTS identifies the
     * newest settled Surface buffer, which may be scheduled for future display.
     */
    synchronized long captureReadyResult(long clockMs, long startMs, long limitMs, long nowNs) {
        return captureReadyResult(clockMs, startMs, limitMs, nowNs, false);
    }

    synchronized long captureReadyResult(long clockMs, long startMs, long limitMs, long nowNs,
                                          boolean exactQueueIdentity) {
        Frame visible = frameAt(nowNs);
        Frame queued = queuedAt(nowNs);
        if (visible == null || queued == null || queued.pts < 0) return NO_RELEASED_FRAME;
        if (!inWindow(queued.pts, clockMs, startMs, limitMs)) return OUTSIDE_CLOCK_WINDOW;
        return copyStartReady(queued.pts, nowNs, exactQueueIdentity) ? queued.pts : QUEUED_AHEAD;
    }

    /** Select and validate the receipt atomically at the native request site. */
    synchronized long captureReadyPts(long clockMs, long startMs, long limitMs, long nowNs) {
        long result = captureReadyResult(clockMs, startMs, limitMs, nowNs);
        return result < 0 ? -1 : result;
    }

    /** Only accept an exact copy whose complete interval belongs to one queued
     * Surface buffer. This labels PixelCopy with its actual source while still
     * rejecting a later queue during Film Grain readback. */
    synchronized boolean sameFrameDuring(long pts, long beginNs, long endNs) {
        if (pts < 0 || endNs < beginNs) return false;
        Frame first = queuedAt(beginNs);
        return first != null && first.pts == pts && first == queuedAt(endNs);
    }

    /** Reject a queue race while native readback normally selects its source.
     * Slow GPU completion alone is safe, but a RenderThread backlog can delay
     * acquisition too: run #407 returned pixels 667 ms newer than the receipt.
     * Treat completion-time queue drift beyond the existing 100 ms clock bound
     * as proof that the fixed selection estimate did not hold. */
    synchronized boolean sameFrameAtReadbackStart(long pts, long beginNs, long endNs) {
        if (pts < 0 || endNs < beginNs) return false;
        Frame first = queuedAt(beginNs);
        Frame guarded = queuedAt(Math.min(endNs, beginNs + COPY_SELECTION_GUARD_NS));
        Frame completed = queuedAt(endNs);
        return first != null && first.pts == pts && first == guarded && completed != null
                && Math.abs(completed.pts - pts) <= MAX_CLOCK_ERROR_US;
    }

    /** Per-frame stochastic effects cannot use a bounded acquisition estimate:
     * even one later Film Grain buffer is intentionally unrelated to its
     * reference. Other effects keep the bounded rule so a slow GPU completion
     * does not recreate Run #409's widespread window misses. */
    synchronized boolean sameFrameForReadback(long pts, long beginNs, long endNs,
                                               boolean exactCompletionIdentity) {
        return exactCompletionIdentity ? sameFrameDuring(pts, beginNs, endNs)
                : sameFrameAtReadbackStart(pts, beginNs, endNs);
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
