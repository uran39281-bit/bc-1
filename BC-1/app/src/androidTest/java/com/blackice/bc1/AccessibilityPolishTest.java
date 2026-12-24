package com.blackice.bc1;

import android.app.Activity;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Rect;
import android.net.Uri;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.MediaFilter;
import com.blackice.bc1.editor.ProjectStore;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Real phone hit targets and the accessibility state of the existing staged import flow. */
@RunWith(AndroidJUnit4.class)
public final class AccessibilityPolishTest {
    private final WorkspaceV2Test h=new WorkspaceV2Test();
    private final ArrayList<File> sources=new ArrayList<>();
    private Context context;
    private ProjectFixtureScope fixtures;
    private String oldSize,oldDensity,oldFont;
    private Boolean oldTouchMode;
    private Integer oldAccessibilityFlags;

    @Before public void preserveState()throws Exception{
        context=h.inst.getTargetContext();
        AccessibilityServiceInfo service=h.inst.getUiAutomation().getServiceInfo();
        oldAccessibilityFlags=service.flags;
        service.flags|=AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        h.inst.getUiAutomation().setServiceInfo(service);
        fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS,DynamicWorkspace.PREFS,ReleaseNotes.PREFS,"keyboard-shortcuts");
        oldSize=h.override(h.shell("wm size"));oldDensity=h.override(h.shell("wm density"));
        oldFont=h.shell("settings get system font_scale").trim();
        context.getSharedPreferences(ReleaseNotes.PREFS,0).edit().putLong(ReleaseNotes.ACK,ReleaseNotes.versionCode(context)).commit();
        context.getSharedPreferences(DynamicWorkspace.PREFS,0).edit().clear().commit();
        Shortcuts.prefs(context).edit().clear().commit();
    }

    @After public void restoreState()throws Exception{
        try{
            try{if(oldSize!=null)h.shell("wm size "+oldSize);}
            finally{
                try{if(oldDensity!=null)h.shell("wm density "+oldDensity);}
                finally{if(oldFont!=null)h.shell("settings "+("null".equals(oldFont)?"delete system font_scale":"put system font_scale "+oldFont));}
            }
        }finally{
            try{
                if(oldAccessibilityFlags!=null){
                    AccessibilityServiceInfo service=h.inst.getUiAutomation().getServiceInfo();
                    service.flags=oldAccessibilityFlags;
                    h.inst.getUiAutomation().setServiceInfo(service);
                }
                if(oldTouchMode!=null)h.inst.setInTouchMode(oldTouchMode);
            }
            finally{
                try{if(fixtures!=null)fixtures.close();}
                finally{for(File source:sources)source.delete();}
            }
        }
    }

    @Test public void motionLabPanelAppliesEditablePresetAndUndo() throws Exception {
        configurePhone(1f);EditProject project=fixture(true);
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);
            scene.onActivity(a->{
                assertEquals(project.id,a.project.id);
                a.selectClip(0,false);a.panels.reset();a.panels.runTool("Animation");
                assertNotNull(WorkspaceV2Test.text(a.inspector,"Motion Lab"));
                for(String title:com.blackice.bc1.editor.Keyframes.MOTION_LAB){
                    View action=WorkspaceV2Test.text(a.inspector,title);
                    assertNotNull("Motion Lab button: "+title,action);assertTrue(action.isClickable());
                }
                EditProject.Clip c=a.project.clips.get(0);
                float scale=c.scale,height=c.heightScale<0?c.scale*c.aspect:c.heightScale;
                assertFalse(c.motion.animated());
                int history=a.undo.size();
                assertTrue(WorkspaceV2Test.text(a.inspector,"Zoom Pulse").performClick());
                c=a.project.clips.get(0);
                assertEquals(history+1,a.undo.size());
                int w=com.blackice.bc1.editor.Motion.SCALE, h=com.blackice.bc1.editor.Motion.HEIGHT;
                assertEquals(5,c.motion.curves.get(w).size());
                assertEquals(5,c.motion.curves.get(h).size());
                assertEquals(scale*1.4f,c.motion.value(w,2000,0),1e-5);
                assertEquals(height*1.4f,c.motion.value(h,2000,0),1e-5);
                assertEquals(scale,c.motion.value(w,4000,0),1e-5);
                a.undo(false);
                assertFalse(a.project.clips.get(0).motion.animated());
                a.undo(true);
                assertEquals(5,a.project.clips.get(0).motion.curves.get(w).size());
            });
        }
    }

    @Test public void phoneActionsKeepFullTargetsAndNativeActivation()throws Exception{
        JSONArray profiles=new JSONArray(),captures=new JSONArray();
        for(float font:new float[]{.85f,1f,1.3f}){
            configurePhone(font);EditProject project=fixture(true);
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                h.waitLoaded(scene);String[] document={null};int[] history=new int[2],counts=new int[2];float[] minimum={Float.MAX_VALUE};
                scene.onActivity(a->{
                    if(oldTouchMode==null)oldTouchMode=a.getWindow().getDecorView().isInTouchMode();
                    assertTrue(a.portraitPhone());assertEquals(project.id,a.project.id);a.selectClip(0,false);a.panels.reset();a.renderInspector();
                    // A real native wrapper has an explicitly forwarded artwork click.
                    // Disabled commands must stay inactive through either direct route.
                    java.util.concurrent.atomic.AtomicInteger invocations=new java.util.concurrent.atomic.AtomicInteger();
                    PhoneActionView action=new PhoneActionView(a,"Activation probe",null,false,40,invocations::incrementAndGet);
                    action.setEnabled(false);
                    assertFalse(action.performClick());
                    action.text.performClick();
                    assertEquals("Neither disabled activation route executes the action",0,invocations.get());
                    action.setEnabled(true);
                    assertTrue(action.performClick());
                    assertEquals("Enabled wrapper activates exactly once",1,invocations.get());
                    assertTrue(action.text.performClick());
                    assertEquals("Enabled artwork forwards exactly once",2,invocations.get());
                    document[0]=PortraitWorkspaceTest.document(a.project);history[0]=a.undo.size();history[1]=a.redo.size();
                });
                awaitLayout(scene,a->WorkspaceV2Test.described(a.inspector,"Media Settings: Effects"));
                auditKeyboardTargets(scene,a->WorkspaceV2Test.described(a.inspector,"Media Settings: Effects"),
                        a->{counts[0]=auditWrappers(a,false,minimum);assertEquals("Five quick actions, five categories and More",11,counts[0]);});
                scene.onActivity(a->{
                    assertNotNull("The fixture starts with a selected visual layer",a.effectCatalog.target());
                    assertFalse(a.effectCatalog.target().hasEffects());
                    assertFalse("The pointer must be what opens the catalog",a.effectCatalog.showing);
                });
                activateEdge(scene,a->WorkspaceV2Test.described(a.inspector,"Media Settings: Effects"),InputDevice.SOURCE_TOUCHSCREEN);
                // A touch in a ScrollView can post its click to the UI queue. Wait for the
                // mounted surface rather than inferring delivery from an idle input dispatcher.
                awaitLayout(scene,a->a.mobile.catalogHost.findViewWithTag("effect-catalog-surface"));
                scene.onActivity(a->{
                    assertTrue("A fresh visual layer opens the catalog",a.effectCatalog.showing);
                    a.effectCatalog.close();
                });
                awaitLayout(scene,a->a.inspector.findViewWithTag("effects-back"));
                auditKeyboardTargets(scene,a->a.inspector.findViewWithTag("effects-back"),a->{
                    assertEquals("Effects",a.panels.title());unchanged(a,document[0],history);
                    for(View action:new View[]{a.inspector.findViewWithTag("effects-back"),WorkspaceV2Test.text(a.inspector,"Add Effects")}){
                        assertNotNull(action);assertTarget(a,action);minimum[0]=Math.min(minimum[0],action.getHeight()/a.getResources().getDisplayMetrics().density);
                        UiGuardian.Report report=UiGuardian.scan(action);assertEquals(report.summary(),0,report.issues);
                    }
                });
                scene.onActivity(a->a.panels.back());
                awaitLayout(scene,a->WorkspaceV2Test.described(a.inspector,"Media Settings: Blending & Opacity"));
                activateKeyboard(scene,a->WorkspaceV2Test.described(a.inspector,"Media Settings: Blending & Opacity"));
                awaitLayout(scene,a->"Blending & Opacity".equals(a.panels.title())?a.inspector:null);
                scene.onActivity(a->{
                    assertEquals("Keyboard activation opens the actual category","Blending & Opacity",a.panels.title());
                    unchanged(a,document[0],history);a.panels.back();a.mobile.openAdd(0);
                });
                awaitLayout(scene,a->WorkspaceV2Test.described(a.inspector,"Filter Image"));
                auditKeyboardTargets(scene,a->WorkspaceV2Test.described(a.inspector,"Filter Image"),
                        a->{counts[1]=auditWrappers(a,true,minimum)-1;assertEquals("Five media filters and Text remain present",6,counts[1]);});
                activateEdge(scene,a->WorkspaceV2Test.described(a.inspector,"Filter Image"),InputDevice.SOURCE_TOUCHSCREEN);
                scene.onActivity(a->{assertEquals(MediaFilter.Kind.IMAGE,a.mediaKind);unchanged(a,document[0],history);});
                activateEdge(scene,a->WorkspaceV2Test.described(a.inspector,"Filter Audio"),InputDevice.SOURCE_MOUSE);
                scene.onActivity(a->{assertEquals("Native mouse click activates the filter",MediaFilter.Kind.AUDIO,a.mediaKind);unchanged(a,document[0],history);});
                activateKeyboard(scene,a->WorkspaceV2Test.described(a.inspector,"Filter All"));
                scene.onActivity(a->{
                    assertEquals(MediaFilter.Kind.ALL,a.mediaKind);unchanged(a,document[0],history);
                    a.phoneDrawer.scrollTo(0,0);
                    profiles.put(json("font_scale",font,"width_dp",a.getResources().getConfiguration().screenWidthDp,
                        "height_dp",a.getResources().getConfiguration().screenHeightDp,"minimum_target_dp",minimum[0],
                        "layer_action_count",counts[0],"filter_action_count",counts[1],"touch_edge_activated",true,
                        "keyboard_activated",true,"mouse_activated",true,"document_unchanged",true,"undo_unchanged",true,"redo_unchanged",true));
                });
                if(font==1f||font==1.3f)captures.put(capture(scene,font==1f?"v1513-accessibility-phone-actions":"v1513-accessibility-phone-actions-large-font",a->a.inspector));
                activateKeyboard(scene,a->WorkspaceV2Test.described(a.inspector,"Text settings"));
                awaitLayout(scene,a->WorkspaceV2Test.described(a.inspector,"New layer text"));
                scene.onActivity(a->{
                    assertEquals("Text settings",a.panels.title());
                    unchanged(a,document[0],history);
                });
            }
        }
        writeReceipt("v1513-accessibility-phone-actions.json",json("profiles",profiles,"captures",captures));
    }

    @Test public void nativeHitGateRejectsOccludedOrChangingSurfaces(){
        NativeHitStability gate=new NativeHitStability(2);
        Object action=new Object();
        assertFalse("A taskbar-covered edge is never injectable",gate.observe(action,true,20,80,180,130,0,0,200,120));
        assertFalse("One app-visible sample is not yet stable",gate.observe(action,true,20,80,180,130,0,0,200,160));
        assertTrue("Two unchanged app-visible samples are stable",gate.observe(action,true,20,80,180,130,0,0,200,160));
        assertFalse("A display transition resets stability",gate.observe(action,true,20,82,180,132,0,0,200,160));
        assertTrue("The changed surface can settle independently",gate.observe(action,true,20,82,180,132,0,0,200,160));
    }

    @Test public void nativeHitGateRejectsTaskbarBeyondReportedInsets(){
        NativeHitStability gate=new NativeHitStability(2);
        Object action=new Object();
        int[][] taskbar={{0,112,200,160}};
        // All app-reported safe bounds still contain the action. The native
        // system window (run 582 InputDispatcher Taskbar) overlaps its edge.
        assertEquals(18,NativeHitStability.obscuredBottom(20,80,180,130,taskbar));
        assertFalse(gate.observe(action,true,20,80,180,130,0,0,200,160,taskbar));
        assertFalse(gate.observe(action,true,20,80,180,130,0,0,200,160,taskbar));
        int[][] clear={{0,132,200,160}};
        assertEquals(0,NativeHitStability.obscuredBottom(20,80,180,130,clear));
        assertFalse(gate.observe(action,true,20,80,180,130,0,0,200,160,clear));
        assertTrue(gate.observe(action,true,20,80,180,130,0,0,200,160,clear));
        assertFalse("Returning taskbar immediately invalidates the hit",gate.observe(action,true,20,80,180,130,0,0,200,160,taskbar));
    }

    @Test public void nativeHitGateRequiresSameTargetAcrossCommittedFrames(){
        NativeHitStability gate=new NativeHitStability(2);
        Object first=new Object(),replacement=new Object();
        assertFalse(gate.observe(first,true,20,80,180,130,0,0,200,160));
        assertFalse("A new button at identical bounds must earn its own samples",
                gate.observe(replacement,true,20,80,180,130,0,0,200,160));
        assertTrue(gate.observe(replacement,true,20,80,180,130,0,0,200,160));
        assertFalse("A missing target interrupts stability",
                gate.observe(null,false,20,80,180,130,0,0,200,160));
        assertFalse(gate.observe(replacement,true,20,80,180,130,0,0,200,160));
        assertTrue(gate.observe(replacement,true,20,80,180,130,0,0,200,160));
    }

    @Test public void dispatcherHitGateRejectsNativeTaskbarMissingFromAccessibility(){
        String app="com.blackice.bc1.part2/com.blackice.bc1.EditorActivity";
        String prefix="Input Dispatcher State:\n  Display: 0\n    Windows:\n";
        String editor="    3: name='c797a "+app+"', id=501, displayId=0, inputConfig=0, alpha=1.00, frame=[0,0][200,160], touchableRegion=[0,0][200,160], ownerPid=2803, ownerUid=10209, hasToken=true\n";
        String taskbar="    1: name='1f8ef1 Taskbar', id=500, displayId=0, inputConfig=NOT_FOCUSABLE, alpha=1.00, frame=[0,100][200,160], touchableRegion=[0,112][200,160], ownerPid=1212, ownerUid=10179, hasToken=true\n";
        String spy="    0: name='PointerEventDispatcher0', id=490, displayId=0, inputConfig=SPY, alpha=1.00, frame=[0,0][200,160], touchableRegion=[0,0][200,160], ownerPid=556, ownerUid=1000, hasToken=true\n";
        int[][] accessible=new int[0][];
        NativeDispatcherWindows blocked=NativeDispatcherWindows.parse(prefix+spy+taskbar+editor,app,0);
        assertNotNull(blocked);
        assertTrue(blocked.containsTarget(20,80,180,130));
        assertEquals("Taskbar overlaps the full edge despite a clear accessibility stack",18,
                NativeHitStability.obscuredBottom(20,80,180,130,blocked.combine(accessible)));
        assertFalse("An app-region mismatch is never a safe hit",blocked.containsTarget(20,80,220,130));
        NativeDispatcherWindows clear=NativeDispatcherWindows.parse(prefix+spy+
                taskbar.replace("NOT_FOCUSABLE","NOT_VISIBLE")+editor,app,0);
        assertNotNull(clear);
        assertEquals(0,clear.combine(accessible).length);
        NativeDispatcherWindows split=NativeDispatcherWindows.parse(prefix+taskbar.replace("[0,112][200,160]","[0,112][10,160]|[190,112][200,160]")+editor,app,0);
        assertNotNull(split);assertEquals(2,split.blockers.length);
        assertEquals(0,NativeHitStability.obscuredBottom(20,80,180,130,split.combine(accessible)));
        assertNull("Missing native window snapshot must fail closed",NativeDispatcherWindows.parse(prefix+taskbar,app,0));
        assertNull("Malformed touchable region must fail closed",NativeDispatcherWindows.parse(prefix+taskbar.replace("[0,112][200,160]","?")+editor,app,0));
        assertNull("Unsupported service output must fail closed",NativeDispatcherWindows.parse("Permission Denial",app,0));
        NativeHitStability gate=new NativeHitStability(2,500);
        Object button=new Object();
        assertFalse(gate.observeAt(button,true,20,80,180,130,0,0,200,160,clear.blockers,0));
        assertFalse("Two close samples cannot prove Taskbar retirement",gate.observeAt(button,true,20,80,180,130,0,0,200,160,clear.blockers,70));
        assertFalse(gate.observeAt(button,true,20,80,180,130,0,0,200,160,blocked.blockers,100));
        assertFalse(gate.observeAt(button,true,20,80,180,130,0,0,200,160,clear.blockers,150));
        assertFalse(gate.observeAt(button,true,20,80,180,130,0,0,200,160,clear.blockers,649));
        assertTrue(gate.observeAt(button,true,20,80,180,130,0,0,200,160,clear.blockers,650));
    }

    @Test public void dispatcherDoesNotAcceptUnknownRowsOrLaterNonWindowRecords(){
        String app="com.blackice.bc1.part2/com.blackice.bc1.EditorActivity";
        String prefix="Input Dispatcher State:\n  Display: 0\n    Windows:\n";
        String editor="      2: name='c797a "+app+"', id=501, displayId=0, inputConfig=0, touchableRegion=[0,0][200,160], ownerPid=2803\n";
        assertNotNull(NativeDispatcherWindows.parse(prefix+editor,app,0));
        assertNull("An unknown top window must not disappear from routing",
                NativeDispatcherWindows.parse(prefix+"      1: name='Taskbar', unknown format\n"+editor,app,0));
        assertNull("A later unrelated section is not the native window stack",
                NativeDispatcherWindows.parse(prefix+"  RecentQueue:\n"+editor,app,0));
    }
    @Test public void dispatcherEvidenceExcludesInputReaderAndEventQueues(){
        String prefix="Input Dispatcher State:\n  Display: 0\n    Windows:\n";
        String editor="      2: name='fixture EditorActivity', id=501, displayId=0, inputConfig=0, touchableRegion=[0,0][200,160], ownerPid=2803\n";
        String evidence=NativeDispatcherWindows.routingEvidence("input reader details\n"+prefix+editor+"  RecentQueue:\nprivate event");
        assertTrue(evidence.contains(editor.trim()));
        assertFalse(evidence.contains("input reader details"));assertFalse(evidence.contains("private event"));
        assertTrue(NativeDispatcherWindows.routingEvidence("Permission Denial").contains("header missing"));
    }

    @Test public void dispatcherParsesRecordedUnquotedScaledDisplay(){
        String app="com.blackice.bc1.part2/com.blackice.bc1.EditorActivity";
        // Run 51625719758 editor-regressions and preflight captured unquoted
        // window names, physical touch regions, and separate display/window
        // transforms. Strip volatile process names/tokens, preserve geometry.
        String[] dumps={
                recordedScaledDispatcher(app,"2.6034","2.6000","-31.2407",12,307,640,18,622),
                recordedScaledDispatcher(app,"2.0813","2.0800","-114.4715",55,424,800,23,777)};
        for(String dump:dumps){
            NativeDispatcherWindows nativeWindows=NativeDispatcherWindows.parse(dump,app,0);
            assertNotNull("A recorded API 35 native routing stack must be recognized",nativeWindows);
            assertTrue("The editor region must be in logical injection coordinates",
                    nativeWindows.containsTarget(30,100,730,1550));
            assertFalse(nativeWindows.containsTarget(30,100,800,1550));
            assertEquals("Only the status bar is a touchable blocker",1,nativeWindows.blockers.length);
            assertEquals("Status bar overlaps the top in logical pixels",0,NativeHitStability.obscuredBottom(30,100,730,1550,nativeWindows.blockers));
            assertTrue(NativeHitStability.obscuredBottom(30,0,730,30,nativeWindows.blockers)>0);
        }
        NativeDispatcherWindows taskbar=NativeDispatcherWindows.parse(
                dumps[0].replace("touchableRegion=<empty>, ownerPid=", "touchableRegion=[12,622][307,640], ownerPid="),app,0);
        assertNotNull(taskbar);
        assertEquals("A reappearing native Taskbar still blocks the bottom edge",13,
                NativeHitStability.obscuredBottom(30,1550,730,1630,taskbar.blockers));
    }

    private static String recordedScaledDispatcher(String app,String sx,String sy,String tx,
            int left,int right,int bottom,int status,int taskbar){
        String area="["+left+",0]["+right+","+bottom+"]";
        return "Input Dispatcher State:\n  FocusedWindows:\n    displayId=0, name='editor "+app+"'\n"+
                "  TouchStatesByDisplay:\n    0 :       Windows:\n        0 : name='StatusBar', targetFlags=0x0\n"+
                "  Display: 0\n    logicalSize=768x1664\n        transform (ROT_0) (SCALE TRANSLATE)\n"+
                "            "+sx+" -0.0000 "+tx+"\n            -0.0000 "+sy+" 0.0000\n            0.0000 0.0000 1.0000\n"+
                "    Windows:\n"+
                "      0: name=[Gesture Monitor] swipe-up, id=75, displayId=0, inputConfig=TRUSTED_OVERLAY | SPY, touchableRegion="+area+", ownerPid=1\n"+
                "      1: name=fixture Taskbar, id=98, displayId=0, inputConfig=NOT_FOCUSABLE | TRUSTED_OVERLAY | WATCH_OUTSIDE_TOUCH, frame=["+left+","+taskbar+"]["+right+","+bottom+"], touchableRegion=<empty>, ownerPid=1\n"+
                "    transform (ROT_0) (SCALE TRANSLATE)\n        "+sx+" 0.0000 "+tx+"\n        0.0000 "+sy+" -1616.0000\n        0.0000 0.0000 1.0000\n"+
                "      2: name=fixture StatusBar, id=86, displayId=0, inputConfig=NOT_FOCUSABLE, touchableRegion=["+left+",0]["+right+","+status+"], ownerPid=1\n"+
                "      3: name=fixture "+app+", id=621, displayId=0, inputConfig=0x0, touchableRegion="+area+", ownerPid=2\n"+
                "    transform (ROT_0) (SCALE TRANSLATE)\n        9.0000 0.0000 999.0000\n        0.0000 9.0000 999.0000\n        0.0000 0.0000 1.0000\n";
    }

    @Test public void dispatcherTransformsRotatedRegionsAndFailsClosedOnMissingGeometry(){
        String app="com.blackice.bc1.part2/com.blackice.bc1.EditorActivity";
        String prefix="Input Dispatcher State:\n  Display: 0\n    logicalSize=160x200\n"+
                "        transform (ROT_90) (ROTATE TRANSLATE)\n            0 -1 160\n            1 0 0\n            0 0 1\n"+
                "    Windows:\n";
        String taskbar="      0: name=fixture Taskbar, id=9, displayId=0, inputConfig=0x0, touchableRegion=[140,0][200,160], ownerPid=1\n";
        String editor="      1: name=fixture "+app+", id=10, displayId=0, inputConfig=0x0, touchableRegion=[0,0][200,160], ownerPid=2\n";
        NativeDispatcherWindows rotated=NativeDispatcherWindows.parse(prefix+taskbar+editor,app,0);
        assertNotNull(rotated);
        assertTrue(rotated.containsTarget(10,10,150,190));
        assertEquals(30,NativeHitStability.obscuredBottom(10,100,150,170,rotated.blockers));
        assertFalse(rotated.containsTarget(10,10,170,190));
        assertNull("A malformed matrix is not identity",NativeDispatcherWindows.parse(prefix.replace("0 -1 160","0 -1 missing")+taskbar+editor,app,0));
        assertNull("A sheared matrix cannot safely become a rectangular window",NativeDispatcherWindows.parse(prefix.replace("0 -1 160","1 -1 160")+taskbar+editor,app,0));
        assertNull("A modern stack without its display transform is unknown",NativeDispatcherWindows.parse("Input Dispatcher State:\n  Display: 0\n    logicalSize=160x200\n    Windows:\n"+taskbar+editor,app,0));
        assertNull("Unquoted missing display transform is unknown even without dimensions",NativeDispatcherWindows.parse("Input Dispatcher State:\n  Display: 0\n    Windows:\n"+taskbar+editor,app,0));
        assertNull("Incomplete quoted names fail closed",NativeDispatcherWindows.parse(prefix+taskbar.replace("fixture Taskbar","'")+editor,app,0));
        assertNull("An ActivityRecord input sink is not the editor",NativeDispatcherWindows.parse(prefix+editor.replace("inputConfig=0x0","inputConfig=NO_INPUT_CHANNEL"),app,0));
        assertNull("Window names belonging to another display cannot stand in for this one",NativeDispatcherWindows.parse(prefix.replace("Display: 0","Display: 1")+taskbar+editor,app,0));
    }

    @Test public void dispatcherRegionRequiresFullCoverageAcrossNativeRectangles(){
        String app="com.blackice.bc1.part2/com.blackice.bc1.EditorActivity";
        String prefix="Input Dispatcher State:\n  Display: 0\n    Windows:\n";
        String editor="    0: name='c797a "+app+"', id=501, displayId=0, inputConfig=0, alpha=1.00, frame=[0,0][200,160], touchableRegion=%s, ownerPid=2803, ownerUid=10209, hasToken=true\n";
        NativeDispatcherWindows bands=NativeDispatcherWindows.parse(prefix+
                String.format(java.util.Locale.ROOT,editor,"[40,0][160,80]|[0,80][200,160]"),app,0);
        assertNotNull(bands);
        assertTrue("A fully covered action can span native region bands",bands.containsTarget(60,60,140,100));
        assertFalse("A corner cutout still invalidates a partially covered action",bands.containsTarget(20,60,140,100));
        assertFalse("An empty rectangle is never an injectable target",bands.containsTarget(60,60,60,100));
        NativeDispatcherWindows joined=NativeDispatcherWindows.parse(prefix+
                String.format(java.util.Locale.ROOT,editor,"[0,0][100,160]|[100,0][200,160]"),app,0);
        assertNotNull(joined);
        assertTrue("Adjacent rectangles cover the whole action",joined.containsTarget(50,50,150,120));
        NativeDispatcherWindows gap=NativeDispatcherWindows.parse(prefix+
                String.format(java.util.Locale.ROOT,editor,"[0,0][100,160]|[101,0][200,160]"),app,0);
        assertNotNull(gap);
        assertFalse("One missing pixel in the native region cannot pass",gap.containsTarget(50,50,150,120));
        NativeDispatcherWindows hole=NativeDispatcherWindows.parse(prefix+
                String.format(java.util.Locale.ROOT,editor,"[0,0][200,80]|[0,80][99,81]|[100,80][200,81]|[0,81][200,160]"),app,0);
        assertNotNull(hole);
        assertFalse("A one-pixel interior hole cannot pass",hole.containsTarget(20,60,180,100));
        assertTrue("A neighboring fully covered action is still reachable",hole.containsTarget(20,60,90,100));
        assertFalse("An action extending past the region is not fully covered",hole.containsTarget(20,60,201,100));
    }

    @Test public void presentedLayoutGateRequiresSameTargetAndBoundsAcrossFrames(){
        PresentedLayoutStability gate=new PresentedLayoutStability(2);
        Object first=new Object(),replacement=new Object();
        assertFalse("One committed frame is not proof of stable layout",gate.observe(first,true,20,80,180,130));
        assertTrue("An unchanged second committed frame proves the target was presented",gate.observe(first,true,20,80,180,130));
        assertFalse("A replacement at identical bounds must earn its own frames",gate.observe(replacement,true,20,80,180,130));
        assertFalse("A target relayout interrupts presentation stability",gate.observe(replacement,false,20,80,180,130));
        assertFalse(gate.observe(replacement,true,20,82,180,132));
        assertTrue(gate.observe(replacement,true,20,82,180,132));
    }

    @Test public void importStatusExposesCurrentSelectionAndConfirmation()throws Exception{
        configurePhone(1f);EditProject project=fixture(false);
        File first=image("accessibility-amber-",0xffd59a54),second=image("accessibility-blue-",0xff347fa0);
        Uri firstUri=Uri.fromFile(first),secondUri=Uri.fromFile(second);
        JSONArray states=new JSONArray(),captures=new JSONArray();
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);String[] document={null};int[] history=new int[2];
            scene.onActivity(a->{if(oldTouchMode==null)oldTouchMode=a.getWindow().getDecorView().isInTouchMode();
                document[0]=PortraitWorkspaceTest.document(a.project);history[0]=a.undo.size();history[1]=a.redo.size();a.openMediaBrowser();});
            awaitLayout(scene,a->a.mediaImportWindow.content);
            scene.onActivity(a->{
                assertStatus(a,"empty",0,"No files selected.",false,states);
                // Exercise the real picker-result callback with controlled local sources; actual
                // DocumentsUI selection remains covered by its existing independent native test.
                ClipData selected=ClipData.newRawUri("Selected media",firstUri);selected.addItem(new ClipData.Item(secondUri));
                Intent result=new Intent();result.setClipData(selected);a.onActivityResult(MediaImportWindow.REQUEST,Activity.RESULT_OK,result);
                assertStatus(a,"selected",2,"2 files ready to add to Project Media.",true,states);
                unchanged(a,document[0],history);assertTimelineEmpty(a);
            });
            captures.put(capture(scene,"v1513-accessibility-import-selection",a->a.mediaImportWindow.content));
            scene.onActivity(a->{
                a.mediaImportWindow.pickerPending=true;a.onActivityResult(MediaImportWindow.REQUEST,Activity.RESULT_CANCELED,null);
                assertStatus(a,"cancelled",2,"Selection kept. Choose more files or tap Import.",true,states);
                unchanged(a,document[0],history);a.mediaImportWindow.close();assertFalse(a.mediaImportWindow.showing());a.openMediaBrowser();
            });
            awaitLayout(scene,a->a.mediaImportWindow.content);
            scene.onActivity(a->{assertStatus(a,"reopened",2,"Selection kept. Choose more files or tap Import.",true,states);unchanged(a,document[0],history);});
            try(CopyBarrier barrier=new CopyBarrier()){
                scene.onActivity(a->{
                    assertTrue(a.mediaImportWindow.done.performClick());assertTrue(a.importing);assertTrue(a.mediaImportWindow.submitting);
                    assertStatus(a,"importing",2,"Importing selected media…",false,states);
                    a.mediaImportWindow.confirm(); // A repeated confirmation cannot enqueue a second batch.
                    assertTrue(MediaPoolImport.pending(project.id));unchanged(a,document[0],history);
                });
                barrier.release();
            }
            waitImport(scene);
            scene.onActivity(a->{
                assertEquals(a.message,2,a.project.library.size());assertEquals(history[0]+1,a.undo.size());assertEquals(history[1],a.redo.size());
                assertTimelineEmpty(a);assertEquals(0,a.mediaImportWindow.selection.size());assertFalse(a.mediaImportWindow.showing());
                assertFalse(MediaPoolImport.pending(project.id));
                assertNotEquals(a.project.library.get(0).uri,a.project.library.get(1).uri);
                for(EditProject.Clip item:a.project.library){
                    assertNotEquals(firstUri.toString(),item.uri);assertNotEquals(secondUri.toString(),item.uri);
                    assertTrue("Done creates a real private media copy",new File(Uri.parse(item.uri).getPath()).isFile());
                }
                a.openMediaBrowser();
            });
            awaitLayout(scene,a->a.mediaImportWindow.content);
            scene.onActivity(a->{assertStatus(a,"completed",0,"No files selected.",false,states);a.mediaImportWindow.close();});
        }
        writeReceipt("v1513-accessibility-import-status.json",json("states",states,"captures",captures,"checks",json(
            "selection_uncommitted",true,"cancel_retains_selection",true,"done_imports_once",true,
            "no_timeline_insertion",true,"private_copies",true,"polite_status",true)));
    }

    // Focus enumeration depends on the native root's current touch mode even
    // when requesting FOCUSABLES_ALL. Enter keyboard mode for this structural
    // audit and restore the original mode before any actual input test.
    private void auditKeyboardTargets(ActivityScenario<EditorActivity> scene,
            Function<EditorActivity,View> find,java.util.function.Consumer<EditorActivity> audit)throws Exception{
        boolean[] wasTouch={false};
        scene.onActivity(a->wasTouch[0]=a.getWindow().getDecorView().isInTouchMode());
        h.inst.setInTouchMode(false);
        try{
            awaitLayout(scene,a->a.getWindow().getDecorView().isInTouchMode()?null:find.apply(a));
            scene.onActivity(a->{
                assertFalse("Audit the native keyboard traversal in keyboard mode",a.getWindow().getDecorView().isInTouchMode());
                audit.accept(a);
            });
        }finally{
            h.inst.setInTouchMode(wasTouch[0]);
        }
        awaitLayout(scene,a->a.getWindow().getDecorView().isInTouchMode()==wasTouch[0]?find.apply(a):null);
    }

    private static int auditWrappers(EditorActivity a,boolean filters,float[] minimum){
        ArrayList<PhoneActionView> actions=new ArrayList<>();collectActions(a.inspector,actions);
        ArrayList<Rect> occupied=new ArrayList<>();float font=a.getResources().getConfiguration().fontScale;
        int enabled=0,disabled=0;
        for(PhoneActionView action:actions){
            if(action.isEnabled())enabled++;else disabled++;
            assertTarget(a,action);minimum[0]=Math.min(minimum[0],action.getHeight()/a.getResources().getDisplayMetrics().density);
            String label=String.valueOf(action.getContentDescription());
            int painted=filters?(label.startsWith("Filter ")||label.equals("Text settings"))?36:34:label.startsWith("Media Settings:")||label.equals("More footage tools")?32:40;
            int oldTarget=a.dp(Math.max(44,44*font));
            assertEquals("Compact artwork keeps its established height: "+label,Math.min(oldTarget-a.dp(4),a.dp(painted*font)),action.text.getHeight());
            assertTrue("Painted frame remains inside the full target",bounds(action).contains(bounds(action.text)));
            Rect current=bounds(action);for(Rect other:occupied)assertFalse("Native action targets do not overlap",Rect.intersects(current,other));occupied.add(current);
        }
        assertTrue("The fixture includes actionable keyboard stops",enabled>0);
        if(!filters)assertTrue("The initial layer fixture includes disabled actions too",disabled>0);
        return actions.size();
    }
    private static void collectActions(View root,ArrayList<PhoneActionView> into){
        if(root.getVisibility()!=View.VISIBLE)return;
        if(root instanceof PhoneActionView){into.add((PhoneActionView)root);return;}
        if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++)collectActions(((ViewGroup)root).getChildAt(i),into);
    }
    private static void assertTarget(EditorActivity a,View action){
        assertTrue("Phone target width is at least 48dp",action.getWidth()>=a.dp(48));
        assertTrue("Phone target height is at least 48dp",action.getHeight()>=a.dp(48));
        assertTrue("Actual target remains actionable and keyboard focusable",action.isClickable()&&action.isFocusable());
        if(action instanceof PhoneActionView){
            PhoneActionView wrapper=(PhoneActionView)action;
            assertFalse("Decorative artwork is not a second keyboard target",wrapper.text.isFocusable());
            assertFalse("A touch click must not be consumed requesting focus",wrapper.isFocusableInTouchMode());
            assertEquals("Decorative descendants cannot enter traversal",ViewGroup.FOCUS_BLOCK_DESCENDANTS,wrapper.getDescendantFocusability());
            assertFalse("Focus enumeration requires actual keyboard mode",wrapper.isInTouchMode());
            ArrayList<View> focusStops=new ArrayList<>();
            wrapper.addFocusables(focusStops,View.FOCUS_FORWARD,View.FOCUSABLES_ALL);
            assertEquals("Artwork and wrapper share enabled state",wrapper.isEnabled(),wrapper.text.isEnabled());
            // Android excludes disabled views even from FOCUSABLES_ALL.
            // Run 584's VF....C.. state lacks the enabled E flag. Keep an
            // exact singleton for enabled actions and require no focus stop
            // (including decorative descendants) for disabled actions.
            if(wrapper.isEnabled()){
                assertEquals("Exactly one focus stop per enabled visible action",
                        java.util.Collections.singletonList(wrapper),focusStops);
            }else{
                assertEquals("Disabled visible actions cannot capture keyboard focus",
                        java.util.Collections.emptyList(),focusStops);
            }
        }
    }
    // Query the actual interactive window stack off the app thread. The
    // foreground application's insets alone missed a real Taskbar window.
    private int[][] higherWindows(){
        java.util.List<AccessibilityWindowInfo> windows=h.inst.getUiAutomation().getWindows();
        try{
            int appLayer=Integer.MIN_VALUE;
            for(AccessibilityWindowInfo window:windows){
                if(window.getType()!=AccessibilityWindowInfo.TYPE_APPLICATION||!window.isFocused())continue;
                AccessibilityNodeInfo root=window.getRoot();
                if(root!=null){
                    try{if(root.getPackageName()!=null&&context.getPackageName().contentEquals(root.getPackageName()))appLayer=window.getLayer();}
                    finally{root.recycle();}
                }
            }
            if(appLayer==Integer.MIN_VALUE)return null;
            ArrayList<int[]> blockers=new ArrayList<>();
            for(AccessibilityWindowInfo window:windows){
                if(window.getLayer()<=appLayer)continue;
                Rect bounds=new Rect();window.getBoundsInScreen(bounds);
                if(!bounds.isEmpty())blockers.add(new int[]{bounds.left,bounds.top,bounds.right,bounds.bottom});
            }
            return blockers.toArray(new int[0][]);
        }finally{for(AccessibilityWindowInfo window:windows)window.recycle();}
    }

    private void activateEdge(ActivityScenario<EditorActivity> scene,Function<EditorActivity,View> find,int source)throws Exception{
        reveal(scene,find);float[] point=new float[2];
        // The first cold launch may have a measured drawer while the splash window is
        // still exiting or the drawer's restored scroll position is being applied. Inject
        // just one DOWN/UP, one dp from the edge, after that exact hit box is presented.
        long deadline=SystemClock.elapsedRealtime()+10000;
        boolean[] settled={false};NativeHitStability stability=new NativeHitStability(2,500);
        String lastNativeDump=null;String[] lastHitState={"No complete routing sample"};
        String editor=context.getPackageName()+"/"+EditorActivity.class.getName();
        do{
            Rect[] prior={null};View[] observed={null};CountDownLatch shown=new CountDownLatch(1);
            scene.onActivity(a->{
                View target=find.apply(a);
                if(target==null){stability.reset();return;}
                observed[0]=target;prior[0]=bounds(target);
                View root=target.getRootView();
                root.getViewTreeObserver().registerFrameCommitCallback(
                        ()->root.postOnAnimation(()->root.postOnAnimation(shown::countDown)));
                root.invalidate();
            });
            if(observed[0]==null){Thread.sleep(16);continue;}
            assertTrue("Phone action did not reach the display",shown.await(5,TimeUnit.SECONDS));
            int[][] accessibility=higherWindows();
            // CI591's InputDispatcher observed a Taskbar target which the
            // prior accessibility-only precondition did not reject.
            // InputDispatcher's independent native z-order and real touch regions
            // must agree before the original bottom-edge pointer can be injected.
            String nativeDump=h.shell("dumpsys input");
            lastNativeDump=nativeDump;
            NativeDispatcherWindows dispatch=NativeDispatcherWindows.parse(nativeDump,editor,0);
            if(accessibility==null||dispatch==null){
                android.util.Log.i("BC1DeviceTest","Native hit snapshot unavailable: accessibility="+(accessibility!=null)+" dispatcher="+(dispatch!=null));
                if(dispatch==null)for(String line:nativeDump.split("\\R")){
                    if(line.contains("name=")&&(line.contains(editor)||line.contains(" Taskbar")))
                        android.util.Log.i("BC1DeviceTest","Relevant native window: "+line.trim());
                }
                stability.reset();Thread.sleep(50);continue;
            }
            int[][] blockers=dispatch.combine(accessibility);
            scene.onActivity(a->{
                View target=find.apply(a);
                if(target==null||target!=observed[0]){stability.reset();return;}
                Rect current=bounds(target),safe=new Rect();
                target.getRootView().getWindowVisibleDisplayFrame(safe);
                WindowInsets insets=target.getRootWindowInsets();
                if(insets!=null){
                    android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                    View root=target.getRootView();int[] xy=new int[2];root.getLocationOnScreen(xy);
                    if(!safe.intersect(xy[0]+bars.left,xy[1]+bars.top,xy[0]+root.getWidth()-bars.right,xy[1]+root.getHeight()-bars.bottom))safe.setEmpty();
                }
                boolean ready=target.hasWindowFocus()&&target.isShown()&&!target.isLayoutRequested()
                        &&!target.getRootView().isLayoutRequested()&&prior[0].equals(current)&&target.isEnabled()
                        &&dispatch.containsTarget(current.left,current.top,current.right,current.bottom);
                int obscured=NativeHitStability.obscuredBottom(current.left,current.top,current.right,current.bottom,blockers);
                lastHitState[0]="target="+current+" safe="+safe+" ready="+ready+" covered="+obscured
                        +" nativeApp="+java.util.Arrays.deepToString(dispatch.appRegion)
                        +" nativeBlockers="+java.util.Arrays.deepToString(dispatch.blockers)
                        +" accessibilityBlockers="+java.util.Arrays.deepToString(accessibility);
                if(obscured>0){
                    stability.reset();
                    // Reveal the *same whole target*, including the original
                    // one-dp bottom-edge hit point. Never retry a delivered tap.
                    target.requestRectangleOnScreen(new Rect(0,0,target.getWidth(),
                            target.getHeight()+obscured+a.dp(2)),true);
                    android.util.Log.i("BC1DeviceTest","Waiting for unobscured native hit: "+current+" covered="+obscured);
                    return;
                }
                if(!stability.observe(target,ready,current.left,current.top,current.right,current.bottom,
                        safe.left,safe.top,safe.right,safe.bottom,blockers))return;
                Rect visible=fullyVisible(target);
                point[0]=visible.exactCenterX();point[1]=visible.bottom-a.dp(1);settled[0]=true;
            });
            if(settled[0]){
                // One final independent native snapshot immediately before the
                // first injection. No retry is ever allowed after a DOWN.
                NativeDispatcherWindows last=NativeDispatcherWindows.parse(h.shell("dumpsys input"),editor,0);
                Rect hit=prior[0];
                if(last==null||!last.containsTarget(hit.left,hit.top,hit.right,hit.bottom)
                        ||NativeHitStability.obscuredBottom(hit.left,hit.top,hit.right,hit.bottom,last.blockers)>0){
                    settled[0]=false;stability.reset();
                }else scene.onActivity(a->{
                    View target=find.apply(a);
                    if(target!=observed[0]||!target.hasWindowFocus()||!target.isShown()
                            ||!target.isEnabled()||target.isLayoutRequested()||!hit.equals(bounds(target))){
                        settled[0]=false;stability.reset();
                    }
                });
            }
            if(!settled[0])Thread.sleep(50);
        }while(!settled[0]&&SystemClock.elapsedRealtime()<deadline);
        if(!settled[0]){
            android.util.Log.i("BC1DeviceTest","Last native hit state: "+lastHitState[0]);
            // Save the real native routing section from the failed fixture.
            // A focused-window name alone cannot diagnose a missing window list.
            java.io.File qa=new java.io.File(context.getFilesDir(),"qa");
            if(qa.isDirectory()||qa.mkdirs())
                java.nio.file.Files.write(new java.io.File(qa,"part2-native-hit-routing.txt").toPath(),
                        NativeDispatcherWindows.routingEvidence(lastNativeDump).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        assertTrue("Phone action must have stable unobscured InputDispatcher hit bounds",settled[0]);
        android.util.Log.i("BC1DeviceTest","Injecting one native edge pointer at "+point[0]+","+point[1]+" source="+source);
        // Observe actual arrival without substituting a click, consuming any
        // event, or altering the view's handlers. A Taskbar ACTION_OUTSIDE
        // rejection alone cannot establish whether the editor got the tap.
        android.view.Window.Callback[] original={null},observer={null};
        java.util.concurrent.atomic.AtomicInteger downs=new java.util.concurrent.atomic.AtomicInteger(),
                ups=new java.util.concurrent.atomic.AtomicInteger();
        scene.onActivity(a->{
            original[0]=a.getWindow().getCallback();
            observer[0]=(android.view.Window.Callback)java.lang.reflect.Proxy.newProxyInstance(
                    android.view.Window.Callback.class.getClassLoader(),
                    new Class<?>[]{android.view.Window.Callback.class},(proxy,method,args)->{
                        MotionEvent motion="dispatchTouchEvent".equals(method.getName())?(MotionEvent)args[0]:null;
                        if(motion!=null){
                            int action=motion.getActionMasked();
                            if(action==MotionEvent.ACTION_DOWN)downs.incrementAndGet();
                            if(action==MotionEvent.ACTION_UP)ups.incrementAndGet();
                            android.util.Log.i("BC1DeviceTest","Native editor arrival action="+action+
                                    " raw="+motion.getRawX()+","+motion.getRawY()+" source="+motion.getSource());
                        }
                        try{return method.invoke(original[0],args);}
                        catch(java.lang.reflect.InvocationTargetException e){throw e.getCause();}
                    });
            a.getWindow().setCallback(observer[0]);
        });
        try{
            long down=SystemClock.uptimeMillis();
            for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
                MotionEvent.PointerProperties pointer=new MotionEvent.PointerProperties();pointer.id=0;
                pointer.toolType=source==InputDevice.SOURCE_MOUSE?MotionEvent.TOOL_TYPE_MOUSE:MotionEvent.TOOL_TYPE_FINGER;
                MotionEvent.PointerCoords coordinate=new MotionEvent.PointerCoords();coordinate.x=point[0];coordinate.y=point[1];coordinate.pressure=action==MotionEvent.ACTION_UP?0:1;coordinate.size=1;
                MotionEvent event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,1,new MotionEvent.PointerProperties[]{pointer},new MotionEvent.PointerCoords[]{coordinate},0,
                    source==InputDevice.SOURCE_MOUSE&&action==MotionEvent.ACTION_DOWN?MotionEvent.BUTTON_PRIMARY:0,1,1,0,0,source,0);
                try{h.inst.sendPointerSync(event);}finally{event.recycle();}
            }
            h.inst.waitForIdleSync();
        }finally{
            scene.onActivity(a->{if(a.getWindow().getCallback()==observer[0])a.getWindow().setCallback(original[0]);});
        }
        assertEquals("One native DOWN arrived at the editor",1,downs.get());
        assertEquals("One native UP arrived at the editor",1,ups.get());
    }
    private void activateKeyboard(ActivityScenario<EditorActivity> scene,Function<EditorActivity,View> find)throws Exception{
        reveal(scene,find);h.inst.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB);h.inst.waitForIdleSync();
        // TAB changes Android touch mode. A local requestFocus immediately after TAB
        // is not proof the same native window/target receives the activation: run 583
        // had queued touch-mode events and a taskbar transition at this point.
        long deadline=SystemClock.elapsedRealtime()+10000;
        PresentedLayoutStability focusReady=new PresentedLayoutStability(2);
        boolean[] requested={false},settled={false};
        do{
            h.inst.waitForIdleSync();
            View[] observed={null};Rect[] prior={null};CountDownLatch committed=new CountDownLatch(1);
            scene.onActivity(a->{
                View target=find.apply(a);
                if(target==null||!target.hasWindowFocus()||target.isInTouchMode()||!target.isShown()
                        ||!target.isEnabled()||target.isLayoutRequested()){
                    focusReady.reset();return;
                }
                if(!requested[0]){
                    assertTrue("Native focus can reach the actual action",target.requestFocus());
                    assertSame(target,a.getCurrentFocus());
                    requested[0]=true;
                }
                observed[0]=target;prior[0]=bounds(target);View root=target.getRootView();
                root.getViewTreeObserver().registerFrameCommitCallback(
                        ()->root.postOnAnimation(()->root.postOnAnimation(committed::countDown)));
                root.invalidate();
            });
            if(observed[0]==null){Thread.sleep(50);continue;}
            if(!committed.await(5,TimeUnit.SECONDS)){focusReady.reset();continue;}
            boolean nativeWindow=higherWindows()!=null;
            scene.onActivity(a->{
                View target=find.apply(a);Rect current=target==null?null:bounds(target);
                boolean focused=target==observed[0]&&nativeWindow&&target.hasWindowFocus()
                        &&!target.isInTouchMode()&&target.isShown()&&target.isEnabled()
                        &&target.isAttachedToWindow()&&!target.isLayoutRequested()
                        &&target==a.getCurrentFocus()&&prior[0].equals(current);
                settled[0]=focusReady.observe(target,focused,current==null?0:current.left,current==null?0:current.top,
                        current==null?0:current.right,current==null?0:current.bottom);
            });
            if(!settled[0])Thread.sleep(50);
        }while(!settled[0]&&SystemClock.elapsedRealtime()<deadline);
        assertTrue("Native keyboard target retains focus across two committed frames",settled[0]);
        // One real activation. Never substitute performClick or retry a delivered key.
        h.inst.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_CENTER);h.inst.waitForIdleSync();
    }
    private void reveal(ActivityScenario<EditorActivity> scene,Function<EditorActivity,View> find)throws Exception{
        awaitLayout(scene,find);
        scene.onActivity(a->{View target=find.apply(a);target.requestRectangleOnScreen(new Rect(0,0,target.getWidth(),target.getHeight()),true);});
        awaitLayout(scene,find);
    }

    private static void assertStatus(EditorActivity a,String phase,int count,String status,boolean enabled,JSONArray observations){
        MediaImportWindow window=a.mediaImportWindow;assertTrue(window.showing());assertEquals(count,window.selection.size());
        assertEquals(count+" selected",window.selectedCount.getText().toString());assertEquals(status,window.status.getText().toString());
        assertEquals(enabled,window.done.isEnabled());
        String countDescription="Selected media count: "+count+" selected",statusDescription="Media import status: "+status;
        AccessibilityNodeInfo selected=window.selectedCount.createAccessibilityNodeInfo(),state=window.status.createAccessibilityNodeInfo(),done=window.done.createAccessibilityNodeInfo();
        try{
            assertEquals("Accessibility receives the current count",countDescription,String.valueOf(selected.getContentDescription()));
            assertEquals("Accessibility receives the current import state",statusDescription,String.valueOf(state.getContentDescription()));
            assertEquals(View.ACCESSIBILITY_LIVE_REGION_POLITE,state.getLiveRegion());assertEquals(enabled,done.isEnabled());
        }finally{selected.recycle();state.recycle();done.recycle();}
        observations.put(json("phase",phase,"selected_count",count,"count_description",countDescription,"status_description",statusDescription,
            "status_live_region",window.status.getAccessibilityLiveRegion(),"done_enabled",enabled));
    }
    private static void unchanged(EditorActivity a,String document,int[] history){
        assertEquals("Navigation/selection leaves the project untouched",document,PortraitWorkspaceTest.document(a.project));
        assertEquals("Undo is unchanged before confirmed editing",history[0],a.undo.size());assertEquals("Redo is unchanged",history[1],a.redo.size());
    }
    private static void assertTimelineEmpty(EditorActivity a){assertTrue(a.project.clips.isEmpty());assertTrue(a.project.overlays.isEmpty());assertNull(a.project.music);}
    private static Rect bounds(View view){int[] xy=new int[2];view.getLocationOnScreen(xy);return new Rect(xy[0],xy[1],xy[0]+view.getWidth(),xy[1]+view.getHeight());}
    private static Rect fullyVisible(View view){Rect visible=new Rect();assertTrue("Action is visible",view.getGlobalVisibleRect(visible));assertEquals("Complete target is reachable",bounds(view),visible);return visible;}

    private void awaitLayout(ActivityScenario<EditorActivity> scene,Function<EditorActivity,View> find)throws Exception{
        long deadline=SystemClock.elapsedRealtime()+10000;boolean[] ready={false};
        PresentedLayoutStability stability=new PresentedLayoutStability(2);
        do{
            h.inst.waitForIdleSync();View[] observed={null};Rect[] prior={null};CountDownLatch committed=new CountDownLatch(1);
            scene.onActivity(a->{
                View view=find.apply(a);
                if(view==null){stability.reset();return;}
                observed[0]=view;prior[0]=bounds(view);View root=view.getRootView();
                root.getViewTreeObserver().registerFrameCommitCallback(
                        ()->root.postOnAnimation(()->root.postOnAnimation(committed::countDown)));
                root.invalidate();
            });
            if(observed[0]==null){Thread.sleep(50);continue;}
            if(!committed.await(5,TimeUnit.SECONDS)){stability.reset();continue;}
            scene.onActivity(a->{
                View view=find.apply(a);Rect current=view==null?null:bounds(view);
                boolean presented=view==observed[0]&&view.isAttachedToWindow()&&view.isShown()
                        &&view.hasWindowFocus()&&view.getWidth()>0&&view.getHeight()>0
                        &&!view.isLayoutRequested()&&prior[0].equals(current);
                ready[0]=stability.observe(view,presented,current==null?0:current.left,current==null?0:current.top,
                        current==null?0:current.right,current==null?0:current.bottom);
            });
            if(ready[0])return;Thread.sleep(50);
        }while(SystemClock.elapsedRealtime()<deadline);
        scene.onActivity(a->{
            View view=find.apply(a);
            android.util.Log.e("BC1DeviceTest","Native layout timeout panel="+a.panels.title()+" catalog="+a.effectCatalog.showing+
                    " focus="+a.hasWindowFocus()+" view="+(view==null?"absent":bounds(view)+" shown="+view.isShown()+" requested="+view.isLayoutRequested()));
        });
        fail("Native accessibility test surface did not finish layout");
    }
    private JSONObject capture(ActivityScenario<EditorActivity> scene,String name,Function<EditorActivity,View> find)throws Exception{
        awaitLayout(scene,find);CountDownLatch presented=new CountDownLatch(1);View[] root={null};
        scene.onActivity(a->{root[0]=find.apply(a);root[0].getViewTreeObserver().registerFrameCommitCallback(()->root[0].postOnAnimation(()->root[0].postOnAnimation(presented::countDown)));root[0].invalidate();});
        assertTrue("The real native surface presented before capture",presented.await(5,TimeUnit.SECONDS));h.capture(name);
        File file=new File(qaDirectory(),name+".png");BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeFile(file.getAbsolutePath(),bounds);
        assertTrue(bounds.outWidth>0&&bounds.outHeight>0);return json("filename",file.getName(),"sha256",sha256(file),"width_px",bounds.outWidth,"height_px",bounds.outHeight);
    }
    private void waitImport(ActivityScenario<EditorActivity> scene)throws Exception{
        long deadline=SystemClock.elapsedRealtime()+20000;boolean[] complete={false};
        do{scene.onActivity(a->complete[0]=!a.importing&&!a.mediaImportWindow.submitting);if(complete[0]){h.inst.waitForIdleSync();return;}Thread.sleep(50);}while(SystemClock.elapsedRealtime()<deadline);
        fail("Confirmed native import did not complete");
    }
    private void configurePhone(float font)throws Exception{
        h.shell("wm size 768x1664");h.shell("wm density 320");h.shell("settings put system font_scale "+font);
        long deadline=SystemClock.elapsedRealtime()+15000;
        while(SystemClock.elapsedRealtime()<deadline){Configuration config=context.getResources().getConfiguration();if(config.screenWidthDp==384&&config.screenHeightDp==832&&config.densityDpi==320&&Math.abs(config.fontScale-font)<.001f){h.inst.getUiAutomation().waitForIdle(300,5000);return;}Thread.sleep(50);}
        fail("The requested phone/font configuration did not settle");
    }
    private EditProject fixture(boolean withClip)throws Exception{
        EditProject project=fixtures.track(new EditProject());project.name="Accessibility polish QC";
        if(withClip){File image=image("accessibility-phone-",0xff347990);EditProject.Clip clip=new EditProject.Clip();clip.image=true;clip.name="Phone fixture";clip.uri=Uri.fromFile(image).toString();clip.outMs=clip.sourceDurationMs=4000;project.clips.add(clip);}
        new ProjectStore(context).save(project);
        context.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",project.id).putString("mode","PHONE")
            .putBoolean("ui-locked",false).putBoolean("reduced-motion",true).putInt("workspace-focus",0).putInt("portrait-workspace-focus",0).commit();return project;
    }
    private File image(String prefix,int color)throws Exception{
        File file=File.createTempFile(prefix,".png",context.getCacheDir());sources.add(file);Bitmap bitmap=Bitmap.createBitmap(320,180,Bitmap.Config.ARGB_8888);bitmap.eraseColor(color);
        try(FileOutputStream output=new FileOutputStream(file)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,output));}finally{bitmap.recycle();}return file;
    }
    private File qaDirectory(){File directory=new File(context.getFilesDir(),"qa");assertTrue(directory.isDirectory()||directory.mkdirs());return directory;}
    private void writeReceipt(String name,JSONObject report)throws Exception{
        report.put("schema_version",1).put("result","PASS").put("environment","Android emulator").put("physical_device_tested",false)
            .put("package",context.getPackageName()).put("version_code",ReleaseNotes.versionCode(context));
        try(FileOutputStream output=new FileOutputStream(new File(qaDirectory(),name))){output.write(report.toString(2).getBytes(StandardCharsets.UTF_8));}
    }
    private static JSONObject json(Object...entries){try{JSONObject result=new JSONObject();for(int i=0;i<entries.length;i+=2)result.put((String)entries[i],entries[i+1]);return result;}catch(Exception error){throw new AssertionError(error);}}
    private static String sha256(File file)throws Exception{
        MessageDigest digest=MessageDigest.getInstance("SHA-256");try(FileInputStream input=new FileInputStream(file)){byte[] buffer=new byte[65536];int count;while((count=input.read(buffer))!=-1)digest.update(buffer,0,count);}
        StringBuilder result=new StringBuilder();for(byte value:digest.digest())result.append(String.format(java.util.Locale.ROOT,"%02x",value&255));return result.toString();
    }
    /** Hold the real copier queue so the actual in-progress state can be inspected deterministically. */
    private static final class CopyBarrier implements AutoCloseable {
        private final CountDownLatch release=new CountDownLatch(1);
        private final Future<?> future;
        CopyBarrier()throws Exception{
            Field field=MediaPoolImport.class.getDeclaredField("COPIER");field.setAccessible(true);ExecutorService copier=(ExecutorService)field.get(null);CountDownLatch entered=new CountDownLatch(1);
            future=copier.submit(()->{entered.countDown();try{if(!release.await(30,TimeUnit.SECONDS))throw new AssertionError("Import barrier timed out");}catch(InterruptedException error){Thread.currentThread().interrupt();throw new AssertionError(error);}});
            assertTrue("Real importer queue barrier is active",entered.await(10,TimeUnit.SECONDS));
        }
        void release(){release.countDown();}
        @Override public void close()throws Exception{release();future.get(10,TimeUnit.SECONDS);}
    }
}
