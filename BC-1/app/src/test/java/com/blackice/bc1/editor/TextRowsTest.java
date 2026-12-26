package com.blackice.bc1.editor;

import com.blackice.bc1.core.RenderPlan;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;

/** Sharing a display row never combines titles or retimes their individual content. */
public class TextRowsTest {
    private static EditProject project() {
        EditProject p = new EditProject();
        for (int i = 0; i < 4; i++) {
            EditProject.Overlay o = new EditProject.Overlay();
            o.startMs = i * 1000L;
            o.endMs = o.startMs + 1000;
            o.text = "Title " + i;
            p.overlays.add(o);
        }
        p.playheadMs = 1590;
        return p;
    }

    @Test public void threeConsecutiveTitlesSurviveSaveSnapshotsAndReopen() throws Exception {
        EditProject p = project();
        String before = ProjectStore.encode(p);
        TextRows.join(p, 1, 0);
        String middle = ProjectStore.encode(p);
        TextRows.join(p, 2, 0);
        assertTrue(TextRows.layout(ProjectStore.decode(before)).isEmpty());
        assertEquals(2, TextRows.layout(ProjectStore.decode(middle)).size());
        for (EditProject copy : List.of(p.copy(), ProjectStore.decode(ProjectStore.encode(p)))) {
            assertEquals(1590, copy.playheadMs);
            assertEquals(4, copy.overlays.size());
            Map<Integer,List<Integer>> rows = TextRows.layout(copy);
            assertEquals(3, rows.size());
            assertSame(rows.get(0), rows.get(2));
            for (int i = 0; i < 4; i++) {
                EditProject.Overlay o = copy.overlays.get(i);
                assertEquals(p.overlays.get(i).id, o.id);
                assertEquals("Title " + i, o.text);
                assertEquals(1000L * i, o.startMs);
                assertEquals(1000L * i + 1000, o.endMs);
                assertNull(o.group);
                for (boolean preview : new boolean[]{true,false}) {
                    List<EditProject.Overlay> visible = new RenderPlan(copy,preview).overlaysAt(o.startMs + 500);
                    assertEquals(1, visible.size());
                    assertEquals(o.id, visible.get(0).id);
                }
            }
        }
        assertNull(p.overlays.get(1).copy().textRow);
    }

    @Test public void overlapChecksEveryMemberAndTouchingEdgesFit() throws Exception {
        EditProject p = project();
        TextRows.join(p, 2, 0);
        p.overlays.get(1).endMs++;
        String before = ProjectStore.encode(p);
        assertFalse(TextRows.canJoin(p, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> TextRows.join(p, 1, 0));
        assertEquals(before, ProjectStore.encode(p));
        p.overlays.get(1).endMs--;
        TextRows.join(p, 1, 0);
        assertEquals(3, TextRows.layout(p).size());
        p.overlays.get(1).endMs++;
        Map<Integer,List<Integer>> rows = TextRows.layout(p);
        assertFalse(rows.containsKey(1));
        assertEquals(List.of(2,0), rows.get(0));
        assertEquals(2001, p.overlays.get(1).endMs);
    }

    @Test public void locksAndGroupsStayIndependent() {
        EditProject p = project();
        for (int i = 0; i <= 2; i++) {
            p.overlays.get(i).locked = true;
            assertFalse(TextRows.canJoin(p, 2, 0));
            p.overlays.get(i).locked = false;
        }
        EditProject.Overlay o = p.overlays.get(0);
        o.group = "captions";
        assertFalse(TextRows.canJoin(p, 0, 1));
        o.group = null; o.shape = 1;
        assertFalse(TextRows.canJoin(p, 1, 0));
        o.shape = 0; o.imageUri = "file:///fixture.png";
        assertFalse(TextRows.canJoin(p, 1, 0));
        assertTrue(TextRows.layout(p).isEmpty());
    }

    @Test public void individualClipCanMoveBetweenSharedRowsWithoutMovingNeighbors() {
        EditProject p = project();
        TextRows.join(p, 1, 0);
        TextRows.join(p, 3, 2);
        TextRows.join(p, 0, 2);
        Map<Integer,List<Integer>> rows = TextRows.layout(p);
        assertEquals(List.of(3,2,0), rows.get(0));
        assertFalse(rows.containsKey(1));
        assertFalse(TextRows.canJoin(p, 0, 3));
    }

    @Test public void lockedLayerBetweenVisibleRowAndTouchedClipBlocksDrop() {
        EditProject p = project();
        TextRows.join(p, 1, 3);
        p.overlays.get(2).locked = true;
        assertFalse(TextRows.canJoin(p, 1, 0));
        assertFalse(TextRows.canJoin(p, 0, 1));
        assertEquals(List.of(3,1), TextRows.layout(p).get(1));
    }

    @Test public void rowHandleRespectsEveryLockAndMovesTitlesAsABlock() {
        EditProject p = project();
        TextRows.join(p, 1, 0);
        EditProject.Overlay first = p.overlays.get(0), second = p.overlays.get(1);
        first.locked = true;
        assertFalse(LayerOrder.canMoveOverlay(p, 1, 3, Set.of()));
        assertFalse(LayerOrder.canMoveOverlay(p, 3, 1, Set.of()));
        assertFalse(TextRows.canJoin(p, 3, 1));
        first.locked = false;
        LayerOrder.moveOverlay(p, 1, 3, Set.of());
        assertSame(first, p.overlays.get(2));
        assertSame(second, p.overlays.get(3));
        LayerOrder.moveOverlay(p, 3, 0, Set.of());
        assertSame(first, p.overlays.get(0));
        assertSame(second, p.overlays.get(1));
    }
}
