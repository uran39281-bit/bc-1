package com.blackice.bc1;

import android.app.Instrumentation;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.blackice.bc1.editor.*;
import java.io.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Selection-based workspace on phone 9:16 and DeX 16:9: Add drawer, contextual top bar, focused panels
 * with Back, keyframe diamonds, layer locks / visibility, multi-select groups and save/reopen. */
@RunWith(AndroidJUnit4.class)
public class WorkspaceV2Test {
    final Instrumentation inst=InstrumentationRegistry.getInstrumentation();
    static View described(View v,String s){if(s.contentEquals(v.getContentDescription()==null?"":v.getContentDescription()))return v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View found=described(((ViewGroup)v).getChildAt(i),s);if(found!=null)return found;}return null;}
    static TextView text(View v,String s){if(v instanceof TextView&&s.contentEquals(((TextView)v).getText()))return (TextView)v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){TextView found=text(((ViewGroup)v).getChildAt(i),s);if(found!=null)return found;}return null;}
    static TextView startsWith(View v,String s){if(v instanceof TextView&&((TextView)v).getText().toString().startsWith(s))return (TextView)v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){TextView found=startsWith(((ViewGroup)v).getChildAt(i),s);if(found!=null)return found;}return null;}
    static EditText openCatalogSearch(EditorActivity a){
        View root=a.getWindow().getDecorView();
        EditText search=field(root,"Search effects...");
        assertNotNull(search);
        if(search.getVisibility()==View.GONE)assertTrue(described(root,"Search effects").performClick());
        assertEquals(View.VISIBLE,search.getVisibility());
        // These callers type programmatically and measure the full catalog. Release
        // focus before the posted IME request can resize the window underneath them.
        search.clearFocus();
        a.hideEditorKeyboard();
        return search;
    }
    static EditText field(View v,String description){View f=described(v,description);return f instanceof EditText?(EditText)f:null;}
    String shell(String command)throws Exception{try(ParcelFileDescriptor fd=inst.getUiAutomation().executeShellCommand(command);InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd)){return new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);}}
    String override(String value){for(String line:value.split("\n"))if(line.startsWith("Override"))return line.substring(line.indexOf(':')+1).trim();return "reset";}
    void capture(String name)throws Exception{ForeignSystemDialog.clearLauncherAnr(inst);inst.waitForIdleSync();Bitmap b=null;long deadline=SystemClock.elapsedRealtime()+5000;do{b=inst.getUiAutomation().takeScreenshot();if(b==null)Thread.sleep(100);}while(b==null&&SystemClock.elapsedRealtime()<deadline);assertNotNull("Android did not provide a screenshot after display changes: "+name,b);File qa=new File(inst.getTargetContext().getFilesDir(),"qa");qa.mkdirs();try(OutputStream out=new FileOutputStream(new File(qa,name+".png"))){assertTrue("Screenshot PNG must be written: "+name,b.compress(Bitmap.CompressFormat.PNG,100,out));}b.recycle();}
    void waitLoaded(ActivityScenario<EditorActivity> scenario)throws Exception{
        AtomicBoolean loaded=new AtomicBoolean();String[] state={"EditorActivity not observed"};
        long deadline=SystemClock.elapsedRealtime()+45000;
        while(!loaded.get()&&SystemClock.elapsedRealtime()<deadline){
            scenario.onActivity(a->{
                View decor=a.getWindow().getDecorView();
                boolean usable=decor.isAttachedToWindow()&&decor.isShown()
                        &&decor.getWidth()>0&&decor.getHeight()>0;
                loaded.set(!a.loading&&usable);
                state[0]="loading="+a.loading+" attached="+decor.isAttachedToWindow()+" shown="+decor.isShown()
                        +" windowFocus="+decor.hasWindowFocus()+" size="+decor.getWidth()+"x"+decor.getHeight();
            });
            if(!loaded.get())Thread.sleep(50);
        }
        assertTrue("Workspace model and usable native hierarchy must both be ready: "+state[0],loaded.get());
        inst.waitForIdleSync();
    }

    void waitPresented(ActivityScenario<EditorActivity> scenario)throws Exception{
        waitLoaded(scenario);
        AtomicBoolean presented=new AtomicBoolean();String[] state={"EditorActivity not observed"};
        long deadline=SystemClock.elapsedRealtime()+45000;
        while(!presented.get()&&SystemClock.elapsedRealtime()<deadline){
            scenario.onActivity(a->{
                View decor=a.getWindow().getDecorView();
                presented.set(decor.isAttachedToWindow()&&decor.isShown()&&decor.hasWindowFocus()
                        &&decor.getWidth()>0&&decor.getHeight()>0);
                state[0]="loading="+a.loading+" attached="+decor.isAttachedToWindow()+" shown="+decor.isShown()
                        +" windowFocus="+decor.hasWindowFocus()+" size="+decor.getWidth()+"x"+decor.getHeight();
            });
            if(!presented.get())Thread.sleep(50);
        }
        assertTrue("Focused native window must be presented before pixel deadlines start: "+state[0],presented.get());
    }

    @Test public void curvedTextDrawsAndSurvivesProjectAndStyleRoundTrip()throws Exception{
        EditProject p=new EditProject();EditProject.Overlay title=new EditProject.Overlay();
        title.text="CURVED TITLE";title.x=title.y=0;title.scale=1;p.overlays.add(title);
        OverlayPainter painter=new OverlayPainter(inst.getTargetContext(),p);
        Bitmap flat=Bitmap.createBitmap(640,360,Bitmap.Config.ARGB_8888);
        Bitmap curved=Bitmap.createBitmap(640,360,Bitmap.Config.ARGB_8888);
        Bitmap shifted=Bitmap.createBitmap(640,360,Bitmap.Config.ARGB_8888);
        try{
            painter.draw(new Canvas(flat),640,360,title,0);
            String old=ProjectStore.encode(p),flatKey=new PreviewIdentity(p).whole();
            assertNull(ProjectStore.decode(old).overlays.get(0).textPath);
            title.textPath=new TextPath(.9f,0,false);
            painter.draw(new Canvas(curved),640,360,title,0);
            assertNotEquals(flatKey,new PreviewIdentity(p).whole());
            assertTrue("Curve must change visible glyph pixels, not just stored state",changedGlyphs(flat,curved)>100);
            title.textPath=title.textPath.offset(.8f);
            painter.draw(new Canvas(shifted),640,360,title,0);
            assertTrue("Offset moves visible glyphs along their baseline",changedGlyphs(curved,shifted)>100);
            assertTrue("Curved text retains visible glyphs",whitePixels(curved)>100);
            EditProject.Overlay saved=ProjectStore.decode(ProjectStore.encode(p)).overlays.get(0);
            assertEquals(title.text,saved.text);assertEquals(.9f,saved.textPath.bend,.001f);
            assertEquals(.8f,saved.textPath.offset,.001f);
            assertEquals(.8f,saved.copy().textPath.offset,.001f);
            EditProject.Overlay pasted=new EditProject.Overlay();pasted.text="EDITABLE";
            assertEquals(Attributes.STYLE,Attributes.of(saved,Attributes.STYLE).applyTo(pasted,Attributes.STYLE));
            assertEquals("EDITABLE",pasted.text);assertEquals(.9f,pasted.textPath.bend,.001f);
            saved.textPath=saved.textPath.reversed();shifted.eraseColor(Color.TRANSPARENT);
            painter.draw(new Canvas(shifted),640,360,saved,0);
            assertTrue("Reverse direction still renders glyphs",whitePixels(shifted)>100);
            saved.textPath=null;shifted.eraseColor(Color.TRANSPARENT);
            painter.draw(new Canvas(shifted),640,360,saved,0);
            assertTrue("Reset restores exact legacy rendering",flat.sameAs(shifted));
        }finally{flat.recycle();curved.recycle();shifted.recycle();}
    }
    private static int whitePixels(Bitmap b){
        int n=0;for(int y=0;y<b.getHeight();y++)for(int x=0;x<b.getWidth();x++)
            if(Color.alpha(b.getPixel(x,y))>220&&Color.red(b.getPixel(x,y))>220)n++;return n;
    }
    private static int changedGlyphs(Bitmap a,Bitmap b){
        int n=0;for(int y=0;y<a.getHeight();y++)for(int x=0;x<a.getWidth();x++){
            int aa=a.getPixel(x,y),bb=b.getPixel(x,y);
            if((Color.alpha(aa)>220&&Color.red(aa)>220)!=(Color.alpha(bb)>220&&Color.red(bb)>220))n++;
        }return n;
    }
    private static void verifyTextAction(EditorActivity a, View media){
        int edits=a.undo.size(),overlays=a.project.overlays.size();
        View action=described(media,"Text settings");
        assertNotNull(action);assertEquals("text-settings",action.getTag());
        assertTrue(action.isFocusable());assertTrue(action.isEnabled());assertFalse(action.isSelected());
        assertTrue(action.performClick());assertEquals("Text settings",a.panels.title());
        EditText entry=field(a.inspector,"New layer text");assertNotNull(entry);
        assertTrue("The inspector is open on every layout",entry.isShown());
        assertNotNull(text(a.inspector,"Add text layer"));
        assertEquals(overlays,a.project.overlays.size());assertEquals(edits,a.undo.size());
        a.panels.reset();a.renderInspector();
    }
    @Test public void addDrawerPanelsLayersAndKeyframesOnPhoneAndDex()throws Exception{
        String size=override(shell("wm size")),density=override(shell("wm density"));
        try{for(boolean wide:new boolean[]{false,true}){
            shell("wm size "+(wide?"1920x1080":"1080x1920"));shell("wm density "+(wide?"160":"320"));
            EditProject p=new EditProject();p.name="V2 workspace QA";File file=new File(inst.getTargetContext().getFilesDir(),"v2-picture.png");Bitmap b=Bitmap.createBitmap(320,180,Bitmap.Config.ARGB_8888);b.eraseColor(0xFF1C5D85);try(OutputStream out=new FileOutputStream(file)){b.compress(Bitmap.CompressFormat.PNG,100,out);}b.recycle();
            EditProject.Clip c=new EditProject.Clip();c.name="Backdrop";c.image=true;c.uri=android.net.Uri.fromFile(file).toString();c.outMs=c.sourceDurationMs=4000;p.clips.add(c);new ProjectStore(inst.getTargetContext()).save(p);
            inst.getTargetContext().getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",p.id).putString("mode","AUTO").putBoolean("ui-locked",false).putInt("workspace-focus",0).commit();
            try(ActivityScenario<EditorActivity> scenario=ActivityScenario.launch(EditorActivity.class)){
                waitLoaded(scenario);
                // Browse state: project name, Settings and Export; clip tools hidden.
                scenario.onActivity(a->{View root=a.getWindow().getDecorView();if(wide)assertNotNull(text(root,"Settings"));else assertNotNull(described(root,"Project menu: "+a.project.name));assertNotNull(text(root,"Export"));assertNull(text(root,"Split"));
                    assertEquals("The requested project is loaded, not a stale save from the previous Activity",p.id,a.project.id);assertTrue(a.monitorInfo.getText().toString().startsWith(p.name));assertEquals(0xFF07111B,EditorActivity.BG);if(wide){assertNotNull(text(root,"Media Settings"));assertNull(text(root,"Project"));}else{assertNotNull(described(root,"Add content"));assertEquals(View.GONE,a.mobile.sheet.getVisibility());assertNull(text(root,"Inspector"));}
                    long duration=a.project.durationMs();if(wide)described(root,"Next frame").performClick();else a.seek(Math.round(1000d/a.project.frameRate));assertEquals(Math.round(1000d/a.project.frameRate),a.project.playheadMs);if(wide)described(root,"Previous frame").performClick();else a.seek(0);assertEquals(0,a.project.playheadMs);assertEquals(duration,a.project.durationMs());
                    if(wide)assertNotNull(described(root,"Preview scaling, volume and fullscreen"));else assertNull(described(root,"Preview resolution"));
                    if(wide){assertNotNull(described(root,"Resize timeline height"));assertNotNull(described(root,"Save project"));assertNull(text(a.mediaBrowser,"Favorites"));verifyTextAction(a,a.mediaBrowser);assertNotNull(described(root,"Grid / List: show list"));assertNotNull(described(root,"Sort media"));assertTrue(a.timeline.getWidth()>0);assertNull(text(a.header,"Audio"));assertNull("Redundant media navigation removed",text(a.mediaBrowser,"Add content"));a.tab=0;a.addDrawer.category=1;a.renderInspector();assertEquals(1,a.addDrawer.category);a.addDrawer.category=0;a.renderInspector();assertEquals("Navigation preserves the project",duration,a.project.durationMs());}
                    assertNull("No separate + Add button repeats the navigation",text(root,"+ Add"));
                    if(wide){a.tab=0;a.addDrawer.category=2;a.renderInspector();assertEquals(2,a.addDrawer.category);assertNotNull("Add categories remain reachable after removing header tabs",described(root,"Add Media"));assertNotNull("Shapes are available in the shared catalog",described(root,"Insert shape: Square"));}
                    else{described(root,"Add content").performClick();for(String filter:new String[]{"All","Video","Audio","Image","Shapes"})assertNotNull(described(root,"Filter "+filter));verifyTextAction(a,a.inspector);a.mobile.openAdd(0);described(root,"Filter Audio").performClick();assertEquals(MediaFilter.Kind.AUDIO,a.mediaKind);described(root,"Filter Shapes").performClick();}});
                Thread.sleep(300);capture(wide?"v2-wide-add-drawer":"v2-phone-add-drawer");
                scenario.onActivity(a->{a.seek(1000);described(a.getWindow().getDecorView(),"Insert shape: Square").performClick();});

                scenario.onActivity(a->{View root=a.getWindow().getDecorView();
                    assertEquals(1,a.project.overlays.size());assertEquals("Centered insertion clamps at zero",0,a.project.overlays.get(0).startMs);assertEquals(0,a.selectedOverlay);
                    // Selected layer: contextual media actions; wide layout exposes duplication/deletion in More.
                    assertEquals(1,a.project.overlays.get(0).shape);if(wide){assertNotNull(text(root,"Square"));assertNotNull(text(root,"Settings"));assertNotNull(described(root,"Selected media actions"));}else assertNotNull(described(root,"Duplicate"));
                    if(wide)assertNotNull(text(root,"Media Settings"));else assertNull(text(root,"Media Settings"));assertNotNull("Shape tools",described(root,"Media Settings: Shape & Style"));assertNull("No slip for shapes",text(root,"Slip"));assertNotNull(text(root,"Move & Transform"));
                    assertTrue(text(root,"Blending & Opacity").performClick());
                    assertTrue("Focused panel",a.panels.showing());
                    assertEquals("Blending & Opacity",a.panels.title());
                    assertNotNull("Focused panel heading",text(a.inspector,"Blending & Opacity"));
                    if(wide)assertNotNull("Desktop panel Back",text(a.inspector,"Back"));
                    else assertNull("Portrait uses edge navigation",text(root,"Back"));
                    View diamond=described(root,"Opacity keyframe: not animated • tap to animate");assertNotNull(diamond);diamond.performClick();
                    assertEquals("Diamond enables animation with a key at the playhead",1,a.project.overlays.get(0).motion.curves.get(Motion.OPACITY).size());
                    assertNotNull(described(a.getWindow().getDecorView(),"Opacity keyframe: keyframe at playhead • tap to remove"));
                    a.seek(2500);a.renderInspector();EditText exact=field(a.getWindow().getDecorView(),"Opacity exact value in percent");assertNotNull(exact);exact.setText("40");text(a.getWindow().getDecorView(),"Apply").performClick();
                    assertEquals("Edit while animated creates a second keyframe",2,a.project.overlays.get(0).motion.curves.get(Motion.OPACITY).size());
                    assertEquals(.4f,a.project.overlays.get(0).motion.value(Motion.OPACITY,2500,1),1e-3);
                });
                waitPresented(scenario);
                scenario.onActivity(a->{
                    if(wide)assertTrue(text(a.inspector,"Back").performClick());
                    else{
                        Rect drawer=new Rect();assertTrue("Phone drawer is visible",a.phoneDrawer.getGlobalVisibleRect(drawer));
                        UiGuardianPhoneRegressionTest.swipeBack(a,drawer.centerY());
                    }
                    assertFalse("Back closes the focused panel",a.panels.showing());
                    assertEquals("Back keeps the selection",0,a.selectedOverlay);assertEquals("Back keeps the playhead",2500,a.project.playheadMs);if(wide){a.moreAction("Color");a.panels.back();}else assertNotNull(described(a.getWindow().getDecorView(),"Media Settings: Shape & Style"));
                    text(a.getWindow().getDecorView(),"Move & Transform").performClick();});
                Thread.sleep(300);capture(wide?"v2-wide-transform":"v2-phone-transform");
                scenario.onActivity(a->{View root=a.getWindow().getDecorView();
                    // Per-layer lock blocks edits and is separate from the workspace lock.
                    a.moreAction("Lock layer");assertTrue(a.project.overlays.get(0).locked);assertFalse(a.uiLocked);a.panels.back();
                    if(wide)a.moreAction("Duplicate After");else described(root,"Duplicate").performClick();assertEquals("Locked layers cannot be duplicated",1,a.project.overlays.size());
                    a.nudge(10,0);assertEquals("Locked layers cannot move",0,a.project.overlays.get(0).x,0);
                    a.moreAction("Unlock layer");a.nudge(10,0);assertEquals(10*TransformMath.pixelX(1920),a.project.overlays.get(0).x,1e-5);
                    a.moreAction("Delete");assertTrue(a.project.overlays.isEmpty());a.undo(false);assertEquals("Delete is undoable",1,a.project.overlays.size());
                    a.deselect();a.tab=0;a.addDrawer.category=2;a.renderInspector();text(a.getWindow().getDecorView(),"+ Title").performClick();
                    assertEquals(2,a.project.overlays.size());assertEquals("BLACK ICE",a.project.overlays.get(1).text);
                    if(wide){a.moreAction("Edit Text");assertNotNull(text(a.inspector,"Apply text"));a.panels.back();}else{described(a.inspector,"Media Settings: Text & Style").performClick();assertNotNull("Text tools",text(a.inspector,"Edit Text"));assertNotNull(text(a.inspector,"Font"));}
                    a.panels.runTool("Edit Text");
                    assertNotNull(text(a.inspector,"Text Along Path"));
                    text(a.inspector,"Text Along Path").performClick();
                    text(a.inspector,"Enable curved text").performClick();
                    assertNotNull(a.project.overlays.get(1).textPath);
                    assertNotNull(field(a.inspector,"Bend exact value in %"));
                    text(a.inspector,"Direction: forward").performClick();
                    assertTrue(a.project.overlays.get(1).textPath.reverse);
                    text(a.inspector,"Reset to straight text").performClick();
                    assertNull(a.project.overlays.get(1).textPath);
                    // Multi-select and group.
                    a.toggleMulti(-1,0);assertEquals(2,a.multiCount());assertNotNull(startsWith(a.getWindow().getDecorView(),"2 layers selected"));a.multiAction("Group");
                    assertNotNull(a.project.overlays.get(0).group);assertEquals(a.project.overlays.get(0).group,a.project.overlays.get(1).group);
                    a.deselect();a.tab=3;a.renderInspector();View hide=described(a.getWindow().getDecorView(),"Hide "+a.project.overlays.get(1).label());assertNotNull(hide);hide.performClick();
                    assertTrue("Eye toggle hides the layer",a.project.overlays.get(1).hidden);
                    View solo=described(a.getWindow().getDecorView(),"Solo Main");assertNotNull(solo);solo.performClick();assertTrue(a.project.tracks[0].solo);a.saveNow();});
                Thread.sleep(500);capture(wide?"v2-wide-layers":"v2-phone-layers");
                scenario.recreate();waitLoaded(scenario);
                scenario.onActivity(a->{assertEquals("Saved project reopens with layers",2,a.project.overlays.size());assertTrue(a.project.overlays.get(1).hidden);assertTrue(a.project.tracks[0].solo);
                    assertEquals(2,a.project.overlays.get(0).motion.curves.get(Motion.OPACITY).size());assertNotNull(a.project.overlays.get(1).group);
                    a.project.tracks[0].solo=false;a.saveNow();});
                Thread.sleep(300);
            }
        }}finally{shell("wm size "+size);shell("wm density "+density);inst.getTargetContext().getSharedPreferences(EditorActivity.PREFS,0).edit().putString("mode","AUTO").putBoolean("ui-locked",false).putInt("workspace-focus",0).commit();}
    }
}
