package com.blackice.bc1;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.PointerIcon;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.ProjectStore;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Real app views and screenshots; all input/device claims refer to an Android emulator. */
@RunWith(AndroidJUnit4.class)
public final class DynamicWorkspaceVisualTest {
    private final WorkspaceV2Test h=new WorkspaceV2Test();
    private ProjectFixtureScope fixtures;
    private String originalSize,originalDensity,originalFont;
    private String evidenceFile;
    private final JSONArray observations=new JSONArray();

    @Before public void preserveProjectPreferencesAndDisplay()throws Exception{
        Context context=h.inst.getTargetContext();
        fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS,DynamicWorkspace.PREFS,ReleaseNotes.PREFS);
        originalSize=h.override(h.shell("wm size"));originalDensity=h.override(h.shell("wm density"));
        originalFont=h.shell("settings get system font_scale").trim();
        context.getSharedPreferences(DynamicWorkspace.PREFS,0).edit().clear().commit();
        context.getSharedPreferences(ReleaseNotes.PREFS,0).edit().putLong(ReleaseNotes.ACK,ReleaseNotes.versionCode(context)).commit();
    }

    @After public void restoreProjectPreferencesAndDisplay()throws Exception{
        try{
            h.shell("wm size "+originalSize);h.shell("wm density "+originalDensity);
            h.shell("settings "+("null".equals(originalFont)?"delete system font_scale":"put system font_scale "+originalFont));
        }finally{if(fixtures!=null)fixtures.close();}
    }

    @Test public void desktopDragCollapsePersistenceAndPlaybackKeepProjectAndEngine()throws Exception{
        evidenceFile="v1510-workspace-desktop-geometry.json";
        configure("1920x1080","160","1.0");fixture("WIDE");
        AtomicReference<Object> engine=new AtomicReference<>(),surface=new AtomicReference<>(),texture=new AtomicReference<>();
        AtomicReference<String> document=new AtomicReference<>();int[] undo={0},defaults=new int[3],saved=new int[3];
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);openCatalog(scene);
            scene.onActivity(a->{
                assertTrue(a.wideLayout);engine.set(a.live);surface.set(a.surface);texture.set(a.liveView);
                document.set(PortraitWorkspaceTest.document(a.project));undo[0]=a.undo.size();
                defaults[0]=a.workspace.leftWidthDp();defaults[1]=a.workspace.rightWidthDp();defaults[2]=a.workspace.timelineHeightDp();
            });
            captureAndAudit(scene,"desktop-default");
            scene.onActivity(a->{
                a.workspace.resizeLeftDp(defaults[0]+88);a.workspace.resizeRightDp(defaults[1]+48);
                a.workspace.resizeTimelineDp(defaults[2]+56);
            });
            settled();
            scene.onActivity(a->{
                assertTrue("Left panel grows",a.workspace.leftWidthDp()>defaults[0]);
                assertTrue("Inspector grows",a.workspace.rightWidthDp()>defaults[1]);
                assertTrue("Timeline grows",a.workspace.timelineHeightDp()>defaults[2]);
                assertUnchanged(a,document.get(),undo[0],engine.get(),surface.get(),texture.get());
                assertEquals(PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW,a.workspace.leftHandle.getPointerIcon().getType());
                assertEquals(PointerIcon.TYPE_VERTICAL_DOUBLE_ARROW,a.workspace.timelineHandle.getPointerIcon().getType());
                int before=a.workspace.leftWidthDp();
                drag(a.workspace.leftHandle,a.dp(36),0,InputDevice.SOURCE_MOUSE);
                assertTrue("Mouse drag changes the requested panel width",a.workspace.leftPanel.getLayoutParams().width>a.dp(before));
            });
            settled();
            scene.onActivity(a->{
                int before=a.workspace.rightWidthDp();
                drag(a.workspace.rightHandle,-a.dp(32),0,InputDevice.SOURCE_TOUCHSCREEN);
                assertTrue("Touch drag changes inspector width",a.workspace.rightPanel.getLayoutParams().width>a.dp(before));
                int height=a.workspace.timelineHeightDp();
                a.workspace.timelineHandle.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_UP));
                a.workspace.timelineHandle.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_DPAD_UP));
                assertTrue("Keyboard adjustment changes timeline height",a.workspace.timelineArea.getLayoutParams().height>a.dp(height));
            });
            settled();captureAndAudit(scene,"desktop-resized");
            int[] previewWidth={0};
            scene.onActivity(a->{
                assertUnchanged(a,document.get(),undo[0],engine.get(),surface.get(),texture.get());
                saved[0]=a.workspace.leftWidthDp();saved[1]=a.workspace.rightWidthDp();saved[2]=a.workspace.timelineHeightDp();
                previewWidth[0]=a.monitor.getWidth();a.workspace.leftHandle.performClick();a.workspace.rightHandle.performClick();
            });
            settled();
            scene.onActivity(a->{
                assertTrue(a.workspace.leftCollapsed());assertTrue(a.workspace.rightCollapsed());
                assertEquals(View.GONE,a.workspace.leftPanel.getVisibility());assertEquals(View.GONE,a.workspace.rightPanel.getVisibility());
                assertTrue("Collapsing expands central preview",a.monitor.getWidth()>previewWidth[0]);
                assertTrue("Collapse retains the selected catalog",a.effectCatalog.showing);
                assertEquals("Hidden previews release their animations",0,a.effectCatalog.previews.activeCount());
                assertUnchanged(a,document.get(),undo[0],engine.get(),surface.get(),texture.get());
                assertFullyVisible(a.workspace.leftHandle);assertFullyVisible(a.workspace.rightHandle);
                a.saveNow();
            });
            h.capture("v1510-workspace-desktop-collapsed");
            scene.recreate();h.waitLoaded(scene);settled();
            scene.onActivity(a->{
                assertTrue("Left collapsed state survives recreation",a.workspace.leftCollapsed());
                assertTrue("Right collapsed state survives recreation",a.workspace.rightCollapsed());
                assertEquals(document.get(),PortraitWorkspaceTest.document(a.project));
                a.workspace.leftHandle.performClick();a.workspace.rightHandle.performClick();
            });
            settled();
            scene.onActivity(a->{
                assertEquals(saved[0],a.workspace.leftWidthDp());assertEquals(saved[1],a.workspace.rightWidthDp());
                assertEquals(saved[2],a.workspace.timelineHeightDp());assertTrue(a.effectCatalog.showing);
                a.togglePlay();
            });
            awaitPlayback(scene);
            scene.onActivity(a->{
                Object player=a.player,live=a.live;int entries=a.undo.size();
                a.workspace.resizeLeftDp(a.workspace.leftWidthDp()-24);
                a.workspace.resizeTimelineDp(a.workspace.timelineHeightDp()-16);
                assertSame("Resizing retains the active playback instance",player,a.player);
                assertSame("Resizing retains ICE Lite",live,a.live);
                assertTrue("Playback is not paused by resizing",a.player.getPlayWhenReady());
                assertEquals("Resizing does not create undo entries",entries,a.undo.size());
                a.pausePlayback();
            });
            settled();captureAndAudit(scene,"desktop-restored");
            scene.onActivity(a->{
                a.showSettingsWindow();
                TextView reset=WorkspaceV2Test.text(a.settingsContent,"Reset Workspace");
                assertNotNull("Settings exposes Reset Workspace",reset);reset.performClick();
                a.settingsDialog.dismiss();
            });
            settled();
            scene.onActivity(a->{
                assertFalse(a.workspace.leftCollapsed());assertFalse(a.workspace.rightCollapsed());
                assertEquals(defaults[0],a.workspace.leftWidthDp());assertEquals(defaults[1],a.workspace.rightWidthDp());
                assertEquals(defaults[2],a.workspace.timelineHeightDp());
            });
            captureAndAudit(scene,"desktop-reset");
        }
    }

    @Test public void catalogAndPreviewStayInsidePhoneTabletAndResizedWindows()throws Exception{
        evidenceFile="v1510-workspace-matrix-geometry.json";
        String[][] profiles={
            {"phone-portrait","824x1784","320","1.3","PHONE"},
            {"phone-landscape","1472x824","320","1.0","PHONE"},
            {"tablet-large-font","1600x2560","320","1.5","AUTO"},
            {"desktop-large-font","1920x1080","160","1.5","WIDE"},
            {"compact-desktop","1366x768","240","1.0","WIDE"}
        };
        for(String[] profile:profiles){
            configure(profile[1],profile[2],profile[3]);fixture(profile[4]);
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                h.waitLoaded(scene);openCatalog(scene);
                captureAndAudit(scene,profile[0]);
                if("desktop-large-font".equals(profile[0])){
                    AtomicReference<String> document=new AtomicReference<>();
                    scene.onActivity(a->{
                        document.set(PortraitWorkspaceTest.document(a.project));
                        a.workspace.resizeLeftDp(420);a.workspace.resizeRightDp(380);a.workspace.resizeTimelineDp(260);
                    });
                    settled();captureAndAudit(scene,"desktop-large-font-custom");
                    // Resize the display while this same ActivityScenario is running. This
                    // exercises real onConfigurationChanged / window relayout, not a new launch.
                    h.shell("wm size 1180x900");settled();
                    scene.onActivity(a->{
                        assertEquals("Window resize preserves the document",document.get(),PortraitWorkspaceTest.document(a.project));
                        assertTrue("The catalog stays open",a.effectCatalog.showing);
                    });
                    captureAndAudit(scene,"desktop-live-window-resize");
                }
            }
        }
    }

    private void configure(String size,String density,String font)throws Exception{
        h.shell("wm size "+size);h.shell("wm density "+density);h.shell("settings put system font_scale "+font);
    }
    private void fixture(String mode)throws Exception{
        Context context=h.inst.getTargetContext();
        context.getSharedPreferences(DynamicWorkspace.PREFS,0).edit().clear().commit();
        File file=new File(context.getFilesDir(),"v1510-workspace-fixture.png");
        Bitmap image=Bitmap.createBitmap(320,180,Bitmap.Config.ARGB_8888);image.eraseColor(0xff347990);
        try(FileOutputStream out=new FileOutputStream(file)){image.compress(Bitmap.CompressFormat.PNG,100,out);}image.recycle();
        EditProject project=fixtures.track(new EditProject());project.name="Workspace visual regression";
        EditProject.Clip clip=new EditProject.Clip();clip.image=true;clip.name="Workspace fixture";
        clip.uri=android.net.Uri.fromFile(file).toString();clip.outMs=clip.sourceDurationMs=30_000;project.clips.add(clip);
        new ProjectStore(context).save(project);
        context.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",project.id)
            .putString("mode",mode).putBoolean("ui-locked",false).putBoolean("reduced-motion",true)
            .putBoolean("panel-left",false).putInt("panel-width",300).putInt("workspace-focus",0)
            .putInt("portrait-workspace-focus",0).commit();
    }
    private void openCatalog(ActivityScenario<EditorActivity> scene)throws Exception{
        scene.onActivity(a->{
            a.selectClip(0,false);a.panels.category("Effects");a.effectCatalog.open();
            View category=WorkspaceV2Test.described(a.getWindow().getDecorView(),"Color & Light");
            assertNotNull(category);category.performClick();
        });settled();
    }
    private void settled()throws Exception{h.inst.waitForIdleSync();Thread.sleep(250);h.inst.waitForIdleSync();}
    private void awaitPlayback(ActivityScenario<EditorActivity> scene)throws Exception{
        long until=SystemClock.elapsedRealtime()+30_000;
        while(SystemClock.elapsedRealtime()<until){
            boolean[] ready={false};scene.onActivity(a->ready[0]=a.player!=null&&a.player.getPlayWhenReady()&&a.player.isPlaying());
            if(ready[0])return;Thread.sleep(100);
        }
        scene.onActivity(a->fail("Fixture playback did not start: "+a.previewDebug()));
    }
    private static void assertUnchanged(EditorActivity a,String document,int undo,Object engine,Object surface,Object texture){
        assertEquals("Layout changes cannot edit project data",document,PortraitWorkspaceTest.document(a.project));
        assertEquals("Layout changes cannot create undo entries",undo,a.undo.size());
        assertSame("ICE Lite stays alive",engine,a.live);assertSame("Video surface stays attached",surface,a.surface);
        assertSame("Live preview texture is reused",texture,a.liveView);
    }
    private void captureAndAudit(ActivityScenario<EditorActivity> scene,String name)throws Exception{
        settled();
        try{
            scene.onActivity(a->{
                View surface=a.getWindow().getDecorView().findViewWithTag("effect-catalog-surface");
                assertNotNull("Actual catalog surface is present",surface);
                List<EffectCardGrid> grids=effectGrids(surface);assertFalse("Actual effect cards are rendered",grids.isEmpty());
                UiGuardian.Report report=UiGuardian.scanCatalog(surface);
                record(a,name,grids,report);
                assertEquals(name+": "+report.summary(),0,report.issues);
                assertTrue("Scoped scan is complete",report.examined<300);
                TextView title=(TextView)surface.findViewWithTag("effect-catalog-title");assertNotNull(title);assertFullyVisible(title);
                assertNull("Obsolete apply instruction is absent",WorkspaceV2Test.text(surface,"Tap to apply"));
                assertPreview(a);
                if(a.wideLayout){
                    Rect left=rect(a.workspace.leftPanel),right=rect(a.workspace.rightPanel),monitor=rect(a.monitor);
                    assertTrue(name+": left panel cannot overlap preview",left.right<=monitor.left+1);
                    assertTrue(name+": right panel cannot overlap preview",right.left>=monitor.right-1);
                    assertTrue(name+": timeline stays below preview",rect(a.workspace.timelineArea).top>=monitor.bottom);
                    assertFullyVisible(a.workspace.leftHandle);assertFullyVisible(a.workspace.rightHandle);assertFullyVisible(a.workspace.timelineHandle);
                    TextView effects=WorkspaceV2Test.text(a.inspector,"Effects");assertNotNull("Inspector keeps Effects title",effects);
                    assertEquals("Inspector title uses BLACK ICE green",BlackIceTheme.ACCENT,effects.getCurrentTextColor());
                    assertNotNull("Add Effects remains reachable",WorkspaceV2Test.text(a.inspector,"Add Effects"));
                }
            });
        }finally{h.capture("v1510-workspace-"+name);}
    }
    private void record(EditorActivity a,String name,List<EffectCardGrid> grids,UiGuardian.Report report){
        try{
            JSONObject entry=new JSONObject().put("name",name).put("package",a.getPackageName())
                .put("version_code",ReleaseNotes.versionCode(a)).put("width_dp",a.getResources().getConfiguration().screenWidthDp)
                .put("height_dp",a.getResources().getConfiguration().screenHeightDp).put("density",a.getResources().getDisplayMetrics().densityDpi)
                .put("font_scale",a.getResources().getConfiguration().fontScale).put("wide",a.wideLayout)
                .put("guardian_issues",report.issues).put("guardian",report.summary()).put("preview",rectJson(a.liveView));
            JSONArray cells=new JSONArray();
            for(EffectCardGrid grid:grids){JSONObject item=new JSONObject().put("columns",grid.columnCount()).put("bounds",rectJson(grid));
                if(grid.getChildCount()>0)item.put("first_card",rectJson(grid.getChildAt(0)));cells.put(item);}
            entry.put("grids",cells);observations.put(entry);
            JSONObject result=new JSONObject().put("physical_device_tested",false).put("environment","Android emulator")
                .put("screenshots","Native UiAutomation capture; no generated or composited app imagery").put("observations",observations);
            File directory=new File(a.getFilesDir(),"qa");directory.mkdirs();
            try(FileOutputStream out=new FileOutputStream(new File(directory,evidenceFile))){out.write(result.toString(2).getBytes(StandardCharsets.UTF_8));}
        }catch(Exception error){throw new AssertionError("Failed to record visual evidence",error);}
    }
    private static JSONArray rectJson(View view){Rect r=rect(view);return new JSONArray().put(r.left).put(r.top).put(r.right).put(r.bottom);}
    private static Rect rect(View view){int[] location=new int[2];view.getLocationOnScreen(location);return new Rect(location[0],location[1],location[0]+view.getWidth(),location[1]+view.getHeight());}
    private static void assertFullyVisible(View view){Rect visible=new Rect();assertTrue("Control is visible",view.getGlobalVisibleRect(visible));assertEquals("Control is not clipped",rect(view),visible);}
    private static void assertPreview(EditorActivity a){
        assertTrue("Preview has usable dimensions",a.liveView.getWidth()>0&&a.liveView.getHeight()>0);
        assertFalse("Preview retains the project's aspect ratio",UiGuardianRules.distortedAspect(a.liveView.getWidth(),a.liveView.getHeight(),a.project.canvasSize(1080)[0],1080,2));
        Rect outer=rect(a.monitor),inner=rect(a.liveView);
        assertFalse("Fit preview stays inside its workspace",UiGuardianRules.outside(inner.left,inner.top,inner.right,inner.bottom,outer.left,outer.top,outer.right,outer.bottom,2));
    }
    private static List<EffectCardGrid> effectGrids(View root){List<EffectCardGrid> result=new ArrayList<>();collect(root,result);return result;}
    private static void collect(View root,List<EffectCardGrid> result){
        if(root instanceof EffectCardGrid&&((EffectCardGrid)root).getChildCount()>0&&"effect-card".equals(((EffectCardGrid)root).getChildAt(0).getTag()))result.add((EffectCardGrid)root);
        if(root instanceof ViewGroup){ViewGroup group=(ViewGroup)root;for(int i=0;i<group.getChildCount();i++)collect(group.getChildAt(i),result);}
    }
    private static void drag(View handle,float dx,float dy,int source){
        float x=handle.getWidth()/2f,y=handle.getHeight()/2f;long down=SystemClock.uptimeMillis();
        MotionEvent.PointerProperties pointer=new MotionEvent.PointerProperties();pointer.id=0;
        pointer.toolType=source==InputDevice.SOURCE_MOUSE?MotionEvent.TOOL_TYPE_MOUSE:MotionEvent.TOOL_TYPE_FINGER;
        for(int step=0;step<3;step++){
            MotionEvent.PointerCoords coordinates=new MotionEvent.PointerCoords();coordinates.x=x+(step==0?0:dx);coordinates.y=y+(step==0?0:dy);coordinates.pressure=step==2?0:1;coordinates.size=1;
            int action=step==0?MotionEvent.ACTION_DOWN:step==1?MotionEvent.ACTION_MOVE:MotionEvent.ACTION_UP;
            MotionEvent event=MotionEvent.obtain(down,down+step*20,action,1,new MotionEvent.PointerProperties[]{pointer},new MotionEvent.PointerCoords[]{coordinates},0,
                source==InputDevice.SOURCE_MOUSE&&step<2?MotionEvent.BUTTON_PRIMARY:0,1,1,0,0,source,0);
            try{assertTrue("Resize boundary handles input",handle.dispatchTouchEvent(event));}finally{event.recycle();}
        }
    }
}
