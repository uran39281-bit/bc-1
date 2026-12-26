package com.blackice.bc1.editor;

import com.blackice.bc1.core.RenderPlan;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class MarqueeMergeTest {
    private static EditProject.Clip clip(EditProject p, int track, long offset, long duration) {
        EditProject.Clip c = new EditProject.Clip();
        c.name = "Source " + p.clips.size();
        c.uri = "file:///fixture-" + p.clips.size() + ".mp4";
        c.track = track;
        c.sourceDurationMs = c.outMs = duration;
        if (track == 0) c.gapMs = offset;
        else c.startMs = offset;
        p.clips.add(c);
        return c;
    }

    private static EditProject.Overlay title(EditProject p, long start, long end) {
        EditProject.Overlay o = new EditProject.Overlay();
        o.text = "Title " + p.overlays.size();
        o.startMs = start;
        o.endMs = end;
        p.overlays.add(o);
        return o;
    }

    private static EditProject.Clip publish(EditProject p, MarqueeMerge merge) throws Exception {
        int index = merge.replace(p, "file:///merged.mp4", ProjectStore.encode(merge.child), 1920, 1080);
        p.validate();
        return p.clips.get(index);
    }

    @Test public void threeTitlesFormOneClipWithRecoverableSourcesAndUndoSnapshot() throws Exception {
        EditProject p = new EditProject();
        p.frameRate = 60;
        p.setCanvasRatio("9:16");
        for (int i = 1; i <= 3; i++) title(p, i * 1000, (i + 1) * 1000);
        TextRows.join(p, 1, 0);
        TextRows.join(p, 2, 0);
        p.addLandmark(2500);
        String before = ProjectStore.encode(p);
        MarqueeMerge m = MarqueeMerge.prepare(p, List.of(), List.of(2, 0, 1));
        assertEquals(before, ProjectStore.encode(p));
        assertEquals(60, m.child.frameRate);
        assertEquals("9:16", m.child.ratioName());
        assertTrue(m.child.landmarks.isEmpty());
        RenderPlan frames = new RenderPlan(m.forRender(), false);
        for (int i = 0; i < 3; i++) {
            assertEquals("Title " + i, frames.overlaysAt(1000 * i + 500).get(0).text);
            assertEquals(p.overlays.get(i).id, m.child.overlays.get(i).id);
        }
        EditProject.Clip merged = publish(p, m);
        assertTrue(p.overlays.isEmpty());
        assertEquals(1, p.clips.size());
        assertEquals(1000, merged.startMs);
        assertEquals(3000, merged.durationMs());
        assertEquals(2500, p.landmarks.get(0).timeMs);
        EditProject redo = ProjectStore.decode(ProjectStore.encode(p));
        assertEquals(3, TextRows.layout(ProjectStore.decode(redo.clips.get(0).nestedSource)).size());
        assertEquals(3, ProjectStore.decode(before).overlays.size());
    }

    @Test public void selectedMainDissolveAndOverlaysAbsorbGapsWithoutMovingNeighbors() throws Exception {
        EditProject p = new EditProject();
        EditProject.Clip left = clip(p, 0, 0, 1000);
        EditProject.Clip a = clip(p, 0, 300, 1000);
        a.transition = 1;
        a.transitionMs = 200;
        clip(p, 0, 0, 1000);
        EditProject.Clip right = clip(p, 0, 400, 900);
        title(p, 1100, 3300);
        MarqueeMerge m = MarqueeMerge.prepare(p, List.of(2, 1), List.of(0));
        assertEquals(200, m.child.placements().get(0).startMs);
        assertEquals(1000, m.child.placements().get(1).startMs);
        assertEquals(200, m.child.placements().get(1).incomingMs);
        assertEquals(2, new RenderPlan(m.forRender(), false).layersAt(1100).size());
        EditProject.Clip merged = publish(p, m);
        assertEquals(List.of(left, merged, right), p.clips);
        assertEquals(1100, p.placements().get(1).startMs);
        assertEquals(3300, p.placements().get(1).endMs);
        assertEquals(3500, p.placements().get(2).startMs);
        assertEquals(4400, p.durationMs());
    }

    @Test public void mixedSelectionRebasesSourceTimeAndOmitsUnrelatedMedia() throws Exception {
        EditProject p = new EditProject();
        EditProject.Clip other = clip(p, 1, 0, 500);
        EditProject.Clip selected = clip(p, 2, 800, 1400);
        selected.inMs = 400;
        selected.addEffect(13);
        EditProject.Clip sound = clip(p, 8, 900, 400);
        title(p, 600, 1200);
        p.ensureLibrary();
        p.markers.add(900L);
        p.loopInMs = 700;
        p.loopOutMs = 1500;
        MarqueeMerge m = MarqueeMerge.prepare(p, List.of(2, 1), List.of(0));
        assertEquals(selected.id, m.child.clips.get(0).id);
        assertEquals(sound.id, m.child.clips.get(1).id);
        assertEquals(300, m.child.clips.get(1).startMs);
        assertEquals(500, new RenderPlan(m.forRender(), false).layersAt(300).get(0).sourceTimeMs);
        assertEquals(1, m.child.clips.get(0).effects().size());
        assertFalse(ProjectStore.encode(m.child).contains(other.uri));
        assertEquals(-1, m.child.loopInMs);
        assertTrue(m.child.markers.isEmpty());
        p.playheadMs = 900;
        EditProject.Clip merged = publish(p, m);
        assertSame(other, p.clips.get(0));
        assertEquals(600, merged.startMs);
        assertEquals(1200, merged.durationMs());
        assertEquals(900, p.playheadMs);
        assertEquals(700, p.loopInMs);
    }

    @Test public void audioOnlyUsesAFreeAudioLaneWithoutAddingArtworkToTheSnapshot() throws Exception {
        EditProject p = new EditProject();
        EditProject.Clip main = clip(p, 0, 0, 3000);
        clip(p, 9, 500, 1600);
        clip(p, 10, 750, 600);
        p.tracks[8].locked = true;
        MarqueeMerge m = MarqueeMerge.prepare(p, List.of(1, 2), List.of());
        assertEquals(1600, new RenderPlan(m.forRender(), false).project().durationMs());
        assertTrue(m.child.overlays.isEmpty());
        EditProject.Clip merged = publish(p, m);
        assertEquals(9, merged.track);
        assertTrue(merged.audioOnly);
        assertEquals(500, merged.startMs);
        assertSame(main, new RenderPlan(p, false).layersAt(800).get(0).clip);
    }

    @Test public void staleResultCannotOverwriteNewTextLocksOrDifferentProject() throws Exception {
        EditProject p = new EditProject();
        EditProject.Overlay first = title(p, 0, 1000);
        title(p, 1000, 2000);
        MarqueeMerge m = MarqueeMerge.prepare(p.copy(), List.of(), List.of(0, 1));
        first.text = "Changed";
        assertThrows(IllegalArgumentException.class, () -> publish(p, m));
        first.text = "Title 0";
        first.locked = true;
        assertThrows(IllegalArgumentException.class, () -> publish(p, m));
        first.locked = false;
        p.id = "another-project";
        assertThrows(IllegalArgumentException.class, () -> publish(p, m));
        assertEquals(2, p.overlays.size());
        assertTrue(p.clips.isEmpty());
    }

    @Test public void rejectedMergesDoNotHideFootageOrSeverLinks() throws Exception {
        EditProject p = new EditProject();
        EditProject.Clip main = clip(p, 0, 0, 2000);
        title(p, 0, 1000);
        EditProject.Overlay o = title(p, 1000, 2000);
        assertThrows(IllegalArgumentException.class,
                () -> MarqueeMerge.prepare(p, List.of(), List.of(0, 1)));
        new ParentTransforms(p).attach(o, main.id, 1200);
        String before = ProjectStore.encode(p);
        assertThrows(IllegalArgumentException.class,
                () -> MarqueeMerge.prepare(p, List.of(0), List.of(0)));
        assertEquals(before, ProjectStore.encode(p));
        MarqueeMerge m = MarqueeMerge.prepare(p, List.of(0), List.of(0, 1));
        assertEquals(main.id, m.child.overlays.get(1).parentId);
    }

    @Test public void crossBoundaryTransitionsLockedAndNestedContentAreRejected() {
        EditProject p = new EditProject();
        EditProject.Clip a = clip(p, 0, 0, 1000);
        clip(p, 0, 0, 1000);
        clip(p, 0, 0, 1000);
        a.transition = 1;
        assertThrows(IllegalArgumentException.class,
                () -> MarqueeMerge.prepare(p, List.of(1, 2), List.of()));
        p.tracks[0].locked = true;
        assertThrows(IllegalArgumentException.class,
                () -> MarqueeMerge.prepare(p, List.of(0, 1), List.of()));
        p.tracks[0].locked = false;
        a.nestedSource = "{}";
        assertThrows(IllegalArgumentException.class,
                () -> MarqueeMerge.prepare(p, List.of(0, 1), List.of()));
        assertEquals(3, p.clips.size());
    }

    @Test public void upperMediaRemainsVisibleWhenOnlyTheBaseBeneathItIsMerged() throws Exception {
        EditProject p = new EditProject();
        clip(p, 0, 0, 3000);
        EditProject.Clip upper = clip(p, 1, 1000, 1000);
        title(p, 0, 1000);
        title(p, 2000, 3000);
        MarqueeMerge m = MarqueeMerge.prepare(p, List.of(0), List.of(0, 1));
        EditProject.Clip merged = publish(p, m);
        List<RenderPlan.LayerDraw> layers = new RenderPlan(p, false).layersAt(1500);
        assertEquals(2, layers.size());
        assertSame(merged, layers.get(0).clip);
        assertSame(upper, layers.get(1).clip);
        assertEquals(1000, upper.startMs);
    }
}
