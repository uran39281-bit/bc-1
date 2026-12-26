package com.blackice.bc1.editor;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class MarqueeMoveTest {
    private static EditProject.Clip add(EditProject p, int track, long time) {
        EditProject.Clip c = new EditProject.Clip();
        c.name = "Clip " + p.clips.size();
        c.uri = "file:///synthetic" + p.clips.size();
        c.track = track;
        c.audioOnly = EditProject.audioTrack(track);
        c.sourceDurationMs = c.outMs = 1000;
        if (track == 0) c.gapMs = time;
        else c.startMs = time;
        p.clips.add(c);
        return c;
    }

    private static EditProject project() {
        EditProject p = new EditProject();
        add(p, 0, 500);
        add(p, 1, 300);
        add(p, 0, 500);
        add(p, EditProject.AUDIO_FIRST, 400);
        add(p, 0, 500);
        EditProject.Overlay o = new EditProject.Overlay();
        o.startMs = 600;
        o.endMs = 1900;
        p.overlays.add(o);
        p.validate();
        return p;
    }

    @Test public void mixedSelectionMovesExactlyOnceWithoutRipple() throws Exception {
        EditProject p = project();
        String before = ProjectStore.encode(p);
        EditProject.Clip middle = p.clips.get(2);
        EditProject.Overlay title = p.overlays.get(0);
        List<Integer> clips = List.of(3, 2, 1, 2);
        List<Integer> layers = List.of(0, 0);
        MarqueeMove.move(p, clips, layers, 500);
        assertEquals(500, LayerOps.start(p, 0));
        assertEquals(800, LayerOps.start(p, 1));
        assertEquals(2500, LayerOps.start(p, 2));
        assertEquals(900, LayerOps.start(p, 3));
        assertEquals(3500, LayerOps.start(p, 4));
        assertEquals(1100, title.startMs);
        assertEquals(2400, title.endMs);
        assertSame(middle, p.clips.get(2));
        assertSame(title, p.overlays.get(0));
        MarqueeMove.move(p, clips, layers, -500);
        assertEquals(before, ProjectStore.encode(p));
    }

    @Test public void transitionPartnersMoveTogetherAndCannotBeSeparated() throws Exception {
        EditProject p = project();
        p.clips.get(0).transition = 1;
        p.clips.get(2).gapMs = 0;
        MarqueeMove.move(p, List.of(0, 2), List.of(), -500);
        assertEquals(0, LayerOps.start(p, 0));
        assertEquals(500, LayerOps.start(p, 2));
        assertEquals(500, p.overlapAfter(0));
        assertEquals(2500, LayerOps.start(p, 4));
        reject(p, List.of(2), List.of(0), 500);
    }

    @Test public void closingGapCannotSilentlyActivateTransition() throws Exception {
        EditProject p = project();
        p.clips.get(0).transition = 0;
        reject(p, List.of(2), List.of(0), -500);
        MarqueeMove.move(p, List.of(2), List.of(0), -499);
        assertEquals(1501, LayerOps.start(p, 2));
        assertEquals(0, p.overlapAfter(0));
    }

    @Test public void lockedMembersBlockWholeMove() throws Exception {
        EditProject p = project();
        p.tracks[0].locked = true;
        reject(p, List.of(1, 2), List.of(0), 100);
        p.tracks[0].locked = false;
        p.overlays.get(0).locked = true;
        reject(p, List.of(1, 2), List.of(0), 100);
        MarqueeMove.move(p, List.of(0, 2), List.of(), 200);
        assertEquals(600, p.overlays.get(0).startMs);
    }

    @Test public void collisionsBoundsAndStaleIndicesAreAtomic() throws Exception {
        EditProject p = project();
        add(p, 1, 1400);
        reject(p, List.of(2, 3), List.of(0), 501);
        reject(p, List.of(1, 2), List.of(0), 101);
        reject(p, List.of(1, 2), List.of(0), -301);
        reject(p, List.of(), List.of(0), -601);
        reject(p, List.of(1), List.of(0), Long.MAX_VALUE);
        reject(p, List.of(1, 99), List.of(0), 100);
        reject(p, List.of(1), List.of(0, -1), 100);
    }

    private static void reject(EditProject p, List<Integer> clips, List<Integer> overlays, long delta) throws Exception {
        String before = ProjectStore.encode(p);
        assertThrows(IllegalArgumentException.class, () -> MarqueeMove.move(p, clips, overlays, delta));
        assertEquals(before, ProjectStore.encode(p));
    }
}
