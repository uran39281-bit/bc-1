package com.blackice.bc1.core;

import com.blackice.bc1.editor.EditProject;

/** Source timeline interval [start, end), rendered on a zero-based output clock. */
public final class ExportSpan {
    public final long startMs, endMs;
    public final boolean selected;

    private ExportSpan(long start, long end, boolean selected) {
        this.startMs = start;
        this.endMs = end;
        this.selected = selected;
    }

    public static boolean valid(long duration, long start, long end) {
        return start >= 0 && end <= duration && end > start && end - start >= EditProject.MIN_CLIP_MS;
    }

    public static ExportSpan of(long duration, long start, long end) {
        if (start == -1 && end == -1) return new ExportSpan(0, duration, false);
        if (!valid(duration, start, end))
            throw new IllegalArgumentException("Set In and Out at least 0.10 seconds apart inside the timeline.");
        return new ExportSpan(start, end, true);
    }

    public long durationMs() { return endMs - startMs; }
    public long sourceMs(long frame, int fps) { return startMs + FrameClock.sampleTimeMs(frame, fps); }
}
