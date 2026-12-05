package com.blackice.bc1.editor;

import com.blackice.bc1.core.RenderPlan;
import java.util.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Stacking is independent of timeline placement and survives the existing saved-project format. */
public class LayerOrderTest {
    private static EditProject project() {
        EditProject p = new EditProject();
        for (int i = 0; i < 4; i++) {
            EditProject.Overlay o = ShapeCatalog.create(i + 1, 0);
            o.name = "layer-" + i; o.rotation = i * 17; o.scale = .5f + i * .1f;
            o.motion.put(Motion.ROTATION, new Motion.Key(500, 25 + i));
            o.borderWidth = .12f; o.shadow = .2f; o.blend = i;
            if (i == 1) { o.shape = 0; o.text = "Caption"; }
            if (i == 2) { o.shape = 0; o.imageUri = "file:///picture.png"; }
            p.overlays.add(o);
        }
        p.overlays.get(0).parentId = p.overlays.get(3).id;
        p.overlays.get(0).attach = new float[]{1, 0, 0, 1, .1f, -.1f};
        p.playheadMs = 700;
        p.validate(); return p;
    }

    private static List<String> ids(EditProject p) {
        List<String> out = new ArrayList<>(); for (EditProject.Overlay o : p.overlays) out.add(o.id); return out;
    }
    private static Map<String, String> properties(EditProject p) throws Exception {
        JSONArray array = new JSONObject(ProjectStore.encode(p)).getJSONArray("overlays");
        Map<String, String> out = new HashMap<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject o = array.getJSONObject(i); out.put(o.getString("id"), o.toString());
        }
        return out;
    }

    @Test public void everyOverlayCanMoveToEveryCompatiblePositionWithoutChangingItsProperties() throws Exception {
        for (int from = 0; from < 4; from++) for (int to = 0; to < 4; to++) {
            EditProject p = project(); List<EditProject.Overlay> original = new ArrayList<>(p.overlays);
            Map<String, String> before = properties(p); List<String> expected = ids(p);
            expected.add(to, expected.remove(from)); long duration = p.durationMs();
            assertEquals(to, LayerOrder.moveOverlay(p, from, to, Set.of()));
            assertEquals(expected, ids(p)); assertEquals(before, properties(p));
            for (EditProject.Overlay o : original) assertSame(o, p.overlays.get(ids(p).indexOf(o.id)));
            assertEquals(700, p.playheadMs); assertEquals(duration, p.durationMs());
        }
    }

    @Test public void savedAndReopenedOrderFeedsBothPreviewAndExport() throws Exception {
        EditProject p = project(); String old = ProjectStore.encode(p);
        LayerOrder.moveOverlay(p, 0, 3, Set.of());
        EditProject reopened = ProjectStore.decode(ProjectStore.encode(p));
        assertEquals(ids(p), ids(reopened)); assertEquals(properties(p), properties(reopened));
        for (boolean preview : new boolean[]{true, false}) {
            List<String> rendered = new ArrayList<>();
            for (EditProject.Overlay o : new RenderPlan(reopened, preview).overlaysAt(700)) rendered.add(o.id);
            assertEquals(ids(p), rendered);
        }
        assertEquals("The original snapshot remains loadable for undo and older projects", 4,
                ProjectStore.decode(old).overlays.size());
        assertNotEquals(ids(ProjectStore.decode(old)), ids(reopened));
    }

    @Test public void sourceTargetAndIntermediateLocksRejectTheWholeReorder() throws Exception {
        for (int locked = 0; locked < 4; locked++) {
            EditProject p = project(); p.overlays.get(locked).locked = true;
            String before = ProjectStore.encode(p);
            assertFalse(LayerOrder.canMoveOverlay(p, 0, 3, Set.of()));
            try { LayerOrder.moveOverlay(p, 0, 3, Set.of()); fail("A lock is a stacking barrier"); }
            catch (IllegalArgumentException expected) { }
            assertEquals(before, ProjectStore.encode(p));
        }
    }

    @Test public void collapsedGroupsMoveAsOneStableBlockAndExpandedMembersMoveIndividually() {
        EditProject p = project(); List<EditProject.Overlay> original = new ArrayList<>(p.overlays);
        p.overlays.get(0).group = p.overlays.get(1).group = "pair";
        LayerOrder.moveOverlay(p, 1, 3, Set.of("pair"));
        assertEquals(List.of(original.get(2), original.get(3), original.get(0), original.get(1)), p.overlays);
        assertEquals("pair", p.overlays.get(2).group); assertEquals("pair", p.overlays.get(3).group);
        LayerOrder.moveOverlay(p, 3, 0, Set.of("pair")); assertEquals(original, p.overlays);
        LayerOrder.moveOverlay(p, 0, 3, Set.of());
        assertEquals(List.of(original.get(1), original.get(2), original.get(3), original.get(0)), p.overlays);
    }

    @Test public void targetCollapsedGroupIsNotSplitAndLockedMemberRejectsItsMovement() throws Exception {
        EditProject p = project(); List<EditProject.Overlay> original = new ArrayList<>(p.overlays);
        p.overlays.get(1).group = p.overlays.get(2).group = "pair";
        LayerOrder.moveOverlay(p, 0, 1, Set.of("pair"));
        assertEquals(List.of(original.get(1), original.get(2), original.get(0), original.get(3)), p.overlays);
        p.overlays.get(0).locked = true; String before = ProjectStore.encode(p);
        assertFalse(LayerOrder.canMoveOverlay(p, 1, 3, Set.of("pair")));
        try { LayerOrder.moveOverlay(p, 1, 3, Set.of("pair")); fail(); }
        catch (IllegalArgumentException expected) { }
        assertEquals(before, ProjectStore.encode(p));
    }

    @Test public void invalidAndNoOpMovesDoNotChangeTheDocument() throws Exception {
        EditProject p = project(); String before = ProjectStore.encode(p);
        assertFalse(LayerOrder.canMoveOverlay(p, 0, -1, Set.of()));
        assertFalse(LayerOrder.canMoveOverlay(p, 0, 4, Set.of()));
        assertFalse(LayerOrder.canMoveOverlay(p, 0, 0, Set.of()));
        LayerOrder.moveOverlay(p, 0, 0, Set.of()); assertEquals(before, ProjectStore.encode(p));
        for (int to : new int[]{-1, 4}) {
            try { LayerOrder.moveOverlay(p, 0, to, Set.of()); fail(); } catch (IllegalArgumentException expected) { }
            assertEquals(before, ProjectStore.encode(p));
        }
    }

    @Test public void videoAndAudioTrackMovesPreserveTimingAndCheckAllLocksBeforeSwapping() throws Exception {
        EditProject p = project(); EditProject.Clip clip = new EditProject.Clip();
        clip.uri = "file:///video.mp4"; clip.name = "video"; clip.sourceDurationMs = clip.outMs = 2000;
        clip.startMs = 750; clip.track = 1; clip.addEffect(1); p.clips.add(clip);
        EditProject.Track settings = p.tracks[1]; settings.name = "Foreground";
        LayerOrder.moveTrack(p, 1, 3); assertEquals(3, clip.track); assertSame(settings, p.tracks[3]);
        assertEquals(750, p.placements().get(0).startMs); assertEquals(2750, p.placements().get(0).endMs);
        assertEquals(1, clip.effects().size());
        p.tracks[2].locked = true; String before = ProjectStore.encode(p);
        try { LayerOrder.moveTrack(p, 3, 1); fail(); } catch (IllegalArgumentException expected) { }
        assertEquals(before, ProjectStore.encode(p));
        assertNotNull(LayerOrder.trackReason(p, 0, 1));
        assertNotNull(LayerOrder.trackReason(p, 3, EditProject.AUDIO_FIRST));
        EditProject.Track audio = p.tracks[EditProject.AUDIO_FIRST]; audio.muted = true;
        LayerOrder.moveTrack(p, EditProject.AUDIO_FIRST, EditProject.AUDIO_LAST);
        assertSame(audio, p.tracks[EditProject.AUDIO_LAST]); assertTrue(audio.muted);
    }
}
