package com.blackice.bc1;

import android.content.Context;
import android.graphics.Rect;
import android.os.Build;
import android.os.SystemClock;
import android.view.*;
import android.widget.EditText;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.ProjectStore;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class InputMappingTest {
    private ProjectFixtureScope fixtures;
    @Before public void preserveFixtureState()throws Exception{
        fixtures=new ProjectFixtureScope(InstrumentationRegistry.getInstrumentation().getTargetContext(),EditorActivity.PREFS,"keyboard-shortcuts");
    }
    @After public void removeFixturesAndRestorePreferences()throws Exception{if(fixtures!=null)fixtures.close();}
    private void fixture(Context context)throws Exception{
        EditProject project=fixtures.track(new EditProject());project.name="Input mapping QA";EditProject.Overlay shape=new EditProject.Overlay();shape.shape=1;shape.endMs=5000;project.overlays.add(shape);
        new ProjectStore(context).save(project);context.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",project.id).putString("mode","AUTO").putBoolean("ui-locked",false).commit();Shortcuts.prefs(context).edit().clear().commit();
    }
    private static KeyEvent key(int action,int code,int repeats,int modifiers){long now=SystemClock.uptimeMillis();return new KeyEvent(now,now,action,code,repeats,modifiers,0,0,0,InputDevice.SOURCE_KEYBOARD);}
    private static MotionEvent mouse(EditorActivity a,int action,int buttons,int modifiers,float wheel){
        Rect visible=new Rect();assertTrue(a.timeline.getLocalVisibleRect(visible));int[] location=new int[2];a.timeline.getLocationOnScreen(location);
        MotionEvent.PointerProperties pointer=new MotionEvent.PointerProperties();pointer.id=0;pointer.toolType=MotionEvent.TOOL_TYPE_MOUSE;
        MotionEvent.PointerCoords point=new MotionEvent.PointerCoords();point.x=location[0]+visible.centerX();point.y=location[1]+visible.centerY();point.pressure=1;point.setAxisValue(MotionEvent.AXIS_VSCROLL,wheel);
        long now=SystemClock.uptimeMillis();return MotionEvent.obtain(now,now,action,1,new MotionEvent.PointerProperties[]{pointer},new MotionEvent.PointerCoords[]{point},modifiers,buttons,1,1,0,0,InputDevice.SOURCE_MOUSE,0);
    }
    private static void mouseClick(EditorActivity a,int button){
        MotionEvent press=mouse(a,MotionEvent.ACTION_DOWN,button,0,0);try{assertTrue("Mapped button press is consumed",a.dispatchTouchEvent(press));}finally{press.recycle();}
        MotionEvent release=mouse(a,MotionEvent.ACTION_UP,0,0,0);try{assertTrue("Mapped button release must not trigger native clicking",a.dispatchTouchEvent(release));}finally{release.recycle();}
    }
    private static void waitForMappingFrame(WorkspaceV2Test h,InputMappingDialog ui)throws Exception{
        CountDownLatch rendered=new CountDownLatch(1);View root=ui.root;
        ViewTreeObserver.OnWindowFocusChangeListener[] focus=new ViewTreeObserver.OnWindowFocusChangeListener[1];
        h.inst.runOnMainSync(()->{
            Runnable awaitFrame=()->{
                root.getViewTreeObserver().removeOnWindowFocusChangeListener(focus[0]);
                // Idle alone can precede the nested assignment window's removal.
                // Capture only after the mapping window has focus and a fresh rendered frame.
                if(Build.VERSION.SDK_INT>=29&&root.isHardwareAccelerated()){
                    root.getViewTreeObserver().registerFrameCommitCallback(()->root.postOnAnimation(rendered::countDown));root.invalidate();
                }else root.postOnAnimation(()->{root.invalidate();root.postOnAnimation(rendered::countDown);});
            };
            focus[0]=hasFocus->{if(hasFocus)awaitFrame.run();};
            root.getViewTreeObserver().addOnWindowFocusChangeListener(focus[0]);
            if(root.hasWindowFocus())awaitFrame.run();
        });
        try{assertTrue("Mapping dialog must regain focus and render after assignment",rendered.await(5,TimeUnit.SECONDS));}
        finally{h.inst.runOnMainSync(()->root.getViewTreeObserver().removeOnWindowFocusChangeListener(focus[0]));}
        h.inst.waitForIdleSync();h.inst.runOnMainSync(()->{assertTrue(ui.dialog.isShowing());assertTrue("Mapping dialog owns the captured window",root.hasWindowFocus());});
    }
    @Test public void customKeyboardMouseAndFractionalWheelDriveRealEditorCommandsAndPersist()throws Exception{
        WorkspaceV2Test h=new WorkspaceV2Test();Context context=h.inst.getTargetContext();fixture(context);
        try(ActivityScenario<EditorActivity> scenario=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scenario);
            scenario.onActivity(a->{
                Shortcuts.assignControl(a,Shortcuts.Command.MARKER,InputBindings.key(KeyEvent.KEYCODE_K,Shortcuts.CTRL|Shortcuts.ALT),()->{});
                Shortcuts.assignControl(a,Shortcuts.Command.MARKER,InputBindings.mouse(InputBindings.MIDDLE,0),()->{});
                Shortcuts.assignControl(a,Shortcuts.Command.NEXT,InputBindings.mouse(InputBindings.WHEEL_UP,0),()->{});
                Shortcuts.assignControl(a,Shortcuts.Command.NEXT,InputBindings.mouse(InputBindings.PRIMARY,0),()->{});
                Shortcuts.assignControl(a,Shortcuts.Command.PREVIOUS,InputBindings.mouse(InputBindings.SECONDARY,0),()->{});
                Shortcuts.assignControl(a,Shortcuts.Command.PREVIOUS,InputBindings.mouse(InputBindings.WHEEL_DOWN,0),()->{});
                assertTrue("Default key remains an alias",InputBindings.contains(Shortcuts.binding(a,Shortcuts.Command.MARKER),Shortcuts.defaultBinding(Shortcuts.Command.MARKER)));
                a.timeline.requestFocus();a.seek(333);
                assertTrue(a.dispatchKeyEvent(key(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_K,0,Shortcuts.CTRL|Shortcuts.ALT)));
                assertEquals(1,a.project.landmarks.size());
                assertTrue(a.dispatchKeyEvent(key(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_K,1,Shortcuts.CTRL|Shortcuts.ALT)));
                assertEquals("Held marker key must not toggle marker off",1,a.project.landmarks.size());
                assertTrue(a.dispatchKeyEvent(key(KeyEvent.ACTION_UP,KeyEvent.KEYCODE_K,0,Shortcuts.CTRL|Shortcuts.ALT)));
                a.seek(1000);EditText input=new EditText(a);a.inspector.addView(input);input.requestFocus();assertSame(input,a.getCurrentFocus());assertFalse("Text fields keep keyboard input",Shortcuts.dispatch(a,key(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_K,0,Shortcuts.CTRL|Shortcuts.ALT)));
                MotionEvent down=mouse(a,MotionEvent.ACTION_DOWN,MotionEvent.BUTTON_TERTIARY,0,0);try{assertNotNull("Mouse target must be the visible timeline",MappedInputDispatcher.target(a,down));assertTrue("Pointer mapping must work while old search text retains focus",a.dispatchTouchEvent(down));}finally{down.recycle();}
                assertEquals("Mapped middle click adds a marker",2,a.project.landmarks.size());
                assertTrue("Pointer command transfers focus to its canvas",a.timeline.hasFocus());
                MotionEvent repeated=mouse(a,MotionEvent.ACTION_DOWN,MotionEvent.BUTTON_TERTIARY,0,0);try{assertTrue(a.dispatchTouchEvent(repeated));}finally{repeated.recycle();}
                assertEquals("A second notification of the same held button must not execute twice",2,a.project.landmarks.size());
                MotionEvent up=mouse(a,MotionEvent.ACTION_UP,0,0,0);try{assertTrue(a.dispatchTouchEvent(up));}finally{up.recycle();}
                a.seek(0);EditText wheelSearch=new EditText(a);a.inspector.addView(wheelSearch);wheelSearch.requestFocus();assertSame(wheelSearch,a.getCurrentFocus());for(int i=0;i<4;i++){MotionEvent wheel=mouse(a,MotionEvent.ACTION_SCROLL,0,0,.25f);try{assertTrue("Wheel mapping uses pointer target, not stale text focus",a.dispatchGenericMotionEvent(wheel));}finally{wheel.recycle();}}
                assertEquals("High resolution wheel accumulates to one frame",Math.round(1000d/a.project.frameRate),a.project.playheadMs);
                assertTrue(a.timeline.hasFocus());a.inspector.removeView(wheelSearch);
                mouseClick(a,MotionEvent.BUTTON_PRIMARY);assertEquals("Mapped left click advances exactly one frame",Math.round(2000d/a.project.frameRate),a.project.playheadMs);
                mouseClick(a,MotionEvent.BUTTON_SECONDARY);assertEquals("Mapped right click goes back one frame",Math.round(1000d/a.project.frameRate),a.project.playheadMs);
                MotionEvent wheelDown=mouse(a,MotionEvent.ACTION_SCROLL,0,0,-1);try{assertTrue(a.dispatchGenericMotionEvent(wheelDown));}finally{wheelDown.recycle();}
                assertEquals("Mapped wheel down goes back one frame",0,a.project.playheadMs);
                Shortcuts.resetInput(a,InputBindings.mouse(InputBindings.MIDDLE,0));assertNull(Shortcuts.resolve(a,InputBindings.mouse(InputBindings.MIDDLE,0)));
                assertNotNull("Reset of one mouse input keeps other bindings",Shortcuts.resolve(a,InputBindings.key(KeyEvent.KEYCODE_K,Shortcuts.CTRL|Shortcuts.ALT)));
                a.saveNow();
            });
            scenario.recreate();h.waitLoaded(scenario);
            scenario.onActivity(a->{assertEquals(Shortcuts.Command.MARKER,Shortcuts.resolve(a,key(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_K,0,Shortcuts.CTRL|Shortcuts.ALT)));assertEquals(Shortcuts.Command.NEXT,Shortcuts.resolve(a,InputBindings.mouse(InputBindings.WHEEL_UP,0)));assertEquals(Shortcuts.Command.PREVIOUS,Shortcuts.resolve(a,InputBindings.mouse(InputBindings.WHEEL_DOWN,0)));assertNull(Shortcuts.resolve(a,InputBindings.mouse(InputBindings.MIDDLE,0)));assertEquals(2,a.project.landmarks.size());});
        }
    }
    @Test public void completeVisualMapSupportsTouchSelectionAssignmentAndResponsiveWindows()throws Exception{
        WorkspaceV2Test h=new WorkspaceV2Test();Context context=h.inst.getTargetContext();String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
        try{for(boolean wide:new boolean[]{false,true}){
            h.shell("wm size "+(wide?"1920x1080":"1080x1920"));h.shell("wm density "+(wide?"160":"320"));fixture(context);
            try(ActivityScenario<EditorActivity> scenario=ActivityScenario.launch(EditorActivity.class)){
                h.waitLoaded(scenario);InputMappingDialog[] ui=new InputMappingDialog[1];scenario.onActivity(a->{ui[0]=new InputMappingDialog(a);ui[0].show();});h.inst.waitForIdleSync();
                scenario.onActivity(a->{
                    assertTrue(ui[0].root.getWidth()>0);TextView numpad=WorkspaceV2Test.startsWith(ui[0].root,"F12");assertNotNull(numpad);assertTrue("Physical keys retain 48dp targets",numpad.getWidth()>=a.dp(48));
                    assertNotNull(findDescription(ui[0].root,"NUMPAD ENTER:"));assertNotNull(findDescription(ui[0].root,"PAGE UP:"));assertNotNull(findDescription(ui[0].root,"INSERT:"));
                    WorkspaceV2Test.text(ui[0].root,"Ctrl").performClick();WorkspaceV2Test.text(ui[0].root,"Alt").performClick();WorkspaceV2Test.text(ui[0].root,"F9").performClick();assertTrue(ui[0].selectedLabel.getText().toString().startsWith("Ctrl+Alt+F9"));ui[0].assignButton.performClick();
                });WorkflowControlsTest.click(h,"Save project");waitForMappingFrame(h,ui[0]);
                scenario.onActivity(a->{assertEquals(Shortcuts.Command.SAVE,Shortcuts.resolve(a,InputBindings.key(KeyEvent.KEYCODE_F9,Shortcuts.CTRL|Shortcuts.ALT)));assertTrue(Shortcuts.binding(a,Shortcuts.Command.SAVE).contains(Shortcuts.defaultBinding(Shortcuts.Command.SAVE)));});h.capture(wide?"v160-input-wide-keyboard":"v160-input-phone-keyboard");
                scenario.onActivity(a->{WorkspaceV2Test.text(ui[0].root,"Ctrl").performClick();WorkspaceV2Test.text(ui[0].root,"Alt").performClick();WorkspaceV2Test.text(ui[0].root,"Mouse").performClick();WorkspaceV2Test.text(ui[0].root,"Middle").performClick();ui[0].assignButton.performClick();});WorkflowControlsTest.click(h,"Next frame");waitForMappingFrame(h,ui[0]);
                scenario.onActivity(a->{assertEquals(Shortcuts.Command.NEXT,Shortcuts.resolve(a,InputBindings.mouse(InputBindings.MIDDLE,0)));assertTrue(ui[0].selectedLabel.getText().toString().contains("Next frame"));assertNotNull(findDescription(ui[0].root,"Wheel up:"));assertNotNull(findDescription(ui[0].root,"Mouse back button:"));assertNotNull(findDescription(ui[0].root,"Mouse forward button:"));TextView middle=WorkspaceV2Test.text(ui[0].root,"Middle");assertEquals("Middle mouse label stays readable on one line",1,middle.getLineCount());assertTrue(middle.getWidth()>=a.dp(48)&&middle.getHeight()>=a.dp(48));});h.capture(wide?"v160-input-wide-mouse":"v160-input-phone-mouse");scenario.onActivity(a->ui[0].dialog.dismiss());
            }
        }}finally{h.shell("wm size "+size);h.shell("wm density "+density);}
    }
    @Test public void synthesizedMouseBackAndForwardKeysDoNotNavigateOrExecuteTwice()throws Exception{
        WorkspaceV2Test h=new WorkspaceV2Test();Context context=h.inst.getTargetContext();fixture(context);
        try(ActivityScenario<EditorActivity> scenario=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scenario);scenario.onActivity(a->{
                Shortcuts.assignControl(a,Shortcuts.Command.NEXT,InputBindings.mouse(InputBindings.BACK,0),()->{});
                Shortcuts.assignControl(a,Shortcuts.Command.PREVIOUS,InputBindings.mouse(InputBindings.FORWARD,0),()->{});
                a.timeline.requestFocus();a.seek(0);MotionEvent hover=mouse(a,MotionEvent.ACTION_HOVER_MOVE,0,0,0);try{assertFalse("Ordinary pointer movement is unchanged",a.mappedInput.motion(a,hover));}finally{hover.recycle();}
                long now=SystemClock.uptimeMillis();KeyEvent back=new KeyEvent(now,now,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK,0,0,0,0,0,InputDevice.SOURCE_MOUSE);
                assertTrue("Source-MOUSE Back is mapped before Activity Back navigation",a.dispatchKeyEvent(back));assertEquals(Math.round(1000d/a.project.frameRate),a.project.playheadMs);
                MotionEvent button=mouse(a,MotionEvent.ACTION_DOWN,MotionEvent.BUTTON_BACK,0,0);try{assertTrue(a.dispatchTouchEvent(button));}finally{button.recycle();}
                assertEquals("Button notification is an alias of the same mouse press",Math.round(1000d/a.project.frameRate),a.project.playheadMs);
                assertTrue(a.dispatchKeyEvent(new KeyEvent(now,now+1,KeyEvent.ACTION_UP,KeyEvent.KEYCODE_BACK,0,0,0,0,0,InputDevice.SOURCE_MOUSE)));
                MotionEvent up=mouse(a,MotionEvent.ACTION_UP,0,0,0);try{assertTrue(a.dispatchTouchEvent(up));}finally{up.recycle();}
                assertFalse("Physical keyboard Back retains normal Android navigation",a.mappedInput.key(a,key(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK,0,0)));
                assertTrue(a.dispatchKeyEvent(new KeyEvent(now+2,now+2,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_FORWARD,0,0,0,0,0,InputDevice.SOURCE_MOUSE)));assertEquals(0,a.project.playheadMs);
                assertTrue(a.dispatchKeyEvent(new KeyEvent(now+2,now+3,KeyEvent.ACTION_UP,KeyEvent.KEYCODE_FORWARD,0,0,0,0,0,InputDevice.SOURCE_MOUSE)));
            });
        }
    }
    private static View findDescription(View view,String prefix){if(view.getContentDescription()!=null&&view.getContentDescription().toString().startsWith(prefix))return view;if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++){View found=findDescription(((ViewGroup)view).getChildAt(i),prefix);if(found!=null)return found;}return null;}
}
