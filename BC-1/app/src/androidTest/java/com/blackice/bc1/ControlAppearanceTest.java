package com.blackice.bc1;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.text.Layout;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.view.inspector.WindowInspector;
import android.widget.ListView;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.ExportService;
import com.blackice.bc1.editor.ProjectStore;
import com.blackice.bc1.editor.ShapeCatalog;
import com.blackice.bc1.menu.MenuScreenFactory;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Real input, native frame commits and the same saved pixels for every shared control state. */
@RunWith(AndroidJUnit4.class)
public final class ControlAppearanceTest {
    private static final JSONArray observations=new JSONArray();
    // TooltipPopup's above-sub-panel type; its named platform constant is hidden from the SDK.
    private static final int TOOLTIP_WINDOW_TYPE=WindowManager.LayoutParams.FIRST_SUB_WINDOW+5;
    private final WorkspaceV2Test h=new WorkspaceV2Test();
    private Context context;
    private ProjectFixtureScope fixtures;
    private String oldSize,oldDensity,oldFont;
    private Boolean oldTouchMode;

    @Before public void preserveState()throws Exception{
        context=h.inst.getTargetContext();
        fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS,DynamicWorkspace.PREFS,ReleaseNotes.PREFS,
            "keyboard-shortcuts",MenuScreenFactory.CONTROL_PREFS,ExportService.PREFS);
        oldSize=h.override(h.shell("wm size"));oldDensity=h.override(h.shell("wm density"));
        oldFont=h.shell("settings get system font_scale").trim();
        context.getSharedPreferences(ReleaseNotes.PREFS,0).edit().putLong(ReleaseNotes.ACK,ReleaseNotes.versionCode(context)).commit();
        h.shell("wm size 824x1784");h.shell("wm density 320");h.shell("settings put system font_scale 1.0");
        assertEquals("WindowManager must apply the requested control test display","824x1784",h.override(h.shell("wm size")));
        assertEquals("WindowManager must apply the control test density","320",h.override(h.shell("wm density")));
        long deadline=SystemClock.elapsedRealtime()+15000;
        while(SystemClock.elapsedRealtime()<deadline){
            Configuration config=context.getResources().getConfiguration();
            if(config.screenWidthDp==412&&config.densityDpi==320&&Math.abs(config.fontScale-1f)<.001f)break;
            Thread.sleep(50);
        }
        Configuration config=context.getResources().getConfiguration();
        assertEquals(412,config.screenWidthDp);assertEquals(320,config.densityDpi);assertEquals(1f,config.fontScale,.001f);
        EditProject project=fixtures.track(new EditProject());project.name="Control appearance QC";project.setCanvasRatio("16:9");
        EditProject.Overlay shape=ShapeCatalog.create(14,0);shape.endMs=8000;shape.color=0xFF40BFFF;shape.scale=.5f;shape.locked=true;project.overlays.add(shape);
        new ProjectStore(context).save(project);
        context.getSharedPreferences(DynamicWorkspace.PREFS,0).edit().clear().commit();
        context.getSharedPreferences(MenuScreenFactory.CONTROL_PREFS,0).edit().clear().commit();Shortcuts.prefs(context).edit().clear().commit();
        context.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",project.id).putString("mode","PHONE")
            .putBoolean("ui-locked",false).putBoolean("reduced-motion",true).putInt("workspace-focus",0).putInt("portrait-workspace-focus",0).commit();
    }

    @After public void restoreState()throws Exception{
        try{writeReceipt();}
        finally{
            try{if(oldTouchMode!=null)h.inst.setInTouchMode(oldTouchMode);
                h.shell("wm size "+oldSize);h.shell("wm density "+oldDensity);
                h.shell("settings "+("null".equals(oldFont)?"delete system font_scale":"put system font_scale "+oldFont));}
            finally{if(fixtures!=null)fixtures.close();}
        }
    }

    @Test public void nativeFocusHoverPressAndDisabledControlsRetainReadableGeometry()throws Exception{
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);scene.onActivity(a->{oldTouchMode=a.getWindow().getDecorView().isInTouchMode();a.selectOverlay(0);a.panels.reset();a.renderInspector();});
            h.inst.setInTouchMode(true);awaitNoAppToasts();
            View[] window=new View[1];
            scene.onActivity(a->window[0]=a.getWindow().getDecorView());
            Control disabled=awaitInitialDisabledControl(scene,window[0]);
            hover(disabled);
            capture("disabled","Native mouse hover over the locked layer’s Effects action",window[0],expect(disabled,"disabled",BlackIceTheme.CONTROL_FILL,BlackIceTheme.CONTROL_DISABLED_BORDER));
            movePointerAway();

            scene.onActivity(a->a.settingsPanel());h.inst.waitForIdleSync();scene.onActivity(a->window[0]=a.settingsDialog.getWindow().getDecorView());awaitFrame(window[0]);
            Control[] buttons=new Control[2];
            scene.onActivity(a->{TextView first=WorkspaceV2Test.text(window[0],"Project Settings"),second=WorkspaceV2Test.startsWith(window[0],"Preview resolution (short edge)");
                assertNotNull(first);assertNotNull(second);buttons[0]=new Control(first,first);buttons[1]=new Control(second,second);});
            capture("idle","Native touch mode before pointer or keyboard interaction",window[0],idle(buttons[0]),idle(buttons[1]));

            scene.onActivity(a->{assertTrue(buttons[0].input.requestFocusFromTouch());assertSame("The native forward focus route reaches the next settings action",buttons[1].input,buttons[0].input.focusSearch(View.FOCUS_FORWARD));});
            h.inst.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB);
            scene.onActivity(a->{assertFalse("Keyboard navigation releases the prior focus",buttons[0].input.isFocused());assertTrue("Tab transfers actual native focus",buttons[1].input.isFocused());});
            capture("focused","Native Tab key moves focus from Project Settings to Preview resolution",window[0],idle(buttons[0]),expect(buttons[1],"focused",BlackIceTheme.CONTROL_FILL,BlackIceTheme.ICE));

            hover(buttons[0]);
            capture("hovered","Injected native mouse hover enters Project Settings",window[0],expect(buttons[0],"hovered",BlackIceTheme.CONTROL_HOVER_FILL,BlackIceTheme.ICE));
            long down=SystemClock.uptimeMillis();float[] point=pointerPoint(buttons[0]);
            mouse(down,MotionEvent.ACTION_DOWN,point[0],point[1],MotionEvent.BUTTON_PRIMARY);
            try{
                awaitPressed(buttons[0]);
                capture("pressed","Injected native primary mouse button held before cancellation",window[0],expect(buttons[0],"pressed",BlackIceTheme.CONTROL_PRESSED_FILL,BlackIceTheme.TEXT));
            }finally{mouse(down,MotionEvent.ACTION_CANCEL,point[0],point[1],0);movePointerAway();}
            // A slow held-press capture can open Android's long-click tooltip, which survives CANCEL.
            h.inst.sendKeyDownUpSync(KeyEvent.KEYCODE_SHIFT_LEFT);
            h.inst.setInTouchMode(true);
            awaitNoTooltipWindows(window[0]);
            // Detaching the popup does not retire its compositor buffer. Keep the
            // actual native pixels/geometry assertions, but wait for presentation.
            awaitNoAppToasts();
            capture("restored","Native pointer cancel/exit, Shift tooltip dismissal and touch mode restore the resting controls",window[0],idle(buttons[0]),idle(buttons[1]));
            scene.onActivity(a->{assertTrue("Cancelled press keeps the existing Settings window",a.settingsDialog.isShowing());assertEquals("Cancelled press never changes the project",1,a.project.overlays.size());a.settingsDialog.dismiss();});
        }
    }

    @Test public void transientSurfaceFenceRejectsRetiredWindowsAndLateToasts()throws Exception{
        // Synthetic service records test the readiness predicate, not the native pixels.
        // Actual toast and tooltip captures above and in TemplateConsistencyTest remain mandatory.
        String pkg=context.getPackageName(),clear="Current Notification Manager state:\n",
            app=pkg+"/com.blackice.bc1.EditorActivity#71\nStatusBar#12\n",
            queued=clear+" Toast Queue:\n TextToastRecord{1 "+pkg+"}\n\n";
        assertNull(NativeTransientSurfaceFence.blocker(clear,app,clear,pkg));
        assertNotNull(NativeTransientSurfaceFence.blocker(queued,app,clear,pkg));
        assertNotNull(NativeTransientSurfaceFence.blocker(clear,app,queued,pkg));
        assertNotNull(NativeTransientSurfaceFence.blocker(clear,app+"Toast#92\n",clear,pkg));
        assertNotNull(NativeTransientSurfaceFence.blocker(clear,app+"VRI[Tooltip]#95(BLAST)\n",clear,pkg));
        assertNotNull(NativeTransientSurfaceFence.blocker(clear,app+"Surface(name=112 Toast)/@3 - animation-leash of window_animation#99\n",clear,pkg));
        assertNotNull(NativeTransientSurfaceFence.blocker(clear,"Permission Denial",clear,pkg));
        assertNotNull(NativeTransientSurfaceFence.blocker(clear,"StatusBar#12\n",clear,pkg));
        assertNotNull(NativeTransientSurfaceFence.blocker(clear,app,"Permission Denial",pkg));
        assertNotNull(NativeTransientSurfaceFence.blocker(clear+" Toast Queue:\n unknown format\n",app,clear,pkg));
        assertNull(NativeTransientSurfaceFence.blocker(clear,app+"TooltipTestActivity#2\nToastPreview#4\n",clear,pkg));

        NativeTransientSurfaceFence.QuietWindow quiet=new NativeTransientSurfaceFence.QuietWindow();
        assertFalse(quiet.observe(0,null));assertFalse(quiet.observe(750,null)); // not enough samples
        assertTrue(quiet.observe(800,null));
        assertFalse(quiet.observe(850,"Tooltip compositor layer remains")); // reset, never reuse old quiet time
        assertFalse(quiet.observe(900,null));assertFalse(quiet.observe(1200,null));assertTrue(quiet.observe(1650,null));

        // A retired WM window may still have a layer while its queue is empty.
        // Simulate the independently delayed compositor and then a second toast.
        long[] now={0};
        NativeTransientSurfaceFence.await(command->{
            if(command.endsWith("--list"))return app+(now[0]<1100?"VRI[Tooltip]#95\n":"");
            return now[0]>=1500&&now[0]<1800?queued:clear;
        },()->now[0],ms->now[0]+=ms,pkg,4000);
        assertTrue("The late queue resets the compositor quiet interval",now[0]>=2550);

        now[0]=0;
        try{
            NativeTransientSurfaceFence.await(command->command.endsWith("--list")?app+"Toast#92\n":clear,
                ()->now[0],ms->now[0]+=ms,pkg,2000);
            fail("A persistent compositor obstruction must fail, never bypass assertions");
        }catch(AssertionError e){
            assertTrue(e.getMessage().contains("Native transient surfaces"));
            assertTrue(now[0]>=2000);
        }
    }

    @Test public void nativeSelectionMovesAndRestoresItsRenderedHighlight()throws Exception{
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);scene.onActivity(a->{oldTouchMode=a.getWindow().getDecorView().isInTouchMode();a.projectSettingsDialog();});
            awaitNoAppToasts();View window=focusedProjectDialog();awaitFrame(window);ListView[] list=new ListView[1];
            h.inst.runOnMainSync(()->{list[0]=findList(window);assertNotNull("Production Project Settings retains its native choice list",list[0]);assertTrue(list[0].requestFocusFromTouch());});
            h.inst.sendKeyDownUpSync(KeyEvent.KEYCODE_MOVE_HOME);awaitFrame(window);Control[] rows=new Control[2];
            h.inst.runOnMainSync(()->{assertEquals(0,list[0].getFirstVisiblePosition());assertTrue(list[0].getChildCount()>=2);
                for(int i=0;i<rows.length;i++){assertTrue(list[0].getChildAt(i) instanceof TextView);TextView row=(TextView)list[0].getChildAt(i);rows[i]=new Control(row,row);}
                assertEquals(ListView.CHOICE_MODE_NONE,list[0].getChoiceMode());});
            String[] names={"selection-first","selection-second","selection-restored"};
            try{
                for(int step=0;step<3;step++){
                    int selected=step==1?1:0;
                    if(step>0)h.inst.sendKeyDownUpSync(step==1?KeyEvent.KEYCODE_DPAD_DOWN:KeyEvent.KEYCODE_DPAD_UP);
                    h.inst.runOnMainSync(()->{assertTrue("The native ListView owns focus",list[0].isFocused());assertEquals(selected,list[0].getSelectedItemPosition());
                        for(int i=0;i<rows.length;i++){assertSame("Native selection retains the same row",rows[i].input,list[0].getChildAt(i));assertEquals(i==selected,rows[i].input.isSelected());
                            assertFalse(rows[i].input.isPressed());assertFalse(rows[i].input.isFocused());}});
                    capture(names[step],step==0?"Native Home key selects the first row":step==1?"Native Down key moves selection to the second row":"Native Up key restores selection to the first row",window,
                        selected==0?selected(rows[0]):idle(rows[0]),selected==1?selected(rows[1]):idle(rows[1]));
                }
            }finally{h.inst.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK);}
        }
    }

    // The catalog worker changes display overrides between native tests. A single committed
    // frame can occur while WindowManager still applies the new stage/insets. Establish the
    // first geometry before injecting any input; never retry or re-baseline after an event.
    private Control awaitInitialDisabledControl(ActivityScenario<EditorActivity> scene,View window)throws Exception{
        long deadline=SystemClock.elapsedRealtime()+15000,stableSince=-1;
        String previous=null,last="No rendered control";
        View previousInput=null;
        do{
            awaitFrame(window);
            Control[] sample=new Control[1];String[] state=new String[1];boolean[] ready={false};
            scene.onActivity(a->{
                android.graphics.Point actual=new android.graphics.Point();a.getWindowManager().getDefaultDisplay().getRealSize(actual);
                assertEquals(824,actual.x);assertEquals(1784,actual.y);
                assertEquals(320,a.getResources().getDisplayMetrics().densityDpi);
                View input=WorkspaceV2Test.described(a.inspector,"Media Settings: Effects");
                if(!(input instanceof PhoneActionView)){state[0]="Disabled Effects action not presented";return;}
                assertFalse(input.isEnabled());
                TextView label=((PhoneActionView)input).text;
                state[0]=geometry(input)+"; label="+rect(label);
                Rect visible=new Rect();
                ready[0]=window.hasWindowFocus()&&input.isShown()&&label.isShown()&&input.getGlobalVisibleRect(visible)
                    &&!visible.isEmpty()&&!input.isLayoutRequested()&&!label.isLayoutRequested()&&!window.isLayoutRequested();
                if(ready[0])sample[0]=new Control(input,label);
            });
            long now=SystemClock.elapsedRealtime();last=state[0];
            if(!ready[0]||sample[0].input!=previousInput||!last.equals(previous)){stableSince=-1;}
            else if(stableSince<0)stableSince=now;
            else if(now-stableSince>=750)return sample[0];
            previous=last;previousInput=sample[0]==null?null:sample[0].input;
            Thread.sleep(50);
        }while(SystemClock.elapsedRealtime()<deadline);
        throw new AssertionError("Initial disabled control did not reach stable native geometry before input: "+last);
    }
    private static String geometry(View view){
        StringBuilder result=new StringBuilder();
        for(View v=view;v!=null;v=v.getParent() instanceof View?(View)v.getParent():null){
            result.append(v.getClass().getSimpleName()).append('=').append(rect(v))
                .append(" scroll=").append(v.getScrollX()).append(',').append(v.getScrollY()).append(';');
        }
        android.view.WindowInsets insets=view.getRootWindowInsets();
        if(insets!=null&&Build.VERSION.SDK_INT>=30)result.append(" insets=").append(insets.getInsets(android.view.WindowInsets.Type.systemBars()));
        return result.toString();
    }

    private static final class Control {
        final View input;final TextView label;final Rect bounds,labelBounds;final Drawable background;final String initialGeometry;
        Control(View input,TextView label){this.input=input;this.label=label;bounds=rect(input);labelBounds=rect(label);background=label.getBackground();initialGeometry=geometry(input);
            assertTrue("An actual production control uses the shared surface",background instanceof BlackIceTheme.CompactSurface);}
    }
    private static final class Expected {
        final Control control;final String state;final int fill,border;
        Expected(Control control,String state,int fill,int border){this.control=control;this.state=state;this.fill=fill;this.border=border;}
    }
    private static Expected expect(Control c,String state,int fill,int border){return new Expected(c,state,fill,border);}
    private static Expected idle(Control c){return expect(c,"idle",BlackIceTheme.CONTROL_FILL,BlackIceTheme.CONTROL_BORDER);}
    private static Expected selected(Control c){return expect(c,"selected",BlackIceTheme.CONTROL_SELECTED_FILL,BlackIceTheme.CONTROL_SELECTED_BORDER);}

    private void capture(String name,String event,View window,Expected... expected)throws Exception{
        awaitFrame(window);JSONObject record=new JSONObject().put("name",name).put("package",context.getPackageName()).put("version_code",ReleaseNotes.versionCode(context))
            .put("native_event",event).put("pixel_assertions_passed",false).put("same_bitmap_verified",false);
        JSONArray controls=new JSONArray();List<PixelAudit> audits=new ArrayList<>();
        h.inst.runOnMainSync(()->{try{for(Expected item:expected){PixelAudit audit=measure(item);audits.add(audit);controls.put(audit.record);}}catch(Exception error){throw new AssertionError(error);}});
        record.put("controls",controls);Bitmap image=h.inst.getUiAutomation().takeScreenshot();assertNotNull("Native screenshot is available",image);
        File file=new File(qaDirectory(),"v1513-control-"+name+".png");
        try{
            try(FileOutputStream output=new FileOutputStream(file)){assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,output));}
            record.put("capture",new JSONObject().put("filename",file.getName()).put("sha256",sha256(file)).put("width",image.getWidth()).put("height",image.getHeight()));
            observations.put(record);writeReceipt();
            for(PixelAudit audit:audits)audit.verify(image);
            record.put("pixel_assertions_passed",true).put("same_bitmap_verified",true);
        }finally{try{writeReceipt();}finally{image.recycle();}}
    }

    private static PixelAudit measure(Expected expected)throws Exception{
        Control control=expected.control;View input=control.input;TextView text=control.label;float density=text.getResources().getDisplayMetrics().density;
        assertEquals("Interaction never moves or resizes the native target; before="+control.initialGeometry+"; after="+geometry(input),control.bounds,rect(input));assertEquals(control.labelBounds,rect(text));
        assertSame("State transitions update the existing background",control.background,text.getBackground());
        assertEquals("Interaction never fades the whole control",1f,input.getAlpha(),.001f);assertEquals(1f,text.getAlpha(),.001f);
        assertTrue("The shared target width is at least 48dp",input.getWidth()>=48*density);assertTrue("The shared target height is at least 48dp",input.getHeight()>=48*density);
        fullyVisible(input);fullyVisible(text);completeText(text);
        String stateMessage="Native "+expected.state+" state for "+text.getText()+": enabled="+input.isEnabled()+", focused="+input.isFocused()
            +", hovered="+input.isHovered()+", pressed="+input.isPressed()+", selected="+input.isSelected();
        switch(expected.state){
            case "disabled":assertFalse(stateMessage+"; must be disabled",input.isEnabled());break;
            case "focused":assertTrue(stateMessage+"; must be enabled",input.isEnabled());assertTrue(stateMessage+"; must own focus",input.isFocused());assertFalse(stateMessage+"; must not be pressed",input.isPressed());break;
            case "hovered":assertTrue(stateMessage+"; must be enabled",input.isEnabled());assertTrue(stateMessage+"; must receive native hover",input.isHovered());assertFalse(stateMessage+"; must not be pressed",input.isPressed());break;
            case "pressed":assertTrue(stateMessage+"; must be enabled",input.isEnabled());assertTrue(stateMessage+"; must receive native press",input.isPressed());break;
            case "selected":assertTrue(stateMessage+"; must be enabled",input.isEnabled());assertTrue(stateMessage+"; must be selected",input.isSelected());break;
            default:assertTrue(stateMessage+"; must be enabled",input.isEnabled());assertFalse(stateMessage+"; must release focus",input.isFocused());assertFalse(stateMessage+"; must release hover",input.isHovered());assertFalse(stateMessage+"; must release press",input.isPressed());assertFalse(stateMessage+"; must not be selected",input.isSelected());
        }
        BlackIceTheme.CompactSurface surface=(BlackIceTheme.CompactSurface)text.getBackground();
        assertEquals(BlackIceTheme.CONTROL_STYLE_ID,surface.styleId());assertEquals(8*density,surface.radiusPx(),.01f);
        assertEquals(Math.max(1,Math.round(density)),surface.strokeWidthPx(),.01f);
        Rect bounds=rect(text);RectF painted=surface.paintedBounds();painted.offset(bounds.left,bounds.top);
        int foreground=input.isEnabled()?BlackIceTheme.TEXT:BlackIceTheme.DISABLED,icon=input.isEnabled()?BlackIceTheme.ICE:BlackIceTheme.DISABLED;
        assertEquals(foreground,text.getCurrentTextColor());
        JSONObject record=new JSONObject().put("label",text.getText().toString()).put("expected_state",expected.state).put("bounds",array(rect(input))).put("label_bounds",array(bounds))
            .put("painted_bounds",new JSONArray().put(painted.left).put(painted.top).put(painted.right).put(painted.bottom))
            .put("text_complete",true).put("unchanged_geometry",true).put("same_background",true).put("alpha",input.getAlpha())
            .put("enabled",input.isEnabled()).put("focused",input.isFocused()).put("hovered",input.isHovered()).put("pressed",input.isPressed()).put("selected",input.isSelected());
        int fillX=Math.round(painted.centerX()),fillY=Math.round(painted.top+3*density),stroke=Math.round(surface.strokeWidthPx()/2f);
        // Use three visible edges: the native Settings scrollbar overlays the right edge.
        int[][] borderPoints={{fillX,Math.round(painted.top)+stroke},{Math.round(painted.left)+stroke,Math.round(painted.centerY())},{fillX,Math.round(painted.bottom)-stroke-1}};
        return new PixelAudit(record,expected,fillX,fillY,borderPoints,textBounds(text),leftIconBounds(text),foreground,icon,density);
    }

    private static final class PixelAudit {
        final JSONObject record;final Expected expected;final int x,y,textColor,iconColor;final int[][] borders;final Rect text,icon;final float density;
        PixelAudit(JSONObject record,Expected expected,int x,int y,int[][] borders,Rect text,Rect icon,int textColor,int iconColor,float density){
            this.record=record;this.expected=expected;this.x=x;this.y=y;this.borders=borders;this.text=text;this.icon=icon;this.textColor=textColor;this.iconColor=iconColor;this.density=density;
        }
        void verify(Bitmap image)throws Exception{
            int fill=image.getPixel(x,y);record.put("fill_sample",sample(x,y,expected.fill,fill));
            JSONArray strokes=new JSONArray();record.put("border_samples",strokes);
            // Retain every fixed geometry sample even if the first outline check fails.
            // The log also carries the evidence when a cancelled CI job cannot pull QA files.
            for(int[] point:borders)strokes.put(sample(point[0],point[1],expected.border,image.getPixel(point[0],point[1])));
            assertTrue(pixelMessage("fill",x,y,expected.fill,fill),near(fill,expected.fill,8));
            for(int[] point:borders){int color=image.getPixel(point[0],point[1]);assertTrue(pixelMessage("outline",point[0],point[1],expected.border,color),near(color,expected.border,8));}
            double borderContrast=contrast(image.getPixel(borders[0][0],borders[0][1]),fill);record.put("border_contrast",borderContrast);
            if(expected.control.input.isEnabled())assertTrue("Enabled outline remains distinguishable from its fill",borderContrast>=3);
            record.put("text_pixels",ink(image,text,textColor,fill,Math.max(12,Math.round(expected.control.label.length()*density)),expected.control.input.isEnabled()?4.5:4.0));
            if(icon!=null)record.put("icon_pixels",ink(image,icon,iconColor,fill,Math.max(8,Math.round(8*density)),3));
        }
        private String pixelMessage(String part,int x,int y,int wanted,int actual){return "Rendered "+part+" follows the actual "+expected.state+" state for "+record.optString("label")
            +" at "+x+","+y+": expected "+Integer.toHexString(wanted)+" got "+Integer.toHexString(actual)+"; painted="+record.optJSONArray("painted_bounds")+"; borders="+record.optJSONArray("border_samples");}
    }

    private static JSONObject ink(Bitmap image,Rect area,int expected,int fill,int minimum,double threshold)throws Exception{
        int count=0,actual=0;double brightest=-1;
        for(int y=area.top;y<area.bottom;y++)for(int x=area.left;x<area.right;x++){
            int pixel=image.getPixel(x,y);if(near(pixel,expected,8)){count++;double light=luminance(pixel);if(light>brightest){brightest=light;actual=pixel;}}
        }
        JSONObject record=new JSONObject().put("bounds",array(area)).put("expected_argb",expected).put("actual_argb",actual)
            .put("matching_pixels",count).put("minimum_pixels",minimum).put("contrast",contrast(actual,fill));
        assertTrue("The saved native image contains the real label/icon strokes, not only a configured text color",count>=minimum);
        assertTrue("Rendered foreground meets its readable contrast threshold",contrast(actual,fill)>=threshold);return record;
    }
    private static JSONObject sample(int x,int y,int expected,int actual)throws Exception{return new JSONObject().put("point",new JSONArray().put(x).put(y)).put("expected_argb",expected).put("actual_argb",actual);}

    private void hover(Control control)throws Exception{float[] point=pointerPoint(control);mouse(SystemClock.uptimeMillis(),MotionEvent.ACTION_HOVER_MOVE,point[0],point[1],0);h.inst.waitForIdleSync();}
    // The ScrollView intercepts mouse input within the scrollbar's expanded 48dp hit area.
    private float[] pointerPoint(Control control){float[] point=new float[2];h.inst.runOnMainSync(()->{Rect bounds=rect(control.input);point[0]=bounds.exactCenterX();point[1]=bounds.exactCenterY();});return point;}
    private void movePointerAway(){mouse(SystemClock.uptimeMillis(),MotionEvent.ACTION_HOVER_MOVE,2,2,0);h.inst.waitForIdleSync();}
    private void mouse(long down,int action,float x,float y,int buttons){
        MotionEvent.PointerProperties pointer=new MotionEvent.PointerProperties();pointer.id=0;pointer.toolType=MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords point=new MotionEvent.PointerCoords();point.x=x;point.y=y;point.pressure=buttons==0?0:1;
        MotionEvent event=MotionEvent.obtain(down,SystemClock.uptimeMillis(),action,1,new MotionEvent.PointerProperties[]{pointer},new MotionEvent.PointerCoords[]{point},0,buttons,1,1,0,0,InputDevice.SOURCE_MOUSE,0);
        try{assertTrue("Android accepts the actual pointer event",h.inst.getUiAutomation().injectInputEvent(event,true));}finally{event.recycle();}
    }
    private void awaitPressed(Control control)throws Exception{
        boolean[] pressed=new boolean[1];long deadline=SystemClock.elapsedRealtime()+350;
        do{h.inst.runOnMainSync(()->pressed[0]=control.input.isPressed());if(pressed[0])return;Thread.sleep(10);}while(SystemClock.elapsedRealtime()<deadline);
        fail("Native mouse down never reached the control's pressed state");
    }

    private void awaitNoTooltipWindows(View window)throws Exception{
        CountDownLatch detached=new CountDownLatch(1);List<String> remaining=new ArrayList<>();Runnable[] inspect=new Runnable[1];
        inspect[0]=()->{
            remaining.clear();
            for(View root:WindowInspector.getGlobalWindowViews()){
                if(!(root.getLayoutParams() instanceof WindowManager.LayoutParams))continue;
                WindowManager.LayoutParams params=(WindowManager.LayoutParams)root.getLayoutParams();
                int flags=WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                // Android TooltipPopup uses this application sub-panel type and both flags.
                if(params.type==TOOLTIP_WINDOW_TYPE&&(params.flags&flags)==flags&&context.getPackageName().equals(params.packageName))
                    remaining.add("identity="+Integer.toHexString(System.identityHashCode(root))+", title="+params.getTitle()+", type="+params.type
                        +", flags="+Integer.toHexString(params.flags)+", package="+params.packageName+", attached="+root.isAttachedToWindow()+", shown="+root.isShown());
            }
            if(remaining.isEmpty())detached.countDown();else window.postOnAnimation(inspect[0]);
        };
        h.inst.runOnMainSync(inspect[0]);boolean removed=false;
        try{removed=detached.await(5,TimeUnit.SECONDS);}
        finally{h.inst.runOnMainSync(()->window.removeCallbacks(inspect[0]));}
        assertTrue("Native tooltip windows must detach after Shift dismissal; remaining count="+remaining.size()+"; roots="+remaining,removed);
    }

    private View focusedProjectDialog()throws Exception{
        View[] found=new View[1];long deadline=SystemClock.elapsedRealtime()+5000;
        do{h.inst.runOnMainSync(()->{for(View root:WindowInspector.getGlobalWindowViews())if(root.hasWindowFocus()&&WorkspaceV2Test.text(root,"Project Settings")!=null&&findList(root)!=null)found[0]=root;});
            if(found[0]!=null)return found[0];Thread.sleep(20);
        }while(SystemClock.elapsedRealtime()<deadline);
        throw new AssertionError("The production Project Settings dialog did not acquire native focus");
    }
    private static ListView findList(View root){if(root instanceof ListView)return (ListView)root;if(root instanceof ViewGroup){ViewGroup group=(ViewGroup)root;for(int i=0;i<group.getChildCount();i++){ListView found=findList(group.getChildAt(i));if(found!=null)return found;}}return null;}
    private void awaitFrame(View root)throws Exception{
        CountDownLatch rendered=new CountDownLatch(1);Runnable committed=()->root.postOnAnimation(()->root.postOnAnimation(rendered::countDown));
        ViewTreeObserver.OnWindowFocusChangeListener[] focus=new ViewTreeObserver.OnWindowFocusChangeListener[1];
        h.inst.runOnMainSync(()->{assertTrue("State pixels come from a native hardware frame",Build.VERSION.SDK_INT>=29&&root.isHardwareAccelerated());
            Runnable draw=()->{root.getViewTreeObserver().removeOnWindowFocusChangeListener(focus[0]);root.getViewTreeObserver().registerFrameCommitCallback(committed);root.invalidate();};
            focus[0]=hasFocus->{if(hasFocus)draw.run();};root.getViewTreeObserver().addOnWindowFocusChangeListener(focus[0]);if(root.hasWindowFocus())draw.run();});
        try{assertTrue("Native frame must be presented before pixel verification",rendered.await(5,TimeUnit.SECONDS));}
        finally{h.inst.runOnMainSync(()->{if(root.getViewTreeObserver().isAlive()){root.getViewTreeObserver().removeOnWindowFocusChangeListener(focus[0]);root.getViewTreeObserver().unregisterFrameCommitCallback(committed);}});}
    }
    private void awaitNoAppToasts()throws Exception{
        NativeTransientSurfaceFence.await(h::shell,SystemClock::elapsedRealtime,Thread::sleep,
            context.getPackageName(),20000);
    }

    private static void completeText(TextView text){Layout layout=text.getLayout();assertNotNull(layout);int last=layout.getLineCount()-1;assertTrue(last>=0);
        assertEquals(text.length(),layout.getLineEnd(last));assertTrue(layout.getLineBottom(last)<=text.getHeight()-text.getCompoundPaddingTop()-text.getCompoundPaddingBottom()+1);
        for(int i=0;i<=last;i++){assertEquals("The complete visible label is retained",0,layout.getEllipsisCount(i));assertTrue(layout.getLineMax(i)<=text.getWidth()-text.getCompoundPaddingLeft()-text.getCompoundPaddingRight()+1);}}
    private static Rect textBounds(TextView text){Layout layout=text.getLayout();Rect bounds=rect(text);RectF ink=new RectF();
        float left=bounds.left+text.getCompoundPaddingLeft()-text.getScrollX(),top=bounds.top+text.getTotalPaddingTop()-text.getScrollY();
        for(int i=0;i<layout.getLineCount();i++)ink.union(left+layout.getLineLeft(i),top+layout.getLineTop(i),left+layout.getLineRight(i),top+layout.getLineBottom(i));
        Rect area=new Rect((int)Math.floor(ink.left),(int)Math.floor(ink.top),(int)Math.ceil(ink.right),(int)Math.ceil(ink.bottom));assertTrue(bounds.contains(area));return area;}
    private static Rect leftIconBounds(TextView text){Drawable icon=text.getCompoundDrawables()[0];if(icon==null)return null;Rect bounds=rect(text);
        float top=bounds.top+text.getCompoundPaddingTop()+(text.getHeight()-text.getCompoundPaddingTop()-text.getCompoundPaddingBottom()-icon.getBounds().height())/2f;
        return new Rect(bounds.left+text.getPaddingLeft(),(int)Math.floor(top),bounds.left+text.getPaddingLeft()+icon.getBounds().width(),(int)Math.ceil(top+icon.getBounds().height()));}
    private static void fullyVisible(View view){Rect visible=new Rect();assertTrue(view.getGlobalVisibleRect(visible));int[] origin=new int[2];view.getRootView().getLocationOnScreen(origin);visible.offset(origin[0],origin[1]);assertEquals("Native control is fully visible",rect(view),visible);}
    private static Rect rect(View view){int[] p=new int[2];view.getLocationOnScreen(p);return new Rect(p[0],p[1],p[0]+view.getWidth(),p[1]+view.getHeight());}
    private static JSONArray array(Rect rect){return new JSONArray().put(rect.left).put(rect.top).put(rect.right).put(rect.bottom);}
    private static boolean near(int actual,int expected,int tolerance){return Math.abs(Color.red(actual)-Color.red(expected))<=tolerance&&Math.abs(Color.green(actual)-Color.green(expected))<=tolerance&&Math.abs(Color.blue(actual)-Color.blue(expected))<=tolerance;}
    private static double luminance(int color){return .2126*linear(Color.red(color))+.7152*linear(Color.green(color))+.0722*linear(Color.blue(color));}
    private static double linear(int channel){double s=channel/255d;return s<=.04045?s/12.92:Math.pow((s+.055)/1.055,2.4);}
    private static double contrast(int a,int b){double x=luminance(a),y=luminance(b);return (Math.max(x,y)+.05)/(Math.min(x,y)+.05);}
    private static int composite(int foreground,int background){float alpha=Color.alpha(foreground)/255f;return Color.rgb(Math.round(Color.red(foreground)*alpha+Color.red(background)*(1-alpha)),Math.round(Color.green(foreground)*alpha+Color.green(background)*(1-alpha)),Math.round(Color.blue(foreground)*alpha+Color.blue(background)*(1-alpha)));}
    private static JSONArray contrastAudit()throws Exception{
        JSONArray audit=new JSONArray();int[] fills={BlackIceTheme.CONTROL_FILL,BlackIceTheme.CONTROL_SELECTED_FILL,BlackIceTheme.CONTROL_HOVER_FILL,BlackIceTheme.CONTROL_PRESSED_FILL};
        for(int fill:fills)for(int background:new int[]{fill,composite(BlackIceTheme.CONTROL_WAVE,fill)}){
            for(int i=0;i<3;i++){int foreground=new int[]{BlackIceTheme.TEXT,BlackIceTheme.MUTED,BlackIceTheme.ICE}[i];double threshold=i==2?3:4.5;double ratio=contrast(foreground,background);
                assertTrue("Shared enabled palette has readable contrast including decoration",ratio>=threshold);
                audit.put(new JSONObject().put("role",new String[]{"label","muted","icon"}[i]).put("foreground_argb",foreground).put("background_argb",background).put("contrast",ratio).put("minimum",threshold));}
        }
        audit.put(new JSONObject().put("role","idle-border").put("foreground_argb",BlackIceTheme.CONTROL_BORDER).put("background_argb",BlackIceTheme.CONTROL_FILL).put("contrast",contrast(BlackIceTheme.CONTROL_BORDER,BlackIceTheme.CONTROL_FILL)).put("minimum",3));
        audit.put(new JSONObject().put("role","disabled-label").put("foreground_argb",BlackIceTheme.DISABLED).put("background_argb",BlackIceTheme.CONTROL_FILL).put("contrast",contrast(BlackIceTheme.DISABLED,BlackIceTheme.CONTROL_FILL)).put("minimum",4));
        return audit;
    }
    private File qaDirectory(){File directory=new File(context.getFilesDir(),"qa");assertTrue(directory.isDirectory()||directory.mkdirs());return directory;}
    private void writeReceipt()throws Exception{JSONObject report=new JSONObject().put("style_id",BlackIceTheme.CONTROL_STYLE_ID).put("environment","Android emulator").put("physical_device_tested",false)
        .put("source","Actual UiAutomation screenshots of production controls after native input and hardware frame commit").put("contrast_audit",contrastAudit()).put("observations",observations);
        try(FileOutputStream output=new FileOutputStream(new File(qaDirectory(),"v1513-control-appearance.json"))){output.write(report.toString(2).getBytes(StandardCharsets.UTF_8));}}
    private static String sha256(File file)throws Exception{MessageDigest digest=MessageDigest.getInstance("SHA-256");try(FileInputStream input=new FileInputStream(file)){byte[] bytes=new byte[8192];int count;while((count=input.read(bytes))>=0)digest.update(bytes,0,count);}StringBuilder value=new StringBuilder();for(byte b:digest.digest())value.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return value.toString();}
}
