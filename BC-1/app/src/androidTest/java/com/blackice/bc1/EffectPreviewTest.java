package com.blackice.bc1;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Movie;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.Spinner;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.core.EffectCatalog;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.ProjectStore;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Native GIF decoding, real viewport/lifecycle boundaries, mode selection and retained undo. */
@RunWith(AndroidJUnit4.class)
@SuppressWarnings("deprecation")
public class EffectPreviewTest {
    private final WorkspaceV2Test h=new WorkspaceV2Test();

    @Test public void allEightyPreviewsDecodeAtOneSizeAndLoopWithoutAJump()throws Exception {
        Context context=h.inst.getTargetContext();
        for(int id=1;id<EffectCatalog.count();id++) {
            Movie movie;
            try(InputStream stream=context.getAssets().open(EffectPreviewPlayer.asset(id,"gif"))){movie=Movie.decodeStream(stream);}
            assertNotNull(EffectCatalog.name(id),movie);assertEquals(192,movie.width());assertEquals(108,movie.height());assertEquals(3000,movie.duration());
            Bitmap start=Bitmap.createBitmap(192,108,Bitmap.Config.ARGB_8888),end=Bitmap.createBitmap(192,108,Bitmap.Config.ARGB_8888);
            movie.setTime(0);movie.draw(new Canvas(start),0,0);movie.setTime(movie.duration()-1);movie.draw(new Canvas(end),0,0);
            assertTrue(EffectCatalog.name(id)+" loop seam",start.sameAs(end));start.recycle();end.recycle();
            try(InputStream stream=context.getAssets().open(EffectPreviewPlayer.asset(id,"webp"))){Bitmap poster=BitmapFactory.decodeStream(stream);assertNotNull(poster);assertEquals(192,poster.getWidth());assertEquals(108,poster.getHeight());poster.recycle();}
        }
    }

    @Test public void phoneAndWideOnlyAnimateVisibleCardsAndReleaseOnCloseAndBackground()throws Exception {
        String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
        String animationScale=h.shell("settings get global animator_duration_scale").trim();
        Context context=h.inst.getTargetContext();SharedPreferences prefs=context.getSharedPreferences(EditorActivity.PREFS,0);
        String mode=prefs.getString("mode","AUTO"),last=prefs.getString("last-project",null);boolean reduced=prefs.getBoolean("reduced-motion",false);
        try {
            h.shell("settings put global animator_duration_scale 1");
            for(boolean wide:new boolean[]{false,true}) {
                h.shell("wm size "+(wide?"1920x1080":"824x1784"));h.shell("wm density "+(wide?"160":"320"));
                EditProject project=fixture(context);prefs.edit().putString("last-project",project.id).putString("mode",wide?"WIDE":"PHONE").putBoolean("reduced-motion",false).commit();
                try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)) {
                    h.waitLoaded(scene);scene.onActivity(a->{a.deselect();a.effectCatalog.open();WorkspaceV2Test.described(a.getWindow().getDecorView(),"Color & Tone").performClick();WorkspaceV2Test.openCatalogSearch(a);});
                    waitForAnimation(scene);
                    AtomicReference<EffectPreviewPlayer.Preview> first=new AtomicReference<>();AtomicReference<EffectPreviewPlayer> owner=new AtomicReference<>();
                    scene.onActivity(a->{owner.set(a.effectCatalog.previews);List<EffectPreviewPlayer.Preview> cards=cards(a.getWindow().getDecorView());assertTrue(cards.size()>6);first.set(cards.get(0));assertTrue(first.get().animating());assertTrue(owner.get().activeCount()<=EffectPreviewPlayer.MAX_ANIMATED);assertTrue(owner.get().posterBytes()<=EffectPreviewPlayer.POSTER_BUDGET_BYTES);assertTrue("Animations do not require a selected clip",a.selected<0);
                        ScrollView list=(ScrollView)WorkspaceV2Test.described(a.getWindow().getDecorView(),"Effect preview list");
                        assertTrue("Catalog list has a bounded viewport",list.getHeight()>0&&list.getHeight()<list.getChildAt(0).getHeight());
                        View search=WorkspaceV2Test.described(a.getWindow().getDecorView(),"Search effects...");
                        android.graphics.Rect searchBounds=new android.graphics.Rect(),listBounds=new android.graphics.Rect();
                        assertNotNull(search);assertTrue(search.getGlobalVisibleRect(searchBounds));assertTrue(list.getGlobalVisibleRect(listBounds));
                        assertTrue("Search must be entirely above the visible effect list",searchBounds.bottom<=listBounds.top);
                        assertTrue("Search and effect list have a real gap",listBounds.top-searchBounds.bottom>=a.dp(4));
                        if(wide){ScrollView outer=(ScrollView)a.mediaBrowser.getParent();assertTrue("Catalog header remains inside the desktop viewport",a.mediaBrowser.getHeight()<=outer.getHeight()-outer.getPaddingTop()-outer.getPaddingBottom());}
                    });
                    Thread.sleep(1600);
                    h.capture("v156-effects-"+(wide?"wide":"phone"));
                    scene.onActivity(a->((ScrollView)WorkspaceV2Test.described(a.getWindow().getDecorView(),"Effect preview list")).fullScroll(View.FOCUS_DOWN));
                    waitForScrolledPreviews(scene,first.get(),owner.get(),wide);
                    scene.onActivity(a->{ScrollView list=(ScrollView)WorkspaceV2Test.described(a.getWindow().getDecorView(),"Effect preview list");assertTrue("Bottom scroll moves the inner list",list.getScrollY()>0);assertFalse("Offscreen animation released",first.get().animating());assertTrue("Animated preview budget after scroll: "+owner.get().activeCount(),owner.get().activeCount()<=EffectPreviewPlayer.MAX_ANIMATED);assertTrue("Settled preview decoder queue: "+owner.get().queuedCount(),owner.get().queuedCount()<=EffectPreviewPlayer.MAX_ANIMATED);});
                    if(wide){
                        int[] position={0};scene.onActivity(a->position[0]=((ScrollView)WorkspaceV2Test.described(a.getWindow().getDecorView(),"Effect preview list")).getScrollY());
                        scene.recreate();h.waitLoaded(scene);waitForAnimation(scene);
                        scene.onActivity(a->{assertTrue("Recreation closes the old preview owner",owner.get().isClosed());assertEquals("Category survives recreation",0,a.effectCatalog.category);ScrollView list=(ScrollView)WorkspaceV2Test.described(a.getWindow().getDecorView(),"Effect preview list");assertEquals("Measured desktop viewport restores its scroll",position[0],list.getScrollY());owner.set(a.effectCatalog.previews);});
                    }
                    scene.moveToState(Lifecycle.State.CREATED);
                    assertEquals("No animations retained in background",0,owner.get().activeCount());
                    scene.moveToState(Lifecycle.State.RESUMED);waitForAnimation(scene);
                    scene.onActivity(a->{a.effectCatalog.close();assertTrue(owner.get().isClosed());assertEquals(0,owner.get().activeCount());assertEquals(0,owner.get().registeredCount());assertEquals(0,owner.get().posterBytes());});
                    // Repeated open/close exposes retained decoder/view ownership, without relying on GC timing.
                    for(int repeat=0;repeat<4;repeat++) {
                        scene.onActivity(a->{a.effectCatalog.open();WorkspaceV2Test.described(a.getWindow().getDecorView(),"Atmosphere & Overlays").performClick();});
                        waitForAnimation(scene);scene.onActivity(a->{EffectPreviewPlayer old=a.effectCatalog.previews;a.effectCatalog.close();assertTrue(old.isClosed());assertEquals(0,old.registeredCount());assertEquals(0,old.queuedCount());});
                    }
                }
            }
        }finally {
            h.shell("wm size "+size);h.shell("wm density "+density);
            h.shell("settings "+("null".equals(animationScale)?"delete global animator_duration_scale":"put global animator_duration_scale "+animationScale));
            prefs.edit().putString("mode",mode).putString("last-project",last).putBoolean("reduced-motion",reduced).commit();
        }
    }

    @Test public void choosingPreviewModeDoesNotEditAndApplyUsesThePreviewedMode()throws Exception {
        Context context=h.inst.getTargetContext();EditProject project=fixture(context);
        SharedPreferences prefs=context.getSharedPreferences(EditorActivity.PREFS,0);String last=prefs.getString("last-project",null);boolean reduced=prefs.getBoolean("reduced-motion",false);
        prefs.edit().putString("last-project",project.id).putBoolean("reduced-motion",true).commit();
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)) {
            h.waitLoaded(scene);AtomicReference<String> before=new AtomicReference<>();
            scene.onActivity(a->{
                a.deselect();a.effectCatalog.open();
                EditText search=WorkspaceV2Test.openCatalogSearch(a);
                search.setText("Motion Blur");
                View root=a.getWindow().getDecorView();
                View disabled=WorkspaceV2Test.described(root,"Blur. Select one visual layer to apply.");
                assertNotNull(disabled);assertFalse(disabled.isEnabled());
                assertEquals(13,cards(root).get(0).effectId());
                a.selectClip(0,false);before.set(PortraitWorkspaceTest.document(a.project));
                assertTrue(WorkspaceV2Test.described(root,"Blur. Apply effect.").isEnabled());
                // Start from another mode so the closed spinner cannot satisfy a search for Motion.
                WorkspaceV2Test.openCatalogSearch(a).setText("Gaussian Blur");
                assertEquals(1,cards(root).get(0).effectId());
            });
            h.inst.waitForIdleSync();
            scene.onActivity(a->{
                Spinner modes=(Spinner)WorkspaceV2Test.described(a.getWindow().getDecorView(),"Preview mode for Blur");assertNotNull(modes);
                assertTrue("The caption mode control opens its named choices",modes.performClick());
            });
            WorkflowControlsTest.click(h,"Motion");
            long deadline=SystemClock.uptimeMillis()+6000;
            boolean[] selected={false};
            do{
                scene.onActivity(a->{
                    List<EffectPreviewPlayer.Preview> previews=cards(a.getWindow().getDecorView());
                    selected[0]=previews.size()==1&&previews.get(0).effectId()==13&&previews.get(0).ready();
                });
                if(selected[0])break;
                Thread.sleep(40);
            }while(SystemClock.uptimeMillis()<deadline);
            assertTrue("The chosen Motion preview poster is displayed before Apply",selected[0]);
            scene.onActivity(a->{assertEquals(before.get(),PortraitWorkspaceTest.document(a.project));List<EffectPreviewPlayer.Preview> previews=cards(a.getWindow().getDecorView());assertEquals(1,previews.size());assertEquals(13,previews.get(0).effectId());assertEquals("Reduced motion uses a static poster",0,a.effectCatalog.previews.activeCount());View apply=WorkspaceV2Test.described(a.getWindow().getDecorView(),"Blur. Apply effect.");assertNotNull(apply);int undo=a.undo.size();apply.performClick();assertEquals(1,a.clip().effects().size());assertEquals(13,a.clip().effects().get(0).type);assertEquals(undo+1,a.undo.size());
                if(a.mobile!=null){
                    assertFalse("Phone opens the applied settings",a.effectCatalog.showing);
                    assertNotNull(WorkspaceV2Test.described(a.inspector,"Angle"));
                }
                a.undo(false);assertTrue(a.clip().effects().isEmpty());
                if(a.mobile!=null){
                    a.effectCatalog.open();
                    WorkspaceV2Test.openCatalogSearch(a).setText("Motion Blur");
                }
            });
            scene.recreate();h.waitLoaded(scene);h.inst.waitForIdleSync();
            scene.onActivity(a->{assertTrue(a.effectCatalog.showing);assertEquals(13,cards(a.getWindow().getDecorView()).get(0).effectId());a.effectCatalog.close();});
        }finally {prefs.edit().putString("last-project",last).putBoolean("reduced-motion",reduced).commit();}
    }

    @Test public void catalogTargetsSelectedOverlayAndNewAdjustmentOnly()throws Exception {
        Context context=h.inst.getTargetContext();
        EditProject project=fixture(context);
        project.overlays.add(com.blackice.bc1.editor.ShapeCatalog.create(1,0));
        project.overlays.add(new EditProject.Overlay());
        new ProjectStore(context).save(project);
        SharedPreferences prefs=context.getSharedPreferences(EditorActivity.PREFS,0);
        String last=prefs.getString("last-project",null);
        prefs.edit().putString("last-project",project.id).commit();
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);
            scene.onActivity(a->{
                a.deselect();a.panels.openEffectsTab();assertTrue(a.effectCatalog.showing);
                assertNull(a.effectCatalog.target());a.effectCatalog.close();
                a.selectOverlay(0);a.panels.category("Effects");assertTrue(a.effectCatalog.showing);
                applyInvert(a);
                assertEquals(25,a.project.overlays.get(0).effect);
                assertTrue(a.project.clips.get(0).effects().isEmpty());
                assertTrue(a.project.overlays.get(1).effects().isEmpty());
                a.selectOverlay(1);
                if(a.mobile!=null)a.panels.category("Effects");
                applyInvert(a);
                assertEquals(25,a.overlay().effect);
                a.effectCatalog.close();
                a.addAdjustmentLayer();
                assertTrue(a.overlay().adjustment);
                assertEquals(a.project.durationMs(),a.overlay().endMs);
                applyInvert(a);
                assertEquals(25,a.overlay().effect);
                a.undo(false);
                assertTrue(a.project.overlays.get(2).effects().isEmpty());
                assertEquals(25,a.project.overlays.get(1).effect);
            });
        }finally{prefs.edit().putString("last-project",last).commit();}
    }
    private static void options(EditorActivity a,int position){
        View menu=WorkspaceV2Test.described(a.inspector,"Effect options "+position);
        assertNotNull(menu);
        if(!menu.isSelected())assertTrue(menu.performClick());
        assertNotNull(WorkspaceV2Test.text(a.inspector,"Remove Effect"));
    }
    private static void searchAndApply(EditorActivity a,String query,String description){
        if(!a.effectCatalog.showing)a.effectCatalog.open();
        View root=a.getWindow().getDecorView();
        WorkspaceV2Test.openCatalogSearch(a).setText(query);
        View action=WorkspaceV2Test.described(root,description);
        assertNotNull(description,action);
        assertTrue(description,action.isEnabled());
        assertTrue(description,action.performClick());
    }
    @Test public void stackCommandsAndSearchPresetsAreIndependentAndUndoable()throws Exception{
        Context context=h.inst.getTargetContext();EditProject project=fixture(context);
        SharedPreferences prefs=context.getSharedPreferences(EditorActivity.PREFS,0);
        String last=prefs.getString("last-project",null);
        prefs.edit().putString("last-project",project.id).commit();
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);
            scene.onActivity(a->{
                a.selectClip(0,false);a.panels.category("Effects");
                searchAndApply(a,"Cool","Color Essentials · Cool. Apply effect.");
                assertEquals(67,a.clip().effect);assertEquals(.3f,a.clip().effectParams()[0],.0001f);
                int undo=a.undo.size();
                String first=a.clip().effects().get(0).id;
                searchAndApply(a,"Color Essentials","Color Essentials. Apply effect.");
                assertEquals(undo+1,a.undo.size());assertEquals(2,a.clip().effects().size());
                assertNotEquals(first,a.clip().effects().get(1).id);
                a.undo(false);
                assertEquals(undo,a.undo.size());assertEquals(1,a.clip().effects().size());
                a.transformPanel.menus.selectedEffectId=first;a.renderInspector();
                for(String control:new String[]{"Temperature","Tint","Saturation","Vibrance","Mix"})
                    assertNotNull(control,WorkspaceV2Test.described(a.inspector,control));
                assertTrue(WorkspaceV2Test.described(a.inspector,"Collapse effect 1").performClick());
                assertNull(WorkspaceV2Test.text(a.inspector,"Effect strength"));
                assertTrue(WorkspaceV2Test.described(a.inspector,"Expand effect 1").performClick());
                assertNotNull(WorkspaceV2Test.text(a.inspector,"Effect strength"));
                options(a,1);
                WorkspaceV2Test.text(a.inspector,"Duplicate").performClick();
                assertEquals(2,a.clip().effects().size());
                String copy=a.clip().effects().get(1).id;assertNotEquals(first,copy);
                WorkspaceV2Test.described(a.inspector,"Disable effect 2").performClick();
                assertTrue(a.clip().effect(first).enabled);assertFalse(a.clip().effect(copy).enabled);
                options(a,2);
                WorkspaceV2Test.described(a.inspector,"Move effect up").performClick();
                assertEquals(copy,a.clip().effects().get(0).id);
                assertFalse(a.clip().effect(copy).enabled);
                a.undo(false);assertEquals(first,a.clip().effects().get(0).id);
                a.transformPanel.menus.selectedEffectId=copy;a.renderInspector();
                options(a,2);
                WorkspaceV2Test.text(a.inspector,"Replace").performClick();
                searchAndApply(a,"blue screen","Chroma Key · Blue. Replace effect.");
                assertEquals(69,a.clip().effect(copy).type);
                assertEquals(2f/3,a.clip().effect(copy).resolved()[0],.0001f);
                assertEquals(.3f,a.clip().effect(first).resolved()[0],.0001f);
                assertEquals(2,a.clip().effects().size());
                options(a,2);
                WorkspaceV2Test.text(a.inspector,"Remove Effect").performClick();
                assertEquals(1,a.clip().effects().size());
                assertNull(a.clip().effect(copy));assertNotNull(a.clip().effect(first));
                a.effectCatalog.close();
            });
        }finally{prefs.edit().putString("last-project",last).commit();}
    }
    @Test public void namedGrainPresetsApplyToOneSlotAndUndo()throws Exception {
        Context context=h.inst.getTargetContext();
        try(ProjectFixtureScope fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS)){
            EditProject project=fixtures.track(fixture(context));
            context.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",project.id)
                    .putBoolean("ui-locked",false).commit();
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                h.waitLoaded(scene);
                scene.onActivity(a->{
                    a.selectClip(0,false);a.panels.category("Effects");
                    searchAndApply(a,"Fine Grain","Film Grain · Fine Grain. Apply effect.");
                    assertEquals(42,a.clip().effect);
                    assertEquals(.45f,a.clip().effectParams()[0],.0001f);
                    assertEquals(.5f,a.clip().effectParams()[1],.0001f);
                    String slot=a.clip().effects().get(0).id;
                    options(a,1);
                    assertTrue(WorkspaceV2Test.text(a.inspector,"Replace").performClick());
                    searchAndApply(a,"Coarse Grain","Film Grain · Coarse Grain. Replace effect.");
                    assertEquals(1,a.clip().effects().size());
                    assertEquals(slot,a.clip().effects().get(0).id);
                    assertEquals(.95f,a.clip().effectParams()[0],.0001f);
                    assertEquals(.5f,a.clip().effectParams()[1],.0001f);
                    a.undo(false);
                    assertEquals(slot,a.clip().effects().get(0).id);
                    assertEquals(.45f,a.clip().effectParams()[0],.0001f);
                });
            }
        }
    }


    @Test public void bwLevelsModeAppliesToImageAndExposesItsOwnControls()throws Exception {
        Context context=h.inst.getTargetContext();
        try(ProjectFixtureScope fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS)){
            EditProject project=fixtures.track(fixture(context));
            context.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",project.id)
                    .putBoolean("ui-locked",false).commit();
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                h.waitLoaded(scene);
                scene.onActivity(a->{
                    a.selectClip(0,false);a.panels.category("Effects");
                    searchAndApply(a,"B&W Levels","Black & White. Apply effect.");
                    assertEquals(1,a.clip().effects().size());
                    assertEquals(86,a.clip().effect);
                    assertArrayEquals(new float[]{0f,1f,.5f,0f},a.clip().effects().get(0).resolved(),.0001f);
                    for(String control:new String[]{"Black point","White point","Midtones"})
                        assertNotNull(control,WorkspaceV2Test.described(a.inspector,control));
                    a.undo(false);
                    assertTrue(a.clip().effects().isEmpty());
                });
            }
        }
    }

    @Test public void darkMaskModeAppliesToImageAndExposesDim()throws Exception {
        Context context=h.inst.getTargetContext();
        try(ProjectFixtureScope fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS)){
            EditProject project=fixtures.track(fixture(context));
            context.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",project.id)
                    .putBoolean("ui-locked",false).commit();
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                h.waitLoaded(scene);
                scene.onActivity(a->{
                    a.selectClip(0,false);a.panels.category("Effects");
                    searchAndApply(a,"Dark Mask","Shape & Gradient Mask. Apply effect.");
                    assertEquals(1,a.clip().effects().size());
                    assertEquals(87,a.clip().effect);
                    assertArrayEquals(new float[]{.5f,0f,0f,0f},a.clip().effects().get(0).resolved(),.0001f);
                    assertNotNull("Dim",WorkspaceV2Test.described(a.inspector,"Dim"));
                    a.undo(false);
                    assertTrue(a.clip().effects().isEmpty());
                });
            }
        }
    }

    // Native input covers hit testing and parent interception, which performClick bypasses.
    private void tapCardLabel(ActivityScenario<EditorActivity> scene,String description,String label)throws Exception {
        h.waitPresented(scene);
        scene.onActivity(a->{
            View card=WorkspaceV2Test.described(a.getWindow().getDecorView(),description);
            assertNotNull(description,card);assertTrue("The selected layer enables this card",card.isEnabled());
            View name=WorkspaceV2Test.text(card,label);assertNotNull(label,name);
            name.requestRectangleOnScreen(new Rect(0,0,name.getWidth(),name.getHeight()),true);
        });
        h.inst.waitForIdleSync();
        PresentedLayoutStability stable=new PresentedLayoutStability(3);
        int[] point=new int[2];boolean[] ready={false};
        long deadline=SystemClock.uptimeMillis()+6000;
        do{
            scene.onActivity(a->{
                View card=WorkspaceV2Test.described(a.getWindow().getDecorView(),description);
                View name=card==null?null:WorkspaceV2Test.text(card,label);
                Rect visible=new Rect();
                ready[0]=stableTouchTarget(a,name,stable,visible);
                if(ready[0]){
                    assertTrue(card.isEnabled()&&card.isClickable());
                    point[0]=visible.centerX();point[1]=visible.centerY();
                }
            });
            if(ready[0])break;
            Thread.sleep(40);
        }while(SystemClock.uptimeMillis()<deadline);
        assertTrue("The visible label must have a stable nonempty touch target: "+label,ready[0]);
        h.shell("input tap "+point[0]+" "+point[1]);
        h.inst.waitForIdleSync();
    }

    private static boolean stableTouchTarget(EditorActivity a,View target,PresentedLayoutStability stable,Rect visible){
        View root=a.getWindow().getDecorView();
        if(target==null||!target.isShown()||!root.hasWindowFocus()||root.isLayoutRequested()
                ||a.keyboardVisible()||!target.getLocalVisibleRect(visible)||visible.isEmpty()){
            stable.reset();return false;
        }
        int[] origin=new int[2];
        target.getLocationOnScreen(origin);
        visible.offset(origin[0],origin[1]);
        return stable.observe(target,true,visible.left,visible.top,visible.right,visible.bottom);
    }

    @Test public void keyboardBackKeepsTheSearchAndImageTargetForOneTap()throws Exception{
        Context context=h.inst.getTargetContext();
        String setting="show_ime_with_hard_keyboard";
        String previous=h.shell("settings get secure "+setting).trim();
        try(ProjectFixtureScope fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS,DynamicWorkspace.PREFS)){
            h.shell("settings put secure "+setting+" 1");
            EditProject project=fixtures.track(fixture(context));
            context.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",project.id)
                    .putString("mode","PHONE").putBoolean("ui-locked",false).commit();
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                h.waitPresented(scene);
                int[] history={-1};
                scene.onActivity(a->{
                    a.selectClip(0,false);a.panels.category("Effects");history[0]=a.undo.size();
                });
                h.waitPresented(scene);
                scene.onActivity(a->{
                    assertTrue(WorkspaceV2Test.described(a.getWindow().getDecorView(),"Search effects").performClick());
                });
                awaitKeyboard(scene,true);
                h.inst.sendStringSync("invert");
                h.inst.waitForIdleSync();
                scene.onActivity(a->{
                    assertEquals("invert",a.effectCatalog.query);
                    assertTrue(a.keyboardVisible());
                });
                h.inst.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK);
                awaitKeyboard(scene,false);
                scene.onActivity(a->{
                    assertTrue(a.effectCatalog.showing);
                    assertEquals("invert",a.effectCatalog.query);
                    assertEquals(project.clips.get(0).id,a.clip().id);
                    assertTrue(a.clip().effects().isEmpty());assertEquals(history[0],a.undo.size());
                });
                tapCardLabel(scene,"Invert. Apply effect.","Invert");
                scene.onActivity(a->{
                    assertEquals(project.clips.get(0).id,a.clip().id);
                    assertEquals(history[0]+1,a.undo.size());
                    assertEquals(1,a.clip().effects().size());
                    assertEquals(25,a.clip().effects().get(0).type);
                });
            }
        }finally{
            if("null".equals(previous))h.shell("settings delete secure "+setting);
            else h.shell("settings put secure "+setting+" "+previous);
        }
    }

    private void awaitKeyboard(ActivityScenario<EditorActivity> scene,boolean visible)throws Exception{
        long deadline=SystemClock.uptimeMillis()+6000;
        boolean[] ready={false};
        do{
            scene.onActivity(a->ready[0]=a.keyboardVisible()==visible&&a.getWindow().getDecorView().hasWindowFocus());
            if(ready[0]){h.inst.waitForIdleSync();return;}
            Thread.sleep(40);
        }while(SystemClock.uptimeMillis()<deadline);
        fail("Catalog keyboard did not become "+(visible?"visible":"hidden"));
    }

    @Test public void oneThumbnailTapChangesBothStackAndLiveImage()throws Exception{
        verifyOneThumbnailTap(false);
    }

    @Test public void oneThumbnailTapChangesBothStackAndLiveImageOverlay()throws Exception{
        verifyOneThumbnailTap(true);
    }

    private void verifyOneThumbnailTap(boolean overlay)throws Exception{
        Context context=h.inst.getTargetContext();
        try(ProjectFixtureScope fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS,DynamicWorkspace.PREFS)){
            EditProject project=fixtures.track(fixture(context));
            if(overlay){
                // The center must come from the overlay even before the tap.
                project.clips.get(0).opacity=0f;
                EditProject.Overlay image=new EditProject.Overlay();
                image.imageUri=project.clips.get(0).uri;
                image.name="Tap timing overlay";
                image.text="";
                image.y=0f;
                image.endMs=4000;
                project.overlays.add(image);
                new ProjectStore(context).save(project);
            }
            String targetId=overlay?project.overlays.get(0).id:project.clips.get(0).id;
            context.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",project.id)
                .putBoolean("ui-locked",false).putBoolean("reduced-motion",false).commit();
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                h.waitPresented(scene);
                scene.onActivity(a->{
                    if(overlay)a.selectOverlay(0);else a.selectClip(0,false);
                    a.panels.category("Effects");
                    WorkspaceV2Test.openCatalogSearch(a).setText("Invert");
                });
                h.waitPresented(scene);
                scene.onActivity(a->{
                    View card=WorkspaceV2Test.described(a.getWindow().getDecorView(),"Invert. Apply effect.");
                    assertNotNull(card);
                    View thumbnail=card.findViewWithTag("effect-preview-frame");
                    assertNotNull(thumbnail);
                    thumbnail.requestRectangleOnScreen(new Rect(0,0,thumbnail.getWidth(),thumbnail.getHeight()),true);
                });
                // The live texture and layout can both be ready before the resized editor is drawn.
                CountDownLatch committed=new CountDownLatch(1);
                scene.onActivity(a->{
                    View root=a.getWindow().getDecorView();
                    root.getViewTreeObserver().registerFrameCommitCallback(
                            ()->root.postOnAnimation(()->root.postOnAnimation(committed::countDown)));
                    root.invalidate();
                });
                assertTrue("The catalog window committed a frame before the native tap",committed.await(6,TimeUnit.SECONDS));
                PresentedLayoutStability stable=new PresentedLayoutStability(3);
                View[] hitTarget={null};
                int[] point=new int[2];long[] tap={-1},frame={-1};int[] history={-1};
                int[] cardDown={0},cardUp={0},cardCancel={0};
                boolean[] ready={false};String[] state={"no card"},lastRoute={"no native snapshot sampled"};
                String editor=context.getPackageName()+"/"+EditorActivity.class.getName();
                long deadline=SystemClock.uptimeMillis()+6000;
                do{
                    scene.onActivity(a->{
                        View root=a.getWindow().getDecorView();
                        View card=WorkspaceV2Test.described(root,"Invert. Apply effect.");
                        View thumbnail=loadedThumbnail(card);
                        Rect visible=new Rect();
                        boolean original=matchesCenter(a,0x406588);
                        if(!original||thumbnail==null)stable.reset();
                        ready[0]=original&&stableTouchTarget(a,thumbnail,stable,visible);
                        state[0]="original="+original+" loaded="+(thumbnail!=null)+" ime="+a.keyboardVisible()+" bounds="+visible;
                        if(!ready[0])return;
                        assertTrue(card.isEnabled()&&card.isClickable());
                        assertFalse("Catalog browsing defers speculative playback rendering",a.previewProxy.preparing());
                        EditProject.EffectLayer layer=overlay?a.overlay():a.clip();
                        assertNotNull(layer);assertEquals(targetId,layer.id);
                        assertTrue(layer.effects().isEmpty());history[0]=a.undo.size();
                        hitTarget[0]=thumbnail;
                        point[0]=visible.centerX();point[1]=visible.centerY();
                        card.setOnTouchListener((v,e)->{
                            if(e.getActionMasked()==MotionEvent.ACTION_DOWN)cardDown[0]++;
                            if(e.getActionMasked()==MotionEvent.ACTION_CANCEL)cardCancel[0]++;
                            if(e.getActionMasked()==MotionEvent.ACTION_UP){
                                cardUp[0]++;
                                tap[0]=e.getEventTime();
                                a.liveView.postOnAnimation(new Runnable(){
                                    public void run(){
                                        if(a.isDestroyed()||SystemClock.uptimeMillis()-tap[0]>6000)return;
                                        EditProject.EffectLayer current=overlay?a.overlay():a.clip();
                                        if(current!=null&&targetId.equals(current.id)&&current.effects().size()==1
                                                &&matchesCenter(a,0x8c857e))
                                            frame[0]=SystemClock.uptimeMillis();
                                        else a.liveView.postOnAnimation(this);
                                    }
                                });
                            }
                            return false;
                        });
                    });
                    if(ready[0]){
                        NativeDispatcherWindows routing=NativeDispatcherWindows.parse(h.shell("dumpsys input"),editor,0);
                        boolean clear=NativeDispatcherWindows.clearTarget(routing,point[0],point[1],point[0]+1,point[1]+1);
                        scene.onActivity(a->{
                            View card=WorkspaceV2Test.described(a.getWindow().getDecorView(),"Invert. Apply effect.");
                            View current=loadedThumbnail(card);
                            Rect visible=new Rect();
                            ready[0]=clear&&card!=null&&card.isEnabled()&&card.isClickable()
                                    &&current==hitTarget[0]&&stableTouchTarget(a,current,stable,visible)
                                    &&visible.centerX()==point[0]&&visible.centerY()==point[1];
                            lastRoute[0]="native="+(routing==null?"unavailable":clear?"clear":"not clear")
                                    +" point="+point[0]+","+point[1]+" finalBounds="+visible;
                        });
                        if(ready[0])break;
                        stable.reset();
                    }
                    Thread.sleep(40);
                }while(SystemClock.uptimeMillis()<deadline);
                assertTrue("Original fixture is visible before the tap on a stable thumbnail: "
                        +state[0]+" "+lastRoute[0],ready[0]);
                android.util.Log.i("BC1TapTiming","thumbnail hit: "+state[0]+" "+lastRoute[0]);
                h.shell("input tap "+point[0]+" "+point[1]);
                deadline=SystemClock.uptimeMillis()+6000;
                boolean[] seen={false};
                do{
                    scene.onActivity(a->seen[0]=frame[0]>=0);
                    if(seen[0])break;
                    Thread.sleep(30);
                }while(SystemClock.uptimeMillis()<deadline);
                scene.onActivity(a->{
                    EditProject.EffectLayer layer=overlay?a.overlay():a.clip();
                    assertNotNull(layer);assertEquals(targetId,layer.id);
                    String input=" effects="+layer.effects().size()+" catalogOpen="+a.effectCatalog.showing
                            +" down="+cardDown[0]+" up="+cardUp[0]+" cancel="+cardCancel[0];
                    assertEquals("One native DOWN reached the card;"+input,1,cardDown[0]);
                    assertEquals("One native UP reached the card;"+input,1,cardUp[0]);
                    assertEquals("The card received a complete tap;"+input,0,cardCancel[0]);
                    assertTrue("The card recorded the native tap timestamp",tap[0]>=0);
                    assertEquals(history[0]+1,a.undo.size());assertEquals(1,layer.effects().size());
                    assertEquals(25,layer.effects().get(0).type);
                    if(overlay)assertTrue("The underlying clip must have no effects",a.project.clips.get(0).effects().isEmpty());
                    assertNotNull(WorkspaceV2Test.described(a.inspector,"Disable effect 1"));
                    assertTrue("The preview must show inverted pixels",frame[0]>=tap[0]);
                    String source=overlay?"image overlay":"image";
                    android.util.Log.i("BC1TapTiming",source+" invert tap_to_preview_ms="+(frame[0]-tap[0]));
                    assertTrue("Tap-to-preview reached the reported three second delay",frame[0]-tap[0]<3000);
                });
            }
        }
    }
    private static View loadedThumbnail(View card){
        if(card==null)return null;
        // The decoder installs the tooltip with the poster or movie. Tap that actual child.
        for(EffectPreviewPlayer.Preview preview:cards(card)){
            if(preview.ready()||preview.animating())return preview;
        }
        return null;
    }

    private static boolean matchesCenter(EditorActivity a,int rgb){
        if(!a.liveView.isAvailable()||!a.liveView.isShown())return false;
        Bitmap frame=a.liveView.getBitmap(32,18);
        if(frame==null)return false;
        try{
            int pixel=frame.getPixel(16,9);
            for(int shift:new int[]{0,8,16})if(Math.abs(((pixel>>shift)&255)-((rgb>>shift)&255))>16)return false;
            return true;
        }finally{frame.recycle();}
    }

    @Test public void animationsAdvanceAfterReopeningAndSwitchingProjects()throws Exception{
        Context context=h.inst.getTargetContext();
        String scale=h.shell("settings get global animator_duration_scale").trim();
        try(ProjectFixtureScope fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS,DynamicWorkspace.PREFS)){
            h.shell("settings put global animator_duration_scale 1");
            EditProject first=fixtures.track(fixture(context)),second=fixtures.track(fixture(context));
            assertNotEquals(first.id,second.id);
            for(EditProject project:new EditProject[]{first,first,second}){
                context.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",project.id)
                    .putBoolean("reduced-motion",false).commit();
                AtomicReference<EffectPreviewPlayer> owner=new AtomicReference<>();
                try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                    h.waitPresented(scene);
                    scene.onActivity(a->{
                        assertEquals(project.id,a.project.id);a.selectClip(0,false);a.effectCatalog.open();
                        WorkspaceV2Test.described(a.getWindow().getDecorView(),"Color & Tone").performClick();
                        owner.set(a.effectCatalog.previews);
                    });
                    waitForAnimation(scene);
                    long[] counts=new long[2];
                    long end=SystemClock.uptimeMillis()+6000;
                    do{
                        scene.onActivity(a->{
                            counts[1]=0;
                            for(EffectPreviewPlayer.Preview view:cards(a.getWindow().getDecorView()))counts[1]+=view.drawnFrames();
                            if(counts[0]==0)counts[0]=counts[1];
                        });
                        if(counts[1]>counts[0])break;
                        Thread.sleep(80);
                    }while(SystemClock.uptimeMillis()<end);
                    assertTrue("Reopened catalog draws new frames",counts[1]>counts[0]);
                }
                assertTrue(owner.get().isClosed());assertEquals(0,owner.get().activeCount());
            }
        }finally{h.shell("settings "+("null".equals(scale)?"delete global animator_duration_scale":"put global animator_duration_scale "+scale));}
    }

    private void nativeImageLayerTap(boolean overlay)throws Exception {
        Context context=h.inst.getTargetContext();
        String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
        try(ProjectFixtureScope fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS,DynamicWorkspace.PREFS)){
            h.shell("wm size 720x1280");h.shell("wm density 320");
            assertEquals("720x1280",h.override(h.shell("wm size")));assertEquals("320",h.override(h.shell("wm density")));
            EditProject project=fixtures.track(fixture(context));
            if(overlay){
                EditProject.Overlay img=new EditProject.Overlay();img.imageUri=project.clips.get(0).uri;
                img.text="";img.name="Image overlay";img.endMs=4000;project.overlays.add(img);
            }
            new ProjectStore(context).save(project);
            context.getSharedPreferences(DynamicWorkspace.PREFS,0).edit().clear().commit();
            context.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",project.id)
                .putString("mode","PHONE").putBoolean("ui-locked",false).putBoolean("reduced-motion",true).commit();
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                h.waitPresented(scene);
                scene.onActivity(a->{
                    android.graphics.Point real=new android.graphics.Point();a.getWindowManager().getDefaultDisplay().getRealSize(real);
                    assertEquals(720,real.x);assertEquals(1280,real.y);assertFalse(a.wideLayout);
                    if(overlay)a.selectOverlay(0);else a.selectClip(0,false);
                    a.panels.category("Effects");
                    assertTrue(a.effectCatalog.showing);assertNotNull(a.effectCatalog.target());
                    WorkspaceV2Test.openCatalogSearch(a).setText("Fine Grain");
                });
                h.capture(overlay?"part2-overlay-before-native-effect":"part2-clip-before-native-effect");
                tapCardLabel(scene,"Film Grain · Fine Grain. Apply effect.","Film Grain · Fine Grain");
                h.capture(overlay?"part2-overlay-after-native-effect":"part2-clip-after-native-effect");
                scene.onActivity(a->{
                    EditProject.EffectLayer target=overlay?a.overlay():a.clip();
                    assertNotNull(target);assertEquals("A physical tap must add to the selected image layer",1,target.effects().size());
                    assertEquals(42,target.effects().get(0).type);assertEquals(.45f,target.effectParams()[0],.0001f);
                    if(overlay)assertFalse("The background remains unchanged",a.project.clips.get(0).hasEffects());
                    assertFalse("The phone must reveal the applied controls",a.effectCatalog.showing);
                    a.effectCatalog.chooseFor(null);
                    WorkspaceV2Test.openCatalogSearch(a).setText("RGB Split");
                });
                tapCardLabel(scene,"Glitch & CRT. Apply effect.","Glitch & CRT");
                scene.onActivity(a->{
                    EditProject.EffectLayer target=overlay?a.overlay():a.clip();
                    assertEquals("Second physical tap appends rather than replaces",2,target.effects().size());
                    assertEquals(42,target.effects().get(0).type);assertEquals(46,target.effects().get(1).type);
                    if(overlay)assertFalse(a.project.clips.get(0).hasEffects());
                });
            }
        }finally{h.shell("wm size "+size);h.shell("wm density "+density);}
    }

    @Test public void physicalTapAppliesEffectsToImageClip()throws Exception{nativeImageLayerTap(false);}
    @Test public void physicalTapAppliesEffectsToImageOverlay()throws Exception{nativeImageLayerTap(true);}

    @Test public void advancedColorToolsOpenInTheInspectorAndStackDragUsesActualRows()throws Exception{
        Context context=h.inst.getTargetContext();
        try(ProjectFixtureScope fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS)){
            EditProject project=fixtures.track(fixture(context));
            context.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",project.id)
                    .putBoolean("ui-locked",false).commit();
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                h.waitLoaded(scene);
                scene.onActivity(a->{
                    a.selectClip(0,false);a.panels.category("Effects");
                    searchAndApply(a,"Tone Copy","Color Looks · Tone Copy & LUT. Apply effect.");
                    assertEquals(11,a.clip().effect);
                    assertTrue(WorkspaceV2Test.text(a.inspector,"Tone Copy & LUT").isEnabled());
                    searchAndApply(a,"RGB curves","Tone Curve · RGB curves. Apply effect.");
                    assertTrue(WorkspaceV2Test.text(a.inspector,"RGB curves").isEnabled());
                    assertEquals(20,a.clip().effects().get(1).type);
                    a.effectCatalog.close();
                });
                h.inst.waitForIdleSync();
                for(int device:new int[]{InputDevice.SOURCE_MOUSE,InputDevice.SOURCE_TOUCHSCREEN}){
                    scene.onActivity(a->options(a,1));h.inst.waitForIdleSync();
                    scene.onActivity(a->{
                        int history=a.undo.size();
                        String identity=a.clip().effects().get(0).id;
                        View first=WorkspaceV2Test.described(a.inspector,"Drag effect 1 to reorder");
                        View next=WorkspaceV2Test.described(a.inspector,"Effect options 2");
                        assertTrue(first.getHeight()>0&&next.getHeight()>0);
                        dragHandle(first,next,device,true);
                        assertEquals(history,a.undo.size());
                        assertEquals(identity,a.clip().effects().get(0).id);
                        dragHandle(first,next,device,false);
                        assertEquals(history+1,a.undo.size());
                        assertEquals(identity,a.clip().effects().get(1).id);
                    });
                    h.inst.waitForIdleSync();
                }
                scene.onActivity(a->{
                    int count=a.clip().effects().size();
                    a.effectCatalog.open();
                    View root=a.getWindow().getDecorView();
                    WorkspaceV2Test.openCatalogSearch(a).setText("Opacity");
                    WorkspaceV2Test.text(root,"Blending & Opacity").performClick();
                    assertEquals("Blending & Opacity",a.panels.title());
                    assertEquals(count,a.clip().effects().size());
                });
            }
        }
    }
    private static void dragHandle(View from,View to,int source,boolean cancel){
        long start=SystemClock.uptimeMillis();
        int[] a=new int[2],b=new int[2];from.getLocationOnScreen(a);to.getLocationOnScreen(b);
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,cancel?MotionEvent.ACTION_CANCEL:MotionEvent.ACTION_UP}){
            float y=action==MotionEvent.ACTION_DOWN?a[1]+from.getHeight()*.5f:b[1]+to.getHeight()*.5f;
            MotionEvent event=MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,a[0]+from.getWidth()*.5f,y,0);
            try{
                event.setSource(source);
                event.offsetLocation(-a[0],-a[1]);
                assertTrue(from.dispatchTouchEvent(event));
            }finally{event.recycle();}
        }
    }

    private static void applyInvert(EditorActivity a){
        View root=a.getWindow().getDecorView();
        (WorkspaceV2Test.openCatalogSearch(a)).setText("Invert");
        View apply=WorkspaceV2Test.described(root,"Invert. Apply effect.");
        assertNotNull(apply);assertTrue(apply.isEnabled());assertTrue(apply.performClick());
    }

    private void waitForAnimation(ActivityScenario<EditorActivity> scene)throws Exception {
        for(int attempt=0;attempt<60;attempt++) {
            boolean[] playing={false};scene.onActivity(a->playing[0]=a.effectCatalog.previews!=null&&a.effectCatalog.previews.activeCount()>0);
            if(playing[0])return;Thread.sleep(100);
        }
        fail("Visible effect previews did not start");
    }
    private void waitForScrolledPreviews(ActivityScenario<EditorActivity> scene,
            EffectPreviewPlayer.Preview first,EffectPreviewPlayer owner,boolean wide)throws Exception {
        // fullScroll animates and the single decoder also loads static posters beyond the six
        // animation slots. A fixed delay can sample those transient poster requests on a busy
        // emulator. Wait for the real viewport and decode state, retaining the animation cap
        // at every observation and failing with the observed state if work does not settle.
        long deadline=SystemClock.uptimeMillis()+6000;
        String[] observed={"No viewport observation"};
        do {
            boolean[] settled={false};
            scene.onActivity(a->{
                ScrollView list=(ScrollView)WorkspaceV2Test.described(a.getWindow().getDecorView(),"Effect preview list");
                int active=owner.activeCount(),queued=owner.queuedCount(),visible=0,ready=0;
                Rect bounds=new Rect();
                for(EffectPreviewPlayer.Preview preview:cards(list)){
                    if(preview.isShown()&&preview.getGlobalVisibleRect(bounds)&&!bounds.isEmpty()){
                        visible++;if(preview.ready())ready++;
                    }
                }
                boolean bottom=list.getScrollY()>0&&!list.canScrollVertically(1);
                observed[0]=(wide?"wide":"phone")+" scroll="+list.getScrollY()+" bottom="+bottom
                        +" oldAnimating="+first.animating()+" active="+active+" queued="+queued
                        +" visible="+visible+" ready="+ready;
                assertTrue("Animated preview budget while scrolling: "+observed[0],
                        active<=EffectPreviewPlayer.MAX_ANIMATED);
                settled[0]=bottom&&!first.animating()&&queued==0&&visible>0&&ready==visible;
            });
            if(settled[0])return;
            Thread.sleep(100);
        }while(SystemClock.uptimeMillis()<deadline);
        fail("Scrolled effect previews did not settle: "+observed[0]);
    }
    private static List<EffectPreviewPlayer.Preview> cards(View root){List<EffectPreviewPlayer.Preview> out=new ArrayList<>();collect(root,out);return out;}
    private static void collect(View root,List<EffectPreviewPlayer.Preview> out){if(root instanceof EffectPreviewPlayer.Preview)out.add((EffectPreviewPlayer.Preview)root);if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++)collect(((ViewGroup)root).getChildAt(i),out);}
    private static EditProject fixture(Context context)throws Exception {
        File file=new File(context.getFilesDir(),"effect-preview-test.png");Bitmap image=Bitmap.createBitmap(320,180,Bitmap.Config.ARGB_8888);image.eraseColor(0xFF406588);
        try(FileOutputStream out=new FileOutputStream(file)){image.compress(Bitmap.CompressFormat.PNG,100,out);}image.recycle();
        EditProject project=new EditProject();project.name="Effect previews QA";EditProject.Clip clip=new EditProject.Clip();clip.image=true;clip.name="Preview fixture";clip.uri=android.net.Uri.fromFile(file).toString();clip.outMs=clip.sourceDurationMs=4000;project.clips.add(clip);new ProjectStore(context).save(project);return project;
    }
}
