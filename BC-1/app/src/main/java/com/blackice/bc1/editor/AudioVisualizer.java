package com.blackice.bc1.editor;

import com.blackice.bc1.core.RenderPlan;

/** Source-time sampling shared by both visualizer render routes. */
public final class AudioVisualizer {
    static final long WINDOW_MS = 800;

    private AudioVisualizer() {}

    /** A visualizer is a full-width centered graphic, not a title. Do not inherit the
     * legacy text layer's upper-third position and 70% scale. */
    public static EditProject.Overlay create(String clipId,long startMs,long endMs,int color) {
        if(clipId==null || startMs<0 || endMs<=startMs)
            throw new IllegalArgumentException("Audio visualizer needs a timed source.");
        EditProject.Overlay layer=new EditProject.Overlay();
        layer.visualizerClipId=clipId;layer.visualizerStyle=0;layer.name="Audio visualizer";layer.text="";
        layer.startMs=startMs;layer.endMs=endMs;layer.color=color;
        layer.x=0;layer.y=0;layer.scale=1;
        return layer;
    }

    static EditProject.Placement placement(EditProject project, String clipId) {
        if (project == null || clipId == null) return null;
        for (EditProject.Placement placement : project.placements())
            if (clipId.equals(placement.clip.id)) return placement;
        return null;
    }

    static long sourceTime(EditProject.Placement placement, long timelineMs) {
        if (placement == null || timelineMs < placement.startMs || timelineMs >= placement.endMs)
            return -1;
        return RenderPlan.sourceTime(placement, timelineMs);
    }

    /** Samples a real decoded peak window centered on the frame's source time. */
    static float[] window(float[] peaks, long sourceMs, long durationMs, int count) {
        if (peaks == null || peaks.length == 0 || durationMs <= 0 || count < 2)
            throw new IllegalArgumentException("Audio visualizer needs decoded audio peaks.");
        float[] result = new float[count];
        if (sourceMs < 0) return result;
        long start = sourceMs - WINDOW_MS / 2;
        for (int i = 0; i < count; i++) {
            long at = start + Math.round(WINDOW_MS * i / (double) (count - 1));
            if (at < 0 || at >= durationMs) continue;
            int index = (int) Math.min(peaks.length - 1, at * peaks.length / durationMs);
            result[i] = Math.max(0, Math.min(1, peaks[index]));
        }
        return result;
    }
}
