package com.blackice.bc1;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.core.BlendMode;
import com.blackice.bc1.editor.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** The five redesigned menus, driven through their real controls against the real project model. */
@RunWith(AndroidJUnit4.class)
public class MenuUpdateTest {
    final WorkspaceV2Test h=new WorkspaceV2Test();

    private static String field(EditorActivity a,String description){EditText f=WorkspaceV2Test.field(a.inspector,description);assertNotNull(description,f);return f.getText().toString();}
    private static void type(EditorActivity a,String description,String value){EditText f=WorkspaceV2Test.field(a.inspector,description);assertNotNull(description,f);f.setText(value);f.onEditorAction(EditorInfo.IME_ACTION_DONE);}
    private static void click(EditorActivity a,String description){View v=WorkspaceV2Test.described(a.inspector,description);assertNotNull(description,v);assertTrue(description+" enabled",v.isEnabled());v.performClick();}
    private static void assertNoPresetButtons(EditorActivity a){for(String old:new String[]{"Linear","Ease In","Ease Out","Ease In/Out"})assertNull(old+" preset button removed",WorkspaceV2Test.text(a.inspector,old));}

    @Test public void exposureDiamondAndRulerEditOnlyExposureAndUndoAsOneGesture() throws Exception {
        new Workspace144Test().fixture();
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);
            scene.onActivity(a->{
                a.panels.reset();
                a.selectClip(0,false);
                a.seek(0);
                a.edit("Light fixture",()->a.clip().addEffect(66));
                a.panels.category("Effects");
                click(a,"Exposure keyframe: not animated • tap to animate");
                assertEquals(1,a.clip().effectType(66).parameterMotion().keys(0).size());
                a.seek(2000);
                int undo=a.undo.size();
                View ruler=WorkspaceV2Test.described(a.inspector,"Exposure");
                assertNotNull(ruler);
                android.os.Bundle value=new android.os.Bundle();
                value.putFloat(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE,90f);
                assertTrue(ruler.performAccessibilityAction(
                    android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.getId(),value));
                assertEquals(undo+1,a.undo.size());
                EffectInstance effect=a.clip().effectType(66);
                assertEquals(2,effect.parameterMotion().keys(0).size());
                assertEquals(.7f,effect.resolvedAt(1000)[0],1e-6);
                assertFalse(effect.parameterMotion().animated(1));
                assertTrue(effect.motion.curves.get(Motion.INTENSITY).isEmpty());
                a.undo(false);
                assertEquals(1,a.clip().effectType(66).parameterMotion().keys(0).size());
                a.undo(true);
                assertEquals(.9f,a.clip().effectType(66).resolvedAt(2000)[0],1e-6);
                click(a,"Exposure keyframe: keyframe at playhead • tap to remove");
                assertEquals(1,a.clip().effectType(66).parameterMotion().keys(0).size());
            });
        }
    }

    @Test public void menusFollowTheReferenceStructureAndStayConnectedToTheModel()throws Exception{
        String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
        try{new Workspace144Test().fixture();h.shell("wm size 1080x1920");h.shell("wm density 420");
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){h.waitLoaded(scene);
                // Position: order, no automatic keyframes, no preset buttons.
                scene.onActivity(a->{a.selectClip(0,false);a.seek(1000);a.transformPanel.tab=0;a.panels.category("Move & Transform");
                    for(String text:new String[]{"Move & Transform","Position","Rotation","Scale","Reset all"})assertNotNull(text,WorkspaceV2Test.text(a.inspector,text));
                    assertNoPresetButtons(a);assertFalse("Opening the menu does not create animation",a.selectedMotion().animated());
                    for(String hidden:new String[]{"Previous Key","Next Key","Easing Curve Editor","Reset curve","No next keyframe"})
                        assertNull(hidden,WorkspaceV2Test.text(a.inspector,hidden));
                    assertEquals("0.00",field(a,"X exact value in pixels"));assertEquals("0.00",field(a,"Y exact value in pixels"));
                    type(a,"X exact value in pixels","100");assertEquals(100*2f/a.exportSize()[0],a.clip().x,1e-5);assertFalse("A static layer stays static",a.selectedMotion().animated());a.undo(false);assertEquals(0,a.clip().x,0);
                    type(a,"X exact value in pixels","not a number");assertEquals("Invalid text never reaches the model",0,a.clip().x,0);});
                Thread.sleep(300);h.capture("v147-phone-position");
                // Rotation: cumulative presets and one undo step each.
                scene.onActivity(a->{a.transformPanel.tab=1;a.renderInspector();
                    for(String text:new String[]{"Angle presets","45°","90°","180°","360°"})assertNotNull(text,WorkspaceV2Test.text(a.inspector,text));assertNoPresetButtons(a);
                    int undo=a.undo.size();click(a,"Add 360 degrees");click(a,"Add 45 degrees");assertEquals(405,-a.clip().rotation,1e-4);assertEquals("405.00",field(a,"Rotation exact value in degrees"));assertEquals(undo+2,a.undo.size());
                    click(a,"Subtract 90 degrees");assertEquals(315,-a.clip().rotation,1e-4);a.undo(false);assertEquals(405,-a.clip().rotation,1e-4);
                    a.clip().rotation=0;a.renderInspector();click(a,"Subtract 360 degrees");assertEquals("Negative turns are valid",-360,-a.clip().rotation,1e-4);assertFalse(a.selectedMotion().animated());});
                Thread.sleep(300);h.capture("v147-phone-rotation");
                // Scale: independent and linked dimensions.
                scene.onActivity(a->{a.clip().rotation=0;a.transformPanel.tab=2;a.renderInspector();
                    for(String text:new String[]{"Fit Canvas","Fill Canvas","Lock W and H","Width","Height"})assertNotNull(text,WorkspaceV2Test.text(a.inspector,text));
                    assertTrue(a.transformPanel.linked);assertEquals("100.00",field(a,"Width exact value in percent"));assertEquals("100.00",field(a,"Height exact value in percent"));
                    click(a,"Lock W and H");assertFalse(a.transformPanel.linked);type(a,"Width exact value in percent","150");
                    assertEquals("150.00",field(a,"Width exact value in percent"));assertEquals("Unlocked: height keeps its size","100.00",field(a,"Height exact value in percent"));
                    click(a,"Lock W and H");assertTrue(a.transformPanel.linked);type(a,"Width exact value in percent","300");
                    assertEquals("300.00",field(a,"Width exact value in percent"));assertEquals("Locked: height follows the same factor",200d,Double.parseDouble(field(a,"Height exact value in percent")),.01);
                    assertFalse("Resizing never invents keyframes",a.selectedMotion().animated());});
                Thread.sleep(300);h.capture("v147-phone-scale");
                // Blending: seven modes mapped to real compositor modes, opacity bounded.
                scene.onActivity(a->{a.transformPanel.tab=0;a.panels.back();a.panels.category("Blending & Opacity");
                    for(String text:new String[]{"Blending & Opacity","Opacity","Apply","Reset","Blend Mode","Multiply","Screen","Overlay","Add","Darken","Lighten","0% transparent · 100% visible"})assertNotNull(text,WorkspaceV2Test.text(a.inspector,text));
                    assertNotNull("Selected mode carries a marker",WorkspaceV2Test.described(a.inspector,"Normal, selected"));assertNoPresetButtons(a);
                    String[] names={"Multiply","Screen","Overlay","Add","Darken","Lighten"};BlendMode[] modes={BlendMode.MULTIPLY,BlendMode.SCREEN,BlendMode.OVERLAY,BlendMode.LINEAR_DODGE,BlendMode.DARKEN,BlendMode.LIGHTEN};
                    for(int i=0;i<names.length;i++){click(a,names[i]);assertEquals(names[i]+" maps to its own compositor mode",modes[i].ordinal(),a.clip().blend);assertEquals("Blend changes never touch opacity",1,a.clip().opacity,0);assertNotNull(WorkspaceV2Test.described(a.inspector,names[i]+", selected"));}
                    int undo=a.undo.size();a.undo(false);assertEquals(BlendMode.DARKEN.ordinal(),a.clip().blend);a.undo(true);assertEquals(BlendMode.LIGHTEN.ordinal(),a.clip().blend);assertEquals(undo,a.undo.size());
                    type(a,"Opacity exact value in percent","150");assertEquals("Opacity above 100% is rejected",1,a.clip().opacity,0);type(a,"Opacity exact value in percent","-5");assertEquals(1,a.clip().opacity,0);
                    type(a,"Opacity exact value in percent","60");assertEquals(.6f,a.clip().opacity,1e-5);assertFalse(a.selectedMotion().animated());click(a,"Reset");assertEquals(1,a.clip().opacity,0);});
                Thread.sleep(300);h.capture("v147-phone-blending");
                // Shapes keep their own seven stored overlay modes.
                scene.onActivity(a->{a.panels.back();a.selectOverlay(0);a.panels.category("Blending & Opacity");click(a,"Screen");assertEquals(2,a.overlay().blend);click(a,"Add");assertEquals(4,a.overlay().blend);assertNull("Overlays have no extra clip-only modes",WorkspaceV2Test.text(a.inspector,"More…"));a.panels.back();a.selectClip(0,false);});
                // Effects: empty state, then a real applied effect with its own animation.
                scene.onActivity(a->{a.panels.reset();a.panels.category("Effects");assertEquals(1,a.inspector.getChildCount());assertNotNull(WorkspaceV2Test.described(a.inspector,"Add Effects"));assertNull("No invented effect",WorkspaceV2Test.text(a.inspector,"Remove Effect"));assertNull(WorkspaceV2Test.text(a.inspector,"Effect strength"));
                    a.panels.back();a.edit("Effect fixture",()->{EditProject.Clip c=a.clip();c.effect=2;c.intensity=.5f;c.motion.put(Motion.INTENSITY,new Motion.Key(0,.2f));c.motion.put(Motion.INTENSITY,new Motion.Key(2000,.8f));c.motion.put(Motion.X,new Motion.Key(0,0));c.motion.put(Motion.X,new Motion.Key(1000,.5f));});
                    a.panels.category("Effects");assertEquals("Shows the real effect name",com.blackice.bc1.core.EffectCatalog.name(2),WorkspaceV2Test.text(a.inspector,com.blackice.bc1.core.EffectCatalog.name(2)).getText().toString());
                    assertTrue(WorkspaceV2Test.described(a.inspector,"Effect options 1").performClick());
                    for(String text:new String[]{"Effect strength","Apply","Reset","Previous Key","Next Key","Easing Curve Editor","Remove Effect"})assertNotNull(text,WorkspaceV2Test.text(a.inspector,text));assertNoPresetButtons(a);});
                Thread.sleep(300);h.capture("v147-phone-effects");
                scene.onActivity(a->{int undo=a.undo.size();click(a,"Remove Effect");EditProject.Clip c=a.clip();assertEquals(0,c.effect);assertTrue("Only the effect's own animation is removed",c.motion.curves.get(Motion.INTENSITY).isEmpty());assertEquals("Other animation is preserved",2,c.motion.curves.get(Motion.X).size());assertEquals(undo+1,a.undo.size());
                    a.undo(false);c=a.clip();assertEquals("Undo restores the effect",2,c.effect);assertEquals("Undo restores its animation exactly",2,c.motion.curves.get(Motion.INTENSITY).size());assertEquals(.8f,c.motion.curves.get(Motion.INTENSITY).get(1).value,0);});
                // Resized wide workspace keeps the same menus.
                h.shell("wm size 1920x1080");h.shell("wm density 160");Thread.sleep(1000);
                scene.onActivity(a->{a.panels.reset();a.selectClip(0,false);a.transformPanel.tab=0;a.panels.category("Move & Transform");assertNotNull(WorkspaceV2Test.text(a.inspector,"Easing Curve Editor"));assertNoPresetButtons(a);});
                Thread.sleep(500);h.capture("v147-wide-position");
            }
        }finally{h.shell("wm size "+size);h.shell("wm density "+density);}
    }

    @Test public void navigationAndCurvesFollowOnlyTheCurrentWindow()throws Exception{
        new Workspace144Test().fixture();
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);
            scene.onActivity(a->{
                a.selectOverlay(0);a.seek(0);a.transformPanel.tab=0;
                a.panels.category("Move & Transform");
                assertKeyControls(a,false);
                click(a,"Y keyframe: not animated • tap to animate");
                assertTrue(a.selectedMotion().curves.get(Motion.X).isEmpty());
                assertKeyControls(a,true);
                a.undo(false);assertKeyControls(a,false);
                a.undo(true);assertKeyControls(a,true);
                a.transformPanel.tab=1;a.renderInspector();assertKeyControls(a,false);
                a.transformPanel.tab=0;a.renderInspector();assertKeyControls(a,true);
                a.panels.reset();a.panels.category("Color & Fill");
                assertKeyControls(a,false);
                a.fillPanel.colorKey.performClick();assertKeyControls(a,true);
                a.fillPanel.colorKey.performClick();assertKeyControls(a,false);
                a.panels.reset();a.panels.runTool("Size");assertKeyControls(a,false);
                click(a,"Size keyframe: not animated • tap to animate");
                assertKeyControls(a,true);
                a.undo(false);assertKeyControls(a,false);
                a.panels.reset();a.panels.category("Move & Transform");
                click(a,"Y keyframe: keyframe at playhead • tap to remove");
                assertKeyControls(a,false);
                a.panels.reset();a.panels.runTool("Animation");
                assertKeyControls(a,false);
                assertNull(WorkspaceV2Test.text(a.inspector,"Easing"));
            });
        }
    }

    private static void assertKeyControls(EditorActivity a,boolean shown){
        View nav=find(a.inspector,com.blackice.bc1.menu.KeyNavigation.class);
        assertEquals("Previous and next key visibility",shown,nav!=null&&nav.getVisibility()==View.VISIBLE);
        assertEquals("Curve editor visibility",shown,find(a.inspector,com.blackice.bc1.menu.CollapsibleSection.class)!=null);
    }

    @Test public void interruptedGraphGesturesRestoreTheOriginalCurve()throws Exception{
        String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
        try{new Workspace144Test().fixture();h.shell("wm size 1920x1080");h.shell("wm density 160");
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){h.waitLoaded(scene);
                scene.onActivity(a->{a.selectOverlay(0);a.edit("Keys",()->{a.overlay().motion.put(Motion.OPACITY,new Motion.Key(0,1));a.overlay().motion.put(Motion.OPACITY,new Motion.Key(2000,0));a.overlay().motion.put(Motion.OPACITY,new Motion.Key(3000,1));});
                    a.easingControls.select(Motion.OPACITY,0);a.panels.category("Blending & Opacity");
                    assertEquals("Opacity · Key 1 → Key 2",WorkspaceV2Test.startsWith(a.inspector,"Opacity · Key 1").getText().toString());
                    Motion.Key first=a.overlay().motion.curves.get(Motion.OPACITY).get(0);int preset=first.easingToNext;float[] before={first.x1,first.y1,first.x2,first.y2};int undo=a.undo.size();
                    com.blackice.bc1.menu.CollapsibleSection section=(com.blackice.bc1.menu.CollapsibleSection)find(a.inspector,com.blackice.bc1.menu.CollapsibleSection.class);assertNotNull(section);assertFalse(section.expanded());section.getChildAt(0).performClick();View graph=find(a.inspector,com.blackice.bc1.menu.CurveEditorView.class);assertNotNull(graph);graph.layout(0,0,600,400);graph.draw(new android.graphics.Canvas(android.graphics.Bitmap.createBitmap(600,400,android.graphics.Bitmap.Config.ARGB_8888)));
                    float left=com.blackice.bc1.menu.MenuPalette.dp(a,47),top=com.blackice.bc1.menu.MenuPalette.dp(a,18),right=600-com.blackice.bc1.menu.MenuPalette.dp(a,18),bottom=400-com.blackice.bc1.menu.MenuPalette.dp(a,46);
                    float x0=left+(right-left)/3f,y0=bottom-(bottom-top)/3f;long t=android.os.SystemClock.uptimeMillis();
                    send(graph,t,t,MotionEvent.ACTION_DOWN,x0,y0);send(graph,t,t+20,MotionEvent.ACTION_MOVE,left+(right-left)*.2f,top);
                    assertEquals("The drag previews live as a custom curve",-1,first.easingToNext);
                    send(graph,t,t+40,MotionEvent.ACTION_CANCEL,x0,y0);
                    Motion.Key restored=a.overlay().motion.curves.get(Motion.OPACITY).get(0);assertEquals("Cancel restores the preset",preset,restored.easingToNext);assertArrayEquals(before,new float[]{restored.x1,restored.y1,restored.x2,restored.y2},0);assertEquals("Cancel adds no undo entry",undo,a.undo.size());
                    assertEquals("Other intervals are untouched",3,a.overlay().motion.curves.get(Motion.OPACITY).size());});
            }
        }finally{h.shell("wm size "+size);h.shell("wm density "+density);}
    }

    @Test public void heightKeyOnLegacyScaleNeverEditsWidth()throws Exception{
        new Workspace144Test().fixture();
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){h.waitLoaded(scene);
            scene.onActivity(a->{
                for(boolean overlay:new boolean[]{false,true}){
                    a.panels.reset();if(overlay)a.selectOverlay(0);else a.selectClip(0,false);
                    a.edit("Legacy scale fixture",()->{
                        if(overlay){a.overlay().scale=1;a.overlay().aspect=2;a.overlay().heightScale=-1;a.overlay().motion=new Motion();}
                        else{a.clip().scale=1;a.clip().aspect=2;a.clip().heightScale=-1;a.clip().motion=new Motion();}
                    });
                    a.seek(0);a.transformPanel.tab=2;a.panels.category("Move & Transform");
                    View height=heightKey(a.inspector);
                    // Drive the same diamond control used by touch and keyboard.
                    assertNotNull(height);assertTrue(height.isEnabled());height.performClick();
                    Motion m=a.selectedMotion();
                    assertTrue("Height must not create a Width key",m.curves.get(Motion.SCALE).isEmpty());
                    assertEquals(1,m.curves.get(Motion.HEIGHT).size());
                    assertEquals(2,m.curves.get(Motion.HEIGHT).get(0).value,0);
                    a.undo(false);if(overlay)a.selectOverlay(0);else a.selectClip(0,false);
                    assertEquals(-1,overlay?a.overlay().heightScale:a.clip().heightScale,0);
                    assertFalse("Undo restores static legacy scale",a.selectedMotion().animated());
                    a.edit("Animated legacy scale",()->{
                        a.selectedMotion().put(Motion.SCALE,new Motion.Key(0,1));
                        a.selectedMotion().put(Motion.SCALE,new Motion.Key(2000,2));
                    });
                    a.seek(0);a.transformPanel.tab=2;a.panels.category("Move & Transform");
                    height=heightKey(a.inspector);
                    assertNotNull(height);height.performClick();m=a.selectedMotion();
                    assertEquals("Removing a Height key preserves both Width keys",2,m.curves.get(Motion.SCALE).size());
                    assertEquals(1,m.curves.get(Motion.SCALE).get(0).value,0);
                    assertEquals(1,m.curves.get(Motion.HEIGHT).size());
                    assertEquals(2000,m.curves.get(Motion.HEIGHT).get(0).timeMs);
                    assertEquals(4,m.curves.get(Motion.HEIGHT).get(0).value,0);
                    a.undo(false);if(overlay)a.selectOverlay(0);else a.selectClip(0,false);
                    assertEquals(-1,overlay?a.overlay().heightScale:a.clip().heightScale,0);
                    assertTrue(a.selectedMotion().curves.get(Motion.HEIGHT).isEmpty());
                    assertEquals(2,a.selectedMotion().curves.get(Motion.SCALE).size());
                }
            });
        }
    }

    /** Renders every menu at the panel widths real devices use, for side-by-side review against the references. */
    @Test public void rendersEveryMenuAtEachPanelWidth()throws Exception{
        new Workspace144Test().fixture();
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){h.waitLoaded(scene);
            scene.onActivity(a->{
                a.selectClip(0,false);a.seek(1000);
                a.edit("Review fixture",()->{EditProject.Clip c=a.clip();c.effect=2;c.intensity=.5f;
                    int[] animated={Motion.X,Motion.Y,Motion.SCALE,Motion.HEIGHT,Motion.ROTATION,Motion.OPACITY,Motion.INTENSITY};
                    for(int property:animated){boolean size=property==Motion.SCALE||property==Motion.HEIGHT;
                        c.motion.put(property,new Motion.Key(0,size?1:property==Motion.OPACITY||property==Motion.INTENSITY?.2f:0));
                        c.motion.put(property,new Motion.Key(2000,size?1.5f:property==Motion.ROTATION?90:property==Motion.OPACITY||property==Motion.INTENSITY?.8f:.4f));}
                    com.blackice.bc1.editor.CurveEdits.write(c.motion.curves.get(Motion.X).get(0),new com.blackice.bc1.menu.CubicBezier(.25,.1,.75,.9));
                    com.blackice.bc1.editor.CurveEdits.write(c.motion.curves.get(Motion.ROTATION).get(0),new com.blackice.bc1.menu.CubicBezier(.4,.0,.6,1));});
                for(int property:new int[]{Motion.X,Motion.Y,Motion.SCALE,Motion.HEIGHT,Motion.ROTATION,Motion.OPACITY,Motion.INTENSITY})a.easingControls.select(property,0);
                String[] names={"position","rotation","scale","blending","effects"};
                com.blackice.bc1.menu.MenuScreenFactory.Menu[] menus=com.blackice.bc1.menu.MenuScreenFactory.Menu.values();
                for(int width:new int[]{300,360,450})for(int i=0;i<menus.length;i++){
                    LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
                    a.transformPanel.menus.mountAt(box,menus[i],width);
                    int px=com.blackice.bc1.menu.MenuPalette.dp(a,width);
                    box.measure(View.MeasureSpec.makeMeasureSpec(px,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
                    box.layout(0,0,px,box.getMeasuredHeight());
                    android.graphics.Bitmap bitmap=android.graphics.Bitmap.createBitmap(px,Math.max(1,box.getMeasuredHeight()),android.graphics.Bitmap.Config.ARGB_8888);
                    android.graphics.Canvas canvas=new android.graphics.Canvas(bitmap);canvas.drawColor(com.blackice.bc1.menu.MenuPalette.BACKGROUND);box.draw(canvas);
                    assertTrue(names[i]+" at "+width+"dp has content",box.getMeasuredHeight()>dpOf(a,200));
                    try{java.io.File qa=new java.io.File(h.inst.getTargetContext().getFilesDir(),"qa");qa.mkdirs();
                        try(java.io.OutputStream out=new java.io.FileOutputStream(new java.io.File(qa,"v147-panel-"+names[i]+"-"+width+".png"))){bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);}
                    }catch(java.io.IOException e){throw new RuntimeException(e);}
                    bitmap.recycle();
                }
                a.panels.reset();a.renderInspector();
            });
        }
    }

    private static int dpOf(EditorActivity a,int dp){return com.blackice.bc1.menu.MenuPalette.dp(a,dp);}

    private static View heightKey(View v){
        CharSequence description=v.getContentDescription();
        if(description!=null&&description.toString().startsWith("Height keyframe:"))return v;
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){
            View found=heightKey(((ViewGroup)v).getChildAt(i));if(found!=null)return found;
        }
        return null;
    }

    private static View find(View v,Class<?> type){if(type.isInstance(v))return v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View found=find(((ViewGroup)v).getChildAt(i),type);if(found!=null)return found;}return null;}
    private static void send(View v,long down,long time,int action,float x,float y){MotionEvent e=MotionEvent.obtain(down,time,action,x,y,0);try{v.dispatchTouchEvent(e);}finally{e.recycle();}}
}
