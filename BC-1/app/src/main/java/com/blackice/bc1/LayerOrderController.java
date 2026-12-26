package com.blackice.bc1;

import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.LayerOrder;
import com.blackice.bc1.editor.TextRows;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Shared policy for layer buttons, accessible actions and timeline drag handles. */
final class LayerOrderController {
    private LayerOrderController() { }

    static boolean available(EditorActivity a) {
        return !a.uiLocked && !a.loading && !a.importing && !a.captionApplying && !a.exporting();
    }

    /** Preserve the six idle phone lanes (including Music), then offer an empty
     * destination as soon as the usual visual or audio lanes fill up. Keep
     * locked tracks visible so a drag never silently crosses a hidden lock. */
    static void appendTracks(List<int[]> rows, EditProject project, boolean portrait) {
        boolean[] used = new boolean[EditProject.TRACK_COUNT];
        for (EditProject.Clip clip : project.clips) used[clip.track] = true;
        int freeVisual = -1, freeAudio = -1;
        for (int i = 1; i < used.length; i++) {
            if (used[i] || project.tracks[i].locked) continue;
            if (EditProject.audioTrack(i)) {
                if (freeAudio < 0) freeAudio = i;
            } else if (freeVisual < 0) freeVisual = i;
        }
        for (int i = EditProject.LAST_LAYER; i >= 0; i--) {
            if (used[i] || project.tracks[i].locked || i == 0 || i == freeVisual || (portrait && i <= 3))
                rows.add(new int[]{0, i});
        }
        for (int i = EditProject.AUDIO_FIRST; i <= EditProject.AUDIO_LAST; i++) {
            if (used[i] || project.tracks[i].locked || i == freeAudio)
                rows.add(new int[]{0, i});
        }
    }

    private static String reason(EditorActivity a, int[] from, int[] to) {
        if (from == null || to == null || from[0] != to[0] || from[0] == 2)
            return "Move text, shape and image layers within their visual stack; audio stays on audio tracks.";
        return from[0] == 1
                ? LayerOrder.overlayReason(a.project, from[1], to[1], a.collapsedGroups)
                : LayerOrder.trackReason(a.project, from[1], to[1]);
    }

    static boolean canReorder(EditorActivity a, int[] from, int[] to) {
        return available(a) && reason(a, from, to) == null;
    }

    static boolean canDrag(EditorActivity a, int[] row) {
        if (!available(a) || row == null) return false;
        for (int[] target : a.layerRows()) if (canReorder(a, row, target)) return true;
        return false;
    }

    private static int[] neighbor(EditorActivity a, int[] row, boolean up) {
        if (row == null || row[0] == 2) return null;
        List<int[]> rows = a.layerRows();
        // Traverse visible lanes, skipping hidden gaps in the array of track numbers.
        if (row[0] == 0) {
            for (int i = 0; i < rows.size(); i++) if (rows.get(i)[0] == 0 && rows.get(i)[1] == row[1]) {
                int next = i + (up ? -1 : 1);
                return next >= 0 && next < rows.size() ? rows.get(next) : null;
            }
            return null;
        }
        if (row[1] < 0 || row[1] >= a.project.overlays.size()) return null;
        Map<Integer,List<Integer>> shared = TextRows.layout(a.project);
        rows.removeIf(r -> r[0] == 1 && shared.containsKey(r[1]) && shared.get(r[1]).get(0) != r[1]);
        int visible = shared.containsKey(row[1]) ? shared.get(row[1]).get(0) : row[1];
        String group = a.project.overlays.get(row[1]).group;
        for (int i = 0; i < rows.size(); i++) if (rows.get(i)[0] == row[0]
                && (rows.get(i)[1] == visible || group != null && a.collapsedGroups.contains(group)
                && group.equals(a.project.overlays.get(rows.get(i)[1]).group))) {
            int next = i + (up ? -1 : 1);
            return next >= 0 && next < rows.size() ? rows.get(next) : null;
        }
        return null;
    }

    static boolean canMoveSelection(EditorActivity a, boolean up) {
        if (!available(a) || a.multiCount() > 1) return false;
        if (a.overlay() != null) return canMoveRow(a, new int[]{1, a.selectedOverlay}, up);
        if (a.clip() == null) return false;
        int[] to = neighbor(a, new int[]{0, a.clip().track}, up);
        return to != null && to[0] == 0 && LayerOrder.clipMoveReason(a.project, a.selected, to[1]) == null;
    }

    static void moveSelection(EditorActivity a, boolean up) {
        if (!canMoveSelection(a, up)) { a.tell("Choose a single layer with an available destination."); return; }
        if (a.overlay() != null) { moveRow(a, new int[]{1, a.selectedOverlay}, up); return; }
        int[] to = neighbor(a, new int[]{0, a.clip().track}, up);
        moveClip(a, a.selected, to[1]);
    }

    static void joinText(EditorActivity a, int index, int target) {
        if (!available(a) || !a.editable()) return;
        a.edit("Text clips now share a row", () -> {
            if (!available(a)) throw new IllegalStateException("Layer ordering is temporarily unavailable.");
            TextRows.join(a.project, index, target);
        });
    }

    static void moveClip(EditorActivity a, int index, int target) {
        if (!available(a) || !a.editable()) return;
        String problem = LayerOrder.clipMoveReason(a.project, index, target);
        if (problem != null) { a.tell(problem); return; }
        final EditProject.Clip source = a.project.clips.get(index);
        a.edit("Clip moved to another layer", () -> {
            if (!available(a) || index >= a.project.clips.size() || a.project.clips.get(index) != source)
                throw new IllegalStateException("The selection changed. Drag the clip again.");
            a.selected = LayerOrder.moveClip(a.project, index, target);
        });
    }

    static boolean canMoveRow(EditorActivity a, int[] row, boolean up) {
        return canReorder(a, row, neighbor(a, row, up));
    }

    static void moveRow(EditorActivity a, int[] row, boolean up) {
        reorder(a, row, neighbor(a, row, up));
    }

    static void reorderRows(EditorActivity a, int from, int to) {
        List<int[]> rows = a.layerRows();
        if (from < 0 || to < 0 || from >= rows.size() || to >= rows.size()) return;
        reorder(a, rows.get(from), rows.get(to));
    }

    static void reorder(EditorActivity a, int[] from, int[] to) {
        // Drag gestures may finish while an import, caption operation, or export starts.
        // Match the availability check used by the drag handles before editing the document.
        if (!available(a) || !a.editable()) return;
        String problem = reason(a, from, to);
        if (problem != null) { a.tell(problem); return; }
        // Hold the row coordinates stable until the edit transaction has validated them.
        final int[] source = from.clone(), destination = to.clone();
        Selection selection = capture(a);
        a.edit("Layer order changed", () -> {
            // A modal operation or changed row lock must never let a stale gesture edit
            // an incompatible track or move a locked layer.
            if (!available(a)) throw new IllegalStateException("Layer ordering is temporarily unavailable.");
            String currentProblem = reason(a, source, destination);
            if (currentProblem != null) throw new IllegalArgumentException(currentProblem);
            if (source[0] == 1) LayerOrder.moveOverlay(a.project, source[1], destination[1], a.collapsedGroups);
            else LayerOrder.moveTrack(a.project, source[1], destination[1]);
            selection.restore(a);
        });
    }

    /** Index-based selection must follow stable layer IDs when list order changes, including undo. */
    static Selection capture(EditorActivity a) { return new Selection(a); }
    static final class Selection {
        final String clip, overlay;
        final Set<String> clips = new HashSet<>(), overlays = new HashSet<>();
        Selection(EditorActivity a) {
            clip = a.clip() == null ? null : a.clip().id;
            overlay = a.overlay() == null ? null : a.overlay().id;
            for (int i : a.multiClips) if (i >= 0 && i < a.project.clips.size()) clips.add(a.project.clips.get(i).id);
            for (int i : a.multiOverlays) if (i >= 0 && i < a.project.overlays.size()) overlays.add(a.project.overlays.get(i).id);
        }
        void restore(EditorActivity a) {
            a.selected = -1; a.selectedOverlay = -1; a.multiClips.clear(); a.multiOverlays.clear();
            for (int i = 0; i < a.project.clips.size(); i++) {
                String id = a.project.clips.get(i).id;
                if (id.equals(clip)) a.selected = i;
                if (clips.contains(id)) a.multiClips.add(i);
            }
            for (int i = 0; i < a.project.overlays.size(); i++) {
                String id = a.project.overlays.get(i).id;
                if (id.equals(overlay)) a.selectedOverlay = i;
                if (overlays.contains(id)) a.multiOverlays.add(i);
            }
        }
    }
}
