package com.blackice.bc1;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.os.SystemClock;
import android.text.Layout;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.ProjectStore;
import com.blackice.bc1.editor.ShapeCatalog;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Checks the real desktop header, including presented pixels and native keyboard activation. */
@RunWith(AndroidJUnit4.class)
public final class DesktopHeaderTest {
    private final WorkspaceV2Test h=new WorkspaceV2Test();
    private final JSONArray observations=new JSONArray();
    private ProjectFixtureScope fixtures;
    private Context context;
    private String oldSize,oldDensity,oldFont;
    private Boolean oldTouchMode;
    private boolean keyboardActivated,saveFocusRetained,allPassed;

    @Before public void preserveState()throws Exception{
        context=h.inst.getTargetContext();
        fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS,DynamicWorkspace.PREFS,ReleaseNotes.PREFS,"keyboard-shortcuts");
        oldSize=h.override(h.shell("wm size"));oldDensity=h.override(h.shell("wm density"));
        oldFont=h.shell("settings get system font_scale").trim();
        context.getSharedPreferences(ReleaseNotes.PREFS,0).edit().putLong(ReleaseNotes.ACK,ReleaseNotes.versionCode(context)).commit();
        context.getSharedPreferences(DynamicWorkspace.PREFS,0).edit().clear().commit();
        Shortcuts.prefs(context).edit().clear().commit();
    }

    @After public void restoreState()throws Exception{
        try{writeReceipt();}
        finally{
            try{
                if(oldTouchMode!=null)h.inst.setInTouchMode(oldTouchMode);
                h.shell("wm size "+oldSize);h.shell("wm density "+oldDensity);
                h.shell("settings "+("null".equals(oldFont)?"delete system font_scale":"put system font_scale "+oldFont));
            }finally{if(fixtures!=null)fixtures.close();}
        }
    }

    @Test public void desktopHeaderFitsTextAndKeepsActionsAcrossWindowSizes()throws Exception{
        Object[][] profiles={{"desktop",1920,1080,1f},{"large-font",1920,1080,2f},
            {"narrow",1000,800,1f},{"narrow-large-font",700,800,2f}};
        for(Object[] profile:profiles){
            String name=(String)profile[0];int width=(Integer)profile[1],height=(Integer)profile[2];float font=(Float)profile[3];
            configure(width,height,font);EditProject project=fixture();
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                h.waitLoaded(scene);Snapshot[] before=new Snapshot[1];EditorActivity[] original=new EditorActivity[1];Object[] engine=new Object[1];
                scene.onActivity(a->{if(oldTouchMode==null)oldTouchMode=a.getWindow().getDecorView().isInTouchMode();
                    assertEquals(project.id,a.project.id);assertTrue(a.wideLayout);original[0]=a;engine[0]=a.live;before[0]=new Snapshot(a);});
                capture(scene,name,width,height,font,before[0]);
                if("narrow-large-font".equals(name)){
                    scene.onActivity(a->{
                        assertTrue(a.workspace.rightCollapsed());
                        assertEquals(View.GONE,a.workspace.rightPanel.getVisibility());
                        for(TextView item:a.navTabs){
                            assertTrue(item.getContentDescription().length()>0);
                            assertEquals("Large fonts keep icons without clipping labels",0,item.length());
                        }
                        a.selectOverlay(0);assertFalse(a.workspace.rightCollapsed());
                        assertEquals(View.VISIBLE,a.workspace.rightPanel.getVisibility());
                        a.deselect();assertTrue(a.workspace.rightCollapsed());
                        a.workspace.setCollapsed(false,false);
                        a.selectOverlay(0);a.deselect();
                        assertFalse("Explicit restore keeps an empty inspector open",a.workspace.rightCollapsed());
                    });
                }
                if("desktop".equals(name)){
                    // Resize the same native Activity, exercising its real configuration callback.
                    h.shell("wm size 1000x800");awaitConfiguration(1000,800,1f);
                    scene.onActivity(a->{assertSame("The real resize keeps the running Activity",original[0],a);
                        assertSame("The ICE Lite engine stays alive during window resize",engine[0],a.live);before[0].unchanged(a);});
                    capture(scene,"live-resize",1000,800,1f,before[0]);
                    long[] saveRequest={0};
                    scene.onActivity(a->{assertTrue(header(a).save.requestFocusFromTouch());saveRequest[0]=a.projectSession.saveRequest;});
                    h.inst.sendKeyDownUpSync(KeyEvent.KEYCODE_ENTER);
                    scene.onActivity(a->assertEquals("Enter invokes the actual Save action exactly once",saveRequest[0]+1,a.projectSession.saveRequest));
                    long saveDeadline=SystemClock.elapsedRealtime()+10000;boolean[] saved={false};
                    do{scene.onActivity(a->saved[0]=!a.projectSession.saving&&a.projectSession.saveFailure==null);if(saved[0])break;Thread.sleep(50);}
                    while(SystemClock.elapsedRealtime()<saveDeadline);
                    assertTrue("Native Save finishes successfully",saved[0]);
                    scene.onActivity(a->{assertTrue("Save keeps keyboard focus across Saving and Saved header updates",header(a).save.isFocused());before[0].unchanged(a);});
                    saveFocusRetained=true;
                    scene.onActivity(a->{DesktopHeader header=header(a);
                        assertSame("Save's native next focus target is Settings",header.settings,header.save.focusSearch(View.FOCUS_FORWARD));});
                    h.inst.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB);
                    scene.onActivity(a->assertTrue("A real Tab key focuses Settings",header(a).settings.isFocused()));
                    capture(scene,"keyboard-focus",1000,800,1f,before[0]);
                    h.inst.sendKeyDownUpSync(KeyEvent.KEYCODE_ENTER);
                    scene.onActivity(a->{assertNotNull("Enter opens the existing Settings dialog",a.settingsDialog);
                        assertTrue(a.settingsDialog.isShowing());before[0].unchanged(a);});
                    h.inst.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);
                    scene.onActivity(a->{assertFalse("Back returns to the editor",a.settingsDialog.isShowing());before[0].unchanged(a);});
                    keyboardActivated=true;
                }
                scene.onActivity(a->before[0].unchanged(a));
            }
        }
        assertEquals(6,observations.length());assertTrue(keyboardActivated);assertTrue(saveFocusRetained);allPassed=true;writeReceipt();
    }

    private EditProject fixture()throws Exception{
        EditProject project=fixtures.track(new EditProject());
        project.name="BLACK ICE header readability and resize QC";project.setCanvasRatio("16:9");
        EditProject.Overlay shape=ShapeCatalog.create(14,0);shape.endMs=8000;shape.color=0xFF40BFFF;shape.scale=.5f;project.overlays.add(shape);
        new ProjectStore(context).save(project);
        context.getSharedPreferences(DynamicWorkspace.PREFS,0).edit().clear().commit();
        context.getSharedPreferences(EditorActivity.PREFS,0).edit().putBoolean("show-work-clock",true).putString("last-project",project.id).putString("mode","WIDE")
            .putBoolean("ui-locked",false).putBoolean("reduced-motion",true).putInt("workspace-focus",0).commit();
        return project;
    }

    private static final class Snapshot{
        final String document;final int undo,redo,selected,overlay;final long playhead;
        Snapshot(EditorActivity a){document=PortraitWorkspaceTest.document(a.project);undo=a.undo.size();redo=a.redo.size();
            selected=a.selected;overlay=a.selectedOverlay;playhead=a.project.playheadMs;}
        void unchanged(EditorActivity a){assertEquals("Header navigation never edits the document",document,PortraitWorkspaceTest.document(a.project));
            assertEquals("Header navigation preserves Undo",undo,a.undo.size());assertEquals("Header navigation preserves Redo",redo,a.redo.size());
            assertEquals(selected,a.selected);assertEquals(overlay,a.selectedOverlay);assertEquals(playhead,a.project.playheadMs);}
    }

    private void configure(int width,int height,float font)throws Exception{
        h.shell("wm size "+width+"x"+height);h.shell("wm density 160");h.shell("settings put system font_scale "+font);
        awaitConfiguration(width,height,font);
    }
    private void awaitConfiguration(int width,int height,float font)throws Exception{
        long deadline=SystemClock.elapsedRealtime()+15000;
        do{Configuration config=context.getResources().getConfiguration();
            if(config.screenWidthDp==width&&config.screenHeightDp==height&&config.densityDpi==160&&Math.abs(config.fontScale-font)<.001f)return;
            Thread.sleep(50);
        }while(SystemClock.elapsedRealtime()<deadline);
        fail("The native display did not reach "+width+"x"+height+" at font "+font);
    }
    private static DesktopHeader header(EditorActivity a){
        View view=a.header.findViewWithTag("desktop-header-controls");assertTrue("The production desktop header is present",view instanceof DesktopHeader);return (DesktopHeader)view;
    }
    private void awaitFrame(ActivityScenario<EditorActivity> scene)throws Exception{
        boolean[] ready={false};long deadline=SystemClock.elapsedRealtime()+5000;
        do{h.inst.waitForIdleSync();scene.onActivity(a->{DesktopHeader view=header(a);ready[0]=view.isLaidOut()&&!view.isLayoutRequested()
                &&!view.getRootView().isLayoutRequested()&&view.hasWindowFocus();});
            if(ready[0])break;Thread.sleep(50);
        }while(SystemClock.elapsedRealtime()<deadline);
        assertTrue("Header completes its native layout",ready[0]);
        CountDownLatch presented=new CountDownLatch(1);
        scene.onActivity(a->{View view=a.getWindow().getDecorView();assertTrue(view.isHardwareAccelerated());
            view.postOnAnimation(()->{ViewTreeObserver tree=view.getViewTreeObserver();
                tree.registerFrameCommitCallback(()->view.postOnAnimation(presented::countDown));view.invalidate();});});
        assertTrue("A native header frame is presented before capture",presented.await(5,TimeUnit.SECONDS));h.inst.waitForIdleSync();
    }

    private void capture(ActivityScenario<EditorActivity> scene,String name,int width,int height,float font,Snapshot before)throws Exception{
        awaitFrame(scene);JSONObject record=new JSONObject().put("name",name).put("package",context.getPackageName())
            .put("version_code",ReleaseNotes.versionCode(context)).put("geometry_passed",false).put("same_bitmap_verified",false);
        ArrayList<Ink> inks=new ArrayList<>();
        scene.onActivity(a->{try{
            Configuration config=a.getResources().getConfiguration();assertEquals(width,config.screenWidthDp);assertEquals(height,config.screenHeightDp);
            assertEquals(160,config.densityDpi);assertEquals(font,config.fontScale,.001f);before.unchanged(a);
            DesktopHeader header=header(a);Rect outer=fullyVisible(header,"Header");
            assertTrue("Header stays inside the window",rect(a.getWindow().getDecorView()).contains(outer));
            assertTrue("A compact normal desktop uses one row",!"desktop".equals(name)||header.rowCount()==1);
            assertTrue("Narrow large text wraps the header before overlap",!"narrow-large-font".equals(name)||header.rowCount()>=2);
            ArrayList<Rect> occupied=new ArrayList<>();JSONArray controls=new JSONArray();
            View[] direct={header.back,header.logo,header.brand,header.clock,header.save,header.status,header.settings,header.export};
            String[] names={"back","logo","project","clock","save","status","settings","export"};
            for(int i=0;i<direct.length;i++){
                View view=direct[i];Rect bounds=fullyVisible(view,names[i]);assertTrue(names[i]+" remains inside the header",outer.contains(bounds));
                for(Rect prior:occupied)assertFalse("Header siblings never overlap",Rect.intersects(prior,bounds));occupied.add(bounds);
                if(view.isClickable()){assertTrue(names[i]+" keeps at least a 48dp touch target",bounds.width()>=a.dp(48)&&bounds.height()>=a.dp(48));
                    assertTrue(names[i]+" retains native keyboard focus",view.isFocusable());}
                controls.put(control(view,names[i],false,inks));
            }
            for(View branding:new View[]{header.logo,header.brand,header.wordmark,header.title}){
                assertFalse("Branding is informational",branding.isClickable());
                assertFalse("Branding never opens a menu",branding.hasOnClickListeners());
            }
            assertNull(WorkspaceV2Test.described(header,"Project menu: "+a.project.name));
            controls.put(control(header.wordmark,"wordmark",false,inks));
            controls.put(control(header.title,"project-title",true,inks));
            assertFalse("The work clock is read-only",header.clock.isClickable());assertFalse(header.clock.isFocusable());
            assertSame("Clock is followed by Save in native traversal",header.save,header.getChildAt(header.indexOfChild(header.clock)+1));
            assertTrue("The work clock remains before Save on its row",rect(header.clock).right<=rect(header.save).left);
            if("keyboard-focus".equals(name))assertTrue(header.settings.isFocused());
            record.put("width_dp",width).put("height_dp",height).put("density_dpi",config.densityDpi).put("font_scale",font)
                .put("row_count",header.rowCount()).put("header_bounds",array(outer)).put("controls",controls)
                .put("document_unchanged",true).put("history_unchanged",true).put("geometry_passed",true);
        }catch(Exception error){throw new AssertionError(error);}});
        // A committed app frame can still precede SurfaceFlinger's resized-window
        // presentation. Wait for the exact measured landmarks in the real screen
        // capture, retaining the same bounds, color and glyph thresholds.
        Bitmap image=null;boolean presented=false;int attempts=0;long presentationStart=SystemClock.elapsedRealtime();
        String lastFailure="No screenshot";
        do{
            Bitmap next=h.inst.getUiAutomation().takeScreenshot();attempts++;
            if(next!=null){
                if(image!=null)image.recycle();image=next;
                boolean geometryCurrent=geometryCurrent(scene,record),pixels=image.getWidth()==width&&image.getHeight()==height;
                lastFailure=geometryCurrent?pixels?"":"Screenshot dimensions do not match the configured window":"Native header geometry changed";
                for(Ink ink:inks){int count=0;boolean contained=new Rect(0,0,image.getWidth(),image.getHeight()).contains(ink.bounds);
                    if(contained)for(int y=ink.bounds.top;y<ink.bounds.bottom;y++)for(int x=ink.bounds.left;x<ink.bounds.right;x++)if(near(image.getPixel(x,y),ink.color,12))count++;
                    ink.record.put("matching_ink_pixels",count).put("minimum_ink_pixels",8);
                    if(!contained||count<8){pixels=false;lastFailure=ink.name+" rendered ink="+count+", required=8";}
                }
                presented=geometryCurrent&&pixels;
            }
            if(presented)break;Thread.sleep(50);
        }while(SystemClock.elapsedRealtime()-presentationStart<15000);
        record.put("presentation_attempts",attempts).put("presentation_elapsed_ms",SystemClock.elapsedRealtime()-presentationStart)
            .put("presentation_last_failure",lastFailure);
        assertNotNull("Native header screenshot is available",image);
        File file=new File(qaDirectory(),"v1513-header-"+name+".png");
        try{
            try(FileOutputStream output=new FileOutputStream(file)){assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,output));}
            record.put("filename",file.getName()).put("sha256",sha256(file)).put("image_width",image.getWidth()).put("image_height",image.getHeight());
            observations.put(record);writeReceipt();
            assertTrue("The saved native frame must match the measured header: "+lastFailure,presented);
            assertEquals("Saved frame has the configured native width",width,image.getWidth());assertEquals(height,image.getHeight());
            scene.onActivity(a->{before.unchanged(a);assertEquals("Capture retains the measured header bounds",record.optJSONArray("header_bounds").toString(),array(rect(header(a))).toString());
                if("keyboard-focus".equals(name))assertTrue("The captured Settings action keeps native keyboard focus",header(a).settings.isFocused());});
            record.put("same_bitmap_verified",true);
        }finally{try{writeReceipt();}finally{image.recycle();}}
    }

    private static boolean geometryCurrent(ActivityScenario<EditorActivity> scene,JSONObject record){
        boolean[] same={false};
        scene.onActivity(a->{DesktopHeader h=header(a);same[0]=array(rect(h)).toString().equals(record.optJSONArray("header_bounds").toString());
            View[] views={h.back,h.logo,h.brand,h.clock,h.save,h.status,h.settings,h.export,h.wordmark,h.title};
            JSONArray controls=record.optJSONArray("controls");
            for(int i=0;i<views.length;i++)same[0]&=views[i].isShown()&&array(rect(views[i])).toString().equals(controls.optJSONObject(i).optJSONArray("bounds").toString());
        });return same[0];
    }

    private static JSONObject control(View view,String name,boolean ellipsisAllowed,ArrayList<Ink> inks)throws Exception{
        Rect bounds=fullyVisible(view,name);JSONObject item=new JSONObject().put("name",name).put("bounds",array(bounds)).put("visible_bounds",array(bounds))
            .put("clickable",view.isClickable()).put("enabled",view.isEnabled()).put("focusable",view.isFocusable()).put("focused",view.isFocused());
        if(view instanceof TextView){TextView text=(TextView)view;Layout layout=text.getLayout();assertNotNull(name+" has native text layout",layout);
            int lines=layout.getLineCount();assertTrue(lines>0);assertEquals(name+" lays out its full label",text.length(),layout.getLineEnd(lines-1));
            assertTrue(name+" keeps complete vertical font metrics",layout.getLineBottom(lines-1)<=text.getHeight()-text.getCompoundPaddingTop()-text.getCompoundPaddingBottom());
            int ellipsized=0;for(int line=0;line<lines;line++){ellipsized+=layout.getEllipsisCount(line);
                if(!ellipsisAllowed){assertEquals(name+" must not be ellipsized",0,layout.getEllipsisCount(line));
                    assertTrue(name+" text fits horizontally",layout.getLineMax(line)<=text.getWidth()-text.getCompoundPaddingLeft()-text.getCompoundPaddingRight()+1);}}
            item.put("text",text.getText().toString()).put("text_complete",true).put("intentional_title_ellipsis",ellipsisAllowed&&ellipsized>0)
                .put("text_color",text.getCurrentTextColor()).put("font_px",text.getTextSize());
            if(text.length()>0)inks.add(new Ink(name,bounds,text.getCurrentTextColor(),item));
        }
        return item;
    }
    private static final class Ink{
        final String name;final Rect bounds;final int color;final JSONObject record;
        Ink(String name,Rect bounds,int color,JSONObject record){this.name=name;this.bounds=bounds;this.color=color;this.record=record;}
    }
    private static Rect rect(View view){int[] location=new int[2];view.getLocationOnScreen(location);return new Rect(location[0],location[1],location[0]+view.getWidth(),location[1]+view.getHeight());}
    private static Rect fullyVisible(View view,String name){Rect visible=new Rect(),bounds=rect(view);assertTrue(name+" is shown",view.isShown());assertTrue(name+" has visible pixels",view.getGlobalVisibleRect(visible));assertEquals(name+" is not clipped",bounds,visible);return bounds;}
    private static JSONArray array(Rect rect){return new JSONArray().put(rect.left).put(rect.top).put(rect.right).put(rect.bottom);}
    private static boolean near(int actual,int expected,int tolerance){return Math.abs(Color.red(actual)-Color.red(expected))<=tolerance&&Math.abs(Color.green(actual)-Color.green(expected))<=tolerance&&Math.abs(Color.blue(actual)-Color.blue(expected))<=tolerance;}
    private File qaDirectory(){File directory=new File(context.getFilesDir(),"qa");assertTrue(directory.isDirectory()||directory.mkdirs());return directory;}
    private static String sha256(File file)throws Exception{
        MessageDigest digest=MessageDigest.getInstance("SHA-256");byte[] buffer=new byte[8192];try(FileInputStream input=new FileInputStream(file)){for(int n;(n=input.read(buffer))!=-1;)digest.update(buffer,0,n);}
        StringBuilder value=new StringBuilder();for(byte b:digest.digest())value.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return value.toString();
    }
    private void writeReceipt()throws Exception{
        if(context==null)return;JSONObject receipt=new JSONObject().put("schema_version",1).put("package",context.getPackageName())
            .put("environment","Android emulator").put("physical_device_tested",false)
            .put("version_name",context.getPackageManager().getPackageInfo(context.getPackageName(),0).versionName)
            .put("version_code",ReleaseNotes.versionCode(context)).put("observations",observations).put("keyboard_settings_activated",keyboardActivated)
            .put("keyboard_save_focus_retained",saveFocusRetained)
            .put("all_assertions_passed",allPassed);
        try(FileOutputStream output=new FileOutputStream(new File(qaDirectory(),"v1513-header-geometry.json"))){output.write(receipt.toString(2).getBytes(StandardCharsets.UTF_8));}
    }
}
