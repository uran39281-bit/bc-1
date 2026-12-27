package com.blackice.bc1;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.TextView;
import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.runner.lifecycle.ActivityLifecycleCallback;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.MediaFilter;
import com.blackice.bc1.editor.ProjectStore;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Actual phone windows, rendered pixels and complete input gestures; emulator evidence only. */
@RunWith(AndroidJUnit4.class)
public final class PhoneWorkspacePolishTest {
    private final WorkspaceV2Test h=new WorkspaceV2Test();
    private ProjectFixtureScope fixtures;
    private String oldSize,oldDensity,oldFont;
    private final ArrayList<File> mediaFiles=new ArrayList<>();
    private final JSONArray observations=new JSONArray();

    @Before public void preserveState()throws Exception{
        Context context=h.inst.getTargetContext();
        fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS,DynamicWorkspace.PREFS,ReleaseNotes.PREFS,"keyboard-shortcuts");
        oldSize=h.override(h.shell("wm size"));oldDensity=h.override(h.shell("wm density"));oldFont=h.shell("settings get system font_scale").trim();
        context.getSharedPreferences(ReleaseNotes.PREFS,0).edit().putLong(ReleaseNotes.ACK,ReleaseNotes.versionCode(context)).commit();
    }

    @After public void restoreState()throws Exception{
        try{h.shell("wm size "+oldSize);h.shell("wm density "+oldDensity);h.shell("settings "+("null".equals(oldFont)?"delete system font_scale":"put system font_scale "+oldFont));}
        finally{try{if(fixtures!=null)fixtures.close();}finally{for(File file:mediaFiles)file.delete();}}
    }

    @Test public void phoneFrameHeaderTransportAndOutsideDismissalPreserveEditing()throws Exception{
        configure("824x1784","1.0");fixture("9:16",false);
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);settled();captureAndAudit(scene,"portrait-empty",false);
            AtomicReference<View> transport=new AtomicReference<>();
            scene.onActivity(a->{
                assertTrue(a.portraitPhone());transport.set(a.phoneTransport);
                assertFalse(a.mobile.playbackRow.undo.isEnabled());assertFalse(a.mobile.playbackRow.redo.isEnabled());assertFalse(a.play.isEnabled());
                a.mediaAction(a.project.library.get(0),"Add to main sequence at playhead");
                assertEquals(1,a.project.clips.size());assertTrue(a.mobile.playbackRow.undo.isEnabled());
                assertTrue(a.mobile.playbackRow.undo.performClick());assertTrue(a.project.clips.isEmpty());
                assertTrue(a.mobile.playbackRow.redo.isEnabled());assertFalse(a.play.isEnabled());
                assertTrue(a.mobile.playbackRow.redo.performClick());assertEquals(1,a.project.clips.size());
                assertSame("Editing preserves the six-control transport",transport.get(),a.phoneTransport);
                a.deselect();a.mobile.dismiss();a.seek(1000);
                assertTrue(a.mobile.playbackRow.backward.isEnabled());assertTrue(a.mobile.playbackRow.forward.isEnabled());
                assertTrue("Frame/jump actions remain accessible from the stable phone transport",a.play.performLongClick());
            });
            WorkflowControlsTest.click(h,"Next frame");
            scene.onActivity(a->{assertEquals(1000+Math.round(1000d/a.project.frameRate),a.project.playheadMs);a.seek(1000);});
            waitForContent(scene);captureAndAudit(scene,"portrait-filled",true);
            outsideDismissal(scene,InputDevice.SOURCE_TOUCHSCREEN);
            interruptedDismissal(scene,InputDevice.SOURCE_TOUCHSCREEN,false);
            waitForContent(scene);captureAndAudit(scene,"portrait-add-dismissed",true);
        }

        configure("720x1600","1.5");fixture("9:16",true);
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);scene.onActivity(a->{a.deselect();a.mobile.dismiss();});waitForContent(scene);
            captureAndAudit(scene,"portrait-large-font",true);
        }

        configure("1472x824","1.0");fixture("1:1",true);
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);scene.onActivity(a->{assertNull(a.mobile.portrait);a.deselect();a.mobile.dismiss();a.seek(1000);});waitForContent(scene);
            captureAndAudit(scene,"landscape-filled",true);
            outsideDismissal(scene,InputDevice.SOURCE_MOUSE);
            interruptedDismissal(scene,InputDevice.SOURCE_MOUSE,true);
            waitForContent(scene);captureAndAudit(scene,"landscape-add-dismissed",true);
            assertPendingClockLayout(scene);
        }
        // The single-row header leaves a 112dp monitor in the 412dp-high case above.
        // Use a second, genuinely compact window to exercise the same badge moving twice.
        configure("1472x760","1.0");fixture("1:1",true);
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);
            scene.onActivity(a->{a.deselect();a.mobile.dismiss();a.seek(1000);});
            waitForContent(scene);
            scene.onActivity(a->{
                assertEquals(380,a.getResources().getConfiguration().screenHeightDp);
                assertTrue("Compact window must trigger the tools-row location",a.monitor.getHeight()<a.dp(100));
                assertSame(a.mobile.previewTools,a.mobile.badge.getParent());
            });
            outsideDismissal(scene,InputDevice.SOURCE_MOUSE);
        }
        markerAndLayerDrawerKeepThePlayheadAndIndependentCopies();
    }

    private void markerAndLayerDrawerKeepThePlayheadAndIndependentCopies()throws Exception{
        configure("824x1784","1.0");fixture("9:16",true);
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);settled();
            AtomicReference<Rect> preview=new AtomicReference<>(),transport=new AtomicReference<>();
            AtomicReference<View> surface=new AtomicReference<>();
            scene.onActivity(a->{
                a.deselect();a.mobile.dismiss();a.seek(1000);
                View marker=WorkspaceV2Test.described(a.phoneTransport,"Add Marker");
                assertNotNull(marker);assertTrue(marker.isEnabled());
                Rect bounds=rect(marker);long down=SystemClock.uptimeMillis();
                dispatch(a,down,MotionEvent.ACTION_DOWN,bounds.centerX(),bounds.centerY(),InputDevice.SOURCE_TOUCHSCREEN);
                dispatch(a,down,MotionEvent.ACTION_UP,bounds.centerX(),bounds.centerY(),InputDevice.SOURCE_TOUCHSCREEN);
            });
            settled();
            scene.onActivity(a->{
                View marker=WorkspaceV2Test.described(a.phoneTransport,"Add Marker");
                assertEquals(1,a.project.landmarks.size());assertEquals(1000,a.project.landmarks.get(0).timeMs);
                assertTrue(marker.performClick());assertEquals("One marker per frame",1,a.project.landmarks.size());
                assertTrue(a.mobile.playbackRow.undo.performClick());assertTrue(a.project.landmarks.isEmpty());
                assertTrue(a.mobile.playbackRow.redo.performClick());assertEquals(1000,a.project.landmarks.get(0).timeMs);
                a.selectClip(0,false);a.seek(1000);
                a.edit("Add effect",()->a.clip().addEffect(13));
            });
            settled();
            scene.onActivity(a->{
                preview.set(rect(a.phonePreview));transport.set(rect(a.phoneTransport));surface.set(a.surface);
                assertNull(WorkspaceV2Test.text(a.inspector,"Duration"));
                assertNull(WorkspaceV2Test.text(a.inspector,"More footage tools"));
                View grip=(View)a.mobile.handle.getParent();Rect bounds=rect(grip);
                int x=bounds.centerX(),start=bounds.centerY(),end=rect(a.phoneTimelineArea).top;
                long down=SystemClock.uptimeMillis();
                // Dispatch without a layout pass between samples to exercise fast drags.
                dispatch(a,down,MotionEvent.ACTION_DOWN,x,start,InputDevice.SOURCE_TOUCHSCREEN);
                dispatch(a,down,MotionEvent.ACTION_MOVE,x,(start+end)/2f,InputDevice.SOURCE_TOUCHSCREEN);
                dispatch(a,down,MotionEvent.ACTION_UP,x,end,InputDevice.SOURCE_TOUCHSCREEN);
            });
            settled();
            scene.onActivity(a->{
                assertEquals("Drawer can cover New Layer up to the ruler",
                    rect(a.phoneTimelineArea).top+a.dp(30),rect(a.mobile.sheet).top,1);
                assertEquals(preview.get(),rect(a.phonePreview));assertEquals(transport.get(),rect(a.phoneTransport));
                assertSame(surface.get(),a.surface);assertEquals(1000,a.project.playheadMs);
                for(String action:new String[]{"Trim Start","Split","Trim End"})
                    assertTrue(WorkspaceV2Test.described(a.inspector,action+" at playhead").isEnabled());
                View duplicate=WorkspaceV2Test.described(a.inspector,"Duplicate");
                assertNotNull(duplicate);fullyVisible(duplicate,rect(a.mobile.sheet));
                Rect bounds=rect(duplicate);long down=SystemClock.uptimeMillis();
                dispatch(a,down,MotionEvent.ACTION_DOWN,bounds.centerX(),bounds.centerY(),InputDevice.SOURCE_TOUCHSCREEN);
                dispatch(a,down,MotionEvent.ACTION_UP,bounds.centerX(),bounds.centerY(),InputDevice.SOURCE_TOUCHSCREEN);
            });
            settled();
            scene.onActivity(a->{
                assertEquals(2,a.project.clips.size());assertEquals(1,a.selected);
                EditProject.Clip original=a.project.clips.get(0),copy=a.clip();
                assertEquals(original.name+"-copy",copy.name);assertEquals(original.track+1,copy.track);
                assertEquals(a.project.placements().get(0).startMs,a.project.placements().get(1).startMs);
                assertEquals(original.durationMs(),copy.durationMs());assertEquals(4000,a.project.durationMs());
                assertEquals(1,copy.effects().size());assertEquals(13,copy.effects().get(0).type);
                assertFalse(original.effects().get(0).id.equals(copy.effects().get(0).id));
                a.undo(false);assertEquals(1,a.project.clips.size());
                assertEquals(1,a.project.clips.get(0).effects().size());assertEquals(1,a.project.landmarks.size());
            });
        }
    }

    private void fixture(String ratio,boolean filled)throws Exception{
        Context context=h.inst.getTargetContext();EditProject project=fixtures.track(new EditProject());
        project.name="Phone workspace with a long project name";project.setCanvasRatio(ratio);
        File image=new File(context.getFilesDir(),"phone-polish-"+project.id+".png");mediaFiles.add(image);
        Bitmap bitmap=Bitmap.createBitmap(320,180,Bitmap.Config.ARGB_8888);bitmap.eraseColor(0xFF245AA6);
        try(FileOutputStream output=new FileOutputStream(image)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,output));}bitmap.recycle();
        EditProject.Clip asset=new EditProject.Clip();asset.name="Phone fixture";asset.uri=android.net.Uri.fromFile(image).toString();
        asset.image=true;asset.width=320;asset.height=180;asset.sourceDurationMs=asset.outMs=4000;project.library.add(asset);
        if(filled)project.clips.add(asset.copy());
        new ProjectStore(context).save(project);
        context.getSharedPreferences(DynamicWorkspace.PREFS,0).edit().clear().commit();
        Shortcuts.prefs(context).edit().clear().commit();
        context.getSharedPreferences(EditorActivity.PREFS,0).edit().putBoolean("show-work-clock",true).putString("last-project",project.id).putString("mode","PHONE")
            .putBoolean("ui-locked",false).putBoolean("reduced-motion",true).putInt("workspace-focus",0).putInt("portrait-workspace-focus",0).commit();
    }

    private void configure(String size,String font)throws Exception{
        h.shell("wm size "+size);h.shell("wm density 320");h.shell("settings put system font_scale "+font);
        int width=Integer.parseInt(size.substring(0,size.indexOf('x')))/2;int height=Integer.parseInt(size.substring(size.indexOf('x')+1))/2;float scale=Float.parseFloat(font);
        long deadline=SystemClock.elapsedRealtime()+15000;
        while(SystemClock.elapsedRealtime()<deadline){
            Configuration c=h.inst.getTargetContext().getResources().getConfiguration();
            if(c.screenWidthDp==width&&c.screenHeightDp==height&&c.densityDpi==320&&Math.abs(c.fontScale-scale)<.001f){
                h.inst.getUiAutomation().waitForIdle(750,Math.max(750,deadline-SystemClock.elapsedRealtime()));return;
            }
            Thread.sleep(50);
        }
        fail("Phone display configuration did not settle");
    }

    private void settled()throws Exception{h.inst.waitForIdleSync();Thread.sleep(150);h.inst.waitForIdleSync();}

    private void waitForContent(ActivityScenario<EditorActivity> scene)throws Exception{
        AtomicReference<Rect> frame=new AtomicReference<>();boolean visible=false;long deadline=SystemClock.elapsedRealtime()+20000;
        while(!visible&&SystemClock.elapsedRealtime()<deadline){
            scene.onActivity(a->{
                View surface=shownSurface(a);
                frame.set(surface!=null&&surface.isShown()?rect(surface):null);
            });
            Rect bounds=frame.get();
            if(bounds!=null&&bounds.width()>0){Bitmap image=h.inst.getUiAutomation().takeScreenshot();if(image!=null){
                if(bounds.centerX()<image.getWidth()&&bounds.centerY()<image.getHeight()){
                    int pixel=image.getPixel(bounds.centerX(),bounds.centerY());
                    visible=Color.blue(pixel)>Color.red(pixel)+60&&Color.blue(pixel)>Color.green(pixel)+40;
                }image.recycle();
            }}
            if(!visible)Thread.sleep(50);
        }
        assertTrue("Actual native screenshot contains the fixture, not only a ready player surface",visible);settled();
    }

    private void outsideDismissal(ActivityScenario<EditorActivity> scene,int source)throws Exception{
        try{exerciseOutsideDismissal(scene,source);}
        catch(AssertionError|Exception failure){
            try{h.capture("v1511-diagnostic-outside-dismissal-"+(source==InputDevice.SOURCE_MOUSE?"landscape":"portrait"));}
            catch(Exception captureFailure){failure.addSuppressed(captureFailure);}
            throw failure;
        }
    }

    private void exerciseOutsideDismissal(ActivityScenario<EditorActivity> scene,int source)throws Exception{
        AtomicReference<String> document=new AtomicReference<>();AtomicReference<Object> engine=new AtomicReference<>(),surface=new AtomicReference<>(),texture=new AtomicReference<>(),transport=new AtomicReference<>();
        AtomicReference<View> resolution=new AtomicReference<>();
        int[] counts=new int[4];float[] point=new float[2];long down=SystemClock.uptimeMillis();
        scene.onActivity(a->{
            if(!a.portraitPhone()){
                resolution.set(a.mobile.badge);
                assertFalse("Add has its own slot below the timeline",Rect.intersects(rect(a.mobile.add),rect(a.phoneTimelineArea)));
                assertFalse("Add never blocks navigation",Rect.intersects(rect(a.mobile.add),rect(a.mobile.nav)));
                assertFalse("Quality and timeline tools have independent bounds",Rect.intersects(rect(a.phoneTimelineTools),rect(a.mobile.badge)));
                for(String history:new String[]{"Undo","Redo"}){
                    assertNull(WorkspaceV2Test.described(a.timelineTools,history));
                    assertNotNull(WorkspaceV2Test.described(a.phoneTransport,history));
                }
                boolean compact=a.getResources().getConfiguration().screenHeightDp==380;
                assertEquals("Landscape header makes room for resolution on the taller monitor",compact,a.monitor.getHeight()<a.dp(100));
                assertSame(compact?a.mobile.previewTools:a.monitor,a.mobile.badge.getParent());
                auditPreviewChrome(a);
            }
            a.selectClip(0,false);engine.set(a.live);surface.set(a.surface);texture.set(a.liveView);transport.set(a.phoneTransport);
            a.mobile.openAdd(a.portraitPhone()?0:1);
        });settled();
        scene.onActivity(a->{
            if(!a.portraitPhone()){
                assertTrue("Opening the drawer gives the landscape monitor enough vertical room",a.monitor.getHeight()>=a.dp(100));
                assertSame("The same resolution control returns to the taller monitor",resolution.get(),a.mobile.badge);
                assertSame(a.monitor,a.mobile.badge.getParent());auditPreviewChrome(a);
            }
            // An actual inside click must still reach the filter and keep Add Media open.
            View filter=WorkspaceV2Test.described(a.inspector,a.portraitPhone()?"Filter Image":"Add Project Media");
            assertNotNull(filter);fullyVisible(filter,rect(a.mobile.sheet));assertTrue(filter.isEnabled());
            if(!a.portraitPhone()){
                assertEquals("The native Project Media tap must change the selected category",MediaFilter.Kind.AUDIO,a.mediaKind);
                ViewGroup tabs=(ViewGroup)filter.getParent();Rect row=rect(tabs);assertEquals(4,tabs.getChildCount());
                for(int i=0;i<tabs.getChildCount();i++){
                    TextView category=(TextView)tabs.getChildAt(i);fullyVisible(category,row);completeText(category);
                    assertEquals("Category tiles share their top edge",row.top,rect(category).top);
                    assertEquals("Category tiles share their bottom edge",row.bottom,rect(category).bottom);
                }
            }
            Rect inside=rect(filter);long start=SystemClock.uptimeMillis();
            dispatch(a,start,MotionEvent.ACTION_DOWN,inside.centerX(),inside.centerY(),source);
            dispatch(a,start,MotionEvent.ACTION_UP,inside.centerX(),inside.centerY(),source);
        });
        // Native View dispatch posts performClick; let that UI task finish before reading its result.
        settled();
        scene.onActivity(a->{
            assertEquals(a.portraitPhone()?MediaFilter.Kind.IMAGE:MediaFilter.Kind.ALL,a.mediaKind);
            assertEquals(View.VISIBLE,a.mobile.sheet.getVisibility());
            if(source==InputDevice.SOURCE_MOUSE){
                Shortcuts.assignControl(a,Shortcuts.Command.NEXT,InputBindings.mouse(InputBindings.PRIMARY,0),()->{});
                assertEquals(Shortcuts.Command.NEXT,Shortcuts.resolve(a,InputBindings.mouse(InputBindings.PRIMARY,0)));
            }
            document.set(PortraitWorkspaceTest.document(a.project));counts[0]=a.undo.size();counts[1]=a.redo.size();counts[2]=a.selected;counts[3]=a.selectedOverlay;
            assertSame(engine.get(),a.live);assertSame(surface.get(),a.surface);assertSame(texture.get(),a.liveView);assertSame(transport.get(),a.phoneTransport);
            Rect time=rect(a.phoneTimelineArea),sheet=rect(a.mobile.sheet);
            point[0]=time.left+Math.max(a.dp(64),time.width()*.65f);
            point[1]=Math.min(time.top+a.dp(30)+a.timeline.rowHeight()/2f,sheet.top>a.dp(100)?sheet.top-a.dp(12):time.bottom-a.dp(12));
            // Landscape has a side drawer, so the exposed row shares its vertical range.
            if(a.mobile.portrait==null)point[1]=time.top+a.dp(30)+a.timeline.rowHeight()/2f;
            assertTrue(time.contains((int)point[0],(int)point[1]));assertFalse(sheet.contains((int)point[0],(int)point[1]));
            dispatch(a,down,MotionEvent.ACTION_DOWN,point[0],point[1],source);
            if(source==InputDevice.SOURCE_MOUSE)dispatch(a,down,MotionEvent.ACTION_BUTTON_PRESS,point[0],point[1],source);
            assertEquals("Outside DOWN dismisses Add Media immediately",View.GONE,a.mobile.sheet.getVisibility());
        });
        settled();
        scene.onActivity(a->{
            dispatch(a,down,MotionEvent.ACTION_MOVE,point[0]+a.dp(24),point[1]+a.dp(6),source);
            dispatch(a,down,MotionEvent.ACTION_MOVE,point[0]+a.dp(48),point[1]+a.dp(10),source);
            dispatch(a,down,MotionEvent.ACTION_UP,point[0]+a.dp(48),point[1]+a.dp(10),source);
            if(source==InputDevice.SOURCE_MOUSE)dispatch(a,down,MotionEvent.ACTION_BUTTON_RELEASE,point[0]+a.dp(48),point[1]+a.dp(10),source);
            assertEquals("Dismissal consumes the entire gesture without seeking or editing",document.get(),PortraitWorkspaceTest.document(a.project));
            assertEquals(counts[0],a.undo.size());assertEquals(counts[1],a.redo.size());assertEquals(counts[2],a.selected);assertEquals(counts[3],a.selectedOverlay);
            assertSame(engine.get(),a.live);assertSame(surface.get(),a.surface);assertSame(texture.get(),a.liveView);assertSame(transport.get(),a.phoneTransport);
            if(!a.portraitPhone()){
                boolean compact=a.getResources().getConfiguration().screenHeightDp==380;
                assertEquals(compact,a.monitor.getHeight()<a.dp(100));
                assertSame("Closing the drawer reuses the same resolution control",resolution.get(),a.mobile.badge);
                assertSame(compact?a.mobile.previewTools:a.monitor,a.mobile.badge.getParent());auditPreviewChrome(a);
            }
            a.deselect();a.mobile.dismiss();
            if(source==InputDevice.SOURCE_MOUSE)Shortcuts.resetInput(a,InputBindings.mouse(InputBindings.PRIMARY,0));
        });settled();
    }

    private static void dispatch(EditorActivity a,long down,int action,float x,float y,int source){
        MotionEvent.PointerProperties pointer=new MotionEvent.PointerProperties();pointer.id=0;pointer.toolType=source==InputDevice.SOURCE_MOUSE?MotionEvent.TOOL_TYPE_MOUSE:MotionEvent.TOOL_TYPE_FINGER;
        MotionEvent.PointerCoords coordinates=new MotionEvent.PointerCoords();coordinates.x=x;coordinates.y=y;coordinates.pressure=action==MotionEvent.ACTION_UP?0:1;coordinates.size=1;
        MotionEvent event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,1,new MotionEvent.PointerProperties[]{pointer},new MotionEvent.PointerCoords[]{coordinates},0,
            source==InputDevice.SOURCE_MOUSE&&action!=MotionEvent.ACTION_UP&&action!=MotionEvent.ACTION_BUTTON_RELEASE?MotionEvent.BUTTON_PRIMARY:0,1,1,0,0,source,0);
        try{assertTrue("Complete native pointer gesture is handled",action==MotionEvent.ACTION_BUTTON_PRESS||action==MotionEvent.ACTION_BUTTON_RELEASE
            ?a.dispatchGenericMotionEvent(event):a.dispatchTouchEvent(event));}finally{event.recycle();}
    }

    private void interruptedDismissal(ActivityScenario<EditorActivity> scene,int source,boolean pause)throws Exception{
        AtomicReference<String> document=new AtomicReference<>();int[] history=new int[2];
        scene.onActivity(a->{document.set(PortraitWorkspaceTest.document(a.project));history[0]=a.undo.size();history[1]=a.redo.size();a.mobile.openAdd(0);});settled();
        scene.onActivity(a->{
            Rect time=rect(a.phoneTimelineArea),sheet=rect(a.mobile.sheet);
            float x=time.left+Math.max(a.dp(64),time.width()*.65f);
            float y=time.top+a.dp(30)+a.timeline.rowHeight()/2f;
            if(a.portraitPhone())y=Math.min(y,sheet.top-a.dp(12));
            assertTrue(time.contains((int)x,(int)y));assertFalse(sheet.contains((int)x,(int)y));
            dispatch(a,SystemClock.uptimeMillis(),MotionEvent.ACTION_DOWN,x,y,source);
            assertEquals(View.GONE,a.mobile.sheet.getVisibility());
            // No UP/CANCEL follows: losing the window or pausing must release capture.
            if(!pause){a.onWindowFocusChanged(false);a.onWindowFocusChanged(true);}
        });
        if(pause)backgroundAndReturn(scene);
        settled();
        scene.onActivity(a->{
            fullyVisible(a.mobile.add,rect(a.mobile.stage));assertTrue(a.mobile.add.isEnabled());
            Rect add=rect(a.mobile.add);long down=SystemClock.uptimeMillis();
            dispatch(a,down,MotionEvent.ACTION_DOWN,add.centerX(),add.centerY(),source);
            dispatch(a,down,MotionEvent.ACTION_UP,add.centerX(),add.centerY(),source);
        });
        settled();
        scene.onActivity(a->{
            assertEquals("The next actual tap after an interrupted dismissal reaches Add content",View.VISIBLE,a.mobile.sheet.getVisibility());
            assertEquals(document.get(),PortraitWorkspaceTest.document(a.project));
            assertEquals(history[0],a.undo.size());assertEquals(history[1],a.redo.size());
            a.mobile.dismiss();
        });settled();
    }

    private void backgroundAndReturn(ActivityScenario<EditorActivity> scene){
        AtomicReference<EditorActivity> target=new AtomicReference<>();ArrayList<Stage> stages=new ArrayList<>();
        ActivityLifecycleCallback callback=(activity,stage)->{
            if(activity==target.get()&&(stage==Stage.PAUSED||stage==Stage.STOPPED||stage==Stage.RESUMED))stages.add(stage);
        };
        try{
            scene.onActivity(a->{target.set(a);ActivityLifecycleMonitorRegistry.getInstance().addLifecycleCallback(callback);});
            assertEquals("The interrupted gesture starts in the foreground",Lifecycle.State.RESUMED,scene.getState());
            // STARTED asks AndroidX to hold a pause-only state behind a floating helper.
            // A retained opaque helper task can legitimately stop the editor instead.
            // Exercise a real background/foreground interruption and observe every event.
            scene.moveToState(Lifecycle.State.CREATED);
            scene.onActivity(a->{
                assertSame("Backgrounding retains the interrupted Activity",target.get(),a);
                assertEquals("The same Activity actually pauses and stops",Arrays.asList(Stage.PAUSED,Stage.STOPPED),stages);
            });
            scene.moveToState(Lifecycle.State.RESUMED);
            scene.onActivity(a->{
                assertSame("Foregrounding retains the interrupted Activity",target.get(),a);
                assertEquals("The same Activity actually resumes",Arrays.asList(Stage.PAUSED,Stage.STOPPED,Stage.RESUMED),stages);
                android.util.Log.i("PhoneInterruption","Same Activity lifecycle observed: "+stages);
            });
        }finally{
            h.inst.runOnMainSync(()->ActivityLifecycleMonitorRegistry.getInstance().removeLifecycleCallback(callback));
            target.set(null);
        }
    }

    // A clock tick can invalidate a wrap-content TextView between an idle notification and
    // the next traversal. Inspect all controls together, once, after measure and layout.
    private void auditAtPreDraw(ActivityScenario<EditorActivity> scene,String name,
                                Consumer<EditorActivity> prepare,Consumer<EditorActivity> audit)throws Exception{
        AtomicReference<EditorActivity> owner=new AtomicReference<>();
        AtomicReference<ViewTreeObserver> observer=new AtomicReference<>();
        FutureTask<Void> result=new FutureTask<>(()->audit.accept(owner.get()),null);
        ViewTreeObserver.OnPreDrawListener listener=()->{result.run();return true;};
        try{
            scene.onActivity(a->{
                View root=a.getWindow().getDecorView();
                assertTrue(name+" needs an attached editor window",root.isAttachedToWindow());
                owner.set(a);
                prepare.accept(a);
                observer.set(root.getViewTreeObserver());
                observer.get().addOnPreDrawListener(listener);
                root.postInvalidateOnAnimation();
            });
            result.get(5,TimeUnit.SECONDS);
        }catch(TimeoutException timeout){
            throw new AssertionError(name+" did not reach pre-draw within five seconds",timeout);
        }catch(ExecutionException failure){
            throw new AssertionError(name+" failed on its first pre-draw",failure.getCause());
        }finally{
            result.cancel(false);
            h.inst.runOnMainSync(()->{
                ViewTreeObserver tree=observer.get();
                if(tree!=null&&tree.isAlive())tree.removeOnPreDrawListener(listener);
            });
        }
    }

    private void assertPendingClockLayout(ActivityScenario<EditorActivity> scene)throws Exception{
        AtomicReference<TextView> target=new AtomicReference<>();
        auditAtPreDraw(scene,"landscape clock relayout",a->{
            TextView clock=a.workClock.label;
            target.set(clock);
            // Exercise the same setter as a work-clock tick without changing the displayed time.
            clock.setText(clock.getText().toString());
            clock.requestLayout();
            assertTrue("Regression begins with a pending layout",clock.isLayoutRequested());
        },a->{
            TextView clock=a.workClock.label;
            assertSame("A replacement clock cannot satisfy the audit",target.get(),clock);
            assertFalse("The clock must have completed layout",clock.isLayoutRequested());
            fullyVisible(clock,rect(a.header));
            completeText(clock);
        });
    }

    private void captureAndAudit(ActivityScenario<EditorActivity> scene,String name,boolean filled)throws Exception{
        settled();AtomicReference<JSONObject> record=new AtomicReference<>();AtomicReference<Rect> monitor=new AtomicReference<>(),frame=new AtomicReference<>(),emptyTrack=new AtomicReference<>();int[] density={0};
        AtomicReference<List<Rect>> chromeBounds=new AtomicReference<>();
        try{auditAtPreDraw(scene,name,a->{},a->{try{
            assertFalse(a.wideLayout);assertNotNull(a.mobile);assertFalse(a.effectCatalog.showing);
            Rect outer=rect(a.monitor),content=rect(shownSurface(a));monitor.set(outer);frame.set(content);density[0]=a.dp(1);
            assertTrue("The aspect-correct content remains inside the complete preview frame",outer.contains(content));
            assertTrue("Horizontal centering is stable",Math.abs(outer.exactCenterX()-content.exactCenterX())<=1);
            assertTrue("Vertical centering is stable",Math.abs(outer.exactCenterY()-content.exactCenterY())<=1);
            assertEquals("Original project aspect ratio is preserved",content.width()/a.project.canvasAspect(),content.height(),2f);
            View back=a.header.findViewWithTag("phone-header-back"),save=tag(a.header,"phone-header-save");
            View backArt=a.header.findViewWithTag("phone-header-back-artwork"),saveArt=tag(a.header,"phone-header-save-artwork");
            assertTrue(save.getWidth()>=a.dp(48));assertTrue(save.getHeight()>=a.dp(48));
            assertTrue(rect(save).contains(rect(saveArt)));
            if(a.portraitPhone()){
                assertNull(back);assertNull(backArt);assertNull(WorkspaceV2Test.described(a.header,"Back to Projects"));
                assertEquals("Project menu occupies the vacated header slot",rect(a.header).left+a.dp(8),rect(a.projectLabel).left);
                assertTrue(a.projectLabel.isClickable()&&a.projectLabel.isFocusable());
            }else{
                assertNotNull(back);assertNotNull(backArt);fullyVisible(back,rect(a.header));
                assertEquals(back.getWidth(),save.getWidth());assertEquals(back.getHeight(),save.getHeight());
                assertEquals(backArt.getWidth(),saveArt.getWidth());assertEquals(backArt.getHeight(),saveArt.getHeight());
                assertTrue(back.getWidth()>=a.dp(48));assertTrue(back.getHeight()>=a.dp(48));
                assertTrue("Project title is separated from Back",rect(a.projectLabel).left-rect(back).right>=a.dp(8));
            }
            for(View control:new View[]{save,a.projectLabel,a.workClock.label,a.exportButton})fullyVisible(control,rect(a.header));
            completeText((TextView)saveArt);
            completeText(a.workClock.label);
            completeText(a.exportButton);
            assertEquals("Save remains identifiable",a.projectSession.saveFailure==null?"Save":"Retry",((TextView)saveArt).getText().toString());
            ViewGroup row=(ViewGroup)a.phoneTransport;assertEquals(6,row.getChildCount());
            String[] expected={"phone-transport-undo","phone-transport-redo","phone-transport-backward","phone-transport-play","phone-transport-forward","phone-transport-marker"};
            JSONArray controls=new JSONArray();
            for(int i=0;i<expected.length;i++){
                View control=row.getChildAt(i);assertEquals(expected[i],control.getTag());
                assertTrue(control.getWidth()>=a.dp(48));assertTrue(control.getHeight()>=a.dp(48));fullyVisible(control,rect(row));
                for(int j=0;j<i;j++)assertFalse("Transport actions never overlap",Rect.intersects(rect(control),rect(row.getChildAt(j))));
                controls.put(new JSONObject().put("action",expected[i]).put("bounds",array(rect(control))).put("enabled",control.isEnabled()));
            }
            assertEquals("Add Marker",row.getChildAt(5).getContentDescription());
            assertEquals("Marker keeps the right edge",rect(row).right,rect(row.getChildAt(5)).right);
            assertEquals(filled,row.getChildAt(5).isEnabled());
            Rect playBounds=rect(row.getChildAt(3)),backwardBounds=rect(row.getChildAt(2)),forwardBounds=rect(row.getChildAt(4));
            float playCenterError=Math.abs(playBounds.exactCenterX()-outer.exactCenterX());
            assertTrue("Play is centered on the actual preview, including reflowed narrow windows",playCenterError<=1f);
            assertTrue("Play is centered within its transport",Math.abs(playBounds.exactCenterX()-rect(row).exactCenterX())<=.5f);
            if(row.getWidth()>=3*a.dp(48)){
                assertEquals("Previous and Play share the primary playback row",backwardBounds.centerY(),playBounds.centerY());
                assertEquals("Next and Play share the primary playback row",forwardBounds.centerY(),playBounds.centerY());
                assertEquals("Previous and Next flank the centered Play symmetrically",
                    playBounds.exactCenterX()-backwardBounds.exactCenterX(),forwardBounds.exactCenterX()-playBounds.exactCenterX(),1f);
            }
            assertEquals(filled,a.play.isEnabled());
            View fullscreen=WorkspaceV2Test.described(a.monitor,"Fullscreen preview");assertNotNull(fullscreen);fullyVisible(fullscreen,outer);
            completeText(a.mobile.clock);assertFalse("Timecode and fullscreen do not overlap",Rect.intersects(rect(a.mobile.clock),rect(fullscreen)));
            chromeBounds.set(auditPreviewChrome(a));
            JSONArray chrome=new JSONArray().put(new JSONObject().put("action","timecode").put("bounds",array(rect(a.mobile.clock))).put("parent","monitor"))
                .put(new JSONObject().put("action","fullscreen").put("bounds",array(rect(fullscreen))).put("parent","monitor"));
            if(a.mobile.badge!=null)chrome.put(new JSONObject().put("action","resolution").put("bounds",array(rect(a.mobile.badge)))
                .put("parent",a.mobile.badge.getParent()==a.monitor?"monitor":"timeline-tools"));
            UiGuardian.Report headerReport=UiGuardian.scan(a.header),transportReport=UiGuardian.scan(row);
            assertEquals(headerReport.summary(),0,headerReport.issues);assertEquals(transportReport.summary(),0,transportReport.issues);
            Rect timeVisible=new Rect();assertTrue(a.timeline.getGlobalVisibleRect(timeVisible));int[] origin=new int[2];a.timeline.getLocationOnScreen(origin);
            for(TimelineView.Row track:a.timeline.rows())if(track.kind==0&&a.trackEmpty(track.index)){
                int x=Math.max(timeVisible.left+a.timeline.headerWidth(),Math.round(origin[0]+a.timeline.x(0)))+a.dp(8);
                int y=origin[1]+Math.round(track.top+a.timeline.rowHeight()/2f);
                Rect check=new Rect(x,y-a.dp(12),Math.min(timeVisible.right-a.dp(8),x+a.dp(148)),y+a.dp(10));
                if(check.width()>a.dp(20)&&timeVisible.contains(check)){emptyTrack.set(check);break;}
            }
            assertNotNull("An actual empty lane is available for the placeholder pixel check",emptyTrack.get());
            record.set(new JSONObject().put("name",name).put("package",a.getPackageName()).put("version_code",ReleaseNotes.versionCode(a))
                .put("width_dp",a.getResources().getConfiguration().screenWidthDp).put("height_dp",a.getResources().getConfiguration().screenHeightDp)
                .put("density",a.getResources().getConfiguration().densityDpi).put("font_scale",a.getResources().getConfiguration().fontScale)
                .put("guardian_issues",headerReport.issues+transportReport.issues).put("guardian_scope","Phone header and playback controls; explicit preview and timeline pixel checks below")
                .put("monitor",array(outer)).put("preview",array(content)).put("canvas_ratio",a.project.ratioName()).put("back",back==null?JSONObject.NULL:array(rect(back))).put("save",array(rect(save)))
                .put("back_artwork",backArt==null?JSONObject.NULL:array(rect(backArt))).put("save_artwork",array(rect(saveArt))).put("project_title",array(rect(a.projectLabel)))
                .put("transport",controls).put("transport_bounds",array(rect(row))).put("header_bounds",array(rect(a.header))).put("preview_controls",chrome).put("empty_track_sample",array(emptyTrack.get()))
                .put("play_center_x_px",playBounds.exactCenterX()).put("preview_center_x_px",outer.exactCenterX())
                .put("play_center_error_px",playCenterError).put("outline_color_argb",PhonePreviewFrame.OUTLINE_COLOR)
                .put("outline_luminance",luminance(PhonePreviewFrame.OUTLINE_COLOR)).put("previous_outline_luminance",luminance(BlackIceTheme.ICE))
                .put("physical_device_tested",false).put("pixel_assertions_passed",false));
        }catch(Exception failure){throw new AssertionError(failure);}});}
        catch(AssertionError|RuntimeException failure){try{h.capture("v1511-phone-"+name);}catch(Exception captureFailure){failure.addSuppressed(captureFailure);}throw failure;}
        Bitmap image=h.inst.getUiAutomation().takeScreenshot();assertNotNull("Native screenshot is available",image);
        File directory=new File(h.inst.getTargetContext().getFilesDir(),"qa");assertTrue(directory.isDirectory()||directory.mkdirs());
        // Keep the actual failing frame and its candidate geometry, not only successful captures.
        File capture=new File(directory,"v1511-phone-"+name+".png");
        try(FileOutputStream output=new FileOutputStream(capture)){assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,output));}
        record.get().put("capture",new JSONObject().put("filename",capture.getName()).put("sha256",sha256(capture))
            .put("width",image.getWidth()).put("height",image.getHeight()).put("same_bitmap_verified",false));
        observations.put(record.get());writePhoneGeometry(directory);
        try{
            Rect outer=monitor.get(),content=frame.get();int unit=density[0];JSONArray stroke=new JSONArray();
            int[] sides={0,0,0,0};
            for(int offset=0;offset<=5*unit;offset++){
                if(near(image.getPixel(outer.centerX(),outer.top+offset),PhonePreviewFrame.OUTLINE_COLOR,8))sides[0]++;
                if(near(image.getPixel(outer.right-1-offset,outer.centerY()),PhonePreviewFrame.OUTLINE_COLOR,8))sides[1]++;
                if(near(image.getPixel(outer.centerX(),outer.bottom-1-offset),PhonePreviewFrame.OUTLINE_COLOR,8))sides[2]++;
                if(near(image.getPixel(outer.left+offset,outer.centerY()),PhonePreviewFrame.OUTLINE_COLOR,8))sides[3]++;
            }
            for(int count:sides)stroke.put(count);
            Rect left=unusedLetterboxPatch(outer,content,chromeBounds.get(),false,unit),right=unusedLetterboxPatch(outer,content,chromeBounds.get(),true,unit);
            int leftPixel=image.getPixel(left.centerX(),left.centerY()),rightPixel=image.getPixel(right.centerX(),right.centerY());
            int leftNonblack=nonblackPixels(image,left),rightNonblack=nonblackPixels(image,right);
            Rect empty=emptyTrack.get();int labelPixels=0;
            for(int y=empty.top;y<empty.bottom;y++)for(int x=empty.left;x<empty.right;x++)if(near(image.getPixel(x,y),EditorActivity.MUTED,8))labelPixels++;
            record.get().put("outline_pixels_top_right_bottom_left",stroke).put("letterbox_argb",new JSONArray().put(leftPixel).put(rightPixel))
                .put("letterbox_sample_patches",new JSONArray().put(array(left)).put(array(right)))
                .put("letterbox_nonblack_pixels",new JSONArray().put(leftNonblack).put(rightNonblack)).put("empty_track_caption_pixels",labelPixels);
            writePhoneGeometry(directory);
            assertTrue("The preview outline is less luminous than the previous light cyan",luminance(PhonePreviewFrame.OUTLINE_COLOR)<luminance(BlackIceTheme.ICE)*.35);
            for(int count:sides){assertTrue("The actual darker preview outline is visible on each side",count>0);assertEquals("Outline thickness is consistent",sides[0],count,1);}
            assertTrue("Fixture exposes left and right letterboxing",content.left-outer.left>8*unit&&outer.right-content.right>8*unit);
            assertEquals("Unused left letterbox patch is pure black",0,leftNonblack);
            assertEquals("Unused right letterbox patch is pure black",0,rightNonblack);
            assertEquals("No Drop media here caption remains in the rendered empty lane",0,labelPixels);
            record.get().put("pixel_assertions_passed",true);
            record.get().getJSONObject("capture").put("same_bitmap_verified",true);
        }finally{try{writePhoneGeometry(directory);}finally{image.recycle();}}
    }

    private void writePhoneGeometry(File directory)throws Exception{
        JSONObject report=new JSONObject().put("physical_device_tested",false).put("environment","Android emulator")
            .put("screenshots","Native UiAutomation captures of real application windows").put("observations",observations);
        try(FileOutputStream output=new FileOutputStream(new File(directory,"v1511-phone-geometry.json"))){output.write(report.toString(2).getBytes(StandardCharsets.UTF_8));}
    }

    private static List<Rect> auditPreviewChrome(EditorActivity a){
        View fullscreen=WorkspaceV2Test.described(a.monitor,"Fullscreen preview");assertNotNull(fullscreen);
        ArrayList<View> controls=new ArrayList<>();controls.add(a.mobile.clock);controls.add(fullscreen);
        if(a.mobile.badge!=null){
            controls.add(a.mobile.badge);assertTrue(a.mobile.badge.getWidth()>=a.dp(48));assertTrue(a.mobile.badge.getHeight()>=a.dp(48));completeText(a.mobile.badge);
            assertEquals("The existing tools row keeps its height",a.dp(52),a.mobile.previewTools.getHeight());
            assertTrue("Timeline commands retain their horizontal scroller",a.phoneTimelineTools instanceof android.widget.HorizontalScrollView);
            assertTrue("The remaining scroll viewport fits a complete tool target",a.phoneTimelineTools.getWidth()>=a.dp(48));
            assertSame("Only short monitors move resolution into the tools row",a.monitor.getHeight()<a.dp(100)?a.mobile.previewTools:a.monitor,a.mobile.badge.getParent());
        }
        ArrayList<Rect> bounds=new ArrayList<>();
        for(View control:controls){
            Rect current=rect(control);fullyVisible(control,rect((View)control.getParent()));
            for(Rect previous:bounds)assertFalse("Preview timecode, fullscreen and resolution never overlap",Rect.intersects(previous,current));
            bounds.add(current);
        }
        return bounds;
    }

    /** Choose by geometry only: never search for a color that would satisfy the assertion. */
    private static Rect unusedLetterboxPatch(Rect outer,Rect content,List<Rect> controls,boolean right,int unit){
        int size=4*unit;Rect available=new Rect(right?content.right+3*unit:outer.left+6*unit,outer.top+6*unit,
            right?outer.right-6*unit:content.left-3*unit,outer.bottom-6*unit);
        assertTrue("The fixture exposes an unused side region",available.width()>=size&&available.height()>=size);
        int x=available.centerX()-size/2;int preferred=outer.centerY()-size/2;
        for(int step=-unit;step<=available.height()-size;step+=unit){
            int y=step<0?preferred:available.top+step;Rect patch=new Rect(x,y,x+size,y+size);
            if(!available.contains(patch))continue;
            boolean covered=false;for(Rect control:controls)if(Rect.intersects(patch,control)){covered=true;break;}
            if(!covered)return patch;
        }
        throw new AssertionError("No unobscured letterbox patch remains beside the preview controls");
    }

    private static int nonblackPixels(Bitmap image,Rect patch){int count=0;for(int y=patch.top;y<patch.bottom;y++)for(int x=patch.left;x<patch.right;x++)if(image.getPixel(x,y)!=Color.BLACK)count++;return count;}

    private static boolean near(int actual,int expected,int tolerance){return Math.abs(Color.red(actual)-Color.red(expected))<=tolerance&&Math.abs(Color.green(actual)-Color.green(expected))<=tolerance&&Math.abs(Color.blue(actual)-Color.blue(expected))<=tolerance;}
    private static double luminance(int color){return .2126*linear(Color.red(color))+.7152*linear(Color.green(color))+.0722*linear(Color.blue(color));}
    private static double linear(int channel){double s=channel/255d;return s<=.04045?s/12.92:Math.pow((s+.055)/1.055,2.4);}
    private static String sha256(File file)throws Exception{MessageDigest digest=MessageDigest.getInstance("SHA-256");try(FileInputStream input=new FileInputStream(file)){byte[] bytes=new byte[8192];int count;while((count=input.read(bytes))>=0)digest.update(bytes,0,count);}StringBuilder result=new StringBuilder();for(byte value:digest.digest())result.append(String.format(java.util.Locale.ROOT,"%02x",value&255));return result.toString();}
    private static View shownSurface(EditorActivity a){return a.liveView!=null&&a.liveView.isShown()?a.liveView:a.surface;}
    private static Rect rect(View view){assertNotNull(view);return PortraitWorkspaceTest.rect(view);}
    private static JSONArray array(Rect rect){return new JSONArray().put(rect.left).put(rect.top).put(rect.right).put(rect.bottom);}
    private static View tag(View root,String name){View found=root.findViewWithTag(name);assertNotNull(name,found);return found;}
    private static void fullyVisible(View view,Rect parent){Rect visible=new Rect();assertTrue("Control is visible",view.getGlobalVisibleRect(visible));assertEquals(rect(view),visible);assertTrue("Control stays inside its parent",parent.contains(visible));}
    private static void completeText(TextView view){
        android.text.Layout layout=view.getLayout();
        assertNotNull("Missing text layout for "+view.getText()+" at "+rect(view)
                +", requested="+view.isLayoutRequested(),layout);
        assertTrue(layout.getLineCount()>0);int last=layout.getLineCount()-1;
        assertEquals(view.length(),layout.getLineEnd(last));assertTrue(layout.getLineBottom(last)<=view.getHeight()-view.getCompoundPaddingTop()-view.getCompoundPaddingBottom()+1);
        for(int i=0;i<layout.getLineCount();i++){assertEquals(0,layout.getEllipsisCount(i));assertTrue(layout.getLineMax(i)<=view.getWidth()-view.getCompoundPaddingLeft()-view.getCompoundPaddingRight()+1);}
    }
}
