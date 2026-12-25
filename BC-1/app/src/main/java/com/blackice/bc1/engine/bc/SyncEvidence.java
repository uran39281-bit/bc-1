package com.blackice.bc1.engine.bc;

import com.blackice.bc1.core.AudioPlan;
import com.blackice.bc1.core.ExportSpan;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.TreeSet;

/** Bounded, export-relative checkpoints. Only the final mix is compared, never the user's source onsets. */
final class SyncEvidence {
    static final int PER_MS = 48;
    static final int MARGIN = 120 * PER_MS;
    static final int TOLERANCE = 4 * PER_MS;
    static final int MAX_LATE = 80 * PER_MS;
    static final int MAX_EDGES = 6;
    final long durationMs;
    final List<Window> windows = new ArrayList<>();

    static final class Window {
        final long atMs, startMs;
        final float[] reference;
        private final BitSet captured = new BitSet();
        Window(long atMs, long durationMs) {
            this.atMs = atMs;
            long width = Math.min(durationMs, 300);
            startMs = Math.max(0, Math.min(durationMs - width, atMs - width / 2));
            reference = new float[(int)width * PER_MS * 2];
        }
        void markComplete() { captured.set(0, reference.length / 2); }
        boolean complete() { return captured.nextClearBit(0) >= reference.length / 2; }
        void reset() { Arrays.fill(reference, 0f); captured.clear(); }
        boolean audible() {
            double energy = 0;
            for (float x : reference) energy += x*x;
            return energy > reference.length * 1e-8;
        }
    }

    /** Checkpoints use the actual Part 2 export plan, not source trim or absolute timeline clocks. */
    static SyncEvidence forPlan(AudioPlan plan, ExportSpan span) {
        if (plan.segments.isEmpty()) return null;
        long[] edges = new long[2 * plan.segments.size()];
        int n = 0;
        for (AudioPlan.Segment segment : plan.segments) {
            edges[n++] = segment.timelineStartMs - span.startMs;
            edges[n++] = segment.timelineEndMs() - span.startMs;
        }
        return new SyncEvidence(span.durationMs(), edges);
    }

    SyncEvidence(long durationMs, long[] edges) {
        if (durationMs <= 0) throw new IllegalArgumentException("Empty export");
        this.durationMs = durationMs;
        TreeSet<Long> internal = new TreeSet<>();
        for (long t : edges) if (t > 0 && t < durationMs) internal.add(t);
        Long[] times = internal.toArray(new Long[0]);
        // Spread the budget across the edit, even on projects with looping music.
        int count = Math.min(MAX_EDGES, times.length);
        for (int i = 0; i < count; i++) add(times[i * (times.length - 1) / Math.max(1, count - 1)]);
        add(0); add(durationMs / 2); add(durationMs - 1);
        windows.sort((a,b) -> Long.compare(a.startMs, b.startMs));
    }

    private void add(long atMs) {
        Window next = new Window(atMs, durationMs);
        for (Window w : windows) if (Math.abs(w.startMs - next.startMs) < 80) return;
        windows.add(next);
    }

    /** A retried AAC pass must not retain any PCM from the abandoned attempt. */
    void resetCapture() { for (Window w : windows) w.reset(); }

    long firstIncompleteMs() {
        for (Window w : windows) if (!w.complete()) return w.atMs;
        return -1;
    }

    // Called on mixer blocks, including any partial blocks at the range edges.
    void capture(long firstFrame, float[] stereo, int frames) {
        for (Window w : windows) {
            long base = w.startMs * PER_MS;
            long from = Math.max(firstFrame, base);
            long to = Math.min(firstFrame + frames, base + w.reference.length / 2);
            if (from < to) {
                System.arraycopy(stereo, 2 * (int)(from - firstFrame),
                        w.reference, 2 * (int)(from - base), 2 * (int)(to - from));
                w.captured.set((int)(from - base), (int)(to - base));
            }
        }
    }

    static final class Measurement {
        final int[] lags;
        final int count, lag;
        final long markerMs, uncertainMs;
        final boolean consistent;
        Measurement(int[] lags, int count, int lag, long markerMs, long uncertainMs, boolean consistent) {
            this.lags = lags.clone();
            this.count = count;
            this.lag = lag;
            this.markerMs = markerMs;
            this.uncertainMs = uncertainMs;
            this.consistent = consistent;
        }
        boolean aligned() {
            if (!consistent) return false;
            for (int value : lags) {
                if (value != SyncMatcher.UNKNOWN && Math.abs(value) > TOLERANCE) return false;
            }
            return true;
        }
        boolean correctable() {
            if (!consistent) return false;
            for (int value : lags) {
                if (value != SyncMatcher.UNKNOWN && (value <= TOLERANCE || value > MAX_LATE)) return false;
            }
            return true;
        }
        /** Recheck the union of all previously measurable anchors, not just the finished MP4. */
        boolean verifiesCorrection(Measurement preflight, Measurement before) {
            return preflight != null && before != null && verifies(preflight) && verifies(before);
        }

        boolean verifies(Measurement before) {
            if (!aligned() || lags.length != before.lags.length) return false;
            for (int i=0; i<lags.length; i++) {
                if (before.lags[i] == SyncMatcher.CONFLICT) return false;
                if (before.lags[i] != SyncMatcher.UNKNOWN &&
                        (lags[i] == SyncMatcher.UNKNOWN || Math.abs(lags[i]) > TOLERANCE)) return false;
            }
            return true;
        }
    }

    /** Both independent reads must agree at the same separated timeline checkpoints. */
    boolean corroborates(Measurement preflight, Measurement completed) {
        if (preflight == null || completed == null || !preflight.correctable()
                || !completed.correctable() || preflight.lags.length != windows.size()
                || completed.lags.length != windows.size()
                || Math.abs(preflight.lag - completed.lag) > PER_MS) return false;
        long first = -1, last = -1;
        int common = 0, min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
        for (int i = 0; i < windows.size(); i++) {
            int a = preflight.lags[i], b = completed.lags[i];
            // The union must agree, including anchors measured by only one read.
            if (a != SyncMatcher.UNKNOWN) { min = Math.min(min, a); max = Math.max(max, a); }
            if (b != SyncMatcher.UNKNOWN) { min = Math.min(min, b); max = Math.max(max, b); }
            if (a == SyncMatcher.UNKNOWN || b == SyncMatcher.UNKNOWN) continue;
            if (Math.abs(a - b) > PER_MS) return false;
            if (common++ == 0) first = windows.get(i).startMs;
            last = windows.get(i).startMs;
        }
        return common >= 2 && max - min <= PER_MS && last - first >= Math.max(300, durationMs / 8);
    }

    Measurement assess(int[] lags) {
        if (lags.length != windows.size()) throw new IllegalArgumentException("Missing sync checkpoints");
        int[] known = new int[lags.length];
        long first = -1, last = -1, marker = -1, uncertain = -1, conflict = -1;
        int n = 0, worst = 0;
        for (int i=0; i<lags.length; i++) {
            Window w = windows.get(i);
            if (lags[i] == SyncMatcher.CONFLICT) {
                if (conflict < 0) conflict = w.atMs;
                continue;
            }
            if (lags[i] == SyncMatcher.UNKNOWN) {
                if (uncertain < 0 && w.audible()) uncertain = w.atMs;
                continue;
            }
            known[n++] = lags[i];
            if (first < 0) first = w.startMs;
            last = w.startMs;
            if (marker < 0 || Math.abs(lags[i]) > worst) {
                worst = Math.abs(lags[i]);
                marker = w.atMs;
            }
        }
        Arrays.sort(known, 0, n);
        // A local slip, progressive drift or a lone peak must never shift the whole soundtrack.
        boolean reliable = conflict < 0 && n >= 2 && last - first >= Math.max(300, durationMs / 8)
                && known[n-1] - known[0] <= PER_MS;
        int lag = n == 0 ? SyncMatcher.UNKNOWN : known[n / 2];
        if (worst <= TOLERANCE && uncertain >= 0) marker = uncertain;
        if (conflict >= 0) marker = conflict;
        return new Measurement(lags,n,lag,Math.max(0,marker),uncertain,reliable);
    }
}
