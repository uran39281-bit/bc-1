package com.blackice.bc1.editor;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.UUID;

/** Run inside one editor snapshot transaction. A failed insertion rolls back the entire batch. */
public final class MarqueeDuplicate {
    public final SortedSet<Integer> clips = new TreeSet<>(), overlays = new TreeSet<>();

    private MarqueeDuplicate() {}

    // Only a relationship shared by two or more copied items needs a replacement ID.
    private static final class Shared {
        final Set<String> seen = new HashSet<>();
        final Map<String,String> ids = new HashMap<>();
        void include(String id) {
            if (id != null && !seen.add(id)) ids.computeIfAbsent(id, ignored -> UUID.randomUUID().toString());
        }
    }

    public static MarqueeDuplicate duplicate(EditProject p, Collection<Integer> clips, Collection<Integer> overlays) {
        SortedSet<Integer> media = new TreeSet<>(clips), layers = new TreeSet<>(overlays);
        if (media.isEmpty() && layers.isEmpty()) throw new IllegalArgumentException("Select a clip or layer to duplicate.");
        if (media.size() + p.clips.size() > 100) throw new IllegalArgumentException("The 100-clip limit was reached.");
        // Copies of generated captions become independent text layers.
        if (layers.size() + p.regularOverlayCount() > 20)
            throw new IllegalArgumentException("The copies would exceed the 20-layer limit.");
        Shared groups = new Shared(), rows = new Shared();
        for (int i : media) {
            if (i < 0 || i >= p.clips.size() || LayerOps.locked(p, i))
                throw new IllegalArgumentException("Select unlocked clips to duplicate.");
            groups.include(p.clips.get(i).group);
        }
        for (int i : layers) {
            if (i < 0 || i >= p.overlays.size() || p.overlays.get(i).locked)
                throw new IllegalArgumentException("Select unlocked layers to duplicate.");
            EditProject.Overlay o = p.overlays.get(i);
            groups.include(o.group);
            rows.include(o.textRow);
        }

        // Each insertion follows its source, so previous copies shift the next source by one.
        MarqueeDuplicate result = new MarqueeDuplicate();
        Map<String,String> ids = new HashMap<>();
        for (int i : media) {
            int source = i + result.clips.size();
            int added = LayerOps.duplicateInPlace(p, source);
            EditProject.Clip copy = p.clips.get(added);
            ids.put(p.clips.get(source).id, copy.id);
            copy.group = groups.ids.get(copy.group);
            result.clips.add(added);
        }
        for (int i : layers) {
            int source = i + result.overlays.size();
            int added = LayerOps.duplicateOverlay(p, source, false);
            EditProject.Overlay copy = p.overlays.get(added);
            ids.put(p.overlays.get(source).id, copy.id);
            copy.group = groups.ids.get(copy.group);
            copy.textRow = rows.ids.get(p.overlays.get(source).textRow);
            result.overlays.add(added);
        }
        // A parent may be drawn above its child or belong to the other list.
        for (int i : result.clips) {
            EditProject.Clip c = p.clips.get(i);
            c.parentId = ids.getOrDefault(c.parentId, c.parentId);
        }
        for (int i : result.overlays) {
            EditProject.Overlay o = p.overlays.get(i);
            o.parentId = ids.getOrDefault(o.parentId, o.parentId);
            o.visualizerClipId = ids.getOrDefault(o.visualizerClipId, o.visualizerClipId);
        }
        p.validate();
        return result;
    }
}
