package com.blackice.bc1;

import android.app.AlertDialog;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.*;
import com.blackice.bc1.menu.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Independent native phone/wide evidence for the 1.5.4 controls and modal routes. */
@RunWith(AndroidJUnit4.class)
public class MenuConsistencyTest {
    final WorkspaceV2Test h=new WorkspaceV2Test();
    static <T extends View> T find(View v,Class<T> type){if(type.isInstance(v))return type.cast(v);if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){T found=find(((ViewGroup)v).getChildAt(i),type);if(found!=null)return found;}return null;}
    static void keys(View v){if(v instanceof KeyframeButton){assertTrue("Keyframe has measurable bounds",v.getWidth()>0);assertEquals("Square keyframe box",v.getWidth(),v.getHeight());}if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)keys(((ViewGroup)v).getChildAt(i));}
    private static void addEffectsAppearance(View inspector,boolean enabled){
        TextView action=(TextView)WorkspaceV2Test.described(inspector,"Add Effects");assertNotNull(action);
        assertEquals("Effect limit controls the native enabled state",enabled,action.isEnabled());
        // The shared v1.5.12 frame stays opaque; stateful text, icon and border colors
        // replace the old v1.5.4 whole-button alpha. Check what the native views display.
        assertEquals("The compact frame keeps its shared fill",1f,action.getAlpha(),0);
        assertEquals("Action text reflects availability",enabled?BlackIceTheme.TEXT:BlackIceTheme.DISABLED,action.getCurrentTextColor());
        assertTrue("Action keeps the shared compact frame",action.getBackground() instanceof BlackIceTheme.CompactSurface);
        BlackIceTheme.CompactSurface frame=(BlackIceTheme.CompactSurface)action.getBackground();
        assertEquals("Availability does not change the shared box fill",BlackIceTheme.CONTROL_FILL,frame.fillColorForState(frame.getState()));
        int border=frame.borderColorForState(frame.getState());
        if(enabled)assertNotEquals("Available action restores its border",BlackIceTheme.CONTROL_DISABLED_BORDER,border);
        else assertEquals("Capped action has the disabled border",BlackIceTheme.CONTROL_DISABLED_BORDER,border);
        android.graphics.drawable.Drawable icon=action.getCompoundDrawablesRelative()[0];assertNotNull("Add action keeps its icon",icon);
        Rect bounds=icon.getBounds();assertTrue("Icon has drawable bounds",bounds.width()>0&&bounds.height()>0);
        Bitmap pixels=Bitmap.createBitmap(bounds.width(),bounds.height(),Bitmap.Config.ARGB_8888);
        try{
            Canvas canvas=new Canvas(pixels);canvas.translate(-bounds.left,-bounds.top);icon.draw(canvas);
            int painted=Color.TRANSPARENT;
            for(int y=0;y<pixels.getHeight();y++)for(int x=0;x<pixels.getWidth();x++)if(Color.alpha(pixels.getPixel(x,y))>Color.alpha(painted))painted=pixels.getPixel(x,y);
            int expected=enabled?BlackIceTheme.ICE:BlackIceTheme.DISABLED;
            assertTrue("Availability icon is visibly painted",Color.alpha(painted)>=240);
            assertEquals("Icon red reflects availability",Color.red(expected),Color.red(painted),2);
            assertEquals("Icon green reflects availability",Color.green(expected),Color.green(painted),2);
            assertEquals("Icon blue reflects availability",Color.blue(expected),Color.blue(painted),2);
        }finally{pixels.recycle();}
    }
    @Test public void eyedropperReadsBitmapAndPickerControlsFollowSelectedEffect()throws Exception {
        new Workspace144Test().fixture();
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)) {
            h.waitLoaded(scene);
            scene.onActivity(a->{
                a.selectClip(0,false);
                a.panels.runTool("Chroma Key");
                assertEquals("Effects",a.panels.title());
                assertEquals(69,a.clip().effect);
                assertNotNull(WorkspaceV2Test.text(a.inspector,"Color Selector"));
                Bitmap strip=Bitmap.createBitmap(new int[]{Color.RED,Color.GREEN,Color.BLUE},3,1,Bitmap.Config.ARGB_8888);
                int[] result={0};
                AlertDialog dialog=SamplingGlass.open(a,strip,color->result[0]=color);
                try {
                    View root=dialog.getWindow().getDecorView();
                    SamplingGlass glass=find(root,SamplingGlass.class);
                    assertNotNull(glass);
                    assertNotNull("Center of source is green",WorkspaceV2Test.text(root,"#00FF00"));
                    WorkspaceV2Test.text(root,"1 px").performClick();
                    assertNotNull("Three-pixel average",WorkspaceV2Test.text(root,"#555555"));
                    WorkspaceV2Test.text(root,"3 × 3").performClick();
                    WorkspaceV2Test.text(root,"5 × 5").performClick();
                    assertTrue(glass.onKeyDown(KeyEvent.KEYCODE_DPAD_RIGHT,
                            new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_RIGHT)));
                    WorkspaceV2Test.text(root,"Use color").performClick();
                    assertEquals("Arrow movement selects the blue pixel",Color.BLUE,result[0]);
                }finally{dialog.dismiss();}
                a.edit("Sampled blue",()->{
                    EffectInstance e=a.clip().effectType(69);
                    try{
                        e.settings.put("picker",true).put("samples",new org.json.JSONArray().put(PickerShader.sample(result[0])));
                    }catch(org.json.JSONException failure){throw new AssertionError(failure);}
                    a.clip().updateEffect(e);
                });
                assertNotNull(WorkspaceV2Test.text(a.inspector,"Preview mask"));
                assertNotNull(WorkspaceV2Test.text(a.inspector,"+ Add sample"));
                assertNotNull(WorkspaceV2Test.described(a.inspector,"Tolerance percent"));
                ViewGroup tolerance=a.inspector.findViewWithTag("picker-parameter-card-range");assertNotNull(tolerance);
                assertNotNull(tolerance.getBackground());assertNotNull(find(tolerance,AdaptiveValueRow.class));
                assertNull("Sample thresholds are not keyframe tracks",find(tolerance,KeyframeButton.class));
                assertNotNull(WorkspaceV2Test.described(tolerance,"Tolerance reset"));
                assertNotNull(WorkspaceV2Test.described(a.inspector,"Spill removal percent"));
                WorkspaceV2Test.text(a.inspector,"Switch to hue presets").performClick();
                assertFalse(PickerShader.active(a.clip().effectType(69)));
                WorkspaceV2Test.text(a.inspector,"Restore sampled colors").performClick();
                assertTrue(PickerShader.active(a.clip().effectType(69)));
                a.panels.reset();
                a.selectOverlay(0);
                a.panels.category("Color & Fill");
                assertTrue(WorkspaceV2Test.described(a.inspector,"Fill eyedropper").isClickable());
            });
        }
    }
    @Test public void rulersCollapsedCurvesAndSquareKeysWorkInBothWorkspaces()throws Exception{
        String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
        try{for(boolean wide:new boolean[]{true,false}){
            new Workspace144Test().fixture();h.shell("wm size "+(wide?"1920x1080":"824x1784"));h.shell("wm density "+(wide?"160":"320"));
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){h.waitLoaded(scene);
                scene.onActivity(a->{a.getSharedPreferences(MenuScreenFactory.CONTROL_PREFS,0).edit().putString(MenuScreenFactory.POSITION_CONTROL,"RULER").commit();a.selectClip(0,false);a.seek(0);a.panels.category("Move & Transform");assertNull("No conventional position menu slider",find(a.inspector,SeekBar.class));assertNotNull(find(a.inspector,RulerView.class));
                    assertNull(find(a.inspector,CollapsibleSection.class));
                    assertNull(find(a.inspector,KeyNavigation.class));
                    KeyframeButton first=find(a.inspector,KeyframeButton.class);assertNotNull(first);first.performClick();
                    assertEquals(1,a.clip().motion.curves.get(Motion.X).size());
                    assertNotNull(find(a.inspector,KeyNavigation.class));
                    CollapsibleSection section=find(a.inspector,CollapsibleSection.class);assertNotNull(section);assertFalse("First open is collapsed",section.expanded());});
                Thread.sleep(250);scene.onActivity(a->keys(a.inspector));h.capture("v154-"+(wide?"wide":"phone")+"-position-collapsed");
                scene.onActivity(a->{String before;try{before=ProjectStore.encode(a.project);}catch(Exception ex){throw new AssertionError(ex);}int undo=a.undo.size();CollapsibleSection section=find(a.inspector,CollapsibleSection.class);section.getChildAt(0).performClick();assertTrue(section.expanded());try{assertEquals("Expanding is not a document edit",before,ProjectStore.encode(a.project));}catch(Exception ex){throw new AssertionError(ex);}assertEquals(undo,a.undo.size());});
                Thread.sleep(200);h.capture("v154-"+(wide?"wide":"phone")+"-position-expanded");
                for(String route:new String[]{"Blending & Opacity","Effects","Color & Fill","Shape & Style"}){
                    scene.onActivity(a->{a.panels.reset();if(route.equals("Color & Fill")||route.equals("Shape & Style"))a.selectOverlay(0);else a.selectClip(0,false);if(route.equals("Effects"))a.edit("Stack review",()->{a.clip().addEffect(9);a.clip().addEffect(25);a.clip().addEffect(4);});if(route.equals("Color & Fill")){a.edit("Fill curve review",()->{a.overlay().fill=new FillStyle(Color.RED);a.overlay().fill.solid.toggle(0);a.overlay().fill.solid.set(2000,Color.BLUE);});a.easingControls.selectFill("Fill color and alpha",a.overlay().fill.solid,0);}a.panels.category(route);assertNull(route+" has no conventional slider",find(a.inspector,SeekBar.class));if(route.equals("Shape & Style")){for(String duplicate:new String[]{"Move & Transform","Duration","Animation"})assertNull(duplicate,WorkspaceV2Test.text(a.inspector,duplicate));}});
                    Thread.sleep(200);scene.onActivity(a->keys(a.inspector));h.capture("v154-"+(wide?"wide":"phone")+"-"+route.toLowerCase(java.util.Locale.ROOT).replace(" & ","-").replace(" ","-"));
                    if(route.equals("Effects"))scene.onActivity(a->{
                        assertEquals(3,a.clip().effects().size());addEffectsAppearance(a.inspector,false);String last=a.clip().effects().get(2).id;float first=a.clip().intensity;a.transformPanel.menus.selectedEffectId=last;a.renderInspector();EditText strength=WorkspaceV2Test.field(a.inspector,"Effect strength exact value in percent");strength.setText("65");strength.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);assertEquals(.65f,a.clip().effect(last).intensity,1e-5);assertEquals("Other instance's strength is independent",first,a.clip().intensity,0);
                        assertNull("Position keys do not expose an unkeyed effect editor",find(a.inspector,CollapsibleSection.class));
                        assertNull(find(a.inspector,KeyNavigation.class));
                        KeyframeButton key=find(a.inspector,KeyframeButton.class);assertNotNull(key);key.performClick();
                        assertNotNull(find(a.inspector,KeyNavigation.class));assertNotNull(find(a.inspector,CollapsibleSection.class));assertEquals(1,a.clip().effect(last).motion.curves.get(Motion.INTENSITY).size());assertTrue(a.clip().motion.curves.get(Motion.INTENSITY).isEmpty());a.undo(false);assertTrue(a.clip().effect(last).motion.curves.get(Motion.INTENSITY).isEmpty());assertNull(find(a.inspector,KeyNavigation.class));assertNull(find(a.inspector,CollapsibleSection.class));
                        String middle=a.clip().effects().get(1).id;a.transformPanel.menus.selectedEffectId=middle;a.renderInspector();WorkspaceV2Test.described(a.inspector,"Effect options 2").performClick();WorkspaceV2Test.text(a.inspector,"Remove Effect").performClick();assertEquals(2,a.clip().effects().size());assertNotNull(a.clip().effect(last));addEffectsAppearance(a.inspector,true);a.undo(false);assertEquals(middle,a.clip().effects().get(1).id);addEffectsAppearance(a.inspector,false);
                    });
                    if(route.equals("Color & Fill")){
                        scene.onActivity(a->{CollapsibleSection section=find(a.inspector,CollapsibleSection.class);assertFalse(section.expanded());int undo=a.undo.size();section.getChildAt(0).performClick();assertEquals(undo,a.undo.size());CurveEditorView graph=find(section,CurveEditorView.class);assertTrue(graph.isEnabled());graph.onKeyDown(KeyEvent.KEYCODE_DPAD_UP,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_UP));assertEquals(undo+1,a.undo.size());assertEquals(-1,a.overlay().fill.solid.interval(0).easing);a.undo(false);assertEquals(0,a.overlay().fill.solid.interval(0).easing);a.undo(true);assertEquals(-1,a.overlay().fill.solid.interval(0).easing);});
                        Thread.sleep(200);h.capture("v154-"+(wide?"wide":"phone")+"-color-fill-expanded");
                    }

                }
            }
        }}finally{h.shell("wm size "+size);h.shell("wm density "+density);}
    }
    @Test public void effectParametersUseIndependentTransformStyleCardsAndExactEntry()throws Exception {
        new Workspace144Test().fixture();
        try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
            h.waitLoaded(scene);
            scene.onActivity(a->{
                a.selectClip(0,false);a.seek(0);a.panels.reset();
                a.edit("Light fixture",()->a.clip().addEffect(66));
                a.transformPanel.menus.selectedEffectId=a.clip().effectType(66).id;
                a.panels.category("Effects");
                String[] names={"Exposure","Brightness","Highlights","Shadows"};
                int undo=a.undo.size();
                EditText exposure=WorkspaceV2Test.field(a.inspector,"Exposure exact value in percent");
                assertNotNull(exposure);exposure.setText("70.5");exposure.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
                assertEquals(.705f,a.clip().effectType(66).resolvedAt(0)[0],1e-6);
                assertEquals(.5f,a.clip().effectType(66).resolvedAt(0)[1],1e-6);
                assertEquals(undo+1,a.undo.size());
                assertFalse(a.clip().effectType(66).parameterMotion().animated(0));
                View reset=WorkspaceV2Test.described(a.inspector,"Exposure reset");assertNotNull(reset);reset.performClick();
                assertEquals(.5f,a.clip().effectType(66).resolvedAt(0)[0],1e-6);
                a.undo(false);assertEquals(.705f,a.clip().effectType(66).resolvedAt(0)[0],1e-6);
                View key=WorkspaceV2Test.described(a.inspector,"Exposure keyframe: not animated • tap to animate");assertNotNull(key);key.performClick();
                assertEquals(1,a.clip().effectType(66).parameterMotion().keys(0).size());
                assertFalse(a.clip().effectType(66).parameterMotion().animated(1));
                assertTrue(a.clip().effectType(66).motion.curves.get(Motion.INTENSITY).isEmpty());
                for(int width:new int[]{300,360,450}){
                    LinearLayout box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
                    a.transformPanel.menus.mountAt(box,MenuScreenFactory.Menu.EFFECTS,width);
                    int px=a.dp(width);
                    box.measure(View.MeasureSpec.makeMeasureSpec(px,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
                    box.layout(0,0,px,box.getMeasuredHeight());
                    ViewGroup strength=box.findViewWithTag("effect-strength-card");assertNotNull(strength);assertNotNull(strength.getBackground());
                    ViewGroup mix=box.findViewWithTag("effect-parameter-card--1");assertNotNull(mix);assertNotNull(mix.getBackground());
                    assertNull("Mix cannot be animated",find(mix,KeyframeButton.class));
                    assertNotNull(WorkspaceV2Test.described(mix,"Enter exact Mix percentage"));
                    for(int i=0;i<names.length;i++){
                        ViewGroup card=box.findViewWithTag("effect-parameter-card-"+i);assertNotNull(names[i],card);assertNotNull(card.getBackground());
                        AdaptiveValueRow row=find(card,AdaptiveValueRow.class);assertNotNull(row);
                        KeyframeButton diamond=find(row,KeyframeButton.class);assertNotNull(diamond);
                        assertSame("Diamond is the leftmost control",diamond,((ViewGroup)row.getChildAt(0)).getChildAt(0));
                        assertEquals(diamond.getWidth(),diamond.getHeight());assertTrue(diamond.getWidth()>0);
                        assertNotNull(WorkspaceV2Test.field(card,names[i]+" exact value in percent"));
                        assertNotNull(WorkspaceV2Test.described(card,names[i]+" reset"));
                        RulerView ruler=find(card,RulerView.class);assertNotNull(ruler);assertSame(card,ruler.getParent());
                        assertTrue("Ruler is below the value row",ruler.getTop()>=row.getBottom());
                        assertEquals("Ruler spans the card",card.getWidth()-card.getPaddingLeft()-card.getPaddingRight(),ruler.getWidth());
                    }
                    Bitmap bitmap=Bitmap.createBitmap(px,box.getMeasuredHeight(),Bitmap.Config.ARGB_8888);
                    try{Canvas canvas=new Canvas(bitmap);canvas.drawColor(MenuPalette.BACKGROUND);box.draw(canvas);
                        java.io.File qa=new java.io.File(h.inst.getTargetContext().getFilesDir(),"qa");qa.mkdirs();
                        try(java.io.OutputStream out=new java.io.FileOutputStream(new java.io.File(qa,"v160-effect-parameter-cards-"+width+".png"))){bitmap.compress(Bitmap.CompressFormat.PNG,100,out);}
                    }catch(java.io.IOException ex){throw new AssertionError(ex);}finally{bitmap.recycle();}
                }
                a.renderInspector();
                // An angle retains its degree range and normalized engine storage.
                a.edit("Hue fixture",()->a.clip().addEffect(58));
                a.transformPanel.menus.selectedEffectId=a.clip().effectType(58).id;a.renderInspector();
                EditText hue=WorkspaceV2Test.field(a.inspector,"Target hue exact value in degrees");assertNotNull(hue);
                hue.setText("180");hue.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
                assertEquals(.5f,a.clip().effectType(58).resolvedAt(0)[0],1e-6);
                hue=WorkspaceV2Test.field(a.inspector,"Target hue exact value in degrees");assertNotNull(hue);
                hue.setText("361");hue.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
                assertEquals("Out of range entry leaves the effect intact",.5f,a.clip().effectType(58).resolvedAt(0)[0],1e-6);
            });
        }
    }
    @Test public void dialogsUseRealDataAndPortraitCreationDoesNotSwitchWorkspace()throws Exception{
        String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
        try{for(boolean wide:new boolean[]{true,false}){
            new Workspace144Test().fixture();h.shell("wm size "+(wide?"1920x1080":"824x1784"));h.shell("wm density "+(wide?"160":"320"));
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){h.waitLoaded(scene);scene.onActivity(a->a.exportMenu());Thread.sleep(250);h.capture("v154-"+(wide?"wide":"phone")+"-export");scene.onActivity(a->{assertTrue(a.exportFormDialog.isShowing());assertNotNull(WorkspaceV2Test.text(a.exportFormDialog.getWindow().getDecorView(),"Output summary"));a.exportFormDialog.dismiss();a.showSettingsWindow();});Thread.sleep(250);h.capture("v154-"+(wide?"wide":"phone")+"-settings");scene.onActivity(a->a.settingsDialog.dismiss());}
            final AlertDialog[] dialog={null};AtomicReference<EditProject> created=new AtomicReference<>();
            try(ActivityScenario<HomeActivity> home=ActivityScenario.launch(HomeActivity.class)){Thread.sleep(350);home.onActivity(a->{ReleaseNotesTest.dismissStartup(a);dialog[0]=NewProjectDialog.show(a,created::set);View ratio=WorkspaceV2Test.described(dialog[0].getWindow().getDecorView(),"Aspect ratio 9:16");assertNotNull(ratio);ratio.performClick();assertTrue(ratio.isSelected());});Thread.sleep(200);h.capture("v154-"+(wide?"wide":"phone")+"-create-portrait");home.onActivity(a->WorkspaceV2Test.text(dialog[0].getWindow().getDecorView(),"Create project").performClick());assertNotNull(created.get());assertArrayEquals(new int[]{1080,1920},created.get().canvasSize(1080));assertArrayEquals(new int[]{1080,1920},ProjectStore.decode(ProjectStore.encode(created.get())).canvasSize(1080));}
        }}finally{h.shell("wm size "+size);h.shell("wm density "+density);}
    }
}
