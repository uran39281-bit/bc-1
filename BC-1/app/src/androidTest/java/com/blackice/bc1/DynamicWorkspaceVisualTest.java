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
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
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
        fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS,DynamicWorkspace.PREFS,ReleaseNotes.PREFS,"keyboard-shortcuts");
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
                assertEquals(PointerIcon.getSystemIcon(a,PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW),a.workspace.leftHandle.getPointerIcon());
                assertEquals(PointerIcon.getSystemIcon(a,PointerIcon.TYPE_VERTICAL_DOUBLE_ARROW),a.workspace.timelineHandle.getPointerIcon());
                Shortcuts.prefs(a).edit().clear().commit();
                Shortcuts.assignControl(a,Shortcuts.Command.MARKER,InputBindings.mouse(InputBindings.PRIMARY,0),()->{});
                assertEquals(Shortcuts.Command.MARKER,Shortcuts.resolve(a,InputBindings.mouse(InputBindings.PRIMARY,0)));
                int before=a.workspace.leftWidthDp();
                activityMouseDrag(a,a.dp(36));
                assertTrue("Activity-dispatched mouse drag changes panel width despite a primary-click mapping",a.workspace.leftPanel.getLayoutParams().width>a.dp(before));
                assertUnchanged(a,document.get(),undo[0],engine.get(),surface.get(),texture.get());
                Shortcuts.resetInput(a,InputBindings.mouse(InputBindings.PRIMARY,0));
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
            settled();
            AtomicReference<ViewGroup> boundaryParent=new AtomicReference<>();
            float[] start=new float[2];long[] down={0};int[] intermediate={0};
            scene.onActivity(a->{
                ViewGroup parent=(ViewGroup)a.workspace.leftHandle.getParent();boundaryParent.set(parent);
                start[0]=a.workspace.leftHandle.getLeft()-a.dp(8);start[1]=parent.getHeight()/2f;down[0]=SystemClock.uptimeMillis();
                assertTrue("Fixture starts outside the visible divider",start[0]<a.workspace.leftHandle.getLeft());
                parentTouch(parent,down[0],MotionEvent.ACTION_DOWN,start[0],start[1]);
                parentTouch(parent,down[0],MotionEvent.ACTION_MOVE,start[0]+a.dp(24),start[1]);
            });
            settled();
            scene.onActivity(a->{
                intermediate[0]=a.workspace.leftWidthDp();
                parentTouch(boundaryParent.get(),down[0],MotionEvent.ACTION_MOVE,start[0]+a.dp(56),start[1]);
            });
            settled();
            scene.onActivity(a->{
                assertTrue("Expanded hit target retains the active drag across layout",a.workspace.leftWidthDp()>intermediate[0]);
                parentTouch(boundaryParent.get(),down[0],MotionEvent.ACTION_UP,start[0]+a.dp(56),start[1]);
                assertEquals("The final expanded-target drag size is persisted",a.workspace.leftWidthDp(),
                    a.getSharedPreferences(DynamicWorkspace.PREFS,0).getInt("desktop.left",0));
            });
            settled();captureAndAudit(scene,"desktop-resized");
            int[] catalogState=new int[3];
            AtomicReference<EffectPreviewPlayer> previewOwner=new AtomicReference<>();
            AtomicReference<View> catalogView=new AtomicReference<>();
            scene.onActivity(a->{
                TextView search=(TextView)WorkspaceV2Test.described(a.workspace.leftPanel,"Search effects...");
                assertNotNull("The open catalog has its real search field",search);search.setText("a");
            });
            settled();
            scene.onActivity(a->{
                ScrollView viewport=(ScrollView)WorkspaceV2Test.described(a.workspace.leftPanel,"Effect preview list");
                assertNotNull(viewport);viewport.scrollTo(0,a.dp(48));
            });
            settled();
            scene.onActivity(a->{
                catalogState[0]=a.effectCatalog.category;catalogState[1]=a.workspace.leftWidthDp();
                catalogState[2]=WorkspaceV2Test.described(a.workspace.leftPanel,"Effect preview list").getScrollY();
                assertTrue("The fixture retains a selected category",catalogState[0]>=0);
                assertTrue("The fixture has a nonzero catalog scroll position",catalogState[2]>0);
                previewOwner.set(a.effectCatalog.previews);
                catalogView.set(a.workspace.leftPanel.findViewWithTag("effect-catalog-surface"));
                a.workspace.leftHandle.performClick();
                assertTrue("Left boundary collapses the already-open catalog",a.workspace.leftCollapsed());
                a.panels.category("Blending & Opacity");a.panels.category("Effects");
                assertTrue("Switching editing tools preserves the collapsed catalog",a.workspace.leftCollapsed());
            });
            settled();
            scene.onActivity(a->{
                assertEquals(View.GONE,a.workspace.leftPanel.getVisibility());
                assertFalse("The Effects inspector remains open",a.workspace.rightCollapsed());
                TextView add=WorkspaceV2Test.text(a.inspector,"Add Effects");
                assertNotNull("Effects retains the real Add Effects action",add);assertFullyVisible(add);assertTrue(add.isEnabled());
                assertTrue("The actual Add Effects button handles the click",add.performClick());
            });
            settled();
            scene.onActivity(a->{
                assertFalse("Add Effects restores an already-open collapsed catalog",a.workspace.leftCollapsed());
                assertEquals(View.VISIBLE,a.workspace.leftPanel.getVisibility());assertFullyVisible(a.workspace.leftPanel);
                assertEquals("Reopening retains the customized catalog width",catalogState[1],a.workspace.leftWidthDp());
                assertTrue("Restored catalog has a usable width",a.workspace.leftWidthDp()>=WorkspaceGeometry.minimumLeft(a.getResources().getConfiguration().fontScale));
                assertEquals("Reopening retains the category",catalogState[0],a.effectCatalog.category);
                assertEquals("Reopening retains the search query","a",a.effectCatalog.query);
                assertEquals("Reopening retains the scroll position",catalogState[2],WorkspaceV2Test.described(a.workspace.leftPanel,"Effect preview list").getScrollY());
                assertSame("Reopening retains the rendered catalog",catalogView.get(),a.workspace.leftPanel.findViewWithTag("effect-catalog-surface"));
                assertSame("Reopening retains the preview scheduler",previewOwner.get(),a.effectCatalog.previews);
                assertUnchanged(a,document.get(),undo[0],engine.get(),surface.get(),texture.get());
                ((TextView)WorkspaceV2Test.described(a.workspace.leftPanel,"Search effects...")).setText("");
            });
            settled();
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
            AtomicReference<EditorActivity> playingActivity=new AtomicReference<>();
            scene.onActivity(a->{
                assertEquals(saved[0],a.workspace.leftWidthDp());assertEquals(saved[1],a.workspace.rightWidthDp());
                assertEquals(saved[2],a.workspace.timelineHeightDp());assertTrue(a.effectCatalog.showing);
                playingActivity.set(a);
            });
            // ActivityScenario waits for UI idleness, which can arrive after short playback
            // ends. Follow PreviewScrubTest's main-thread sampling for the actual player.
            h.inst.runOnMainSync(()->playingActivity.get().togglePlay());
            awaitPlayback(playingActivity);
            Object[] playingObjects=new Object[4];int[] playingUndo={0},playingDimensions=new int[2];long[] position={0};
            AtomicReference<String> playingDocument=new AtomicReference<>(),interruption=new AtomicReference<>();
            Player.Listener playbackEvents=new Player.Listener(){
                @Override public void onIsPlayingChanged(boolean playing){if(!playing)interruption.compareAndSet(null,"Player stopped playing during resize");}
                @Override public void onPlayerError(PlaybackException error){interruption.compareAndSet(null,"Player error during resize: "+error.getErrorCodeName());}
            };
            h.inst.runOnMainSync(()->{
                EditorActivity a=playingActivity.get();
                playingObjects[0]=a.player;playingObjects[1]=a.live;playingObjects[2]=a.surface;playingObjects[3]=a.liveView;
                playingUndo[0]=a.undo.size();position[0]=a.player.getCurrentPosition();
                playingDocument.set(documentWithoutPlayhead(a.project));a.player.addListener(playbackEvents);
                playingDimensions[0]=a.workspace.leftWidthDp();playingDimensions[1]=a.workspace.timelineHeightDp();
                a.workspace.resizeLeftDp(a.workspace.leftWidthDp()-24);
                a.workspace.resizeTimelineDp(a.workspace.timelineHeightDp()-16);
                assertSame("Resizing retains the active playback instance",playingObjects[0],a.player);
                assertTrue("Playback is not paused by resizing",a.player.getPlayWhenReady());
            });
            // Readiness can precede the emulator audio clock, and one 250ms wall-clock
            // sample does not establish progress. Require a real advancing baseline above,
            // then monitor the same player and document until layout and clock both advance.
            long progressDeadline=SystemClock.elapsedRealtime()+2000;boolean[] advanced={false};long[] latest={position[0]};
            do{
                h.inst.runOnMainSync(()->{
                    EditorActivity a=playingActivity.get();
                    assertSame("Playback instance survives the completed layout",playingObjects[0],a.player);
                    assertSame("Resizing retains ICE Lite",playingObjects[1],a.live);
                    assertSame("Resizing retains the video surface",playingObjects[2],a.surface);
                    assertSame("Resizing retains the live texture",playingObjects[3],a.liveView);
                    assertNull("Playback has no pause, buffering interruption or error during resize",interruption.get());
                    assertTrue("Playback continues after resizing: "+a.previewDebug(),a.player.getPlayWhenReady()&&a.player.isPlaying());
                    assertEquals("Resizing does not create undo entries",playingUndo[0],a.undo.size());
                    assertEquals("Playback resizing changes only the moving playhead",playingDocument.get(),documentWithoutPlayhead(a.project));
                    latest[0]=a.player.getCurrentPosition();
                    advanced[0]=latest[0]>=position[0]+100&&a.workspace.leftWidthDp()<playingDimensions[0]
                        &&a.workspace.timelineHeightDp()<playingDimensions[1];
                });
                if(!advanced[0])Thread.sleep(50);
            }while(!advanced[0]&&SystemClock.elapsedRealtime()<progressDeadline);
            assertTrue("Playback position and layout advance after resizing; before="+position[0]+", after="+latest[0],advanced[0]);
            h.inst.runOnMainSync(()->{
                EditorActivity a=playingActivity.get();
                android.util.Log.i("WorkspacePlayback","Resize retained playback: "+position[0]+" -> "+a.player.getCurrentPosition());
                a.player.removeListener(playbackEvents);a.pausePlayback();
            });
            settled();captureAndAudit(scene,"desktop-restored");
            int[] presetWidths=new int[2];
            scene.onActivity(a->{a.workspace.resizeTimelineDp(300);presetWidths[0]=a.workspace.leftWidthDp();presetWidths[1]=a.workspace.rightWidthDp();});
            settled();
            scene.onActivity(a->{
                android.app.AlertDialog choices=a.chooseSpace();
                choices.getListView().performItemClick(null,2,2);
            });
            settled();
            scene.onActivity(a->{
                assertEquals("A workspace preset supersedes the customized timeline",0,a.workspace.savedTimelineDp());
                assertEquals("Expand preview preserves its established 100dp timeline",100,a.workspace.timelineHeightDp());
                assertEquals("Timeline preset keeps custom left width",presetWidths[0],a.workspace.leftWidthDp());
                assertEquals("Timeline preset keeps custom right width",presetWidths[1],a.workspace.rightWidthDp());
            });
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
                    scene.onActivity(a->{a.workspace.resizeLeftDp(640);a.workspace.resizeRightDp(640);a.workspace.resizeTimelineDp(10000);});
                    settled();
                    scene.onActivity(a->{
                        assertTrue("The fixture reaches the supported minimum center width",a.transportControls.getWidth()<=a.dp(162));
                        assertTrue("Maximizing the timeline reaches the current content-protected body minimum",
                            Math.abs(a.workspace.leftPanel.getHeight()-a.workspace.minimumBodyHeightPx())<=Math.max(1,a.dp(1)));
                        assertTrue("The central monitor keeps at least its protected 96dp height",a.monitor.getHeight()>=a.dp(96)-1);
                        View catalog=a.workspace.leftPanel.findViewWithTag("effect-catalog-surface");
                        View viewport=WorkspaceV2Test.described(catalog,"Effect preview list");
                        List<EffectCardGrid> grids=effectGrids(catalog);assertFalse(grids.isEmpty());
                        EffectCardGrid first=grids.get(0);assertTrue(first.getChildCount()>0);
                        for(int i=0;i<Math.min(first.columnCount(),first.getChildCount());i++){
                            View card=first.getChildAt(i);assertFullyVisible(card);
                            assertTrue("Maximum timeline preserves the complete first catalog row",rect(viewport).contains(rect(card)));
                        }
                        assertEquals("Minimum-width layout preserves the document",document.get(),PortraitWorkspaceTest.document(a.project));
                    });
                    captureAndAudit(scene,"desktop-minimum-center");
                }
            }
        }
    }

    @Test public void phoneResizeGesturesPersistPerOrientationWithoutEditingProjects()throws Exception{
        fixture("PHONE");int[] portraitSaved={0};
        for(boolean portrait:new boolean[]{true,false}){
            configure(portrait?"824x1784":"1472x824","320","1.0");
            AtomicReference<String> document=new AtomicReference<>();
            AtomicReference<Object> engine=new AtomicReference<>(),surface=new AtomicReference<>(),texture=new AtomicReference<>();
            int[] original=new int[3],saved=new int[2],undo={0};
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                h.waitLoaded(scene);
                if(portrait){scene.onActivity(a->{a.deselect();a.mobile.dismiss();});settled();}
                else openCatalog(scene);
                scene.onActivity(a->{
                    assertFalse("Phone resize uses the existing mobile workspace",a.wideLayout);
                    assertEquals(portrait,a.portraitPhone());
                    original[0]=a.workspace.timelineHeightDp();original[1]=a.phonePreview.getHeight();original[2]=a.mobile.sheet.getWidth();
                    document.set(PortraitWorkspaceTest.document(a.project));undo[0]=a.undo.size();
                    engine.set(a.live);surface.set(a.surface);texture.set(a.liveView);
                    if(!portrait){
                        assertEquals("Landscape starts with its own timeline preference",0,a.workspace.savedTimelineDp());
                        assertEquals("Portrait preference survives switching orientation",portraitSaved[0],
                            a.getSharedPreferences(DynamicWorkspace.PREFS,0).getInt("mobile-portrait.timeline",0));
                        View panel=WorkspaceV2Test.described(a.getWindow().getDecorView(),"Resize mobile editing panel");
                        assertNotNull("Landscape phone exposes its panel resize boundary",panel);
                        assertFullyVisible(panel);drag(panel,-a.dp(40),0,InputDevice.SOURCE_MOUSE);
                    }
                    assertNotNull(a.workspace.timelineHandle);
                    drag(a.workspace.timelineHandle,0,-a.dp(36),InputDevice.SOURCE_TOUCHSCREEN);
                });
                settled();
                scene.onActivity(a->{
                    saved[0]=a.workspace.timelineHeightDp();saved[1]=a.mobile.sheet.getWidth();
                    if(portrait){
                        assertTrue("Portrait drag increases timeline height",saved[0]>original[0]);
                        assertTrue("Portrait preview gives space to the larger timeline",a.phonePreview.getHeight()<original[1]);
                    }else{
                        assertTrue("Landscape bottom boundary reduces timeline height",saved[0]<original[0]);
                        assertTrue("Landscape mouse drag expands the catalog panel",saved[1]>original[2]);
                    }
                    assertUnchanged(a,document.get(),undo[0],engine.get(),surface.get(),texture.get());assertPreview(a);
                    String profile=portrait?"mobile-portrait":"mobile-landscape";
                    assertEquals("Phone timeline dimension is persisted",saved[0],a.getSharedPreferences(DynamicWorkspace.PREFS,0).getInt(profile+".timeline",0));
                    a.saveNow();
                });
                h.capture("v1510-workspace-phone-"+(portrait?"portrait":"landscape")+"-gesture");
                scene.recreate();h.waitLoaded(scene);settled();
                scene.onActivity(a->{
                    assertEquals("Phone timeline restores after recreation",saved[0],a.workspace.timelineHeightDp());
                    if(!portrait)assertEquals("Landscape panel width restores after recreation",saved[1],a.mobile.sheet.getWidth());
                    assertEquals("Recreated phone retains its project",document.get(),PortraitWorkspaceTest.document(a.project));
                    assertEquals("Recreation does not create an edit",undo[0],a.undo.size());
                    a.workspace.reset();
                });
                settled();
                scene.onActivity(a->{
                    assertEquals("Phone reset restores original timeline height",original[0],a.workspace.timelineHeightDp());
                    assertEquals("Phone reset clears customized dimensions",0,a.workspace.savedTimelineDp());
                    if(portrait)assertEquals("Phone reset restores original preview height",original[1],a.phonePreview.getHeight());
                    else assertEquals("Landscape reset restores original panel width",original[2],a.mobile.sheet.getWidth());
                    assertEquals("Phone reset never changes project data",document.get(),PortraitWorkspaceTest.document(a.project));
                    assertEquals(undo[0],a.undo.size());
                    if(portrait){a.workspace.resizeTimelineDp(saved[0]);portraitSaved[0]=saved[0];}
                });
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
        // A still image needs a rendered playback proxy. Four seconds matches the existing
        // transport fixture and tests resizing without requiring 900 software-encoded frames.
        clip.uri=android.net.Uri.fromFile(file).toString();clip.outMs=clip.sourceDurationMs=4000;project.clips.add(clip);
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
    private void awaitPlayback(AtomicReference<EditorActivity> activity)throws Exception{
        long until=SystemClock.elapsedRealtime()+60_000;long[] previous={-1};int[] advances={0};
        String[] last={"No player yet"};Object[] owner={null};
        while(SystemClock.elapsedRealtime()<until){
            boolean[] ready={false};h.inst.runOnMainSync(()->{
                EditorActivity a=activity.get();last[0]=a.previewDebug();
                if(a.player==null||!a.player.getPlayWhenReady()||!a.player.isPlaying())return;
                assertNull("Fixture playback has no player error",a.player.getPlayerError());
                if(owner[0]!=a.player){owner[0]=a.player;previous[0]=-1;advances[0]=0;}
                long position=a.player.getCurrentPosition();
                if(previous[0]>=0&&position>previous[0])advances[0]++;
                previous[0]=position;
                ready[0]=advances[0]>=2&&a.surface.isShown()&&a.liveView.getVisibility()==View.GONE;
                if(ready[0])android.util.Log.i("WorkspacePlayback","Baseline clock advanced twice before resize: "+last[0]);
            });
            if(ready[0])return;Thread.sleep(50);
        }
        fail("Fixture playback did not display a frame and advance its clock before any resize; advances="+advances[0]+", last="+last[0]);
    }
    private static String documentWithoutPlayhead(EditProject project){
        try{JSONObject document=new JSONObject(ProjectStore.encode(project));document.remove("playheadMs");return document.toString();}
        catch(Exception error){throw new AssertionError(error);}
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
                TextView effectsBack=(TextView)a.inspector.findViewWithTag("effects-back");
                if(a.wideLayout)assertNotNull("Effects inspector retains its Back button",effectsBack);
                if(effectsBack!=null&&effectsBack.isShown()&&effectsBack.getGlobalVisibleRect(new Rect())){
                    assertFullyVisible(effectsBack);
                    assertNotNull("Effects Back text has a measured layout",effectsBack.getLayout());
                    assertEquals("Effects Back stays on one line at the active font scale",1,effectsBack.getLineCount());
                    assertEquals("Effects Back displays its complete label",effectsBack.getText().length(),effectsBack.getLayout().getLineEnd(0));
                    assertEquals("Effects Back is not ellipsized",0,effectsBack.getLayout().getEllipsisCount(0));
                    assertFalse("Effects Back text fits beside its icon",UiGuardianRules.clippedTextWidth(
                        effectsBack.getLayout().getLineMax(0),effectsBack.getWidth()-effectsBack.getCompoundPaddingLeft()-effectsBack.getCompoundPaddingRight(),1));
                    assertTrue("Effects Back remains inside its header",rect((View)effectsBack.getParent()).contains(rect(effectsBack)));
                }
                if(a.wideLayout){
                    Rect left=rect(a.workspace.leftPanel),right=rect(a.workspace.rightPanel),monitor=rect(a.monitor);
                    View viewport=WorkspaceV2Test.described(surface,"Effect preview list");
                    assertNotNull(name+": catalog has its native scrolling viewport",viewport);
                    int tolerance=Math.max(1,a.dp(1));
                    assertTrue(name+": catalog content fills the current panel height",
                        Math.abs(rect(surface).bottom-(left.bottom-a.workspace.leftPanel.getPaddingBottom()-a.mediaBrowser.getPaddingBottom()))<=tolerance);
                    assertTrue(name+": catalog viewport fills the bounded content",
                        Math.abs(rect(viewport).bottom-(rect(surface).bottom-surface.getPaddingBottom()))<=tolerance);
                    assertTrue(name+": left panel cannot overlap preview",left.right<=monitor.left+1);
                    assertTrue(name+": right panel cannot overlap preview",right.left>=monitor.right-1);
                    assertTrue(name+": timeline stays below preview",rect(a.workspace.timelineArea).top>=monitor.bottom);
                    TextView fit=(TextView)WorkspaceV2Test.described(a.monitor,"Preview scaling, volume and fullscreen");
                    assertNotNull(name+": preview Fit control is available",fit);
                    assertFullyVisible(a.monitorInfo);assertFullyVisible(fit);
                    assertTrue(name+": preview metadata stays inside the monitor",monitor.contains(rect(a.monitorInfo)));
                    assertTrue(name+": preview Fit stays inside the monitor",monitor.contains(rect(fit)));
                    assertTrue(name+": preview metadata reserves the Fit control",rect(a.monitorInfo).right<=rect(fit).left);
                    assertEquals(name+": preview Fit label stays on one line",1,fit.getLineCount());
                    assertEquals(name+": preview Fit label remains complete",fit.getText().length(),fit.getLayout().getLineEnd(0));
                    assertEquals(name+": preview Fit label is not ellipsized",0,fit.getLayout().getEllipsisCount(0));
                    View compare=WorkspaceV2Test.described(a.monitor,"Hold to compare with the layer before the current adjustments");
                    assertNotNull(name+": preview Compare control is available",compare);assertFullyVisible(compare);
                    assertTrue(name+": preview Compare stays inside the monitor",monitor.contains(rect(compare)));
                    assertTrue(name+": preview Fit and Compare remain separate",rect(fit).bottom<=rect(compare).top);
                    assertFullyVisible(a.workspace.leftHandle);assertFullyVisible(a.workspace.rightHandle);assertFullyVisible(a.workspace.timelineHandle);
                    TextView effects=WorkspaceV2Test.text(a.inspector,"Effects");assertNotNull("Inspector keeps Effects title",effects);
                    assertEquals("Inspector title uses BLACK ICE green",BlackIceTheme.ACCENT,effects.getCurrentTextColor());
                    assertNotNull("Add Effects remains reachable",WorkspaceV2Test.text(a.inspector,"Add Effects"));
                    assertTransport(a,name);
                }
            });
        }finally{h.capture("v1510-workspace-"+name);}
    }
    private void record(EditorActivity a,String name,List<EffectCardGrid> grids,UiGuardian.Report report){
        try{
            View preview=visiblePreview(a);
            JSONObject entry=new JSONObject().put("name",name).put("package",a.getPackageName())
                .put("version_code",ReleaseNotes.versionCode(a)).put("width_dp",a.getResources().getConfiguration().screenWidthDp)
                .put("height_dp",a.getResources().getConfiguration().screenHeightDp).put("density",a.getResources().getDisplayMetrics().densityDpi)
                .put("font_scale",a.getResources().getConfiguration().fontScale).put("wide",a.wideLayout)
                .put("guardian_issues",report.issues).put("guardian",report.summary()).put("preview",rectJson(preview))
                .put("preview_surface",preview==a.liveView?"live":"playback");
            if(a.wideLayout)entry.put("monitor",rectJson(a.monitor)).put("timeline",rectJson(a.workspace.timelineArea))
                .put("workspace_body",rectJson(a.workspace.leftPanel)).put("minimum_body_height_px",a.workspace.minimumBodyHeightPx())
                .put("catalog_viewport",rectJson(WorkspaceV2Test.described(a.workspace.leftPanel,"Effect preview list")));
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
    private static View visiblePreview(EditorActivity a){
        // The live texture stays visible until the player's first frame, then becomes GONE.
        // A GONE texture may retain stale bounds after a later workspace resize.
        View preview=a.liveView!=null&&a.liveView.isShown()?a.liveView:a.surface;
        assertNotNull("An active preview surface exists",preview);
        assertTrue("The measured preview surface is visible",preview.isShown()&&preview.getGlobalVisibleRect(new Rect()));
        return preview;
    }
    private static void assertPreview(EditorActivity a){
        View preview=visiblePreview(a);
        assertTrue("Preview has usable dimensions",preview.getWidth()>0&&preview.getHeight()>0);
        assertFalse("Preview retains the project's aspect ratio",UiGuardianRules.distortedAspect(preview.getWidth(),preview.getHeight(),a.project.canvasSize(1080)[0],1080,2));
        Rect outer=rect(a.monitor),inner=rect(preview);
        assertFalse("Fit preview stays inside its workspace",UiGuardianRules.outside(inner.left,inner.top,inner.right,inner.bottom,outer.left,outer.top,outer.right,outer.bottom,2));
    }
    private static void assertTransport(EditorActivity a,String name){
        View transport=a.getWindow().getDecorView().findViewWithTag("workspace-transport");
        assertNotNull(name+": native transport remains available",transport);assertFullyVisible(transport);
        assertNotNull(name+": timecode has a text layout",a.time.getLayout());
        int lines=a.time.getLineCount();assertTrue(name+": both timecodes are present",lines>0&&a.time.getText().length()>0);
        assertEquals(name+": complete timecode remains laid out",a.time.getText().length(),a.time.getLayout().getLineEnd(lines-1));
        for(int i=0;i<lines;i++){
            assertEquals(name+": timecode is not ellipsized",0,a.time.getLayout().getEllipsisCount(i));
            assertFalse(name+": timecode line fits its available width",UiGuardianRules.clippedTextWidth(
                a.time.getLayout().getLineMax(i),a.time.getWidth()-a.time.getCompoundPaddingLeft()-a.time.getCompoundPaddingRight(),1));
        }
        assertFalse(name+": timecode is not vertically clipped",UiGuardianRules.clippedText(
            a.time.getLayout().getHeight(),a.time.getHeight()-a.time.getCompoundPaddingTop()-a.time.getCompoundPaddingBottom(),1));
        View[] controls={a.time,a.jumpStart,WorkspaceV2Test.described(transport,"Previous frame"),a.play,
            WorkspaceV2Test.described(transport,"Next frame"),a.jumpEnd,WorkspaceV2Test.described(transport,"Fullscreen preview")};
        Rect bounds=rect(transport);
        for(int i=0;i<controls.length;i++){
            View control=controls[i];assertNotNull(name+": transport control "+i+" exists",control);assertFullyVisible(control);
            Rect current=rect(control);
            assertTrue(name+": transport control "+i+" stays in its parent",rect((View)control.getParent()).contains(current));
            assertTrue(name+": transport control "+i+" stays in the transport",bounds.contains(current));
            for(int j=0;j<i;j++){Rect previous=rect(controls[j]);assertFalse(name+": transport controls "+j+" and "+i+" do not overlap",
                UiGuardianRules.overlap(current.left,current.top,current.right,current.bottom,previous.left,previous.top,previous.right,previous.bottom,1));}
        }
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
    private static void parentTouch(ViewGroup parent,long down,int action,float x,float y){
        MotionEvent event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,y,0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try{assertTrue("Expanded divider target consumes the gesture",parent.dispatchTouchEvent(event));}finally{event.recycle();}
    }
    private static void activityMouseDrag(EditorActivity a,float dx){
        Rect boundary=rect(a.workspace.leftHandle),preview=rect(a.previewControls);
        float x=boundary.right+a.dp(8),y=preview.centerY();
        assertTrue("Mapped drag starts over the preview within the expanded divider target",preview.contains((int)x,(int)y));
        MotionEvent.PointerProperties pointer=new MotionEvent.PointerProperties();pointer.id=0;pointer.toolType=MotionEvent.TOOL_TYPE_MOUSE;
        long down=SystemClock.uptimeMillis();
        for(int step=0;step<3;step++){
            MotionEvent.PointerCoords point=new MotionEvent.PointerCoords();point.x=x+(step==0?0:dx);point.y=y;point.pressure=step==2?0:1;
            int action=step==0?MotionEvent.ACTION_DOWN:step==1?MotionEvent.ACTION_MOVE:MotionEvent.ACTION_UP;
            MotionEvent event=MotionEvent.obtain(down,down+step*20,action,1,new MotionEvent.PointerProperties[]{pointer},new MotionEvent.PointerCoords[]{point},0,
                step<2?MotionEvent.BUTTON_PRIMARY:0,1,1,0,0,InputDevice.SOURCE_MOUSE,0);
            try{
                if(step==0)assertNull("Splitter takes precedence over mapped preview commands",MappedInputDispatcher.target(a,event));
                assertTrue("Activity routes the complete mouse drag to the resize boundary",a.dispatchTouchEvent(event));
            }finally{event.recycle();}
        }
    }
}
