package com.blackice.bc1;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import java.io.File;
import java.io.FileOutputStream;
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

    @Test public void directBodyDragsDoNotRequireHoldOrChangeTimeOnPhoneAndDesktop() throws Exception {
        String size=h.override(h.shell("wm size")), density=h.override(h.shell("wm density"));
        try {
            for(boolean phone:new boolean[]{true,false}){
                h.shell("wm size "+(phone?"1080x1920":"1920x1080"));
                h.shell("wm density "+(phone?"320":"160")); fixture();
                try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                    h.waitLoaded(scene);h.inst.waitForIdleSync();
                    scene.onActivity(a->{
                        a.seek(700);a.deselect();if(a.mobile!=null)a.mobile.dismiss();
                        int history=a.undo.size();
                        float from=a.timeline.rowTopOfOverlay(0), to=a.timeline.rowTopOfOverlay(2);
                        dragBody(a,from,to,phone,true);
                        assertEquals(history,a.undo.size());assertEquals("Shape 1",a.project.overlays.get(0).name);
                        dragBody(a,from,to,phone,false);
                        assertEquals("Shape 1",a.overlay().name);assertEquals(2,a.selectedOverlay);
                        assertEquals(0,a.overlay().startMs);assertEquals(5000,a.overlay().endMs);
                        assertEquals(700,a.project.playheadMs);assertEquals(history+1,a.undo.size());
                        dragBody(a,to,from,phone,false);
                        assertEquals("Shape 1",a.overlay().name);assertEquals(0,a.selectedOverlay);
                        a.project.overlays.get(1).locked=true;
                        dragBody(a,from,to,phone,false);assertEquals(history+2,a.undo.size());
                        a.project.overlays.get(1).locked=false;
                        float main=a.timeline.rowTopOfTrack(0), upper=a.timeline.rowTopOfTrack(1);
                        assertTrue(upper>=0&&upper<main);
                        dragBody(a,main,upper,phone,false);
                        assertEquals(1,a.clip().track);assertEquals(0,a.project.placements().get(a.selected).startMs);
                        assertEquals(700,a.project.playheadMs);assertEquals(history+3,a.undo.size());
                        a.undo(false);assertEquals(0,a.clip().track);
                    });
                }
            }
        } finally {h.shell("wm size "+size);h.shell("wm density "+density);}
    }

    @Test public void adjacentTextClipsShareOneRowAndRemainIndividuallySelectable() throws Exception {
        String size = h.override(h.shell("wm size")), density = h.override(h.shell("wm density"));
        try {
            for (boolean phone : new boolean[]{true, false}) {
                h.shell("wm size " + (phone ? "1080x1920" : "1920x1080"));
                h.shell("wm density " + (phone ? "320" : "160"));
                EditProject p = fixtures.track(new Workspace144Test().fixture());
                p.overlays.clear();
                String[] ids = new String[3];
                for (int i = 0; i < ids.length; i++) {
                    EditProject.Overlay text = new EditProject.Overlay();
                    text.text = "Caption " + i;
                    text.startMs = i * 1000L;
                    text.endMs = text.startMs + 1000;
                    p.overlays.add(text);
                    ids[i] = text.id;
                }
                Context context = h.inst.getTargetContext();
                new ProjectStore(context).save(p);
                assertTrue(context.getSharedPreferences(EditorActivity.PREFS, 0).edit()
                        .putString("last-project", p.id).commit());
                try (ActivityScenario<EditorActivity> scene = ActivityScenario.launch(EditorActivity.class)) {
                    h.waitLoaded(scene); h.inst.waitForIdleSync();
                    scene.onActivity(a -> {
                        a.seek(1500); a.deselect(); if (a.mobile != null) a.mobile.dismiss();
                        int history = a.undo.size(), rows = a.timeline.rows().size();
                        float half = a.timeline.rowHeight() / 2f;
                        for (int i = 1; i < ids.length; i++) {
                            float from = a.timeline.rowTopOfOverlay(i), to = a.timeline.rowTopOfOverlay(0);
                            assertTrue("Separate text rows before drop", from >= 0 && to >= 0 && from != to);
                            float x = a.timeline.x(i * 1000L + 500) - a.timelineScroll.getScrollX();
                            long now = SystemClock.uptimeMillis();
                            dispatch(a, phone, now, 0, MotionEvent.ACTION_DOWN, x, from + half);
                            dispatch(a, phone, now, 40, MotionEvent.ACTION_MOVE, x + a.dp(3), to + half);
                            dispatch(a, phone, now, 80, MotionEvent.ACTION_UP, x + a.dp(3), to + half);
                            assertEquals("Joining removes only the vacated row", rows - i, a.timeline.rows().size());
                            assertEquals(history + i, a.undo.size());
                            assertEquals(1500, a.project.playheadMs);
                        }
                        a.undo(false); assertEquals(rows - 1, a.timeline.rows().size());
                        a.undo(true); assertEquals(rows - 2, a.timeline.rows().size());
                        assertEquals(3, a.project.overlays.size());
                        float top = a.timeline.rowTopOfOverlay(0);
                        assertTrue(top >= 0);
                        assertEquals(0, a.timeline.hitOverlay(a.timeline.x(999), top + half));
                        assertEquals(1, a.timeline.hitOverlay(a.timeline.x(1000), top + half));
                        for (int i = 0; i < ids.length; i++) {
                            assertEquals(top, a.timeline.rowTopOfOverlay(i), 0f);
                            float x = a.timeline.x(i * 1000L + 500) - a.timelineScroll.getScrollX();
                            long now = SystemClock.uptimeMillis();
                            dispatch(a, phone, now, 0, MotionEvent.ACTION_DOWN, x, top + half);
                            dispatch(a, phone, now, 40, MotionEvent.ACTION_UP, x, top + half);
                            assertNotNull(a.overlay());
                            assertEquals(ids[i], a.overlay().id);
                            assertEquals("Caption " + i, a.overlay().text);
                            assertEquals(i * 1000L, a.overlay().startMs);
                            assertEquals((i + 1) * 1000L, a.overlay().endMs);
                            if (a.mobile != null) a.mobile.dismiss();
                        }
                        assertEquals("Selection adds no edits", history + 2, a.undo.size());
                    });
                }
            }
        } finally { h.shell("wm size " + size); h.shell("wm density " + density); }
    }

    @Test public void marqueeExpandsAndContractsAcrossSharedTitlesAndMedia() throws Exception {
        String size = h.override(h.shell("wm size")), density = h.override(h.shell("wm density"));
        try {
            for (boolean phone : new boolean[]{true, false}) {
                h.shell("wm size " + (phone ? "1080x1920" : "1920x1080"));
                h.shell("wm density " + (phone ? "320" : "160"));
                EditProject p = fixtures.track(new Workspace144Test().fixture());
                p.clips.get(0).track = 3;
                p.overlays.clear();
                for (int i = 0; i < 2; i++) {
                    EditProject.Overlay title = new EditProject.Overlay();
                    title.text = "Title " + i;
                    title.startMs = 600 + i * 1000;
                    title.endMs = title.startMs + 800;
                    p.overlays.add(title);
                }
                TextRows.join(p, 1, 0);
                Context context = h.inst.getTargetContext();
                new ProjectStore(context).save(p);
                assertTrue(context.getSharedPreferences(EditorActivity.PREFS, 0).edit()
                        .putString("last-project", p.id).commit());
                try (ActivityScenario<EditorActivity> scene = ActivityScenario.launch(EditorActivity.class)) {
                    h.waitLoaded(scene); h.inst.waitForIdleSync();
                    int[] history = new int[1];
                    scene.onActivity(a -> {
                        assertEquals(phone, a.portraitPhone());
                        a.deselect(); if (a.mobile != null) a.mobile.dismiss();
                        a.seek(1000);
                        history[0] = a.undo.size();
                        float y = a.timeline.rowTopOfOverlay(0) + a.timeline.rowHeight() / 2f;
                        if (phone) {
                            // A swipe before the hold threshold must still scrub.
                            float x = a.timeline.x(100) - a.timelineScroll.getScrollX();
                            long now = SystemClock.uptimeMillis();
                            dispatch(a, true, now, 0, MotionEvent.ACTION_DOWN, x, y);
                            dispatch(a, true, now, 25, MotionEvent.ACTION_MOVE, x - a.dp(20), y);
                            dispatch(a, true, now, 50, MotionEvent.ACTION_UP, x - a.dp(20), y);
                            assertTrue(a.project.playheadMs > 1000);
                            assertEquals(0, a.multiCount());
                            a.seek(1000);
                        }
                        dragMarquee(a, phone, true);
                        // A stationary pointer at the edge continues expanding the same selection.
                        int before = a.timelineScroll.getScrollX();
                        int held = android.view.ViewConfiguration.getLongPressTimeout() + 40;
                        long down = SystemClock.uptimeMillis() - held;
                        float start = a.timeline.x(100) - before, edge = a.timelineScroll.getWidth() - 1;
                        marqueeEvent(a, phone, down, 0, MotionEvent.ACTION_DOWN, start, y);
                        marqueeEvent(a, phone, down, held, MotionEvent.ACTION_MOVE, edge, y);
                        a.timeline.marquee.run();
                        assertTrue(a.timelineScroll.getScrollX() > before);
                        marqueeEvent(a, phone, down, held + 30, MotionEvent.ACTION_CANCEL, edge, y);
                        assertEquals(before, a.timelineScroll.getScrollX());
                        assertFalse(a.timeline.marquee.active());
                        assertEquals(0, a.multiCount());
                        assertEquals(-1, a.selected); assertEquals(-1, a.selectedOverlay);
                        dragMarquee(a, phone, false);
                    });
                    h.inst.waitForIdleSync();
                    scene.onActivity(a -> {
                        assertEquals(Collections.singleton(0), a.multiClips);
                        assertEquals(Collections.singleton(0), a.multiOverlays);
                        assertEquals(1000, a.project.playheadMs);
                        assertEquals(history[0], a.undo.size());
                        assertEquals(600, a.project.overlays.get(0).startMs);
                        assertEquals(1400, a.project.overlays.get(0).endMs);
                        assertEquals(3, a.project.clips.get(0).track);
                        for (String name : new String[]{"Delete","Group","Ungroup","Merge","Duplicate","Move","Deselect All"})
                            selectionAction(a, name);
                        assertTrue(selectionAction(a, "Group").performClick());
                        assertEquals(history[0] + 1, a.undo.size());
                        String group = a.project.clips.get(0).group;
                        assertNotNull(group);
                        assertEquals(group, a.project.overlays.get(0).group);
                        assertNull(a.project.overlays.get(1).group);
                        assertEquals("Title 0", a.project.overlays.get(0).text);
                        a.undo(false);
                        assertNull(a.project.clips.get(0).group);
                        assertNull(a.project.overlays.get(0).group);
                        a.undo(true);
                        assertEquals(group, a.project.clips.get(0).group);
                        assertEquals(group, a.project.overlays.get(0).group);
                    });
                    h.inst.waitForIdleSync();
                    scene.onActivity(a -> {
                        assertTrue(selectionAction(a, "Ungroup").performClick());
                        assertNull(a.project.clips.get(0).group);
                        assertNull(a.project.overlays.get(0).group);
                        assertTrue(selectionAction(a, "Deselect All").performClick());
                        assertEquals(0, a.multiCount());
                        assertEquals(-1, a.selected); assertEquals(-1, a.selectedOverlay);
                        assertEquals(history[0] + 2, a.undo.size());
                    });
                    h.inst.waitForIdleSync();
                    scene.onActivity(a -> {
                        dragMarquee(a, phone, false);
                        a.snapping = false;
                        float center = a.timeline.rowTopOfTrack(3) + a.timeline.rowHeight() / 2f;
                        int sx = a.timelineScroll.getScrollX();
                        int held = android.view.ViewConfiguration.getLongPressTimeout() + 40;
                        long down = SystemClock.uptimeMillis() - held;
                        float x = a.timeline.x(1000) - sx, end = a.timeline.x(1200) - sx;
                        marqueeEvent(a, phone, down, 0, MotionEvent.ACTION_DOWN, x, center);
                        marqueeEvent(a, phone, down, held, MotionEvent.ACTION_MOVE, end, center);
                        marqueeEvent(a, phone, down, held + 25, MotionEvent.ACTION_UP, end, center);
                        assertEquals(200, a.project.clips.get(0).startMs);
                        assertEquals(800, a.project.overlays.get(0).startMs);
                        assertEquals(1600, a.project.overlays.get(1).startMs);
                        a.undo(false);
                        assertEquals(0, a.project.clips.get(0).startMs);
                        assertEquals(600, a.project.overlays.get(0).startMs);
                        a.undo(true);
                        assertEquals(200, a.project.clips.get(0).startMs);
                        assertEquals(800, a.project.overlays.get(0).startMs);
                        assertTrue(selectionAction(a, "Duplicate").performClick());
                        assertEquals(2, a.project.clips.size()); assertEquals(3, a.project.overlays.size());
                        assertEquals(2, a.multiCount());
                        String copy = a.clip().id;
                        assertNotEquals(p.clips.get(0).id, copy);
                        assertTrue(selectionAction(a, "Delete").performClick());
                        assertEquals(1, a.project.clips.size()); assertEquals(2, a.project.overlays.size());
                        assertEquals(p.clips.get(0).id, a.project.clips.get(0).id);
                        assertEquals(history[0] + 5, a.undo.size());
                        a.undo(false); assertEquals(copy, a.project.clips.get(1).id);
                        a.undo(false); assertEquals(1, a.project.clips.size());
                        a.undo(true); assertEquals(copy, a.project.clips.get(1).id);
                        a.undo(true); assertEquals(1, a.project.clips.size());
                    });
                }
            }
        } finally { h.shell("wm size " + size); h.shell("wm density " + density); }
    }

    private static void dragMarquee(EditorActivity a, boolean phone, boolean cancel) {
        float half = a.timeline.rowHeight() / 2f;
        float top = a.timeline.rowTopOfOverlay(0) + half, bottom = a.timeline.rowTopOfTrack(3) + half;
        assertEquals(top, a.timeline.rowTopOfOverlay(1) + half, 0f);
        assertTrue(bottom > top);
        int scroll = a.timelineScroll.getScrollX();
        float start = a.timeline.x(100) - scroll, expanded = a.timeline.x(2100) - scroll;
        float end = a.timeline.x(1000) - scroll;
        int delay = phone ? android.view.ViewConfiguration.getLongPressTimeout() + 40 : 30;
        long down = SystemClock.uptimeMillis() - delay;
        marqueeEvent(a, phone, down, 0, MotionEvent.ACTION_DOWN, start, top);
        marqueeEvent(a, phone, down, delay, MotionEvent.ACTION_MOVE, expanded, bottom);
        assertTrue(a.timeline.marquee.includesClip(0));
        assertTrue(a.timeline.marquee.includesOverlay(0));
        assertTrue(a.timeline.marquee.includesOverlay(1));
        marqueeEvent(a, phone, down, delay + 16, MotionEvent.ACTION_MOVE, end, bottom);
        assertTrue(a.timeline.marquee.includesClip(0));
        assertTrue(a.timeline.marquee.includesOverlay(0));
        assertFalse(a.timeline.marquee.includesOverlay(1));
        marqueeEvent(a, phone, down, delay + 32, cancel ? MotionEvent.ACTION_CANCEL : MotionEvent.ACTION_UP, end, bottom);
    }

    private static void marqueeEvent(EditorActivity a, boolean phone, long down, int offset, int action, float x, float y) {
        if (phone) { dispatch(a, true, down, offset, action, x, y); return; }
        MotionEvent.PointerProperties mouse = new MotionEvent.PointerProperties();
        mouse.id = 0; mouse.toolType = MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords point = new MotionEvent.PointerCoords();
        point.x = x; point.y = y;
        int buttons = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL ? 0 : MotionEvent.BUTTON_PRIMARY;
        MotionEvent e = MotionEvent.obtain(down, down + offset, action, 1, new MotionEvent.PointerProperties[]{mouse},
                new MotionEvent.PointerCoords[]{point}, 0, buttons, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0);
        try { assertTrue(a.timelineScroll.dispatchTouchEvent(e)); } finally { e.recycle(); }
    }

    private static View selectionAction(EditorActivity a, String name) {
        View strip = WorkspaceV2Test.described(a.timeline.getRootView(), "Timeline selection actions");
        assertNotNull(strip); assertTrue(strip.isShown());
        View action = WorkspaceV2Test.text(strip, name);
        assertNotNull("Missing selection action " + name, action);
        return action;
    }

    @Test public void marqueeMergeRendersTimedTitleIntoVideoAndRestoresSourcesInOneUndo() throws Exception {
        String size = h.override(h.shell("wm size")), density = h.override(h.shell("wm density"));
        Context context = h.inst.getTargetContext();
        File png = File.createTempFile("marquee-fixture-", ".png", context.getCacheDir());
        File[] output = new File[1];
        try {
            h.shell("wm size 1920x1080"); h.shell("wm density 160");
            Bitmap source = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888);
            source.eraseColor(0xFF00B428);
            try (FileOutputStream out = new FileOutputStream(png)) {
                assertTrue(source.compress(Bitmap.CompressFormat.PNG, 100, out));
            } finally { source.recycle(); }
            EditProject p = fixtures.track(new EditProject());
            EditProject.Clip image = new EditProject.Clip();
            image.name = "Test background"; image.image = true; image.track = 3;
            image.uri = android.net.Uri.fromFile(png).toString();
            image.width = 320; image.height = 180; image.outMs = image.sourceDurationMs = 1000;
            p.clips.add(image);
            EditProject.Overlay title = new EditProject.Overlay();
            title.text = "ICE"; title.y = 0; title.scale = 1.5f; title.startMs = 500; title.endMs = 1000;
            p.overlays.add(title);
            new ProjectStore(context).save(p);
            assertTrue(context.getSharedPreferences(EditorActivity.PREFS, 0).edit()
                    .putString("last-project", p.id).putString("mode", "AUTO").putBoolean("ui-locked", false).commit());
            try (ActivityScenario<EditorActivity> scene = ActivityScenario.launch(EditorActivity.class)) {
                h.waitLoaded(scene); h.inst.waitForIdleSync();
                int[] history = new int[1];
                scene.onActivity(a -> {
                    assertEquals(p.id, a.project.id);
                    a.deselect(); a.seek(500);
                    history[0] = a.undo.size();
                    float half = a.timeline.rowHeight() / 2f;
                    float top = a.timeline.rowTopOfOverlay(0) + half, bottom = a.timeline.rowTopOfTrack(3) + half;
                    int scroll = a.timelineScroll.getScrollX();
                    float from = a.timeline.x(50) - scroll, to = a.timeline.x(850) - scroll;
                    long now = SystemClock.uptimeMillis();
                    marqueeEvent(a, false, now, 0, MotionEvent.ACTION_DOWN, from, top);
                    marqueeEvent(a, false, now, 30, MotionEvent.ACTION_MOVE, to, bottom);
                    marqueeEvent(a, false, now, 60, MotionEvent.ACTION_UP, to, bottom);
                    assertEquals(2, a.multiCount());
                    MarqueeActions.render(a);
                    assertTrue("Rendering started", a.importing);
                    assertEquals(history[0], a.undo.size());
                    assertEquals(image.id, a.project.clips.get(0).id);
                    assertEquals(title.id, a.project.overlays.get(0).id);
                });
                boolean[] rendering = {true};
                long deadline = SystemClock.elapsedRealtime() + 90000;
                while (rendering[0] && SystemClock.elapsedRealtime() < deadline) {
                    Thread.sleep(100);
                    scene.onActivity(a -> rendering[0] = a.importing);
                }
                assertFalse("Merge exceeded the render deadline", rendering[0]);
                scene.onActivity(a -> {
                    assertEquals(p.id, a.project.id);
                    assertEquals(history[0] + 1, a.undo.size());
                    assertEquals(1, a.project.clips.size()); assertTrue(a.project.overlays.isEmpty());
                    EditProject.Clip merged = a.project.clips.get(0);
                    assertFalse(merged.image); assertNotNull(merged.nestedSource);
                    assertEquals(1000, merged.durationMs());
                    File mp4 = new File(android.net.Uri.parse(merged.uri).getPath());
                    assertEquals(new File(context.getFilesDir(), "media"), mp4.getParentFile());
                    assertTrue(mp4.getName().matches("merge-[0-9a-fA-F-]{36}\\.mp4"));
                    output[0] = mp4;
                    a.undo(false);
                    assertEquals(image.id, a.project.clips.get(0).id);
                    assertEquals(title.id, a.project.overlays.get(0).id);
                    assertEquals(500, a.project.overlays.get(0).startMs);
                    a.undo(true);
                    assertTrue(a.project.overlays.isEmpty());
                    assertEquals(merged.uri, a.project.clips.get(0).uri);
                });
            }
            MediaMetadataRetriever reader = new MediaMetadataRetriever();
            try {
                reader.setDataSource(output[0].getAbsolutePath());
                assertEquals("No title before its in-point", 0, whitePixels(reader, 100000));
                assertTrue("The rendered title appears over the image", whitePixels(reader, 750000) > 20);
            } finally { reader.release(); }
        } finally {
            if (output[0] != null) output[0].delete();
            png.delete();
            h.shell("wm size " + size); h.shell("wm density " + density);
        }
    }

    private static int whitePixels(MediaMetadataRetriever reader, long timeUs) {
        Bitmap frame = reader.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST);
        assertNotNull("Decode the merged MP4", frame);
        Bitmap sample = Bitmap.createScaledBitmap(frame, 320, 180, true);
        try {
            int green = 0, white = 0;
            for (int y = 0; y < 180; y++) for (int x = 0; x < 320; x++) {
                int px = sample.getPixel(x, y);
                int r = Color.red(px), g = Color.green(px), b = Color.blue(px);
                if (g > r + 80 && g > b + 80) green++;
                if (r > 200 && g > 200 && b > 200) white++;
            }
            assertTrue("The selected green image is present in both frames", green > 320 * 180 / 2);
            return white;
        } finally {
            if (sample != frame) sample.recycle();
            frame.recycle();
        }
    }

    private static void dragBody(EditorActivity a,float from,float to,boolean touch,boolean cancel){
        long down=SystemClock.uptimeMillis();float x=a.timeline.x(1000),half=a.timeline.rowHeight()/2f;
        event(a,touch,down,down,MotionEvent.ACTION_DOWN,x,from+half);
        // Slight horizontal jitter should never slide time during a vertical gesture.
        event(a,touch,down,down+40,MotionEvent.ACTION_MOVE,x+a.dp(4),to+half);
        event(a,touch,down,down+80,cancel?MotionEvent.ACTION_CANCEL:MotionEvent.ACTION_UP,x+a.dp(4),to+half);
    }

    @Test public void selectedPreviewKeepsEqualEdgesAtTheTopAndBottomOfTheFrame(){
        android.graphics.Bitmap image=android.graphics.Bitmap.createBitmap(160,90,android.graphics.Bitmap.Config.ARGB_8888);
        try{
            android.graphics.Paint pen=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            pen.setColor(EditorActivity.CYAN);pen.setStyle(android.graphics.Paint.Style.STROKE);pen.setStrokeWidth(3);
            PreviewEditor.drawOutline(new android.graphics.Canvas(image),new android.graphics.Path(),
                    new float[]{16,0,144,0,144,90,16,90},pen);
            assertEquals(3,pen.getStrokeWidth(),0);
            for(int i=0;i<5;i++){
                int expected=i<3?EditorActivity.CYAN:0;
                assertEquals(expected,image.getPixel(80,i));
                assertEquals(expected,image.getPixel(80,89-i));
                assertEquals(expected,image.getPixel(16+i,45));
                assertEquals(expected,image.getPixel(143-i,45));
            }
            assertEquals(0,image.getPixel(15,45));
        }finally{image.recycle();}
    }

    @Test public void diagonalFirstSampleAndQuickHandleLiftKeepTimingThroughScrollContainer() throws Exception {
        String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
        try{
            for(boolean phone:new boolean[]{true,false}){
                h.shell("wm size "+(phone?"1080x1920":"1920x1080"));
                h.shell("wm density "+(phone?"320":"160"));fixture();
                try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                    h.waitLoaded(scene);h.inst.waitForIdleSync();
                    scene.onActivity(a->{
                        a.seek(700);a.deselect();if(a.mobile!=null)a.mobile.dismiss();
                        int history=a.undo.size();float half=a.timeline.rowHeight()/2f;
                        float from=a.timeline.rowTopOfOverlay(2)+half,to=a.timeline.rowTopOfOverlay(1)+half;
                        float x=a.timeline.x(1000)-a.timelineScroll.getScrollX();
                        long now=SystemClock.uptimeMillis();
                        dispatch(a,phone,now,0,MotionEvent.ACTION_DOWN,x,from);
                        dispatch(a,phone,now,16,MotionEvent.ACTION_MOVE,x+a.dp(7),from+a.dp(6));
                        dispatch(a,phone,now,32,MotionEvent.ACTION_MOVE,x+a.dp(9),to);
                        dispatch(a,phone,now,48,MotionEvent.ACTION_UP,x+a.dp(9),to);
                        assertEquals("Shape 3",a.project.overlays.get(1).name);
                        assertEquals(0,a.project.overlays.get(1).startMs);
                        assertEquals(history+1,a.undo.size());assertEquals(700,a.project.playheadMs);
                        float main=a.timeline.rowTopOfTrack(0)+half,upper=a.timeline.rowTopOfTrack(1)+half;
                        // Simulate a coalesced pointer move. The release ends on a different row.
                        float handle=a.dp(phone?22:13);
                        dispatch(a,phone,now+60,0,MotionEvent.ACTION_DOWN,handle,main);
                        dispatch(a,phone,now+60,40,MotionEvent.ACTION_UP,handle,upper);
                        assertEquals(1,a.clip().track);assertEquals(0,a.project.placements().get(a.selected).startMs);
                        assertEquals(history+2,a.undo.size());assertEquals(700,a.project.playheadMs);
                        a.undo(false);assertEquals(0,a.clip().track);
                    });
                }
            }
        }finally{h.shell("wm size "+size);h.shell("wm density "+density);}
    }

    private static void dispatch(EditorActivity a,boolean phone,long down,int offset,int action,float x,float y){
        MotionEvent e=MotionEvent.obtain(down,down+offset,action,x,y,0);
        e.setSource(phone?InputDevice.SOURCE_TOUCHSCREEN:InputDevice.SOURCE_MOUSE);
        try{assertTrue("Native timeline dispatch",a.timelineScroll.dispatchTouchEvent(e));}
        finally{e.recycle();}
    }

    @Test public void shortcutSplitHonorsLocksAndSplitsOverlaysAndFitToggles() throws Exception {
        fixture();
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);h.inst.waitForIdleSync();
            scene.onActivity(a->{
                a.seek(1000); a.selectClip(0,false); int history=a.undo.size();
                a.project.tracks[0].locked=true; Shortcuts.execute(a,Shortcuts.Command.SPLIT);
                assertEquals(1,a.project.clips.size());assertEquals(history,a.undo.size());
                a.project.tracks[0].locked=false;a.selectOverlay(0);
                a.overlay().locked=true;Shortcuts.execute(a,Shortcuts.Command.SPLIT);
                assertEquals(3,a.project.overlays.size());assertEquals(history,a.undo.size());
                a.overlay().locked=false;Shortcuts.execute(a,Shortcuts.Command.SPLIT);
                assertEquals(4,a.project.overlays.size());assertEquals(history+1,a.undo.size());
                assertEquals(1000,a.project.overlays.get(0).endMs);
                assertEquals(1000,a.project.overlays.get(1).startMs);
                a.undo(false);a.project.overlays.get(0).endMs=3600000L;
                float prior=a.pixelsPerSecond;a.fitTimeline();
                assertTrue(a.pixelsPerSecond>0&&a.pixelsPerSecond<8);
                assertTrue(a.timeline.x(3600000L)-a.timelineScroll.getScrollX()<=a.timeline.viewport());
                a.fitTimeline();assertEquals(prior,a.pixelsPerSecond,0);
            });
        }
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
