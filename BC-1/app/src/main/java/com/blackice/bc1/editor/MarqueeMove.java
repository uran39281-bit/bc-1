package com.blackice.bc1.editor;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/** One signed time offset for the whole selection. Never ripple an unselected clip. */
public final class MarqueeMove {
    private MarqueeMove() {}

    public static void move(EditProject p, Collection<Integer> clips, Collection<Integer> overlays, long deltaMs) {
        if (deltaMs == 0) return;
        Set<Integer> media = new HashSet<>(clips), layers = new HashSet<>(overlays);
        if (media.isEmpty() && layers.isEmpty()) throw new IllegalArgumentException("Select a clip or layer to move.");
        for (int i : media) {
            if (i < 0 || i >= p.clips.size()) throw new IllegalArgumentException("Select the clips again.");
            if (LayerOps.locked(p, i)) throw new IllegalArgumentException("Unlock the selected tracks before moving them.");
        }
        for (int i : layers) {
            if (i < 0 || i >= p.overlays.size()) throw new IllegalArgumentException("Select the layers again.");
            EditProject.Overlay o = p.overlays.get(i);
            if (o.locked) throw new IllegalArgumentException("Unlock the selected layers before moving them.");
            checkRange(o.startMs, o.endMs, deltaMs);
        }

        // A main clip stores the gap from its predecessor. Change only the two
        // boundaries of each selected run, including the next stationary clip.
        long[] before = new long[p.clips.size()];
        long[] after = new long[before.length];
        int previous = -1;
        boolean movingPrevious = false;
        for (EditProject.Placement at : p.placements()) {
            int i = at.index;
            EditProject.Clip c = at.clip;
            boolean moving = media.contains(i);
            if (moving) checkRange(at.startMs, at.endMs, deltaMs);
            if (c.track != 0) {
                before[i] = c.startMs;
                after[i] = moving ? c.startMs + deltaMs : c.startMs;
                continue;
            }
            before[i] = after[i] = c.gapMs;
            if (moving != movingPrevious) {
                long gap = c.gapMs + (moving ? deltaMs : -deltaMs);
                if (previous >= 0 && (gap == 0 || c.gapMs == 0)) {
                    EditProject.Clip left = p.clips.get(previous);
                    if (left.transition >= 0 && left.transitionMs > 0)
                        throw new IllegalArgumentException("Move both clips on either side of the transition together.");
                }
                if (gap < 0) throw new IllegalArgumentException("Leave room for the other main clips.");
                after[i] = gap;
            }
            previous = i;
            movingPrevious = moving;
        }

        // Keep the original layer objects alive, even when track validation fails.
        apply(p, after, layers, deltaMs);
        try {
            p.validate();
        } catch (RuntimeException error) {
            apply(p, before, layers, -deltaMs);
            throw error;
        }
    }

    private static void checkRange(long start, long end, long delta) {
        if (delta < -start) throw new IllegalArgumentException("The selection cannot move before zero.");
        if (delta > Long.MAX_VALUE - end) throw new IllegalArgumentException("Choose a smaller time offset.");
    }

    private static void apply(EditProject p, long[] times, Set<Integer> layers, long delta) {
        for (int i = 0; i < times.length; ++i) {
            EditProject.Clip c = p.clips.get(i);
            if (c.track == 0) c.gapMs = times[i];
            else c.startMs = times[i];
        }
        for (int i : layers) {
            EditProject.Overlay o = p.overlays.get(i);
            o.startMs += delta;
            o.endMs += delta;
        }
    }
}
