package com.blackice.bc1;

import android.graphics.*;
import android.view.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.*;
import java.io.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Actual window measurements prevent the phone asset picker regressing to a tiny leftover strip. */
@RunWith(AndroidJUnit4.class)
public class PhoneMediaSpaceTest {
    static void chooseSpace(EditorActivity a,int choice){android.app.AlertDialog dialog=a.chooseSpace();android.widget.ListView options=dialog.getListView();assertTrue("Native layout option is actionable",options.performItemClick(options.getChildAt(choice),choice,options.getAdapter().getItemId(choice)));}
    private static void configureDisplay(WorkspaceV2Test h, int height, int density) throws Exception {
        String size = "1080x" + height;
        String dpi = Integer.toString(density);
        String actualSize="", actualDensity="", sizeReport="", densityReport="";
        String lastSizeCommand="", lastDensityCommand="";
        // Shell commands can finish before WindowManager applies the new override.
        // A preceding workspace test may also have a display reconfiguration in flight.
        // Establish the exact requested fixture before launching the Activity; never
        // substitute the observed size or relax the later native geometry assertions.
        long deadline=android.os.SystemClock.elapsedRealtime()+10000;
        long retryAt=0;
        int stable=0, requests=0;
        do {
            long now=android.os.SystemClock.elapsedRealtime();
            if(now>=retryAt&&(requests==0||!size.equals(actualSize)||!dpi.equals(actualDensity))){
                // Apply the density first so the final size is evaluated in the intended configuration.
                if(requests==0||!dpi.equals(actualDensity))lastDensityCommand=h.shell("wm density "+dpi).trim();
                if(requests==0||!size.equals(actualSize))lastSizeCommand=h.shell("wm size "+size).trim();
                requests++;
                retryAt=android.os.SystemClock.elapsedRealtime()+1000;
                stable=0;
            }
            sizeReport=h.shell("wm size");densityReport=h.shell("wm density");
            actualSize=h.override(sizeReport);actualDensity=h.override(densityReport);
            stable=size.equals(actualSize)&&dpi.equals(actualDensity)?stable+1:0;
            if(stable>=3){
                android.util.Log.i("PhoneMediaSpace","Verified fixture "+size+" @ "+dpi+" after "+requests+" request(s)");
                return;
            }
            Thread.sleep(200);
        }while(android.os.SystemClock.elapsedRealtime()<deadline);
        String evidence="; requests="+requests+"; size="+sizeReport.trim()+"; density="+densityReport.trim()
                +"; size command="+lastSizeCommand+"; density command="+lastDensityCommand;
        assertEquals("WindowManager must apply the requested portrait display"+evidence,size,actualSize);
        assertEquals("WindowManager must apply portrait density"+evidence,dpi,actualDensity);
        fail("WindowManager did not retain the exact requested portrait fixture across consecutive reads"+evidence);
    }

    @SuppressWarnings("deprecation")
    private static void assertDisplay(EditorActivity a, int height, int density) {
        Point real = new Point();
        a.getWindowManager().getDefaultDisplay().getRealSize(real);
        assertEquals("Activity must receive the real portrait width", 1080, real.x);
        assertEquals("Activity must receive the real portrait height", height, real.y);
        assertEquals("Activity must receive the requested density", density, a.getResources().getConfiguration().densityDpi);
    }

    // Sample the actual screen-space geometry and bar insets, including the
    // window after a dialog is dismissed. A stable height alone can match a
    // transient taskbar configuration before its last inset update is drawn.
    private static String geometry(EditorActivity a,int focus){
        if(!a.portraitPhone()||a.portraitWorkspaceFocus!=focus||!a.mobile.stage.hasWindowFocus())return null;
        View stage=a.mobile.stage,preview=a.phonePreview,timeline=a.phoneTimelineArea,transport=a.phoneTransport;
        View decor=stage.getRootView();WindowInsets insets=decor.getRootWindowInsets();
        if(insets==null||decor.isLayoutRequested()||stage.getWidth()<=0||stage.getHeight()<=0||preview.getHeight()<=0||
                preview.getHeight()!=preview.getLayoutParams().height||
                timeline.getHeight()!=timeline.getLayoutParams().height||
                transport.getHeight()!=transport.getLayoutParams().height)return null;
        StringBuilder sample=new StringBuilder(insets.toString());
        for(View view:new View[]{decor,stage,preview,timeline,transport}){
            if(!view.isAttachedToWindow()||!view.isShown()||view.isLayoutRequested())return null;
            sample.append('|').append(PortraitWorkspaceTest.rect(view));
            sample.append(':').append(view.getPaddingLeft()).append(',').append(view.getPaddingTop())
                    .append(',').append(view.getPaddingRight()).append(',').append(view.getPaddingBottom());
        }
        return sample.toString();
    }
    /** Wait for committed native frames and an unchanged window/inset budget.
     * Do not rebase the reference or allow pixel drift after a preset. */
    private static void waitSpace(WorkspaceV2Test h,ActivityScenario<EditorActivity> scenario,int focus)throws Exception{
        h.waitPresented(scenario);
        String previous=null;int stable=0;long since=0;
        long deadline=android.os.SystemClock.elapsedRealtime()+10000;
        do{
            final String[] before={null},after={null};
            java.util.concurrent.CountDownLatch committed=new java.util.concurrent.CountDownLatch(1);
            scenario.onActivity(a->{
                before[0]=geometry(a,focus);if(before[0]==null)return;
                View decor=a.mobile.stage.getRootView();
                decor.getViewTreeObserver().registerFrameCommitCallback(
                        ()->decor.postOnAnimation(()->decor.postOnAnimation(committed::countDown)));
                decor.invalidate();
            });
            if(before[0]!=null&&committed.await(2,java.util.concurrent.TimeUnit.SECONDS)){
                scenario.onActivity(a->after[0]=geometry(a,focus));
            }
            long now=android.os.SystemClock.elapsedRealtime();
            if(after[0]!=null&&after[0].equals(before[0])){
                if(after[0].equals(previous))stable++;else{stable=1;since=now;}
            }else{stable=0;since=now;}
            previous=after[0];
            if(stable>=4&&now-since>=1000){
                android.util.Log.i("PhoneMediaSpace","Committed preset "+focus+": "+previous);
                return;
            }
            Thread.sleep(75);
        }while(android.os.SystemClock.elapsedRealtime()<deadline);
        fail("Portrait choice "+focus+" never reached stable committed native geometry: "+previous);
    }
    @Test public void mediaBrowserHasSpaceAndReturnsToEditingWithoutProjectLoss() throws Exception {
        WorkspaceV2Test h=new WorkspaceV2Test();String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
        try(ProjectFixtureScope fixtures=new ProjectFixtureScope(h.inst.getTargetContext(),EditorActivity.PREFS,DynamicWorkspace.PREFS)){
        for(boolean small:new boolean[]{false,true}){
            // The preceding dynamic-workspace tests deliberately persist manual resizing.
            // Establish the clean preset, not a customized layout mislabeled as Balanced.
            h.inst.getTargetContext().getSharedPreferences(DynamicWorkspace.PREFS,0).edit()
                    .remove("mobile-portrait.timeline").remove("mobile-portrait.drawer-height").commit();
            int displayHeight = small ? 1920 : 2340, displayDensity = small ? 480 : 420;
            configureDisplay(h, displayHeight, displayDensity);
            EditProject p=fixtures.track(new EditProject());p.name="Phone media space";
            File picture=new File(h.inst.getTargetContext().getFilesDir(),"phone-space.png");Bitmap bitmap=Bitmap.createBitmap(160,90,Bitmap.Config.ARGB_8888);bitmap.eraseColor(0xFF2879A2);try(OutputStream out=new FileOutputStream(picture)){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}bitmap.recycle();
            EditProject.Clip asset=new EditProject.Clip();asset.name="Footage";asset.uri=android.net.Uri.fromFile(picture).toString();asset.image=true;asset.sourceDurationMs=asset.outMs=3500;p.library.add(asset);
            new ProjectStore(h.inst.getTargetContext()).save(p);
            h.inst.getTargetContext().getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",p.id).putString("mode","PHONE").putBoolean("ui-locked",false).putInt("workspace-focus",0).putInt("portrait-workspace-focus",0).commit();
            try(ActivityScenario<EditorActivity> scenario=ActivityScenario.launch(EditorActivity.class)){
                h.waitLoaded(scenario);waitSpace(h,scenario,0);scenario.onActivity(a->a.mobile.openAdd(0));waitSpace(h,scenario,0);
                scenario.onActivity(a->{assertDisplay(a,displayHeight,displayDensity);assertFalse(a.wideLayout);assertEquals(0,a.tab);
                    assertEquals("Drawer is anchored after two real rows",PortraitWorkspaceTest.rect(a.phoneTimelineArea).top+a.dp(30)+2*a.timeline.rowHeight(),PortraitWorkspaceTest.rect(a.mobile.sheet).top);
                    assertTrue("Timeline remains flexible below preview",a.phoneTimelineArea.getHeight()>a.dp(100));
                    assertEquals(View.VISIBLE,a.phoneTransport.getVisibility());assertEquals(View.GONE,a.phoneTimelineTools.getVisibility());
                    assertNull(WorkspaceV2Test.text(a.inspector,"Inspector"));assertNotNull(WorkspaceV2Test.described(a.inspector,"Media Footage"));
                    assertEquals(0,a.project.clips.size());
                });
                h.capture(small?"v111-phone-small-picker":"v111-phone-picker");
                java.util.concurrent.atomic.AtomicInteger balanced=new java.util.concurrent.atomic.AtomicInteger();
                java.util.concurrent.atomic.AtomicReference<Rect> stageBounds=new java.util.concurrent.atomic.AtomicReference<>();
                java.util.concurrent.atomic.AtomicReference<View> stableStage=new java.util.concurrent.atomic.AtomicReference<>(),stableSurface=new java.util.concurrent.atomic.AtomicReference<>();
                scenario.onActivity(a->{View surface=a.surface;a.mediaAction(a.project.library.get(0),"Add to main sequence at playhead");assertEquals(1,a.tab);assertEquals(1,a.project.clips.size());assertEquals(3500,a.project.durationMs());assertSame("Opening/closing drawer retains preview surface",surface,a.surface);assertEquals(View.VISIBLE,a.phoneTransport.getVisibility());});waitSpace(h,scenario,0);
                scenario.onActivity(a->{
                    assertEquals("Initial fixture has no manual timeline override",0,a.workspace.savedTimelineDp());
                    // A no-op resize to the current dp size must not steal pixels from preview.
                    stageBounds.set(PortraitWorkspaceTest.rect(a.mobile.stage));
                    balanced.set(a.phonePreview.getHeight());
                    a.workspace.resizeTimelineDp(a.workspace.timelineHeightDp());
                });waitSpace(h,scenario,0);
                scenario.onActivity(a->{
                    assertEquals("No-op resize preserves exact preview pixels",balanced.get(),a.phonePreview.getHeight());
                    chooseSpace(a,0);
                });waitSpace(h,scenario,0);
                scenario.onActivity(a->{
                    assertEquals("Balanced resets manual timeline preference",0,a.workspace.savedTimelineDp());
                    assertDisplay(a,displayHeight,displayDensity);
                    assertEquals("Explicit Balanced retains reference stage bounds",stageBounds.get(),PortraitWorkspaceTest.rect(a.mobile.stage));
                    assertEquals("Explicit Balanced retains exact reference pixels",balanced.get(),a.phonePreview.getHeight());
                    stableStage.set(a.mobile.stage);stableSurface.set(a.surface);stageBounds.set(PortraitWorkspaceTest.rect(a.mobile.stage));chooseSpace(a,2);
                });waitSpace(h,scenario,2);
                scenario.onActivity(a->{assertSame("A portrait space preset retains the measured stage",stableStage.get(),a.mobile.stage);assertSame("A portrait space preset retains the render surface",stableSurface.get(),a.surface);assertEquals(2,a.portraitWorkspaceFocus);assertTrue("Explicit preview expansion uses available space: balanced="+balanced.get()+", expanded="+a.phonePreview.getLayoutParams().height+", stage="+a.mobile.stage.getHeight(),a.phonePreview.getLayoutParams().height>=balanced.get());if(a.mobile.stage.getHeight()>a.dp(650))assertTrue(a.phonePreview.getLayoutParams().height>balanced.get());chooseSpace(a,1);});waitSpace(h,scenario,1);
                scenario.onActivity(a->{assertSame("Timeline preset retains the measured stage",stableStage.get(),a.mobile.stage);assertEquals(1,a.portraitWorkspaceFocus);assertEquals("Portrait choices do not change the wide preference",0,a.workspaceFocus);assertTrue("Explicit timeline expansion reduces preview: balanced="+balanced.get()+", expanded="+a.phonePreview.getLayoutParams().height+", stage="+a.mobile.stage.getHeight(),a.phonePreview.getLayoutParams().height<balanced.get());chooseSpace(a,0);});waitSpace(h,scenario,0);
                scenario.onActivity(a->{assertSame("Balanced preset retains the measured stage",stableStage.get(),a.mobile.stage);assertSame("Balanced preset retains the render surface",stableSurface.get(),a.surface);assertEquals("Preset must restore the reference stage bounds before comparing its preview",stageBounds.get(),PortraitWorkspaceTest.rect(a.mobile.stage));
                    assertEquals("Balanced choice restores the reference size",balanced.get(),a.phonePreview.getLayoutParams().height);
                    assertEquals("Balanced choice restores the measured preview pixels",balanced.get(),a.phonePreview.getHeight());a.tab=0;a.renderInspector();a.onKeyDown(KeyEvent.KEYCODE_BACK,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK));assertEquals(1,a.tab);assertEquals(3500,a.project.durationMs());a.saveNow();});
                Thread.sleep(500);scenario.recreate();h.waitLoaded(scenario);scenario.onActivity(a->{assertEquals(1,a.project.clips.size());assertEquals(3500,a.project.durationMs());assertEquals(1,a.project.library.size());});
            }
        }}finally{h.shell("wm size "+size);h.shell("wm density "+density);}
    }
}
