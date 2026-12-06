package com.blackice.bc1.editor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/** Validated stacking edits. Reuses the saved overlay order and track IDs; no document migration. */
public final class LayerOrder {
    private LayerOrder() { }

    /**
     * A collapsed overlay group moves as one block, preserving its internal order. Expanded groups
     * expose their members individually. Locks are barriers, including locks inside collapsed groups.
     * Validation builds a new list first, so rejection never leaves a partially reordered document.
     */
    private static List<EditProject.Overlay> planned(EditProject p, int from, int to, Set<String> collapsed) {
        if (from < 0 || to < 0 || from >= p.overlays.size() || to >= p.overlays.size())
            throw new IllegalArgumentException("Select a text, shape or image layer.");
        if (from == to) return new ArrayList<>(p.overlays);
        Set<String> groups = collapsed == null ? Collections.emptySet() : collapsed;
        EditProject.Overlay source = p.overlays.get(from), target = p.overlays.get(to);
        String movingGroup = source.group != null && groups.contains(source.group) ? source.group : null;
        String targetGroup = target.group != null && groups.contains(target.group) ? target.group : null;
        if (movingGroup != null && movingGroup.equals(target.group)) return new ArrayList<>(p.overlays);
        // A mixed group is represented by several different row kinds. Expanding it avoids moving
        // only its overlay members while implying that its video/audio members moved with them.
        if (movingGroup != null) for (EditProject.Clip c : p.clips)
            if (movingGroup.equals(c.group)) throw new IllegalArgumentException("Expand this group before reordering its individual layers.");

        List<EditProject.Overlay> moving = new ArrayList<>();
        List<EditProject.Overlay> remaining = new ArrayList<>();
        int first = Math.min(from, to), last = Math.max(from, to);
        for (int i = 0; i < p.overlays.size(); i++) {
            EditProject.Overlay o = p.overlays.get(i);
            boolean selected = movingGroup == null ? o == source : movingGroup.equals(o.group);
            if (selected || targetGroup != null && targetGroup.equals(o.group)) {
                first = Math.min(first, i); last = Math.max(last, i);
            }
            (selected ? moving : remaining).add(o);
        }
        for (int i = first; i <= last; i++) if (p.overlays.get(i).locked)
            throw new IllegalArgumentException("Unlock the layers between these positions to reorder them.");

        boolean above = to > from;
        int insertion = -1;
        for (int i = 0; i < remaining.size(); i++) {
            EditProject.Overlay o = remaining.get(i);
            if (targetGroup == null ? o == target : targetGroup.equals(o.group)) {
                if (insertion < 0 || above) insertion = i + (above ? 1 : 0);
            }
        }
        if (insertion < 0) return new ArrayList<>(p.overlays);
        remaining.addAll(insertion, moving);
        return remaining;
    }

    /** Null means the drop can change stacking order; otherwise the reason is suitable for the UI. */
    public static String overlayReason(EditProject p, int from, int to, Set<String> collapsed) {
        try {
            return planned(p, from, to, collapsed).equals(p.overlays) ? "The layer is already at that position." : null;
        } catch (IllegalArgumentException e) { return e.getMessage(); }
    }

    public static boolean canMoveOverlay(EditProject p, int from, int to, Set<String> collapsed) {
        return overlayReason(p, from, to, collapsed) == null;
    }

    /** Returns the source layer's new index, retaining every object, ID, transform and keyframe. */
    public static int moveOverlay(EditProject p, int from, int to, Set<String> collapsed) {
        List<EditProject.Overlay> order = planned(p, from, to, collapsed);
        EditProject.Overlay source = p.overlays.get(from);
        p.overlays.clear(); p.overlays.addAll(order);
        return p.overlays.indexOf(source);
    }

    public static String trackReason(EditProject p, int from, int to) {
        if (from <= 0 || to <= 0 || from >= EditProject.TRACK_COUNT || to >= EditProject.TRACK_COUNT
                || EditProject.audioTrack(from) != EditProject.audioTrack(to))
            return "Reorder within video layers or within audio layers. The main sequence stays at the bottom.";
        if (from == to) return "The layer is already at that position.";
        for (int i = Math.min(from, to); i <= Math.max(from, to); i++) if (p.tracks[i].locked)
            return "Unlock the layers between these positions to reorder them.";
        return null;
    }

    /** Moving whole tracks retains every clip's timeline placement, effects and track settings. */
    public static void moveTrack(EditProject p, int from, int to) {
        String problem = trackReason(p, from, to);
        if (problem != null) throw new IllegalArgumentException(problem);
        p.validate();
        int step = to > from ? 1 : -1;
        for (int track = from; track != to; track += step) LayerOps.swapTracks(p, track, track + step);
    }
}
