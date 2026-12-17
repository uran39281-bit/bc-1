package com.blackice.bc1;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Real gallery selection and pool commits; controlled result injection covers cancellation/deduplication. */
@RunWith(AndroidJUnit4.class)
public class ImportMediaSelectionTest {
    private final WorkspaceV2Test h=new WorkspaceV2Test();
    private final Context context=h.inst.getTargetContext();
    private final JSONArray observations=new JSONArray();

    @Test public void choicesSelectionAndDoneStayUsableAcrossPhoneAndDesktopWindows()throws Exception{
        String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
        String font=h.shell("settings get system font_scale").trim();
        List<Uri> sources=new ArrayList<>();
        try(ProjectFixtureScope fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS,DynamicWorkspace.PREFS)){
            assertTrue("Geometry profiles start from default panel widths and visibility",context.getSharedPreferences(DynamicWorkspace.PREFS,0).edit().clear().commit());
            grantGallery();
            sources.add(image("V1511 Import Amber.png",0xFFD59A54));
            sources.add(image("V1511 Import Blue.png",0xFF347FA0));
            String[][] profiles={
                {"phone-portrait","720x1280","320","1.0"},
                {"phone-landscape","1472x824","320","1.0"},
                {"phone-large-font","824x1784","320","1.5"},
                {"desktop","1920x1080","160","1.0"}
            };
            for(String[] profile:profiles){
                configureDisplay(profile[1],profile[2],profile[3]);
                EditProject project=fixtures.track(new EditProject());project.name="Import selection QC";
                new ProjectStore(context).save(project);
                context.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",project.id)
                    .putString("mode","AUTO").putBoolean("ui-locked",false).putBoolean("reduced-motion",true).commit();
                try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                    h.waitLoaded(scene);scene.onActivity(a->{ReleaseNotes.dismiss(a);a.openMediaBrowser();});waitWindow(scene);
                    scene.onActivity(a->{
                        assertTrue("Done starts disabled",!a.mediaImportWindow.done.isEnabled());
                        assertNull("No redundant gallery chooser",WorkspaceV2Test.described(a.mediaImportWindow.content,"Browse in BLACK ICE"));
                        assertNotNull(WorkspaceV2Test.described(a.mediaImportWindow.content,"Open Device Files"));
                        assertTrue("Built-in gallery opens directly",a.mediaImportWindow.search.isShown());
                    });
                    MediaBrowserGalleryTest.waitBrowser(scene);
                    scene.onActivity(a->{
                        ((EditText)WorkspaceV2Test.described(a.mediaImportWindow.content,"Search device media")).setText("V1511 Import");
                        WorkspaceV2Test.described(a.mediaImportWindow.content,"Browse filter: Image").performClick();
                        View first=card(a,"V1511 Import Amber.png"),second=card(a,"V1511 Import Blue.png");
                        first.performClick();assertEquals(1,a.mediaImportWindow.selection.size());assertTrue(((Checkable)first).isChecked());
                        second.performClick();assertEquals(2,a.mediaImportWindow.selection.size());
                        first.performClick();assertEquals(1,a.mediaImportWindow.selection.size());assertFalse(((Checkable)first).isChecked());
                        first.performClick();assertEquals(2,a.mediaImportWindow.selection.size());
                        assertUncommitted(a);assertTrue(a.mediaImportWindow.done.isEnabled());
                    });
                    settleGallery(scene);capture(scene,profile[0]);
                    if("desktop".equals(profile[0])){
                        exerciseResize(scene);
                        // Resize the live window without replacing the draft or importing anything.
                        h.shell("wm size 1100x720");waitConfiguration(scene,1100,160,1f);waitWindow(scene);
                        scene.onActivity(a->{assertEquals(2,a.mediaImportWindow.selection.size());assertEquals("V1511 Import",a.mediaImportWindow.query);assertUncommitted(a);});
                        settleGallery(scene);capture(scene,"desktop-resized");

                        // This controlled callback explicitly tests the cancellation hook before
                        // EditorActivity's generic early return. Actual DocumentsUI has its own test.
                        scene.onActivity(a->{a.mediaImportWindow.pickerPending=true;a.onActivityResult(MediaImportWindow.REQUEST,Activity.RESULT_CANCELED,null);assertEquals(2,a.mediaImportWindow.selection.size());assertUncommitted(a);});
                        scene.recreate();h.waitLoaded(scene);waitWindow(scene);MediaBrowserGalleryTest.waitBrowser(scene);
                        scene.onActivity(a->{
                            assertEquals("Pending choices survive Activity recreation",2,a.mediaImportWindow.selection.size());
                            assertEquals("V1511 Import",a.mediaImportWindow.query);assertEquals(3,a.mediaImportWindow.filter);
                            ClipData returned=ClipData.newRawUri("Selected media",sources.get(0));
                            returned.addItem(new ClipData.Item(sources.get(1)));returned.addItem(new ClipData.Item(sources.get(0)));
                            Intent data=new Intent().setData(sources.get(1));data.setClipData(returned);
                            a.onActivityResult(MediaImportWindow.REQUEST,Activity.RESULT_OK,data);
                            assertEquals("Repeated picker URIs do not duplicate the selection",2,a.mediaImportWindow.selection.size());
                            assertUncommitted(a);a.mediaImportWindow.scroll.scrollTo(0,0);
                        });
                        h.inst.waitForIdleSync();capture(scene,"device-files-selected");
                        scene.onActivity(a->{
                            WorkspaceV2Test.described(a.mediaImportWindow.content,"Import selected media").performClick();
                            a.mediaImportWindow.confirm(); // A second tap while copying must not submit another batch.
                        });
                        waitImport(scene);
                        scene.onActivity(a->{
                            assertEquals(a.message,2,a.project.library.size());assertTimelineEmpty(a);
                            assertEquals("One confirmed batch is one undo transaction",1,a.undo.size());
                            assertEquals(0,a.mediaImportWindow.selection.size());
                            assertFalse("Successful Done closes the window",a.mediaImportWindow.showing());
                            assertNotEquals(a.project.library.get(0).uri,a.project.library.get(1).uri);
                            for(EditProject.Clip asset:a.project.library){
                                assertFalse("Project media uses a private copy",sources.stream().anyMatch(uri->uri.toString().equals(asset.uri)));
                                assertTrue("Imported copy exists",new File(Uri.parse(asset.uri).getPath()).isFile());
                            }
                            a.saveNow();
                        });
                        waitSaved(project.id,2);
                        scene.recreate();h.waitLoaded(scene);
                        scene.onActivity(a->{assertEquals("Confirmed pool survives reopening",2,a.project.library.size());assertTimelineEmpty(a);});
                    }
                }
            }
        }finally{
            writeGeometry();
            for(Uri source:sources)context.getContentResolver().delete(source,null,null);
            h.shell("wm size "+size);h.shell("wm density "+density);
            h.shell("settings "+("null".equals(font)?"delete system font_scale":"put system font_scale "+font));
        }
    }

    @Test public void unreadableSelectionStaysSelectedWithoutCreatingAnUndoEntry()throws Exception{
        Uri source=null;
        try(ProjectFixtureScope fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS)){
            grantGallery();source=image("V1511 Missing Import.png",0xFF5080A0);Uri selected=source;
            EditProject project=fixtures.track(new EditProject());project.name="Import failure QC";new ProjectStore(context).save(project);
            context.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",project.id).putBoolean("ui-locked",false).commit();
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                h.waitLoaded(scene);scene.onActivity(a->{ReleaseNotes.dismiss(a);a.openMediaBrowser();});waitWindow(scene);
                scene.onActivity(a->{a.onActivityResult(MediaImportWindow.REQUEST,Activity.RESULT_OK,new Intent().setData(selected));assertEquals(1,a.mediaImportWindow.selection.size());assertUncommitted(a);});
                int removed=context.getContentResolver().delete(selected,null,null);source=null;
                assertEquals("The selected source is actually removed before confirming import",1,removed);
                scene.onActivity(a->a.mediaImportWindow.confirm());waitImport(scene);
                scene.onActivity(a->{
                    assertTrue("An unreadable source stays available for removal or retry",a.mediaImportWindow.selection.contains(selected.toString()));
                    assertUncommitted(a);assertTrue(a.mediaImportWindow.showing());assertTrue(a.mediaImportWindow.done.isEnabled());
                    a.mediaImportWindow.clear.performClick();assertEquals(0,a.mediaImportWindow.selection.size());assertUncommitted(a);
                });
            }
        }finally{if(source!=null)context.getContentResolver().delete(source,null,null);}
    }

    private void exerciseResize(ActivityScenario<EditorActivity> scene){
        int[] size=new int[2];
        scene.onActivity(a->{
            MediaImportWindow win=a.mediaImportWindow;
            size[0]=win.content.getWidth();size[1]=win.content.getHeight();
            View grip=WorkspaceV2Test.described(win.content,"Resize Import Media");
            assertNotNull(grip);long down=SystemClock.uptimeMillis();
            for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP}){
                int drag=action==MotionEvent.ACTION_DOWN?0:a.dp(96);
                MotionEvent e=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,a.dp(20)+drag,a.dp(20)+drag,0);
                try{assertTrue(grip.dispatchTouchEvent(e));}finally{e.recycle();}
            }
        });
        h.inst.waitForIdleSync();
        scene.onActivity(a->{
            MediaImportWindow win=a.mediaImportWindow;
            assertTrue(win.content.getWidth()>size[0]);assertTrue(win.content.getHeight()<size[1]);
            assertEquals(2,win.selection.size());assertEquals("V1511 Import",win.query);assertUncommitted(a);
            assertComplete(win.done,"Done remains accessible after user resize");
            View grip=WorkspaceV2Test.described(win.content,"Resize Import Media");
            int width=win.window.getWidth();
            assertTrue(grip.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_LEFT)));
            assertTrue(win.window.getWidth()<width);
            grip.performClick();
        });
        h.inst.waitForIdleSync();
        scene.onActivity(a->{
            assertEquals(size[0],a.mediaImportWindow.content.getWidth());
            assertEquals(size[1],a.mediaImportWindow.content.getHeight());
        });
    }
    private void grantGallery()throws Exception{
        for(String permission:new String[]{"READ_MEDIA_IMAGES","READ_MEDIA_VIDEO","READ_MEDIA_AUDIO"})
            h.shell("pm grant "+context.getPackageName()+" android.permission."+permission);
    }
    private Uri image(String name,int color)throws Exception{
        ContentValues values=new ContentValues();values.put(MediaStore.Images.Media.DISPLAY_NAME,name);
        values.put(MediaStore.Images.Media.MIME_TYPE,"image/png");values.put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/BlackIceV1511");
        values.put(MediaStore.Images.Media.IS_PENDING,1);
        Uri uri=context.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values);assertNotNull(uri);
        Bitmap bitmap=Bitmap.createBitmap(480,270,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(bitmap);canvas.drawColor(color);
        Paint paint=new Paint();paint.setColor(0xFFF0EEE6);canvas.drawCircle(240,135,70,paint);
        try(OutputStream output=context.getContentResolver().openOutputStream(uri)){assertNotNull(output);assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,output));}
        finally{bitmap.recycle();}
        values.clear();values.put(MediaStore.Images.Media.IS_PENDING,0);context.getContentResolver().update(uri,values,null,null);return uri;
    }
    private static View card(EditorActivity a,String name){
        View card=WorkspaceV2Test.described(a.mediaImportWindow.content,"Select "+name+" for import");
        assertNotNull("Gallery card: "+name,card);return card;
    }
    private static void assertTimelineEmpty(EditorActivity a){
        assertTrue("Import never places clips on the timeline",a.project.clips.isEmpty());
        assertTrue("Import never creates overlays",a.project.overlays.isEmpty());assertNull("Import never creates a music track",a.project.music);
    }
    private static void assertUncommitted(EditorActivity a){
        assertTrue("Selecting files does not populate Project Media",a.project.library.isEmpty());assertTimelineEmpty(a);
        assertEquals("Selection is not an edit",0,a.undo.size());assertEquals(0,a.redo.size());
    }
    private void waitWindow(ActivityScenario<EditorActivity> scene)throws Exception{
        AtomicBoolean ready=new AtomicBoolean();long end=SystemClock.elapsedRealtime()+15000;
        while(!ready.get()&&SystemClock.elapsedRealtime()<end){scene.onActivity(a->ready.set(a.mediaImportWindow.showing()&&a.mediaImportWindow.content.getHeight()>0));Thread.sleep(50);}
        assertTrue("Import window must be shown and measured",ready.get());h.inst.waitForIdleSync();
    }
    private void waitImport(ActivityScenario<EditorActivity> scene)throws Exception{
        AtomicBoolean ready=new AtomicBoolean();long end=SystemClock.elapsedRealtime()+20000;
        while(!ready.get()&&SystemClock.elapsedRealtime()<end){scene.onActivity(a->ready.set(!a.importing&&!a.mediaImportWindow.submitting));Thread.sleep(50);}
        assertTrue("Confirmed import did not complete",ready.get());h.inst.waitForIdleSync();
    }
    private void waitSaved(String id,int count)throws Exception{
        long end=SystemClock.elapsedRealtime()+15000;
        while(SystemClock.elapsedRealtime()<end){if(new ProjectStore(context).load(id).library.size()==count)return;Thread.sleep(50);}
        fail("Confirmed Project Media was not saved");
    }
    private void settleGallery(ActivityScenario<EditorActivity> scene)throws Exception{
        h.inst.waitForIdleSync();
        scene.onActivity(a->{View card=card(a,"V1511 Import Amber.png");card.requestRectangleOnScreen(new Rect(0,0,card.getWidth(),card.getHeight()),true);});
        h.inst.waitForIdleSync();
    }
    private void capture(ActivityScenario<EditorActivity> scene,String name)throws Exception{
        h.inst.waitForIdleSync();scene.onActivity(a->assertReachable(a,name));
        awaitNoAppToasts();
        h.inst.getUiAutomation().waitForIdle(250,5000);
        awaitPopupFrame(scene);
        // Reachability checks temporarily scroll. All of them finish before the presentation
        // barrier; final geometry and the native screenshot now observe the same untouched UI.
        scene.onActivity(a->observe(a,name));h.capture("v1511-import-"+name);
    }
    private void assertReachable(EditorActivity a,String name){
        MediaImportWindow window=a.mediaImportWindow;int oldScroll=window.scroll.getScrollY();
        try{
            View files=WorkspaceV2Test.described(window.content,"Open Device Files");
            assertNotNull(files);
            assertTrue(name+": Files has a complete touch target",files.getHeight()>=a.dp(48));
            assertTrue(name+": Files fits its search row",files.getTop()>=0&&files.getBottom()<=((View)files.getParent()).getHeight());
            for(String label:new String[]{"Resize Import Media","Open Device Files","Search device media","Clear search"}){
                View action=WorkspaceV2Test.described(window.content,label);assertNotNull(action);
                action.requestRectangleOnScreen(new Rect(0,0,action.getWidth(),action.getHeight()),true);
                assertComplete(action,name+": "+label);assertTrue(action.isEnabled());
            }
            View group=window.grid.findViewWithTag("import-media-grid");
            if(group instanceof MediaImportGrid){
                MediaImportGrid tiles=(MediaImportGrid)group;
                for(int i=0;i<tiles.getChildCount();i++){
                    View item=tiles.getChildAt(i);
                    item.requestRectangleOnScreen(new Rect(0,0,item.getWidth(),item.getHeight()),true);
                    assertComplete(item,name+": selected card "+i+" is reachable");
                }
            }
        }finally{window.scroll.scrollTo(0,oldScroll);}
        if(a.wideLayout){
            assertTrue("Sidebar keeps its existing vertical scroller",a.mediaBrowser.getParent() instanceof ScrollView);
            ScrollView sidebar=(ScrollView)a.mediaBrowser.getParent();int sidebarScroll=sidebar.getScrollY();
            try{
                View search=WorkspaceV2Test.described(a.mediaBrowser,"Search project media");assertNotNull(search);
                search.requestRectangleOnScreen(new Rect(0,0,search.getWidth(),search.getHeight()),true);
                assertComplete(search,name+": sidebar search remains reachable after filter reflow");
                View media=a.mediaGrid;assertNotNull(media);
                int visibleHeight=Math.min(media.getHeight(),a.dp(48));assertTrue("Sidebar media has content",visibleHeight>0);
                media.requestRectangleOnScreen(new Rect(0,0,media.getWidth(),visibleHeight),true);
                Rect visible=new Rect();assertTrue(name+": sidebar media stays reachable",media.getGlobalVisibleRect(visible));
                assertEquals(name+": sidebar media has no horizontal overflow",media.getWidth(),visible.width());
                assertTrue(name+": sidebar media exposes a usable visible area",visible.height()>=visibleHeight);
            }finally{sidebar.scrollTo(0,sidebarScroll);}
        }
    }
    private void awaitPopupFrame(ActivityScenario<EditorActivity> scene)throws Exception{
        CountDownLatch rendered=new CountDownLatch(1);View[] root=new View[1];
        ViewTreeObserver.OnWindowFocusChangeListener[] focus=new ViewTreeObserver.OnWindowFocusChangeListener[1];
        Runnable[] committed=new Runnable[1];
        scene.onActivity(a->{
            root[0]=a.mediaImportWindow.content;assertTrue(a.mediaImportWindow.showing());
            committed[0]=()->root[0].postOnAnimation(()->root[0].postOnAnimation(rendered::countDown));
            Runnable awaitDraw=()->{
                root[0].getViewTreeObserver().removeOnWindowFocusChangeListener(focus[0]);
                if(android.os.Build.VERSION.SDK_INT>=29&&root[0].isHardwareAccelerated()){
                    root[0].getViewTreeObserver().registerFrameCommitCallback(committed[0]);root[0].invalidate();
                }else{root[0].invalidate();committed[0].run();}
            };
            focus[0]=hasFocus->{if(hasFocus)awaitDraw.run();};
            root[0].getViewTreeObserver().addOnWindowFocusChangeListener(focus[0]);
            if(root[0].hasWindowFocus())awaitDraw.run();
        });
        try{assertTrue("Import window must own focus and present its final selection before capture",rendered.await(5,TimeUnit.SECONDS));}
        finally{h.inst.runOnMainSync(()->{
            if(root[0].getViewTreeObserver().isAlive()){
                root[0].getViewTreeObserver().removeOnWindowFocusChangeListener(focus[0]);
                if(android.os.Build.VERSION.SDK_INT>=29)root[0].getViewTreeObserver().unregisterFrameCommitCallback(committed[0]);
            }
        });}
        h.inst.waitForIdleSync();scene.onActivity(a->{
            assertSame("Capture keeps the measured popup",root[0],a.mediaImportWindow.content);
            assertTrue("The import popup owns the captured window",root[0].hasWindowFocus());
            assertFalse("Final capture has no pending popup layout",root[0].isLayoutRequested());
        });
    }
    private void awaitNoAppToasts()throws Exception{
        String packageName=context.getPackageName();assertTrue(packageName.matches("[A-Za-z0-9_.]+"));
        long deadline=SystemClock.elapsedRealtime()+20000,quietSince=-1;
        while(SystemClock.elapsedRealtime()<deadline){
            // Read the package-filtered native queue. Never hide, dismiss, or alter Toasts.
            String dump=h.shell("dumpsys notification --package "+packageName);
            assertTrue("Native notification state is available for capture synchronization",dump.contains("Current Notification Manager state"));
            boolean queued=false,inQueue=false;
            for(String line:dump.split("\\n")){
                if(line.trim().equals("Toast Queue:")){inQueue=true;continue;}
                if(inQueue&&line.trim().isEmpty())break;
                if(inQueue){
                    assertTrue("Native Toast queue exposes a recognized record",line.contains("ToastRecord{"));
                    if(line.contains(packageName)){queued=true;break;}
                }
            }
            long now=SystemClock.elapsedRealtime();
            if(queued)quietSince=-1;
            else if(quietSince<0)quietSince=now;
            else if(now-quietSince>=750)return;
            Thread.sleep(150);
        }
        fail("App Toast queue did not clear before the native import screenshot");
    }
    private void observe(EditorActivity a,String name){
        try{
            JSONArray sidebarFilters=a.wideLayout?assertReadableSidebarFilters(a,name):new JSONArray();
            MediaImportWindow window=a.mediaImportWindow;Rect popup=screen(window.content),frame=new Rect();
            a.getWindow().getDecorView().getWindowVisibleDisplayFrame(frame);
            assertTrue(name+": popup stays in visible display",frame.contains(popup));
            assertComplete(window.header,name+": header");assertComplete(window.footer,name+": footer");
            assertComplete(window.done,name+": Done");assertComplete(WorkspaceV2Test.described(window.content,"Close Import Media"),name+": Close");
            assertTrue("Done keeps a touch target",window.done.getWidth()>=a.dp(48)&&window.done.getHeight()>=a.dp(48));
            assertEquals("2 selected",window.selectedCount.getText().toString());assertUncommitted(a);
            assertEquals("V1511 Import",window.search.getText().toString());assertEquals(3,window.filter);
            UiGuardian.Report report=UiGuardian.scan(window.content);assertEquals(name+": "+report.summary(),0,report.issues);
            JSONObject observation=new JSONObject().put("name",name).put("package",a.getPackageName()).put("version_code",ReleaseNotes.versionCode(a))
                .put("width_dp",a.getResources().getConfiguration().screenWidthDp).put("height_dp",a.getResources().getConfiguration().screenHeightDp)
                .put("font_scale",a.getResources().getConfiguration().fontScale).put("guardian_issues",report.issues).put("guardian",report.summary())
                .put("popup",json(popup)).put("display_frame",json(frame)).put("header",json(screen(window.header))).put("footer",json(screen(window.footer)))
                .put("done",json(screen(window.done))).put("selection_count",window.selection.size()).put("pool_items",a.project.library.size())
                .put("timeline_clips",a.project.clips.size()).put("overlays",a.project.overlays.size()).put("music_present",a.project.music!=null)
                .put("scroll_y_px",window.scroll.getScrollY()).put("source_choices_accessible",true)
                .put("presentation_synchronized",true).put("toast_queue_drained",true)
                .put("sidebar_filters",sidebarFilters)
                .put("device_result_injected","device-files-selected".equals(name));
            View group=window.grid.findViewWithTag("import-media-grid");
            if(group instanceof MediaImportGrid){
                MediaImportGrid tiles=(MediaImportGrid)group;observation.put("columns",tiles.columns());JSONArray rectangles=new JSONArray();
                for(int i=0;i<tiles.getChildCount();i++){
                    View item=tiles.getChildAt(i);assertTrue(((Checkable)item).isChecked());
                    assertEquals(tiles.getChildAt(0).getWidth(),item.getWidth());assertEquals(tiles.getChildAt(0).getHeight(),item.getHeight());
                    rectangles.put(json(screen(item)));
                }
                observation.put("cards",rectangles);
            }
            observations.put(observation);
        }catch(JSONException error){throw new AssertionError(error);}
    }
    private static JSONArray assertReadableSidebarFilters(EditorActivity a,String name)throws JSONException{
        assertNotNull(name+": Project Media is present",a.mediaBrowser);
        View found=a.mediaBrowser.findViewWithTag("project-media-filters");assertTrue(name+": adaptive sidebar filters are present",found instanceof MediaFilterGrid);
        MediaFilterGrid grid=(MediaFilterGrid)found;assertEquals("All five media kinds and the Text tool are available",6,grid.getChildCount());
        if("desktop".equals(name))assertEquals("Normal desktop keeps the three-column layout",3,grid.columns());
        if("desktop-resized".equals(name))assertTrue("Adaptive column count",grid.columns()>=1&&grid.columns()<=3);
        String[] labels={"All","Video","Audio","Image","Shapes","Text"};JSONArray rows=new JSONArray();
        for(int i=0;i<labels.length;i++){
            assertTrue(grid.getChildAt(i) instanceof TextView);TextView text=(TextView)grid.getChildAt(i);
            assertEquals("Filter label is preserved",labels[i],text.getText().toString());
            assertTrue(name+": "+labels[i]+" remains actionable",text.isEnabled()&&text.hasOnClickListeners());
            assertNotNull(name+": "+labels[i]+" retains its icon",text.getCompoundDrawables()[0]);
            assertComplete(text,name+": sidebar "+labels[i]);
            assertTrue(name+": filter stays within the grid",text.getLeft()>=grid.getPaddingLeft()&&text.getRight()<=grid.getWidth()-grid.getPaddingRight());
            assertEquals("Filter cells have equal widths",grid.getChildAt(0).getWidth(),text.getWidth());
            assertEquals("Filter cells have equal heights",grid.getChildAt(0).getHeight(),text.getHeight());
            android.text.Layout layout=text.getLayout();assertNotNull(layout);
            assertEquals(name+": "+labels[i]+" does not split mid-word",1,layout.getLineCount());
            assertEquals(name+": "+labels[i]+" is not ellipsized",0,layout.getEllipsisCount(0));
            assertEquals(name+": "+labels[i]+" includes every character",text.length(),layout.getLineEnd(0));
            assertTrue(name+": "+labels[i]+" fits beside its icon",layout.getLineWidth(0)<=text.getWidth()-text.getCompoundPaddingLeft()-text.getCompoundPaddingRight()+1);
            if(i<5)assertEquals("Media-kind selection is preserved",i==a.mediaKind.ordinal(),text.isSelected());
            else assertFalse("Text is a tool, not the active media filter",text.isSelected());
            rows.put(new JSONObject().put("label",labels[i]).put("bounds",json(screen(text))).put("columns",grid.columns()).put("text_complete",true).put("single_line",true));
        }
        return rows;
    }
    private static Rect screen(View view){int[] xy=new int[2];view.getLocationOnScreen(xy);return new Rect(xy[0],xy[1],xy[0]+view.getWidth(),xy[1]+view.getHeight());}
    private static JSONArray json(Rect rect){return new JSONArray(Arrays.asList(rect.left,rect.top,rect.right,rect.bottom));}
    private static void assertComplete(View view,String label){
        assertNotNull(label,view);Rect visible=new Rect();assertTrue(label+" visible",view.getGlobalVisibleRect(visible));
        assertEquals(label+" full width",view.getWidth(),visible.width());assertEquals(label+" full height",view.getHeight(),visible.height());
    }
    private void configureDisplay(String size,String density,String font)throws Exception{
        h.shell("wm size "+size);h.shell("wm density "+density);h.shell("settings put system font_scale "+font);
        int dpi=Integer.parseInt(density),width=Math.round(Integer.parseInt(size.substring(0,size.indexOf('x')))*160f/dpi);
        float scale=Float.parseFloat(font);long end=SystemClock.elapsedRealtime()+15000;
        while(SystemClock.elapsedRealtime()<end){
            android.content.res.Configuration c=context.getResources().getConfiguration();
            if(c.densityDpi==dpi&&c.screenWidthDp==width&&Math.abs(c.fontScale-scale)<.001f){
                h.inst.getUiAutomation().waitForIdle(750,Math.max(750,end-SystemClock.elapsedRealtime()));
                c=context.getResources().getConfiguration();if(c.densityDpi==dpi&&c.screenWidthDp==width&&Math.abs(c.fontScale-scale)<.001f)return;
            }
            Thread.sleep(50);
        }
        fail("Import display profile did not settle: "+context.getResources().getConfiguration());
    }
    private void waitConfiguration(ActivityScenario<EditorActivity> scene,int width,int density,float font)throws Exception{
        AtomicBoolean ready=new AtomicBoolean();long end=SystemClock.elapsedRealtime()+15000;
        while(!ready.get()&&SystemClock.elapsedRealtime()<end){
            scene.onActivity(a->{android.content.res.Configuration c=a.getResources().getConfiguration();ready.set(c.screenWidthDp==width&&c.densityDpi==density&&Math.abs(c.fontScale-font)<.001f);});Thread.sleep(50);
        }
        assertTrue("Live import-window resize settles",ready.get());h.inst.waitForIdleSync();
    }
    private void writeGeometry()throws Exception{
        File qa=new File(context.getFilesDir(),"qa");assertTrue(qa.isDirectory()||qa.mkdirs());
        JSONObject report=new JSONObject().put("physical_device_tested",false).put("environment","Android emulator")
            .put("screenshots","Native UiAutomation screenshots; controlled callback cases are labeled").put("observations",observations);
        try(Writer writer=new OutputStreamWriter(new FileOutputStream(new File(qa,"v1511-import-geometry.json")),java.nio.charset.StandardCharsets.UTF_8)){writer.write(report.toString(2));}
    }
}
