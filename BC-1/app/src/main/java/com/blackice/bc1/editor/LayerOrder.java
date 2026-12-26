package com.blackice.bc1.editor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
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
        // A row handle moves all of its joined text clips, including locked-member checks.
        Map<Integer,List<Integer>> rows = TextRows.layout(p);
        List<Integer> sourceRow = rows.get(from), targetRow = rows.get(to);
        if (sourceRow != null && sourceRow == targetRow) return new ArrayList<>(p.overlays);
        String movingGroup = source.group != null && groups.contains(source.group) ? source.group : null;
        String targetGroup = target.group != null && groups.contains(target.group) ? target.group : null;
        if (movingGroup != null && movingGroup.equals(target.group)) return new ArrayList<>(p.overlays);
        // A mixed group is represented by several different row kinds. Expanding it avoids moving
        // only its overlay members while implying that its video/audio members moved with them.
        if (movingGroup != null) for (EditProject.Clip c : p.clips)
            if (movingGroup.equals(c.group)) throw new IllegalArgumentException("Expand this group before reordering its individual layers.");

        List<EditProject.Overlay> moving = new ArrayList<>();
        List<EditProject.Overlay> remaining = new ArrayList<>();
        boolean above = (targetRow == null ? to : targetRow.get(0))
                > (sourceRow == null ? from : sourceRow.get(0));
        int first = Math.min(from, to), last = Math.max(from, to), insertion = -1;
        for (int i = 0; i < p.overlays.size(); i++) {
            EditProject.Overlay o = p.overlays.get(i);
            boolean selected = sourceRow != null ? rows.get(i) == sourceRow
                    : movingGroup == null ? o == source : movingGroup.equals(o.group);
            boolean destination = targetRow != null ? rows.get(i) == targetRow
                    : targetGroup == null ? o == target : targetGroup.equals(o.group);
            if (selected || destination) {
                first = Math.min(first, i); last = Math.max(last, i);
            }
            if (destination && (insertion < 0 || above)) insertion = remaining.size() + (above ? 1 : 0);
            (selected ? moving : remaining).add(o);
        }
        for (int i = first; i <= last; i++) if (p.overlays.get(i).locked)
            throw new IllegalArgumentException("Unlock the layers between these positions to reorder them.");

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

    /**
     * A vertical body drag preserves time. A free range accepts a single clip. If two
     * independent rows overlap, reorder the rows instead of rippling or overwriting media.
     * Occupied main-sequence ranges are protected because their timing is sequential.
     */
    public static String clipMoveReason(EditProject p, int index, int target) {
        if (index < 0 || index >= p.clips.size() || target < 0 || target >= EditProject.TRACK_COUNT)
            return "Choose a timeline clip and destination.";
        int source = p.clips.get(index).track;
        if (source == target) return "The clip is already on this layer.";
        if (EditProject.audioTrack(source) != EditProject.audioTrack(target))
            return "Move video between visual layers and sound between audio layers.";
        for (int i = Math.min(source, target); i <= Math.max(source, target); i++)
            if (p.tracks[i].locked) return "Unlock the layers between these positions to move this clip.";
        if (!clipFits(p,index,target)) {
            if (source == 0 || target == 0) return "Choose an empty range to move a main-sequence clip.";
            for (int i = 0; i < p.clips.size(); i++) if (i != index && p.clips.get(i).track == source)
                return "This range is occupied. Use the row handle to move the whole layer.";
        }
        return null;
    }

    public static boolean clipFits(EditProject p, int index, int target) {
        EditProject.Placement at = p.placements().get(index);
        return LayerOps.free(p, target, at.startMs, at.endMs, index);
    }

    /** Called within the editor's snapshot transaction. Return the moved clip's updated selection. */
    public static int moveClip(EditProject p, int index, int target) {
        String problem = clipMoveReason(p, index, target);
        if (problem != null) throw new IllegalArgumentException(problem);
        EditProject.Placement at = p.placements().get(index);
        if (!clipFits(p, index, target)) {
            moveTrack(p, at.clip.track, target);
            return index;
        }
        // Two independent rows never need to rebuild the main sequence or its transitions.
        if (target != 0 && at.clip.track != 0) {
            p.setPlacement(index, target, at.startMs);
            return index;
        }
        int moved = TimelineEdits.place(p, index, target, at.startMs);
        if (p.placements().get(moved).startMs != at.startMs)
            throw new IllegalArgumentException("That position would change the clip's timing.");
        return moved;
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
