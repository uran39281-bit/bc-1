package com.blackice.bc1.editor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A timeline row is a display choice. Sharing one must not link edits or change render order. */
public final class TextRows {
    private TextRows() {}

    private static boolean eligible(EditProject.Overlay o) {
        return o.isText() && o.group == null;
    }

    private static boolean overlaps(EditProject.Overlay a, EditProject.Overlay b) {
        return a.startMs < b.endMs && b.startMs < a.endMs;
    }

    /** Only explicitly joined text is packed, in the same top-first order as the timeline.
     * If a later trim or timing edit creates an overlap, give the conflicting clip its own
     * row instead of hiding it behind another bar. Never mutate the document during layout. */
    public static Map<Integer,List<Integer>> layout(EditProject p) {
        Map<String,List<Integer>> byId = new HashMap<>();
        Map<Integer,List<Integer>> shared = new HashMap<>();
        for (int i = p.overlays.size() - 1; i >= 0; --i) {
            EditProject.Overlay o = p.overlays.get(i);
            if (o.textRow == null || !eligible(o)) continue;
            List<Integer> row = byId.computeIfAbsent(o.textRow, key -> new ArrayList<>());
            boolean fits = true;
            for (int j : row) if (overlaps(o, p.overlays.get(j))) { fits = false; break; }
            if (fits) row.add(i);
        }
        for (List<Integer> row : byId.values())
            if (row.size() > 1) for (int i : row) shared.put(i, row);
        return shared;
    }

    public static boolean canJoin(EditProject p, int from, int to) {
        if (from < 0 || to < 0 || from == to || from >= p.overlays.size() || to >= p.overlays.size())
            return false;
        EditProject.Overlay source = p.overlays.get(from), target = p.overlays.get(to);
        if (!eligible(source) || !eligible(target)) return false;
        Map<Integer,List<Integer>> shared = layout(p);
        List<Integer> row = shared.get(to), sourceRow = shared.get(from);
        int first = Math.min(from, to), last = Math.max(from, to);
        // A non-contiguous lane is displayed at its topmost member. A drag must
        // not cross a lock between that visible position and the touched clip.
        if (sourceRow != null) last = Math.max(last, sourceRow.get(0));
        if (row == null) {
            if (overlaps(source, target)) return false;
        } else {
            for (int i : row) {
                if (i == from || overlaps(source, p.overlays.get(i))) return false;
                first = Math.min(first, i);
                last = Math.max(last, i);
            }
        }
        for (int i = first; i <= last; i++) if (p.overlays.get(i).locked) return false;
        return true;
    }

    public static void join(EditProject p, int from, int to) {
        if (!canJoin(p, from, to)) throw new IllegalArgumentException("Choose an unlocked text row with room for this clip.");
        List<Integer> row = layout(p).get(to);
        String id = UUID.randomUUID().toString();
        if (row != null) for (int i : row) p.overlays.get(i).textRow = id;
        p.overlays.get(to).textRow = id;
        p.overlays.get(from).textRow = id;
    }
}
