package com.blackice.bc1;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Movie;
import android.graphics.Rect;
import android.os.SystemClock;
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
                    h.waitLoaded(scene);scene.onActivity(a->{a.deselect();a.effectCatalog.open();WorkspaceV2Test.described(a.getWindow().getDecorView(),"Color & Light").performClick();});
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
                        scene.onActivity(a->{a.effectCatalog.open();WorkspaceV2Test.described(a.getWindow().getDecorView(),"Patterns & Texture").performClick();});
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
            scene.onActivity(a->{a.deselect();a.effectCatalog.open();((EditText)WorkspaceV2Test.described(a.getWindow().getDecorView(),"Search effects...")).setText("Motion Blur");View disabled=WorkspaceV2Test.described(a.getWindow().getDecorView(),"Blur. Select one visual layer to apply.");assertNotNull(disabled);assertFalse(disabled.isEnabled());a.selectClip(0,false);before.set(PortraitWorkspaceTest.document(a.project));assertTrue(WorkspaceV2Test.described(a.getWindow().getDecorView(),"Blur. Apply effect.").isEnabled());});
            h.inst.waitForIdleSync();
            scene.onActivity(a->{
                Spinner modes=(Spinner)WorkspaceV2Test.described(a.getWindow().getDecorView(),"Preview mode for Blur");assertNotNull(modes);
                assertTrue("The preview-corner mode control opens its named choices",modes.performClick());
            });
            WorkflowControlsTest.click(h,"Motion");
            h.inst.waitForIdleSync();Thread.sleep(200);
            scene.onActivity(a->{assertEquals(before.get(),PortraitWorkspaceTest.document(a.project));List<EffectPreviewPlayer.Preview> previews=cards(a.getWindow().getDecorView());assertEquals(1,previews.size());assertEquals(13,previews.get(0).effectId());assertEquals("Reduced motion uses a static poster",0,a.effectCatalog.previews.activeCount());View apply=WorkspaceV2Test.described(a.getWindow().getDecorView(),"Blur. Apply effect.");assertNotNull(apply);int undo=a.undo.size();apply.performClick();assertEquals(1,a.clip().effects().size());assertEquals(13,a.clip().effects().get(0).type);assertEquals(undo+1,a.undo.size());a.undo(false);assertTrue(a.clip().effects().isEmpty());});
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
                a.selectOverlay(1);applyInvert(a);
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
    private static void applyInvert(EditorActivity a){
        View root=a.getWindow().getDecorView();
        ((EditText)WorkspaceV2Test.described(root,"Search effects...")).setText("Invert");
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
