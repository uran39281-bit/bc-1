package com.blackice.bc1;

import java.util.ArrayDeque;

/**
 * Tracks scheduled decoder releases without treating a future frame as visible.
 *
 * <p>Media3 hands a frame to the surface up to 50 ms before its release time, and
 * PixelCopy of a SurfaceView reads the surface's last queued buffer. So the copied
 * buffer is identified by the last queued frame, not by the frame whose release
 * time has passed. Run 389: Film Grain Play matched neither the receipt frame
 * (12.5 RMS) nor its own proxy frame (10.9 RMS), as expected of a neighbouring
 * frame with independent grain, and the encoded frame-counter probe failed.
 */
final class PlayFrameReceipt {
    private static final int HISTORY = 16;
    private static final long MAX_CLOCK_ERROR_US = 100_000;
    private static final long COPY_START_AGE_NS = 12_000_000;
    private static final long COPY_NEXT_SLACK_NS = 15_000_000;
    /** The metadata callback runs just before the codec queues the buffer: let it land. */
    static final long QUEUE_SETTLE_NS = 6_000_000;
    static final class Frame {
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
            // The listener can report an overdue release after PixelCopy has
            // finished but before validation acquires this monitor. Reconstruct
            // both histories using only callbacks known at the queried instant.
            if (f.queuedNs <= nowNs && f.releaseNs <= nowNs
                    && (selected == null || f.releaseNs >= selected.releaseNs))
                selected = f;
        }
        return selected;
    }

    /** The last frame handed to the surface at {@code nowNs}: what PixelCopy reads. */
    private Frame queuedAt(long nowNs) {
        Frame selected = null;
        for (Frame f : frames) if (f.queuedNs <= nowNs) selected = f;
        return selected;
    }

    /** Seed a new capture attempt from a frame queued while no attempt was armed.
     * This is a scheduling hint only; the actual request still uses every receipt gate. */
    synchronized Frame latestArmCandidate(long nowNs, long startMs, long limitMs) {
        Frame latest = queuedAt(nowNs);
        if (latest == null || latest.pts < startMs * 1000L || latest.pts > limitMs * 1000L
                || nowNs - latest.releaseNs > COPY_START_AGE_NS) return null;
        return latest;
    }

    synchronized long lastQueuedPts(long nowNs) {
        Frame frame = queuedAt(nowNs);
        return frame == null ? -1 : frame.pts;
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
            if (f.queuedNs <= nowNs && f.releaseNs > nowNs
                    && f.releaseNs - nowNs < COPY_NEXT_SLACK_NS) return false;
        }
        return true;
    }

    // Reasons a capture may not start, reported by the media QC harness.
    // QUEUE_IDENTITY_MISMATCH: the last queued frame was handed over too recently
    // to be sure the surface holds it yet. Runs 381/388 rejected every copy with a
    // frame queued ahead and starved the windows; that is not done: a queued-ahead
    // frame is the identity of the copy, so it is reported, not refused.
    static final int NO_RELEASED_FRAME = -1, OUTSIDE_CLOCK_WINDOW = -2,
            RELEASE_TOO_OLD = -3, QUEUED_AHEAD = -4, QUEUE_IDENTITY_MISMATCH = -5;

    /**
     * Return the PTS of the buffer a copy started now will read, or a negative reason,
     * atomically at the native request site. Every release-timing gate still applies;
     * QUEUED_AHEAD means the next known release is inside the copy slack. Both the
     * released and the copied frame must lie in the original sample window.
     */
    synchronized long captureReadyResult(long clockMs, long startMs, long limitMs, long nowNs) {
        return captureReadyResult(frames, clockMs, startMs, limitMs, nowNs);
    }

    // Compute both identities and the future-release slack in one history scan.
    // The instance caller holds the receipt monitor for the complete decision.
    static long captureReadyResult(Iterable<Frame> history, long clockMs, long startMs,
            long limitMs, long nowNs) {
        return captureReadyResult(history, clockMs, startMs, limitMs, nowNs, null);
    }

    private static long captureReadyResult(Iterable<Frame> history, long clockMs, long startMs,
            long limitMs, long nowNs, Frame[] identities) {
        Frame first = null, copied = null;
        boolean nearRelease = false;
        for (Frame f : history) {
            if (f.queuedNs > nowNs) continue;
            copied = f;
            if (f.releaseNs <= nowNs) {
                if (first == null || f.releaseNs >= first.releaseNs) first = f;
            } else if (f.releaseNs - nowNs < COPY_NEXT_SLACK_NS) {
                nearRelease = true;
            }
        }
        if (first == null || first.pts < 0) return NO_RELEASED_FRAME;
        if (!inWindow(first.pts, clockMs, startMs, limitMs)) return OUTSIDE_CLOCK_WINDOW;
        if (nowNs - first.releaseNs > COPY_START_AGE_NS) return RELEASE_TOO_OLD;
        if (nearRelease) return QUEUED_AHEAD;
        if (copied == null || nowNs - copied.queuedNs < QUEUE_SETTLE_NS) return QUEUE_IDENTITY_MISMATCH;
        if (!inWindow(copied.pts, clockMs, startMs, limitMs)) return OUTSIDE_CLOCK_WINDOW;
        if (identities != null) { identities[0] = first; identities[1] = copied; }
        return copied.pts;
    }

    /** One fresh snapshot after native-copy preparation, including both frame identities. */
    static final class CopyStart {
        final long requestNs, pts, releasedPts;
        final Frame releasedFrame, queuedFrame;
        CopyStart(long requestNs, long pts, long releasedPts) {
            this(requestNs, pts, releasedPts, null, null);
        }
        CopyStart(long requestNs, long pts, long releasedPts, Frame releasedFrame, Frame queuedFrame) {
            this.requestNs = requestNs;
            this.pts = pts;
            this.releasedPts = releasedPts;
            this.releasedFrame = releasedFrame;
            this.queuedFrame = queuedFrame;
        }
    }

    synchronized CopyStart captureStart(long clockMs, long startMs, long limitMs,
            java.util.function.LongSupplier clock) {
        // Read time after acquiring the monitor, not before a potentially delayed lock.
        long nowNs = clock.getAsLong();
        return captureStart(frames, clockMs, startMs, limitMs, nowNs);
    }

    // The live request must name both identities, but does not need to traverse
    // the same history again under the decoder monitor after an accepted gate.
    static CopyStart captureStart(Iterable<Frame> history, long clockMs, long startMs,
            long limitMs, long nowNs) {
        Frame[] identities = new Frame[2];
        long pts = captureReadyResult(history, clockMs, startMs, limitMs, nowNs, identities);
        return new CopyStart(nowNs, pts, identities[0] == null ? -1 : identities[0].pts,
                identities[0], identities[1]);
    }

    /** Select and validate the receipt atomically at the native request site. */
    synchronized long captureReadyPts(long clockMs, long startMs, long limitMs, long nowNs) {
        long result = captureReadyResult(clockMs, startMs, limitMs, nowNs);
        return result < 0 ? -1 : result;
    }

    enum CopyState { STABLE, RELEASE_CHANGED, QUEUE_CHANGED, BOTH_CHANGED, INVALID }

    /**
     * Only accept a copy whose complete request-to-completion interval belongs to one
     * release and one queued buffer, the one named by {@code copiedPts}.
     */
    synchronized CopyState copyState(long copiedPts, long beginNs, long endNs) {
        if (copiedPts < 0 || endNs < beginNs) return CopyState.INVALID;
        Frame first = frameAt(beginNs), copied = queuedAt(beginNs);
        if (first == null || copied == null || copied.pts != copiedPts) return CopyState.INVALID;
        boolean releaseChanged = first != frameAt(endNs);
        boolean queueChanged = copied != queuedAt(endNs);
        if (releaseChanged) return queueChanged ? CopyState.BOTH_CHANGED : CopyState.RELEASE_CHANGED;
        return queueChanged ? CopyState.QUEUE_CHANGED : CopyState.STABLE;
    }

    /** Validate the actual request snapshot, not a retrospectively reconstructed PTS. */
    synchronized CopyState copyState(CopyStart start, long endNs) {
        if (start.pts < 0 || endNs < start.requestNs || start.releasedFrame == null
                || start.queuedFrame == null) return CopyState.INVALID;
        Frame first = frameAt(start.requestNs), copied = queuedAt(start.requestNs);
        // A metadata callback may sample nanoTime before acquiring the receipt
        // monitor. If it records after captureStart, the historical begin state
        // can change even when the decoder repeats the exact same PTS.
        if (first != start.releasedFrame || copied != start.queuedFrame)
            return CopyState.INVALID;
        boolean releaseChanged = first != frameAt(endNs);
        boolean queueChanged = copied != queuedAt(endNs);
        if (releaseChanged) return queueChanged ? CopyState.BOTH_CHANGED : CopyState.RELEASE_CHANGED;
        return queueChanged ? CopyState.QUEUE_CHANGED : CopyState.STABLE;
    }

    boolean sameFrameDuring(long copiedPts, long beginNs, long endNs) {
        return copyState(copiedPts, beginNs, endNs) == CopyState.STABLE;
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

    /**
     * Also look when a newly queued future buffer has settled, if the previous
     * released frame still has a safe copy-start opportunity. Waiting only for
     * the new release can miss that entire opportunity under UI contention.
     * These are wakeups, not receipts: captureReadyResult must still approve
     * the actual clock, buffer, and release timing at the native request site.
     */
    synchronized long[] captureCheckDelaysMs(long releaseNs, long nowNs) {
        long settledNs = nowNs + QUEUE_SETTLE_NS;
        long releaseDelay = armDelayMs(Math.max(releaseNs < 0 ? nowNs : releaseNs, settledNs), nowNs);
        long settleDelay = armDelayMs(settledNs, nowNs);
        if (settleDelay >= releaseDelay) return new long[] {releaseDelay};
        // Each history entry can contribute at most one earlier primary.
        // Keep all eligible releases, not just the first one after a retry gap.
        long[] delays = new long[HISTORY + 1];
        int count = 0;
        if (settleDelay < releaseDelay) {
            long checkNs = nowNs + settleDelay * 1_000_000L;
            Frame previous = frameAt(checkNs);
            if (previous != null && copyStartReady(previous.pts, checkNs)) {
                Frame copied = queuedAt(checkNs);
                if (copied != null && checkNs - copied.queuedNs >= QUEUE_SETTLE_NS)
                    delays[count++] = settleDelay;
                // Planning is deferred: a newer metadata callback can already be
                // in the history when this earlier callback's planner runs.
                // Its buffer must settle too, within the same age/slack limits.
                long delayedNs = checkNs;
                while (copied != null && delayedNs - copied.queuedNs < QUEUE_SETTLE_NS) {
                    long delayedSettle = armDelayMs(copied.queuedNs + QUEUE_SETTLE_NS, nowNs);
                    if (delayedSettle >= releaseDelay) break;
                    delayedNs = nowNs + delayedSettle * 1_000_000L;
                    if (frameAt(delayedNs) != previous || !copyStartReady(previous.pts, delayedNs)) break;
                    copied = queuedAt(delayedNs);
                    if (copied != null && delayedNs - copied.queuedNs >= QUEUE_SETTLE_NS) {
                        delays[count++] = delayedSettle;
                        break;
                    }
                }
                // Even when settlement is eligible, keep later pending releases.
            }
            // The prior callback may have arrived before this capture attempt was
            // armed (for example, during an ambiguous-copy retry). If that frame
            // releases after settlement but before the new release, recover its
            // still-valid opportunity rather than waiting for the new release.
            intermediate: for (Frame pending : frames) {
                if (pending.releaseNs <= checkNs) continue;
                long delay = armDelayMs(pending.releaseNs, nowNs);
                if (delay >= releaseDelay) continue;
                long candidateNs = nowNs + delay * 1_000_000L;
                Frame copied = queuedAt(candidateNs);
                // A deferred planner can know about a buffer that has not yet
                // settled at this intermediate release. Try its settlement
                // within the same release's original age and slack budgets.
                while (copied != null && candidateNs - copied.queuedNs < QUEUE_SETTLE_NS) {
                    delay = armDelayMs(copied.queuedNs + QUEUE_SETTLE_NS, nowNs);
                    if (delay >= releaseDelay) continue intermediate;
                    candidateNs = nowNs + delay * 1_000_000L;
                    if (frameAt(candidateNs) != pending || !copyStartReady(pending.pts, candidateNs))
                        continue intermediate;
                    copied = queuedAt(candidateNs);
                }
                Frame released = frameAt(candidateNs);
                if (released == pending && copied != null
                        && candidateNs - copied.queuedNs >= QUEUE_SETTLE_NS
                        && copyStartReady(released.pts, candidateNs)) delays[count++] = delay;
            }
        }
        delays[count++] = releaseDelay;
        java.util.Arrays.sort(delays, 0, count);
        return java.util.Arrays.copyOf(delays, count);
    }

    /**
     * One bounded recovery wake per eligible primary check. A primary wake may
     * occur just before the player clock reaches the sample window, or just
     * before the UI becomes available. Never extend the original age/slack
     * budget: this merely asks the same native-request predicate again.
     */
    long[] captureCheckDelaysWithRecoveryMs(long releaseNs, long nowNs) {
        // Timer planning is only a hint. Do not hold the live decoder receipt
        // monitor while scanning the history for primary and recovery wakes.
        // The snapshot contains immutable Frame objects; actual native capture
        // and completion still validate the original live receipt.
        return PlayReceiptPlanning.compute(this, () -> {
            PlayFrameReceipt snapshot = new PlayFrameReceipt();
            snapshot.frames.addAll(frames);
            return snapshot;
        }, snapshot -> snapshot.computeCaptureCheckDelaysWithRecoveryMs(releaseNs, nowNs));
    }

    private long[] computeCaptureCheckDelaysWithRecoveryMs(long releaseNs, long nowNs) {
        long[] primary = captureCheckDelaysMs(releaseNs, nowNs);
        long[] result = new long[primary.length * 2];
        int count = 0;
        for (int i = 0; i < primary.length; i++) {
            long delay = primary[i];
            result[count++] = delay;
            long recoveryDelay = delay + 4;
            // The earlier queue-settle wake also needs recovery, but do not
            // duplicate or cross the next primary wake or a different release.
            boolean crossedBoundary = i + 1 < primary.length && recoveryDelay >= primary[i + 1];
            long checkNs = nowNs + recoveryDelay * 1_000_000L;
            Frame released = frameAt(checkNs), copied = queuedAt(checkNs);
            // The deferred planner can already know that the next buffer will
            // still be settling at the fixed +4ms recovery wake. Move that one
            // wake to settlement, never across another primary or release.
            // More than one callback may already be in the deferred planner's
            // history. Follow each newer unsettled buffer, but keep only one
            // recovery wake. Each iteration advances to a later instant and
            // either settles the current buffer or visits a newer history entry.
            while (!crossedBoundary && copied != null && checkNs - copied.queuedNs < QUEUE_SETTLE_NS) {
                recoveryDelay = armDelayMs(copied.queuedNs + QUEUE_SETTLE_NS, nowNs);
                if (i + 1 < primary.length && recoveryDelay >= primary[i + 1]) {
                    crossedBoundary = true;
                    break;
                }
                checkNs = nowNs + recoveryDelay * 1_000_000L;
                if (frameAt(checkNs) != released) {
                    crossedBoundary = true;
                    break;
                }
                copied = queuedAt(checkNs);
            }
            Frame primaryFrame = frameAt(nowNs + delay * 1_000_000L);
            if (crossedBoundary || released == null || released != primaryFrame
                    || copied == null || !copyStartReady(released.pts, checkNs)
                    || checkNs - copied.queuedNs < QUEUE_SETTLE_NS) {
                // A late primary can precede settlement while the nominal recovery
                // is already too late or crosses a boundary. Recover only the intervening settlement,
                // not a new frame or a wider native copy-start budget.
                long primaryNs = nowNs + delay * 1_000_000L;
                Frame primaryQueue = queuedAt(primaryNs);
                if (primaryFrame == null || primaryQueue == null) continue;
                if (primaryNs - primaryQueue.queuedNs >= QUEUE_SETTLE_NS) {
                    // A late but eligible primary can have less than 4 ms of
                    // budget left. Keep one earlier recovery if the same
                    // released and queued frames still pass the original gates.
                    // Only compress a wake for the callback's own overdue release.
                    // Ordinary and intermediate release wakes retain their fixed recovery
                    // policy. A lone millisecond of remaining release age is not enough
                    // to justify another timer wake; native slack may still limit an
                    // otherwise useful recovery to one millisecond.
                    if (primaryFrame.releaseNs != releaseNs || primaryFrame.queuedNs != nowNs
                            || nowNs <= releaseNs
                            || COPY_START_AGE_NS - (primaryNs - primaryFrame.releaseNs) < 2_000_000L
                            || !copyStartReady(primaryFrame.pts, primaryNs)) continue;
                    long shortened = delay;
                    for (long candidate = delay + 3; candidate > delay; candidate--) {
                        if (i + 1 < primary.length && candidate >= primary[i + 1]) continue;
                        long candidateNs = nowNs + candidate * 1_000_000L;
                        if (frameAt(candidateNs) == primaryFrame && queuedAt(candidateNs) == primaryQueue
                                && copyStartReady(primaryFrame.pts, candidateNs)) {
                            shortened = candidate;
                            break;
                        }
                    }
                    if (shortened > delay) result[count++] = shortened;
                    continue;
                }
                long settleDelay = armDelayMs(primaryQueue.queuedNs + QUEUE_SETTLE_NS, nowNs);
                if (settleDelay <= delay || settleDelay >= recoveryDelay
                        || (i + 1 < primary.length && settleDelay >= primary[i + 1])) continue;
                long settleNs = nowNs + settleDelay * 1_000_000L;
                if (frameAt(settleNs) != primaryFrame || queuedAt(settleNs) != primaryQueue
                        || !copyStartReady(primaryFrame.pts, settleNs)) continue;
                recoveryDelay = settleDelay;
            }
            result[count++] = recoveryDelay;
        }
        return java.util.Arrays.copyOf(result, count);
    }

    /**
     * Preserve the callback-relative deadline when the arm handler is acquired
     * or the posting thread is delayed. Do not restart the original delay at
     * enqueue time. An overdue wakeup is only an immediate opportunity to check;
     * the unchanged native request-time gates may still reject it.
     */
    static long remainingArmDelayMs(long callbackNs, long plannedDelayMs, long postNs) {
        return armDelayMs(callbackNs + plannedDelayMs * 1_000_000L, postNs);
    }

    /** A millisecond Handler can fire before a nanosecond deadline because its
     * current uptime is truncated. Re-arm an early wakeup instead of losing
     * that release/queue-settle opportunity. A late wakeup still has to pass
     * every original receipt gate on the application thread. */
    static void scheduleArmCheck(long callbackNs, long plannedDelayMs,
            java.util.function.LongSupplier clock,
            java.util.function.BiConsumer<Runnable, Long> post, Runnable check) {
        Runnable wake = new Runnable() {
            @Override public void run() {
                long delay = remainingArmDelayMs(callbackNs, plannedDelayMs, clock.getAsLong());
                if (delay > 0) post.accept(this, delay);
                else check.run();
            }
        };
        // The planner already runs on the release handler. If its deadline has
        // arrived, dispatch the check now instead of joining that same queue
        // again behind unrelated planning work. Native readiness is unchanged.
        long delay = remainingArmDelayMs(callbackNs, plannedDelayMs, clock.getAsLong());
        if (delay == 0) wake.run();
        else post.accept(wake, delay);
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
