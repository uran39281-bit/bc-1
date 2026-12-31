package com.blackice.bc1;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.net.Uri;
import android.os.SystemClock;
import android.text.Layout;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.ProjectStore;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.function.Function;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Reproduces the two reported phone warnings in their real native control hierarchies. */
@RunWith(AndroidJUnit4.class)
public final class UiGuardianPhoneRegressionTest {
    private final WorkspaceV2Test h=new WorkspaceV2Test();
    private final ArrayList<File> mediaFiles=new ArrayList<>();
    private ProjectFixtureScope fixtures;
    private Context context;
    private String oldSize,oldDensity,oldFont;

    @Before public void preserveState()throws Exception{
        context=h.inst.getTargetContext();
        fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS,DynamicWorkspace.PREFS,ReleaseNotes.PREFS);
        oldSize=h.override(h.shell("wm size"));oldDensity=h.override(h.shell("wm density"));
        oldFont=h.shell("settings get system font_scale").trim();
        context.getSharedPreferences(ReleaseNotes.PREFS,0).edit()
            .putLong(ReleaseNotes.ACK,ReleaseNotes.versionCode(context)).commit();
        context.getSharedPreferences(DynamicWorkspace.PREFS,0).edit().clear().commit();
    }

    @After public void restoreState()throws Exception{
        try{
            try{if(oldSize!=null)h.shell("wm size "+oldSize);}
            finally{
                try{if(oldDensity!=null)h.shell("wm density "+oldDensity);}
                finally{if(oldFont!=null)h.shell("settings "+("null".equals(oldFont)?"delete system font_scale":"put system font_scale "+oldFont));}
            }
        }finally{
            try{if(fixtures!=null)fixtures.close();}
            finally{for(File file:mediaFiles)file.delete();}
        }
    }

    @Test public void phoneBackTargetAndModeBadgeRemainUsableAtNormalAndLargeFont()throws Exception{
        for(float font:new float[]{1f,1.3f}){
            configurePhone(font);EditProject project=fixture();
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                h.waitLoaded(scene);String[] document={null};int[] undo={0},redo={0};
                scene.onActivity(a->{
                    Configuration config=a.getResources().getConfiguration();
                    assertEquals("Reported phone width",384,config.screenWidthDp);
                    assertEquals("Reported phone height",832,config.screenHeightDp);
                    assertEquals(font,config.fontScale,.001f);assertTrue(a.portraitPhone());
                    assertEquals(project.id,a.project.id);
                    a.selectClip(0,false);a.panels.reset();a.panels.category("Effects");
                    document[0]=PortraitWorkspaceTest.document(a.project);undo[0]=a.undo.size();redo[0]=a.redo.size();
                });
                Function<EditorActivity,View> addEffects=a->WorkspaceV2Test.described(a.inspector,"Add Effects");
                awaitLayout(scene,addEffects);
                scene.onActivity(a->{
                    View add=addEffects.apply(a);
                    add.requestRectangleOnScreen(new Rect(0,0,add.getWidth(),add.getHeight()),true);
                });
                awaitLayout(scene,addEffects);
                scene.onActivity(a->{
                    assertNull("No portrait Back tile",a.inspector.findViewWithTag("effects-back"));
                    assertNull("No portrait header Back button",a.header.findViewWithTag("phone-header-back"));
                    View add=addEffects.apply(a);
                    assertTrue("Add Effects keeps a 48dp native target",add.getWidth()>=a.dp(48)&&add.getHeight()>=a.dp(48));
                    assertTrue("Add Effects retains keyboard focus",add.isEnabled()&&add.isClickable()&&add.isFocusable());
                    assertEquals("Add Effects",add.getContentDescription().toString());
                    assertNull("A slow release must not be consumed by a portrait tooltip",add.getTooltipText());
                    fullyVisible(add,"Add Effects");
                    UiGuardian.Report report=UiGuardian.scan(add);
                    assertEquals("The real control clears the generic scan: "+report.summary(),0,report.issues);
                });
                h.capture(font==1f?"v1512-guardian-phone-inspector":"v1512-guardian-phone-inspector-large-font");
                tapStableEdge(scene,addEffects);
                awaitLayout(scene,a->a.mobile.catalogHost.findViewWithTag("effect-catalog-surface"));
                scene.onActivity(a->{
                    assertTrue("Bottom-edge tap opens the catalog",a.effectCatalog.showing);
                    unchanged(a,document[0],undo[0],redo[0]);a.effectCatalog.close();
                });
                awaitLayout(scene,addEffects);
                scene.onActivity(a->{
                    View add=addEffects.apply(a);
                    add.requestRectangleOnScreen(new Rect(0,0,add.getWidth(),add.getHeight()),true);
                });
                awaitLayout(scene,addEffects);
                scene.onActivity(a->{
                    assertEquals("Effects",a.panels.title());
                    swipeBack(a,fullyVisible(addEffects.apply(a),"Add Effects").centerY());
                    assertFalse("Left-edge swipe executes Back",a.panels.showing());
                    assertEquals(0,a.selected);unchanged(a,document[0],undo[0],redo[0]);
                    a.effectCatalog.open();searchBlur(a);
                });
                awaitLayout(scene,UiGuardianPhoneRegressionTest::chooser);
                int[] selected={0},beforeEffect={0};
                scene.onActivity(a->{
                    Spinner mode=chooser(a);auditChooser(a,mode);
                    assertTrue("Blur exposes multiple preview modes",mode.getCount()>1);
                    beforeEffect[0]=preview(mode).effectId();
                    selected[0]=(mode.getSelectedItemPosition()+1)%mode.getCount();
                    mode.setSelection(selected[0]);
                });
                awaitLayout(scene,UiGuardianPhoneRegressionTest::chooser);
                scene.onActivity(a->{
                    Spinner mode=chooser(a);auditChooser(a,mode);
                    assertEquals(selected[0],mode.getSelectedItemPosition());
                    assertNotEquals("Changing the selector changes the actual preview",beforeEffect[0],preview(mode).effectId());
                    unchanged(a,document[0],undo[0],redo[0]);
                });
                h.capture(font==1f?"v1512-guardian-phone-catalog":"v1512-guardian-phone-catalog-large-font");
                scene.onActivity(a->{a.effectCatalog.close();a.effectCatalog.open();searchBlur(a);});
                awaitLayout(scene,UiGuardianPhoneRegressionTest::chooser);
                scene.onActivity(a->{
                    Spinner mode=chooser(a);auditChooser(a,mode);
                    assertEquals("Reopening the catalog retains the selected preview mode",selected[0],mode.getSelectedItemPosition());
                    unchanged(a,document[0],undo[0],redo[0]);a.effectCatalog.close();
                });
            }
        }
    }

    @Test public void splitScreenMenuArrangesSelectedImagesAndSupportsUndoRedoReload()throws Exception{
        configurePhone(1f);
        EditProject project=fixture();
        project.setCanvasRatio("16:9");
        EditProject.Clip first=project.clips.get(0);
        first.width=320;first.height=180;first.x=.2f;
        File image=File.createTempFile("split-screen-phone-",".png",context.getFilesDir());mediaFiles.add(image);
        Bitmap bitmap=Bitmap.createBitmap(160,320,Bitmap.Config.ARGB_8888);bitmap.eraseColor(0xffce6329);
        try(FileOutputStream output=new FileOutputStream(image)){
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,output));
        }finally{bitmap.recycle();}
        EditProject.Clip second=new EditProject.Clip();second.image=true;second.name="Second source";
        second.uri=Uri.fromFile(image).toString();second.track=1;second.width=160;second.height=320;
        second.outMs=second.sourceDurationMs=4000;second.y=.1f;
        project.clips.add(second);new ProjectStore(context).save(project);
        String[] originalIds={first.id,second.id};
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);int[] undoBefore={0};
            scene.onActivity(a->{
                assertEquals(project.id,a.project.id);
                a.selectClip(0,false);a.toggleMulti(1,-1);
                assertEquals(java.util.Arrays.asList(0,1),a.selectedClips());
                undoBefore[0]=a.undo.size();
                a.moreMenu();
            });
            tapDialogItem("Split Screen…");
            tapDialogItem("Side by side");
            tapDialogItem("Cancel");
            scene.onActivity(a->{
                assertEquals("Cancel must leave history intact",undoBefore[0],a.undo.size());
                assertEquals(.2f,a.project.clips.get(0).x,.00001f);
                assertEquals(.1f,a.project.clips.get(1).y,.00001f);
                a.moreMenu();
            });
            tapDialogItem("Split Screen…");
            tapDialogItem("Side by side");
            scene.onActivity(a->{
                a.selectClip(0,false);
                assertEquals(java.util.Arrays.asList(0),a.selectedClips());
            });
            tapDialogItem("Apply");
            scene.onActivity(a->{
                assertEquals("Changed selection must not edit",undoBefore[0],a.undo.size());
                assertEquals(.2f,a.project.clips.get(0).x,.00001f);
                assertEquals(.1f,a.project.clips.get(1).y,.00001f);
                a.toggleMulti(1,-1);
                assertEquals(java.util.Arrays.asList(0,1),a.selectedClips());
                a.moreMenu();
            });
            tapDialogItem("Split Screen…");
            tapDialogItem("Side by side");
            scene.onActivity(a->{
                assertEquals("Selecting a layout must not edit before Apply",undoBefore[0],a.undo.size());
                assertEquals(.2f,a.project.clips.get(0).x,.00001f);
                assertEquals(.1f,a.project.clips.get(1).y,.00001f);
            });
            tapDialogItem("Apply");
            long editDeadline=SystemClock.elapsedRealtime()+10000;
            boolean[] applied={false};
            do{
                scene.onActivity(a->applied[0]=a.undo.size()==undoBefore[0]+1);
                if(applied[0])break;
                Thread.sleep(50);
            }while(SystemClock.elapsedRealtime()<editDeadline);
            scene.onActivity(a->{
                assertEquals("Exactly one undoable layout edit; editor status="+a.message,undoBefore[0]+1,a.undo.size());
                assertEquals(-.5f,a.project.clips.get(0).x,0);
                assertEquals(.5f,a.project.clips.get(1).x,0);
                assertEquals(0f,a.project.clips.get(1).y,0);
                assertEquals(.5f,a.project.clips.get(0).scale,0);
                assertEquals(first.effects().size(),a.project.clips.get(0).effects().size());
                assertEquals(originalIds[0],a.project.clips.get(0).id);
                assertEquals(originalIds[1],a.project.clips.get(1).id);
                a.undo(false);
                assertEquals(.2f,a.project.clips.get(0).x,.00001f);
                assertEquals(.1f,a.project.clips.get(1).y,.00001f);
                assertEquals(1f,a.project.clips.get(0).scale,0);
                a.undo(true);
                assertEquals(-.5f,a.project.clips.get(0).x,0);
                assertEquals(.5f,a.project.clips.get(1).x,0);
                a.saveNow();
            });
            long deadline=SystemClock.elapsedRealtime()+15000;
            EditProject saved=null;
            do{
                saved=new ProjectStore(context).load(project.id);
                if(saved.clips.get(0).x==-.5f&&saved.clips.get(1).x==.5f)break;
                Thread.sleep(50);
            }while(SystemClock.elapsedRealtime()<deadline);
            assertNotNull(saved);
            assertEquals(-.5f,saved.clips.get(0).x,0);
            assertEquals(.5f,saved.clips.get(1).x,0);
            assertEquals(first.uri,saved.clips.get(0).uri);assertEquals(second.uri,saved.clips.get(1).uri);
            assertEquals(originalIds[0],saved.clips.get(0).id);assertEquals(originalIds[1],saved.clips.get(1).id);
        }
    }

    /** Tap the real dialog row, not the implementation callback. */
    private void tapDialogItem(String label)throws Exception{
        long deadline=SystemClock.elapsedRealtime()+10000;
        Rect previous=null;int previousWindow=-1,stable=0;
        int polls=0,roots=0,visibleRows=0;
        boolean editorPackage=false;
        do{
            h.inst.waitForIdleSync();
            AccessibilityNodeInfo root=h.inst.getUiAutomation().getRootInActiveWindow();
            polls++;
            if(root!=null){
                roots++;
                editorPackage=context.getPackageName().equals(String.valueOf(root.getPackageName()));
            }
            Rect found=null;int window=-1;
            if(root!=null){
                for(AccessibilityNodeInfo node:root.findAccessibilityNodeInfosByText(label)){
                    if(!label.contentEquals(node.getText()==null?"":node.getText())||!node.isVisibleToUser()||!node.isEnabled())continue;
                    Rect bounds=new Rect();node.getBoundsInScreen(bounds);
                    if(!bounds.isEmpty()){found=bounds;window=node.getWindowId();break;}
                }
            }
            // TraceDialogBuilder restyles native rows during pre-draw. Require
            // a stable active window and row bounds before injecting touch.
            if(found!=null)visibleRows++;
            if(found!=null&&found.equals(previous)&&window==previousWindow){
                if(++stable>=2){tap(found.exactCenterX(),found.exactCenterY());return;}
            }else stable=0;
            previous=found;previousWindow=window;
            Thread.sleep(100);
        }while(SystemClock.elapsedRealtime()<deadline);
        fail("Native dialog did not present "+label+" polls="+polls+" activeRoots="+roots
                +" lastRootInApp="+(roots==0?"unknown":Boolean.toString(editorPackage))
                +" visibleEnabledRows="+visibleRows+" consecutiveMatches="+stable);
    }

    @Test public void markerSwipeRejectedByLockDoesNotBecomeNativeClick()throws Exception{
        configurePhone(1f);fixture();
        java.util.concurrent.atomic.AtomicReference<View> source=new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicInteger clicks=new java.util.concurrent.atomic.AtomicInteger();
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);
            scene.onActivity(a->{
                // A real attached Android view drives the production marker listener.
                TextView marker=new TextView(a);
                marker.setText("Marker touch regression");
                marker.setOnClickListener(v->clicks.incrementAndGet());
                LandmarkControls.dragSource(a,marker);
                a.addContentView(marker,new android.widget.FrameLayout.LayoutParams(a.dp(96),a.dp(48)));
                source.set(marker);
            });
            awaitLayout(scene,a->source.get());
            scene.onActivity(a->{
                View marker=source.get();assertTrue(marker.isAttachedToWindow());
                float x=marker.getWidth()/2f,y=marker.getHeight()/2f;
                float move=x+android.view.ViewConfiguration.get(a).getScaledTouchSlop()+2;
                assertTrue("Move remains within the native target",move<marker.getWidth());
                long down=SystemClock.uptimeMillis();
                markerTouch(marker,down,MotionEvent.ACTION_DOWN,x,y);
                a.uiLocked=true;
                try{markerTouch(marker,down,MotionEvent.ACTION_MOVE,move,y);}
                finally{a.uiLocked=false;}
                markerTouch(marker,down,MotionEvent.ACTION_UP,move,y);
                assertFalse("Swiping clears native press state",marker.isPressed());
            });
            h.inst.waitForIdleSync();
            assertEquals("Rejected swipe must not turn into a click after unlocking",0,clicks.get());
            scene.onActivity(a->{
                View marker=source.get();float x=marker.getWidth()/2f,y=marker.getHeight()/2f;
                long down=SystemClock.uptimeMillis();
                markerTouch(marker,down,MotionEvent.ACTION_DOWN,x,y);
                markerTouch(marker,down,MotionEvent.ACTION_UP,x,y);
            });
            h.inst.waitForIdleSync();assertEquals("Ordinary tap still clicks",1,clicks.get());
            scene.onActivity(a->{
                View detached=new View(a);detached.setClickable(true);detached.layout(0,0,120,80);
                LandmarkControls.dragSource(a,detached);
                long down=SystemClock.uptimeMillis();
                markerTouch(detached,down,MotionEvent.ACTION_DOWN,20,20);
                markerTouch(detached,down,MotionEvent.ACTION_MOVE,110,20);
                markerTouch(detached,down,MotionEvent.ACTION_CANCEL,110,20);
                assertFalse("Detached source must clear native press state",detached.isPressed());
            });
        }
    }

    private static void markerTouch(View view,long down,int action,float x,float y){
        MotionEvent event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,x,y,0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try{view.dispatchTouchEvent(event);}finally{event.recycle();}
    }

    private static void searchBlur(EditorActivity a){
        View search=WorkspaceV2Test.openCatalogSearch(a);
        assertTrue("The real catalog search is present",search instanceof EditText);
        ((EditText)search).setText("Blur");
    }

    private static Spinner chooser(EditorActivity a){
        View view=WorkspaceV2Test.described(a.getWindow().getDecorView(),"Preview mode for Blur");
        return view instanceof Spinner?(Spinner)view:null;
    }

    private static EffectPreviewPlayer.Preview preview(Spinner mode){
        ViewGroup card=(ViewGroup)mode.getParent().getParent();
        ViewGroup thumbnail=(ViewGroup)card.findViewWithTag("effect-preview-frame");
        assertNotNull(thumbnail);assertEquals("No overlay intercepts thumbnail taps",1,thumbnail.getChildCount());
        View picture=thumbnail.getChildAt(0);
        assertTrue("Selector remains beside the real effect preview",picture instanceof EffectPreviewPlayer.Preview);
        return (EffectPreviewPlayer.Preview)picture;
    }

    private static void auditChooser(EditorActivity a,Spinner mode){
        assertNotNull(mode);assertTrue("Preview mode remains a 48dp native target",mode.getWidth()>=a.dp(48)&&mode.getHeight()>=a.dp(48));
        assertTrue("Preview mode retains native action and focus",mode.isEnabled()&&mode.isClickable()&&mode.isFocusable());
        Rect bounds=fullyVisible(mode,"Preview mode");
        Rect parent=new Rect();assertTrue(((View)mode.getParent()).getGlobalVisibleRect(parent));
        assertTrue("Selector remains inside its caption",parent.contains(bounds));
        Rect image=new Rect();assertTrue(preview(mode).getGlobalVisibleRect(image));
        assertTrue("The entire thumbnail remains available for applying",image.bottom<=bounds.top);
        View selected=mode.getSelectedView();assertTrue(selected instanceof TextView);
        assertEquals("The decorative adapter child is hidden from accessibility",View.IMPORTANT_FOR_ACCESSIBILITY_NO,selected.getImportantForAccessibility());
        TextView badge=(TextView)selected;
        assertEquals("The caption displays a chevron","⌄",badge.getText().toString());
        assertFalse("The badge does not become a second action",badge.isClickable());
        assertFalse("The badge does not take keyboard focus",badge.isFocusable());
        fullyVisible(badge,"Preview-mode chevron");Layout layout=badge.getLayout();assertNotNull(layout);
        int lines=layout.getLineCount();assertTrue(lines>0);
        assertEquals("The full badge text is laid out",badge.getText().length(),layout.getLineEnd(lines-1));
        assertTrue("Natural font metrics fit the badge",layout.getLineBottom(lines-1)<=badge.getHeight()-badge.getCompoundPaddingTop()-badge.getCompoundPaddingBottom());
        for(int line=0;line<lines;line++)assertEquals("The badge is not ellipsized",0,layout.getEllipsisCount(line));
        UiGuardian.Report report=UiGuardian.scan(mode);
        assertEquals("The selected adapter view clears generic Guardian checks: "+report.summary(),0,report.issues);
        AccessibilityNodeInfo info=mode.createAccessibilityNodeInfo();
        try{
            assertEquals("Preview mode for Blur",String.valueOf(info.getContentDescription()));
            assertEquals("TalkBack receives the mode name",String.valueOf(mode.getSelectedItem()),String.valueOf(info.getText()));
            assertTrue("The accessible selector remains actionable",info.isClickable());
        }finally{info.recycle();}
    }

    private static Rect fullyVisible(View view,String label){
        int[] location=new int[2];view.getLocationOnScreen(location);
        Rect full=new Rect(location[0],location[1],location[0]+view.getWidth(),location[1]+view.getHeight());
        Rect visible=new Rect();assertTrue(label+" is visible",view.getGlobalVisibleRect(visible));
        assertEquals(label+" is not clipped by a parent",full,visible);return visible;
    }

    private static void unchanged(EditorActivity a,String document,int undo,int redo){
        assertEquals("Navigation and preview modes never edit the project",document,PortraitWorkspaceTest.document(a.project));
        assertEquals("Undo history is unchanged",undo,a.undo.size());assertEquals("Redo history is unchanged",redo,a.redo.size());
    }

    static void swipeBack(EditorActivity a,float y){
        long down=SystemClock.uptimeMillis();
        MotionEvent.PointerProperties finger=new MotionEvent.PointerProperties();
        finger.id=0;finger.toolType=MotionEvent.TOOL_TYPE_FINGER;
        int[] actions={MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_MOVE,MotionEvent.ACTION_UP};
        for(int i=0;i<actions.length;i++){
            MotionEvent.PointerCoords point=new MotionEvent.PointerCoords();
            point.x=a.dp(8+i*32);point.y=y;point.pressure=i==3?0:1;point.size=1;
            MotionEvent event=MotionEvent.obtain(down,down+i*16,actions[i],1,
                new MotionEvent.PointerProperties[]{finger},new MotionEvent.PointerCoords[]{point},
                0,0,1,1,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);
            try{assertTrue("Native edge swipe is consumed",a.dispatchTouchEvent(event));}
            finally{event.recycle();}
        }
    }

    private void tapStableEdge(ActivityScenario<EditorActivity> scene,Function<EditorActivity,View> find)throws Exception{
        android.app.UiAutomation automation=h.inst.getUiAutomation();
        AccessibilityServiceInfo service=automation.getServiceInfo();
        int previous=service.flags;
        try{
            service.flags|=AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
            automation.setServiceInfo(service);
            new NativeEdgeTap(h).activate(scene,find,InputDevice.SOURCE_TOUCHSCREEN,
                    ()->automation.waitForIdle(300,5000));
        }finally{
            AccessibilityServiceInfo restored=automation.getServiceInfo();
            restored.flags=previous;
            automation.setServiceInfo(restored);
        }
    }

    @Test public void backEdgeRequiresAClearFinalDispatcherRoute(){
        String app=context.getPackageName()+"/"+EditorActivity.class.getName();
        String prefix="Input Dispatcher State:\n  Display: 0\n    Windows:\n";
        String editor="    1: name='fixture "+app+"', id=2, displayId=0, inputConfig=0, "
                +"touchableRegion=[0,0][768,1664], ownerPid=2\n";
        String taskbar="    0: name='fixture Taskbar', id=1, displayId=0, inputConfig=NOT_FOCUSABLE, "
                +"touchableRegion=[0,1198][768,1664], ownerPid=1\n";
        NativeDispatcherWindows clear=NativeDispatcherWindows.parse(prefix+editor,app,0);
        NativeDispatcherWindows late=NativeDispatcherWindows.parse(prefix+taskbar+editor,app,0);
        assertNotNull(clear);
        assertNotNull(late);
        assertTrue(NativeDispatcherWindows.clearTarget(clear,32,1104,224,1200));
        assertFalse("A late Taskbar covers the bottom two pixels despite stable app bounds",
                NativeDispatcherWindows.clearTarget(late,32,1104,224,1200));
        assertTrue("An adjacent Taskbar is clear",NativeDispatcherWindows.clearTarget(late,32,1102,224,1198));
        assertFalse("Unknown routing cannot authorize injection",NativeDispatcherWindows.clearTarget(null,32,1104,224,1200));
        assertFalse("The full button must be touchable",NativeDispatcherWindows.clearTarget(clear,32,1104,769,1200));

        NativeHitStability presentation=new NativeHitStability(2);
        Object target=new Object();
        assertFalse(presentation.observe(target,true,628,1528,740,1640,0,24,768,1640));
        assertTrue(presentation.observe(target,true,628,1528,740,1640,0,24,768,1640));
        assertTrue("A final snapshot of the same committed geometry can inject",
                presentation.matches(target,628,1528,740,1640,0,24,768,1640));
        assertFalse("Late system insets invalidate the original bottom-edge point",
                presentation.matches(target,628,1528,740,1640,0,48,768,1616));

        // Run 639: a late inset clipped five pixels without a touchable taskbar.
        int[][] statusBar={{0,0,768,48}};
        int covered=NativeHitStability.obscuredBottom(628,1525,740,1621,statusBar);
        assertEquals(0,covered);
        assertEquals(5,NativeHitStability.bottomReveal(1621,1616,covered));
        assertEquals("Do not add overlapping occlusions",12,NativeHitStability.bottomReveal(1621,1616,12));
        assertFalse("An unsafe target cannot arm the tap",
                presentation.observe(target,true,628,1525,740,1621,0,48,768,1616,statusBar));
        assertEquals(0,NativeHitStability.bottomReveal(1616,1616,0));
        assertFalse("The revealed target must settle again",
                presentation.observe(target,true,628,1520,740,1616,0,48,768,1616,statusBar));
        assertTrue(presentation.observe(target,true,628,1520,740,1616,0,48,768,1616,statusBar));

        // Run 640 had two pre-tap layout timeouts in a single instrumentation
        // process. A partial screenshot or a JSON-only failure must also be kept.
        java.util.Set<String> artifacts=new java.util.HashSet<>();
        String first=layoutEvidenceStem(artifacts::contains);
        assertEquals("v1513-guardian-layout-timeout",first);
        artifacts.add(first+".png");
        String second=layoutEvidenceStem(artifacts::contains);
        assertFalse("Preserve the first screenshot",first.equals(second));
        artifacts.add(second+".json");
        String third=layoutEvidenceStem(artifacts::contains);
        assertFalse("Keep both failures",third.equals(first)||third.equals(second));
    }

    private void tap(float x,float y){
        long downTime=SystemClock.uptimeMillis();
        MotionEvent down=MotionEvent.obtain(downTime,downTime,MotionEvent.ACTION_DOWN,x,y,0);
        MotionEvent up=MotionEvent.obtain(downTime,downTime+16,MotionEvent.ACTION_UP,x,y,0);
        down.setSource(InputDevice.SOURCE_TOUCHSCREEN);up.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try{h.inst.sendPointerSync(down);h.inst.sendPointerSync(up);}finally{down.recycle();up.recycle();}
        h.inst.waitForIdleSync();
    }

    private static String layoutEvidenceStem(java.util.function.Predicate<String> exists){
        String base="v1513-guardian-layout-timeout";
        String stem=base;
        for(int n=2;exists.test(stem+".png")||exists.test(stem+".json");n++)stem=base+"-"+n;
        return stem;
    }

    private void awaitLayout(ActivityScenario<EditorActivity> scene,Function<EditorActivity,View> find)throws Exception{
        long started=SystemClock.elapsedRealtime(),deadline=started+15000;boolean[] ready={false};
        org.json.JSONObject[] state={new org.json.JSONObject()};int[] polls={0},promotions={0};
        EditorActivity[] activity={null};boolean[] promote={false};
        do{
            h.inst.waitForIdleSync();
            scene.onActivity(a->{
                View view=find.apply(a);View root=view==null?null:view.getRootView();Configuration config=a.getResources().getConfiguration();
                boolean laidOut=view!=null&&view.isShown()&&view.getWidth()>0&&view.getHeight()>0
                    &&!view.isLayoutRequested()&&root!=null&&!root.isLayoutRequested();
                ready[0]=laidOut&&view.hasWindowFocus();
                activity[0]=a;
                promote[0]=!ready[0]&&laidOut&&!view.hasWindowFocus()&&promotions[0]==0
                    &&SystemClock.elapsedRealtime()-started>=2000;
                try{
                    state[0]=new org.json.JSONObject().put("polls",++polls[0]).put("elapsed_ms",SystemClock.elapsedRealtime()-started)
                        .put("ready",ready[0]).put("target_present",view!=null).put("target_shown",view!=null&&view.isShown())
                        .put("window_focused",view!=null&&view.hasWindowFocus()).put("target_width_px",view==null?0:view.getWidth())
                        .put("target_height_px",view==null?0:view.getHeight()).put("target_layout_requested",view!=null&&view.isLayoutRequested())
                        .put("root_layout_requested",root!=null&&root.isLayoutRequested()).put("target_attached",view!=null&&view.isAttachedToWindow())
                        .put("target_class",view==null?"missing":view.getClass().getName()).put("target_tag",view==null?"":String.valueOf(view.getTag()))
                        .put("width_dp",config.screenWidthDp).put("height_dp",config.screenHeightDp).put("density_dpi",config.densityDpi).put("font_scale",config.fontScale)
                        .put("panel_title",String.valueOf(a.panels.title())).put("panel_showing",a.panels.showing()).put("catalog_showing",a.effectCatalog.showing)
                        .put("selected_clip",a.selected).put("selected_overlay",a.selectedOverlay).put("tab",a.tab).put("portrait_phone",a.portraitPhone())
                        .put("inspector_shown",a.inspector!=null&&a.inspector.isShown()).put("drawer_visibility",a.phoneDrawer==null?-1:a.phoneDrawer.getVisibility())
                        .put("sheet_visibility",a.mobile==null||a.mobile.sheet==null?-1:a.mobile.sheet.getVisibility())
                        .put("focus_promotions",promotions[0]);
                }catch(org.json.JSONException error){throw new AssertionError("Cannot record native layout state",error);}
            });
            if(ready[0])return;Thread.sleep(50);
            if(promote[0]){
                VisualMediaCase.promoteExistingEditor(h.inst,activity[0]);
                promotions[0]++;
                promote[0]=false;
            }
        }while(SystemClock.elapsedRealtime()<deadline);
        org.json.JSONObject diagnostic=state[0];
        diagnostic.put("schema_version",1).put("result","FAIL").put("stage","awaitLayout").put("timeout_ms",15000)
            .put("environment","Android emulator").put("physical_device_tested",false).put("package",context.getPackageName())
            .put("version_code",ReleaseNotes.versionCode(context));
        android.util.Log.e("BC1Guardian","Phone layout timeout: "+diagnostic);
        File directory=new File(context.getFilesDir(),"qa");Bitmap screenshot=null;
        String stem=layoutEvidenceStem(name->new File(directory,name).exists());
        try{
            if(!directory.isDirectory()&&!directory.mkdirs())throw new java.io.IOException("Cannot create native timeout evidence directory");
            screenshot=h.inst.getUiAutomation().takeScreenshot();
            if(screenshot==null)throw new java.io.IOException("Android did not provide a native timeout screenshot");
            File image=new File(directory,stem+".png");
            try(FileOutputStream output=new FileOutputStream(image)){
                if(!screenshot.compress(Bitmap.CompressFormat.PNG,100,output))throw new java.io.IOException("Native timeout PNG could not be written");
            }
            java.security.MessageDigest digest=java.security.MessageDigest.getInstance("SHA-256");
            try(java.io.FileInputStream input=new java.io.FileInputStream(image)){byte[] buffer=new byte[8192];for(int n;(n=input.read(buffer))!=-1;)digest.update(buffer,0,n);}
            StringBuilder sha=new StringBuilder();for(byte value:digest.digest())sha.append(String.format(java.util.Locale.ROOT,"%02x",value&255));
            diagnostic.put("capture",new org.json.JSONObject().put("filename",image.getName()).put("sha256",sha.toString())
                .put("width_px",screenshot.getWidth()).put("height_px",screenshot.getHeight()));
        }catch(Exception error){diagnostic.put("capture_error",error.toString());android.util.Log.e("BC1Guardian","Native timeout capture unavailable",error);}
        finally{if(screenshot!=null)screenshot.recycle();}
        try(FileOutputStream output=new FileOutputStream(new File(directory,stem+".json"))){
            output.write(diagnostic.toString(2).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }catch(Exception error){android.util.Log.e("BC1Guardian","Native timeout state could not be saved",error);}
        // Surface non-content fields in the test transcript as well as logcat.
        // Exclude view tags, panel titles and screenshots from the job log.
        StringBuilder message=new StringBuilder("The reported phone control did not complete its native layout");
        message.append(" evidence=").append(stem);
        for(String field:new String[]{"polls","elapsed_ms","target_present","target_shown","target_attached",
                "window_focused","target_width_px","target_height_px","target_layout_requested",
                "root_layout_requested","focus_promotions","inspector_shown","catalog_showing","font_scale"})
            message.append(' ').append(field).append('=').append(diagnostic.opt(field));
        fail(message.toString());
    }

    private void configurePhone(float font)throws Exception{
        h.shell("wm size 768x1664");h.shell("wm density 320");h.shell("settings put system font_scale "+font);
        long deadline=SystemClock.elapsedRealtime()+15000;
        while(SystemClock.elapsedRealtime()<deadline){
            Configuration c=context.getResources().getConfiguration();
            if(c.screenWidthDp==384&&c.densityDpi==320&&Math.abs(c.fontScale-font)<.001f){
                h.inst.getUiAutomation().waitForIdle(300,5000);return;
            }
            Thread.sleep(50);
        }
        fail("The 384 x 832dp phone configuration did not settle");
    }

    private EditProject fixture()throws Exception{
        EditProject project=fixtures.track(new EditProject());project.name="UI Guardian phone regression";
        File image=File.createTempFile("guardian-phone-",".png",context.getFilesDir());mediaFiles.add(image);
        Bitmap bitmap=Bitmap.createBitmap(320,180,Bitmap.Config.ARGB_8888);bitmap.eraseColor(0xff347990);
        try(FileOutputStream output=new FileOutputStream(image)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,output));}finally{bitmap.recycle();}
        EditProject.Clip clip=new EditProject.Clip();clip.image=true;clip.name="Guardian fixture";clip.uri=Uri.fromFile(image).toString();clip.outMs=clip.sourceDurationMs=4000;
        // An empty stack now opens the catalog. Exercise the Back action in the stack editor.
        clip.addEffect(1);
        project.clips.add(clip);new ProjectStore(context).save(project);
        context.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",project.id).putString("mode","PHONE")
            .putBoolean("ui-locked",false).putBoolean("reduced-motion",true).putInt("workspace-focus",0).putInt("portrait-workspace-focus",0).commit();
        return project;
    }
}
