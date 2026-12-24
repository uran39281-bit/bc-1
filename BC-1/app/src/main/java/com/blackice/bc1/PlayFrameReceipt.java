package com.blackice.bc1;

import java.util.ArrayDeque;

/** Tracks scheduled presentation and visible Surface identity for decoder frames. */
final class PlayFrameReceipt {
    private static final int HISTORY = 16;
    private static final long MAX_CLOCK_ERROR_US = 100_000;
    // A Media3 release timestamp schedules a buffer for the display pipeline;
    // it does not prove SurfaceFlinger has latched that buffer yet. Run #561's
    // encoded-frame probe observed the prior frame in both PixelCopy and the
    // compositor at 6 ms after the scheduled release. One 60 Hz display period
    // keeps the receipt on the previously visible buffer until that handoff.
    private static final long SURFACE_LATCH_GUARD_NS = 17_000_000;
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

    private Frame surfaceFrameAt(long nowNs) {
        return frameAt(nowNs - SURFACE_LATCH_GUARD_NS);
    }

    /** Newest metadata callback known at an instant. This is diagnostic state,
     * not proof that the scheduled frame is visible. */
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

    /** A copy is ready only when its scheduled release is visible. Run #558's
     * encoded counter proved that a future metadata callback did not replace
     * the released frame in Play, the compositor, the prepared proxy or export. */
    synchronized boolean copyStartReady(long pts, long nowNs) {
        return copyStartReady(pts, nowNs, false);
    }

    synchronized boolean copyStartReady(long pts, long nowNs, boolean exactQueueIdentity) {
        Frame visible = surfaceFrameAt(nowNs);
        return visible != null && visible.pts == pts;
    }

    // Reasons a capture may not start, reported by the media QC harness. The final
    // two values remain stable even though queue identity is now validated at copy
    // completion instead of rejecting a correctly labelled future presentation.
    static final int NO_RELEASED_FRAME = -1, OUTSIDE_CLOCK_WINDOW = -2,
            RELEASE_TOO_OLD = -3, QUEUED_AHEAD = -4, QUEUE_IDENTITY_MISMATCH = -5;

    /**
     * Return the ready PTS or a negative reason, atomically at the native request site.
     * Same decision as {@link #captureReadyPts}; the returned PTS identifies the
     * currently released Surface frame.
     */
    synchronized long captureReadyResult(long clockMs, long startMs, long limitMs, long nowNs) {
        return captureReadyResult(clockMs, startMs, limitMs, nowNs, false);
    }

    synchronized long captureReadyResult(long clockMs, long startMs, long limitMs, long nowNs,
                                          boolean exactQueueIdentity) {
        Frame visible = surfaceFrameAt(nowNs);
        if (visible == null || visible.pts < 0) return NO_RELEASED_FRAME;
        if (!inWindow(visible.pts, clockMs, startMs, limitMs)) return OUTSIDE_CLOCK_WINDOW;
        return visible.pts;
    }

    /** Select and validate the receipt atomically at the native request site. */
    synchronized long captureReadyPts(long clockMs, long startMs, long limitMs, long nowNs) {
        long result = captureReadyResult(clockMs, startMs, limitMs, nowNs);
        return result < 0 ? -1 : result;
    }

    /** Frame-sensitive geometry needs the same native-buffer corroboration as
     * stochastic effects, even when effect strength itself is static.
     * Motion Tile drifts in source time: run 576 captured frame 16 but named
     * frame 12 (400000 us). Run 575 similarly mislabeled Zoom Pulse by two
     * frames. Both encoded routes matched their fixed-time reference.
     * Run 584 Skew Y trim/seek/resume captured decoded frame 63 but
     * labelled it 47, although both the prepared proxy and export were
     * correct at frame 47. All transform keyframes need that same guard. */
    static boolean requiresHeldConfirmation(String caseId) {
        return caseId.startsWith("effect/42/") || caseId.startsWith("effect/8/")
                || caseId.startsWith("effect/37/") || caseId.startsWith("effect/81/")
                || caseId.startsWith("motion-lab/") || caseId.startsWith("keyframe/");
    }

    /** Only accept an exact copy whose complete interval belongs to one visible
     * Surface frame. Future metadata cannot invalidate a frame before release. */
    synchronized boolean sameFrameDuring(long pts, long beginNs, long endNs) {
        if (pts < 0 || endNs < beginNs) return false;
        Frame first = surfaceFrameAt(beginNs);
        return first != null && first.pts == pts && first == surfaceFrameAt(endNs);
    }

    /** Reject a queue race while native readback normally selects its source.
     * Slow GPU completion alone is safe, but a RenderThread backlog can delay
     * acquisition too: run #407 returned pixels 667 ms newer than the receipt.
     * Treat completion-time queue drift beyond the existing 100 ms clock bound
     * as proof that the fixed selection estimate did not hold. */
    synchronized boolean sameFrameAtReadbackStart(long pts, long beginNs, long endNs) {
        if (pts < 0 || endNs < beginNs) return false;
        Frame first = surfaceFrameAt(beginNs);
        Frame guarded = surfaceFrameAt(Math.min(endNs, beginNs + COPY_SELECTION_GUARD_NS));
        Frame completed = surfaceFrameAt(endNs);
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

    /** Name the Surface buffer an exact PixelCopy readback actually acquired.
     *
     * PixelCopy can select a released buffer that is newer than the frame
     * SurfaceFlinger had latched when Java submitted the request. Run #570's
     * independently encoded frame counter observed exactly that: Play pixels
     * were two frames newer than the request-time receipt. The request must
     * still begin on the named visible frame, and the selected completion
     * buffer must stay inside the existing clock-error bound. */
    synchronized long exactReadbackPts(long requestedPts, long beginNs, long endNs) {
        if (requestedPts < 0 || endNs < beginNs) return -1;
        Frame requested = surfaceFrameAt(beginNs);
        if (requested == null || requested.pts != requestedPts) return -1;
        // Do not apply the compositor latch guard here. PixelCopy reads from
        // the Surface queue and may acquire a released buffer before that
        // buffer becomes the independently captured compositor screenshot.
        Frame acquired = frameAt(endNs);
        if (acquired == null
                || Math.abs(acquired.pts - requestedPts) > MAX_CLOCK_ERROR_US) return -1;
        return acquired.pts;
    }

    /** Identify a buffer during a second readback of the held Surface.
     * Completion time alone cannot identify the running copy: native PixelCopy
     * may retrieve a queued buffer before its scheduled presentation. Require
     * the newest queued frame to be settled at both ends of confirmation, with
     * no intervening queue change (including duplicate PTS callbacks). */
    synchronized long settledReadbackPts(long requestedPts, long beginNs, long endNs) {
        if (requestedPts < 0 || endNs < beginNs) return -1;
        Frame settled = queuedAt(beginNs);
        if (settled == null || settled != queuedAt(endNs)
                || settled != surfaceFrameAt(beginNs) || settled != surfaceFrameAt(endNs)
                || Math.abs(settled.pts - requestedPts) > MAX_CLOCK_ERROR_US) return -1;
        return settled.pts;
    }

    /** Only the original running copy is evidence. A matching independent
     * held copy corroborates its identity; unequal pixels are a timing
     * rejection, never a candidate to score against the render reference. */
    synchronized long confirmedReadbackPts(long requestedPts, long beginNs, long endNs,
                                           boolean samePixels) {
        return samePixels ? settledReadbackPts(requestedPts, beginNs, endNs) : -1;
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
