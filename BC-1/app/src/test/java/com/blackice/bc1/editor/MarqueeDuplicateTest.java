package com.blackice.bc1.editor;

import java.util.List;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;

public class MarqueeDuplicateTest {
    private static EditProject.Clip add(EditProject p, int track, long start) {
        EditProject.Clip c = new EditProject.Clip();
        c.uri = "file:///sample" + track;
        c.name = "Source " + track;
        c.track = track;
        c.startMs = start;
        c.audioOnly = EditProject.audioTrack(track);
        c.sourceDurationMs = c.outMs = 1000;
        p.clips.add(c);
        return c;
    }

    private static EditProject.Overlay title(EditProject p, long start) {
        EditProject.Overlay o = new EditProject.Overlay();
        o.startMs = start;
        o.endMs = start + 1000;
        p.overlays.add(o);
        return o;
    }

    @Test public void independentMixedGroupRetainsLinksAndSelectsOnlyCopies() throws Exception {
        EditProject p = new EditProject();
        EditProject.Clip main = add(p, 0, 0);
        EditProject.Clip other = add(p, 2, 500);
        EditProject.Clip audio = add(p, EditProject.AUDIO_FIRST, 500);
        EditProject.Overlay title = title(p, 300);
        EditProject.Overlay graphic = title(p, 500);
        graphic.visualizerClipId = audio.id;
        title.parentId = main.id;
        LayerOps.group(p, List.of(0, 2), List.of(0, 1));

        MarqueeDuplicate result = MarqueeDuplicate.duplicate(p, List.of(2, 0, 2), List.of(1, 0));
        assertEquals(Set.of(1, 4), result.clips);
        assertEquals(Set.of(1, 3), result.overlays);
        assertSame(other, p.clips.get(2));
        EditProject.Clip videoCopy = p.clips.get(1), audioCopy = p.clips.get(4);
        EditProject.Overlay titleCopy = p.overlays.get(1), graphicCopy = p.overlays.get(3);
        assertNotEquals(main.id, videoCopy.id);
        assertNotEquals(audio.id, audioCopy.id);
        assertEquals(500, LayerOps.start(p, 4));
        assertEquals(main.id, title.parentId);
        assertEquals(audio.id, graphic.visualizerClipId);
        assertEquals(videoCopy.id, titleCopy.parentId);
        assertEquals(audioCopy.id, graphicCopy.visualizerClipId);
        assertNotNull(videoCopy.group);
        assertNotEquals(main.group, videoCopy.group);
        assertEquals(videoCopy.group, audioCopy.group);
        assertEquals(videoCopy.group, titleCopy.group);
        assertEquals(videoCopy.group, graphicCopy.group);
        LayerOps.ungroup(p, result.clips, result.overlays);
        assertEquals(main.group, graphic.group);
        assertNotNull(main.group);
        assertNull(graphicCopy.group);
        EditProject reopened = ProjectStore.decode(ProjectStore.encode(p));
        assertEquals(videoCopy.id, reopened.overlays.get(1).parentId);
        assertEquals(audioCopy.id, reopened.overlays.get(3).visualizerClipId);
    }

    @Test public void sharedTextCopiesHaveTheirOwnLane() {
        EditProject p = new EditProject();
        EditProject.Overlay first = title(p, 0);
        EditProject.Overlay second = title(p, 1000);
        TextRows.join(p, 1, 0);
        MarqueeDuplicate result = MarqueeDuplicate.duplicate(p, List.of(), List.of(1, 0, 0));
        assertEquals(Set.of(1, 3), result.overlays);
        assertEquals(first.textRow, second.textRow);
        assertNotEquals(first.textRow, p.overlays.get(1).textRow);
        assertEquals(List.of(3, 1), TextRows.layout(p).get(1));
        assertEquals(List.of(2, 0), TextRows.layout(p).get(0));
    }

    @Test public void partialSelectionsOnlyRelinkParentsThatWereCopied() {
        EditProject p = new EditProject();
        EditProject.Clip child = add(p, 0, 0);
        EditProject.Overlay parent = title(p, 0);
        EditProject.Overlay outside = title(p, 0);
        child.parentId = parent.id;
        parent.parentId = outside.id;
        LayerOps.group(p, List.of(), List.of(0, 1));
        MarqueeDuplicate.duplicate(p, List.of(0), List.of(0));
        EditProject.Overlay copy = p.overlays.get(1);
        assertEquals(copy.id, p.clips.get(1).parentId);
        assertEquals(outside.id, copy.parentId);
        assertNull(copy.group);
        assertNotNull(parent.group);
    }

    @Test public void lockedOrStaleSelectionRejectedBeforeFirstCopy() throws Exception {
        EditProject p = new EditProject();
        add(p, 0, 0);
        title(p, 0);
        title(p, 1000).locked = true;
        String before = ProjectStore.encode(p);
        assertThrows(IllegalArgumentException.class, () -> MarqueeDuplicate.duplicate(p, List.of(0), List.of(0, 1)));
        assertEquals(before, ProjectStore.encode(p));
        assertThrows(IllegalArgumentException.class, () -> MarqueeDuplicate.duplicate(p, List.of(0, 2), List.of(0)));
        assertEquals(before, ProjectStore.encode(p));
    }
}
