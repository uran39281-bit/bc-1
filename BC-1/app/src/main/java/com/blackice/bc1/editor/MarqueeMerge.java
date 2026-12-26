package com.blackice.bc1.editor;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** Prepare a detached, rebased ICE Lite render. Publish only after export, in one editor transaction. */
public final class MarqueeMerge {
    public final EditProject child = new EditProject();
    private final TreeSet<Integer> clips, overlays;
    private final String source;
    private long start = Long.MAX_VALUE, end, precedingEnd, followingStart;
    private int firstMain = -1, followingMain = -1, track;

    public static MarqueeMerge prepare(EditProject p, Collection<Integer> clips, Collection<Integer> overlays) {
        return new MarqueeMerge(p, new TreeSet<>(clips), new TreeSet<>(overlays));
    }

    private MarqueeMerge(EditProject p, TreeSet<Integer> clips, TreeSet<Integer> overlays) {
        this.clips = clips;
        this.overlays = overlays;
        if (clips.size() + overlays.size() < 2 ||
                !clips.isEmpty() && (clips.first() < 0 || clips.last() >= p.clips.size()) ||
                !overlays.isEmpty() && (overlays.first() < 0 || overlays.last() >= p.overlays.size()))
            throw new IllegalArgumentException("Select at least two layers to merge.");
        if (p.clips.size() - clips.size() >= 100)
            throw new IllegalArgumentException("Free a clip slot before merging.");
        if (LayerOps.anySolo(p)) throw new IllegalArgumentException("Turn off Solo before merging.");

        List<EditProject.Placement> positions = p.placements();
        Set<String> ids = new HashSet<>();
        boolean audioOnly = overlays.isEmpty();
        for (int i : clips) {
            EditProject.Placement pos = positions.get(i);
            EditProject.Clip c = pos.clip;
            if (LayerOps.locked(p, i) || !LayerOps.renders(p, c, false))
                throw new IllegalArgumentException("Unlock and show or unmute the selected tracks.");
            if (c.nestedSource != null) throw new IllegalArgumentException("Only one level of nesting is supported.");
            if (!EditProject.audioTrack(c.track)) audioOnly = false;
            if (c.track == 0 && firstMain == -1) firstMain = i;
            include(ids, c.id, pos.startMs, pos.endMs);
        }
        for (int i : overlays) {
            EditProject.Overlay o = p.overlays.get(i);
            if (o.locked || o.hidden) throw new IllegalArgumentException("Unlock and show the selected layers.");
            include(ids, o.id, o.startMs, o.endMs);
        }
        if (end - start < EditProject.MIN_CLIP_MS)
            throw new IllegalArgumentException("Merge at least 0.10 seconds of content.");
        for (EditProject.Clip c : p.clips) checkLink(ids, c.id, c.parentId);
        for (EditProject.Overlay o : p.overlays) {
            checkLink(ids, o.id, o.parentId);
            checkLink(ids, o.id, o.visualizerClipId);
        }

        child.name = audioOnly ? "Merged audio" : "Merged layers";
        child.frameRate = p.frameRate;
        child.canvasRatio = p.canvasRatio;
        child.portrait = p.portrait;
        child.previewHeight = p.previewHeight;
        for (int i : clips) {
            EditProject.Placement pos = positions.get(i);
            EditProject.Clip c = pos.clip.copy(false);
            child.tracks[c.track] = p.tracks[c.track].copy();
            if (c.track != 0) c.startMs -= start;
            else if (i == firstMain) c.gapMs = pos.startMs - start;
            child.clips.add(c);
        }
        for (int i : overlays) {
            EditProject.Overlay original = p.overlays.get(i);
            EditProject.Overlay o = original.copy(false);
            o.id = original.id;
            o.startMs -= start;
            o.endMs -= start;
            child.overlays.add(o);
        }
        track = destination(p, positions, audioOnly);
        child.validate();
        if (child.durationMs() != end - start)
            throw new IllegalArgumentException("Include the entire main sequence between these clips.");
        source = fingerprint(p);
    }

    private void include(Set<String> ids, String id, long from, long until) {
        ids.add(id);
        start = Math.min(start, from);
        end = Math.max(end, until);
    }

    private static void checkLink(Set<String> ids, String id, String target) {
        if (target != null && ids.contains(id) != ids.contains(target))
            throw new IllegalArgumentException("Include both ends of each parent or visualizer link.");
    }

    private int destination(EditProject p, List<EditProject.Placement> positions, boolean audioOnly) {
        // H.264 has no alpha. Never put an opaque rectangle over unselected footage,
        // flatten a transition with only one side selected, or reverse the drawing order.
        int limit = audioOnly ? EditProject.TRACK_COUNT : EditProject.VISUAL_TRACKS;
        boolean[] busy = new boolean[EditProject.TRACK_COUNT];
        for (EditProject.Placement pos : positions) {
            if (clips.contains(pos.index)) continue;
            int t = pos.clip.track;
            if (t == 0 && firstMain >= 0) {
                if (pos.endMs <= start) {
                    precedingEnd = pos.endMs;
                    if (pos.endMs == start && pos.clip.transition >= 0 && pos.clip.transitionMs > 0)
                        throw new IllegalArgumentException("Include the clip before this transition.");
                } else if (pos.startMs >= end && followingMain < 0) {
                    followingMain = pos.index;
                    followingStart = pos.startMs;
                }
            }
            if (pos.startMs >= end || pos.endMs <= start) continue;
            busy[t] = true;
            if (audioOnly || EditProject.audioTrack(t)) continue;
            if (t == 0)
                throw new IllegalArgumentException("Include the main footage so the merge won't cover it.");
            for (int i : overlays) {
                EditProject.Overlay o = p.overlays.get(i);
                if (o.startMs < pos.endMs && o.endMs > pos.startMs)
                    throw new IllegalArgumentException("Include the footage beneath the selected artwork.");
            }
            for (int i : clips) {
                EditProject.Placement above = positions.get(i);
                if (above.clip.track > t && !EditProject.audioTrack(above.clip.track)
                        && above.startMs < pos.endMs && above.endMs > pos.startMs)
                    throw new IllegalArgumentException("Include the lower video layers in the merge.");
            }
            limit = Math.min(limit, t);
        }
        if (!overlays.isEmpty()) for (int i = 0; i < overlays.last(); i++) {
            EditProject.Overlay o = p.overlays.get(i);
            if (overlays.contains(i) || o.startMs >= end || o.endMs <= start) continue;
            for (int j : overlays.tailSet(i)) {
                EditProject.Overlay above = p.overlays.get(j);
                if (above.startMs < o.endMs && above.endMs > o.startMs)
                    throw new IllegalArgumentException("Include overlapping artwork beneath the selected layers.");
            }
        }
        if (firstMain >= 0) {
            if (p.tracks[0].muted)
                for (EditProject.Clip c : child.clips)
                    if (c.track != 0 && !c.image && !p.tracks[c.track].muted)
                        throw new IllegalArgumentException("Unmute Main so the merged audio can play.");
            return 0;
        }
        for (int t = audioOnly ? EditProject.AUDIO_FIRST : 1; t < limit; t++) {
            EditProject.Track row = p.tracks[t];
            if (!busy[t] && !row.locked && !row.muted && !row.hidden) return t;
        }
        throw new IllegalArgumentException("Free an unlocked, visible track for the merged clip.");
    }

    /** RenderPlan needs a visual pass even when only the AAC stream will be used. */
    public EditProject forRender() {
        if (!EditProject.audioTrack(track)) return child;
        EditProject render = child.copy();
        EditProject.Overlay blank = new EditProject.Overlay();
        blank.opacity = 0;
        blank.text = "";
        blank.endMs = end - start;
        render.overlays.add(blank);
        return render;
    }

    // ProjectStore populates missing bin entries with new IDs. Compare only timeline state.
    private static String fingerprint(EditProject p) {
        EditProject copy = p.copy();
        copy.library.clear();
        copy.ensureLibrary();
        for (int i = 0; i < copy.library.size(); i++) copy.library.get(i).id = "asset-" + i;
        try { return DocumentIdentity.fingerprint(copy); }
        catch (org.json.JSONException e) { throw new IllegalArgumentException("Cannot read the timeline.", e); }
    }

    /** Called inside EditorActivity.edit. Stale render results cannot overwrite subsequent edits. */
    public int replace(EditProject p, String uri, String json, int width, int height) {
        if (uri == null || uri.isEmpty() || json == null || json.isEmpty() || json.length() > 2_000_000 ||
                width < 1 || height < 1) throw new IllegalArgumentException("Invalid merged media.");
        if (!source.equals(fingerprint(p)))
            throw new IllegalArgumentException("The timeline changed during rendering. Select the layers again.");
        EditProject.Clip merged = new EditProject.Clip();
        merged.track = track;
        merged.audioOnly = EditProject.audioTrack(track);
        merged.name = child.name;
        merged.uri = uri;
        merged.nestedSource = json;
        merged.width = width;
        merged.height = height;
        merged.volume = 1;
        merged.sourceDurationMs = merged.outMs = end - start;
        if (track == 0) merged.gapMs = start - precedingEnd;
        else merged.startMs = start;

        int index = 0;
        for (int i = 0; i < firstMain; i++) if (!clips.contains(i)) index++;
        if (followingMain >= 0) p.clips.get(followingMain).gapMs = followingStart - end;
        for (int i : clips.descendingSet()) p.clips.remove(i);
        for (int i : overlays.descendingSet()) p.overlays.remove(i);
        if (track != 0) index = p.clips.size();
        p.clips.add(index, merged);
        return index;
    }
}
