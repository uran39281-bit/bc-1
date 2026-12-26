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
