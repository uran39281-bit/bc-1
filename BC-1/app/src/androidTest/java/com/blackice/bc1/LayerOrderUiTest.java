package com.blackice.bc1;

import android.content.Context;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.*;
import java.util.*;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Exercises the actual editor transaction and gesture paths used on phones and pointer workspaces. */
@RunWith(AndroidJUnit4.class)
public class LayerOrderUiTest {
    private final WorkspaceV2Test h = new WorkspaceV2Test();
    private ProjectFixtureScope fixtures;

    @Before public void keepPriorState() throws Exception {
        fixtures = new ProjectFixtureScope(h.inst.getTargetContext(), EditorActivity.PREFS);
    }

    @After public void removeFixtureProjects() throws Exception {
        if (fixtures != null) fixtures.close();
    }

    private void fixture() throws Exception {
        EditProject p = fixtures.track(new Workspace144Test().fixture());
        p.overlays.clear();
        for (int i = 0; i < 3; i++) {
            EditProject.Overlay shape = ShapeCatalog.create(14, 0);
            shape.endMs = 5000; shape.name = "Shape " + (i + 1); shape.rotation = i * 10;
            shape.motion.put(Motion.OPACITY, new Motion.Key(1000, .8f)); p.overlays.add(shape);
        }
        Context context = h.inst.getTargetContext(); new ProjectStore(context).save(p);
        context.getSharedPreferences(EditorActivity.PREFS, 0).edit().putString("last-project", p.id).commit();
    }

    private static List<String> order(EditProject p) {
        List<String> names = new ArrayList<>(); for (EditProject.Overlay o : p.overlays) names.add(o.name); return names;
    }

    private static void assertLayerToolsOpen(EditorActivity a, String after) {
        String message = "Layer Tools must remain open after " + after;
        assertTrue(message, a.panels.showing());
        assertEquals(message, LayerToolsPanel.TITLE, a.panels.title());
        assertNotNull(message + " with Move Layer Up available", WorkspaceV2Test.described(a.inspector, "Move Layer Up"));
        assertNotNull(message + " with Move Layer Down available", WorkspaceV2Test.described(a.inspector, "Move Layer Down"));
    }

    @Test public void buttonsKeepLayerIdentityAndCreateOneUndoStepWithPersistentOrder() throws Exception {
        String size = h.override(h.shell("wm size")), density = h.override(h.shell("wm density"));
        try {
            h.shell("wm size 1920x1080"); h.shell("wm density 160"); fixture();
            try (ActivityScenario<EditorActivity> scene = ActivityScenario.launch(EditorActivity.class)) {
                h.waitLoaded(scene); Thread.sleep(400);
                scene.onActivity(a -> {
                    a.seek(700); a.selectOverlay(0); a.layerTools.open(); String selected = a.overlay().id;
                    View up = WorkspaceV2Test.described(a.inspector, "Move Layer Up");
                    View down = WorkspaceV2Test.described(a.inspector, "Move Layer Down");
                    assertNotNull(up); assertTrue(up.isEnabled()); assertNotNull(down); assertFalse(down.isEnabled());
                    int history = a.undo.size(); long revision = a.editRevision; up.performClick();
                    assertLayerToolsOpen(a, "moving the selected layer");
                    assertEquals(List.of("Shape 2", "Shape 1", "Shape 3"), order(a.project));
                    assertEquals(selected, a.overlay().id); assertEquals(history + 1, a.undo.size());
                    assertEquals("Preview graph invalidated immediately", revision + 1, a.editRevision);
                    assertEquals(700, a.project.playheadMs); assertEquals(0, a.overlay().startMs); assertEquals(5000, a.overlay().endMs);
                    assertEquals(1, a.overlay().motion.curves.get(Motion.OPACITY).size());
                    try { assertEquals(order(a.project), order(ProjectStore.decode(ProjectStore.encode(a.project)))); }
                    catch (Exception e) { throw new AssertionError(e); }
                    a.undo(false); assertLayerToolsOpen(a, "Undo");
                    assertEquals(List.of("Shape 1", "Shape 2", "Shape 3"), order(a.project));
                    assertEquals("Undo retains the same selected shape", selected, a.overlay().id);
                    a.undo(true); assertLayerToolsOpen(a, "Redo");
                    assertEquals(List.of("Shape 2", "Shape 1", "Shape 3"), order(a.project));
                    assertEquals(selected, a.overlay().id);
                    a.project.overlays.get(2).locked = true; a.renderInspector();
                    assertLayerToolsOpen(a, "locking the destination layer");
                    assertFalse("Locked destination disables the action", WorkspaceV2Test.described(a.inspector, "Move Layer Up").isEnabled());
                });
                h.capture("v160-layer-order-controls");
            }
        } finally { h.shell("wm size " + size); h.shell("wm density " + density); }
    }

    @Test public void touchAndMouseHandlesReorderWithoutMovingTimeAndCancellationDoesNothing() throws Exception {
        String size = h.override(h.shell("wm size")), density = h.override(h.shell("wm density"));
        try {
            for (boolean phone : new boolean[]{false, true}) {
                h.shell("wm size " + (phone ? "1080x1920" : "1920x1080"));
                h.shell("wm density " + (phone ? "320" : "160")); fixture();
                try (ActivityScenario<EditorActivity> scene = ActivityScenario.launch(EditorActivity.class)) {
                    h.waitLoaded(scene); Thread.sleep(400);
                    scene.onActivity(a -> {
                        a.selectOverlay(0); a.seek(700); if (a.mobile != null) a.mobile.dismiss();
                        assertEquals(phone, a.portraitPhone());
                        int history = a.undo.size(); long revision = a.editRevision;
                        drag(a, 0, 2, phone, true);
                        assertEquals(List.of("Shape 1", "Shape 2", "Shape 3"), order(a.project));
                        assertEquals(history, a.undo.size()); assertEquals(revision, a.editRevision);
                        drag(a, 0, 2, phone, false);
                        assertEquals(List.of("Shape 2", "Shape 3", "Shape 1"), order(a.project));
                        assertEquals(history + 1, a.undo.size()); assertEquals("Shape 1", a.overlay().name);
                        for (EditProject.Overlay o : a.project.overlays) { assertEquals(0, o.startMs); assertEquals(5000, o.endMs); }
                        assertEquals(700, a.project.playheadMs);
                        a.undo(false); assertEquals(List.of("Shape 1", "Shape 2", "Shape 3"), order(a.project));
                        a.project.overlays.get(1).locked = true; int before = a.undo.size();
                        drag(a, 0, 2, phone, false); assertEquals(before, a.undo.size());
                        assertEquals("Locked intervening rows cannot be bypassed", List.of("Shape 1", "Shape 2", "Shape 3"), order(a.project));
                    });
                    h.capture(phone ? "v160-phone-layer-order" : "v160-wide-layer-order");
                }
            }
        } finally { h.shell("wm size " + size); h.shell("wm density " + density); }
    }

    private static void drag(EditorActivity a, int from, int to, boolean touch, boolean cancel) {
        a.timeline.rows();
        float x = a.timelineScroll.getScrollX() + a.dp(touch ? 22 : 13);
        float start = a.timeline.rowTopOfOverlay(from) + a.timeline.rowHeight() / 2f;
        float end = a.timeline.rowTopOfOverlay(to) + a.timeline.rowHeight() / 2f;
        long time = SystemClock.uptimeMillis();
        event(a, touch, time, time, MotionEvent.ACTION_DOWN, x, start);
        event(a, touch, time, time + 100, MotionEvent.ACTION_MOVE, x, end);
        event(a, touch, time, time + 140, cancel ? MotionEvent.ACTION_CANCEL : MotionEvent.ACTION_UP, x, end);
    }
    private static void event(EditorActivity a, boolean touch, long down, long time, int action, float x, float y) {
        MotionEvent e = MotionEvent.obtain(down, time, action, x, y, 0);
        e.setSource(touch ? InputDevice.SOURCE_TOUCHSCREEN : InputDevice.SOURCE_MOUSE);
        try { a.timeline.onTouchEvent(e); } finally { e.recycle(); }
    }
}
