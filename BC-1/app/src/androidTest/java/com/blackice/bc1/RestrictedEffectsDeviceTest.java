package com.blackice.bc1;
import android.content.Context;
import android.graphics.Bitmap;
import android.view.View;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.ProjectStore;
import java.io.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public final class RestrictedEffectsDeviceTest {
    private final WorkspaceV2Test h=new WorkspaceV2Test();
    private File fixture(String name)throws Exception {
        Context c=h.inst.getTargetContext();
        File f=new File(c.getFilesDir(),name);
        try(InputStream in=h.inst.getContext().getAssets().open(name);OutputStream out=new FileOutputStream(f)){
            byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);
        }
        return f;
    }
    private void choose(EditorActivity a,String query,String description){
        if(!a.effectCatalog.showing)a.effectCatalog.open();
        View root=a.getWindow().getDecorView();
        WorkspaceV2Test.field(root,"Search effects...").setText(query);
        View action=WorkspaceV2Test.described(root,description);
        assertNotNull(description,action);
        assertTrue(action.isEnabled());
        assertTrue(action.performClick());
    }
    @Test public void testPackageBrandingAndNativeGrainSelection()throws Exception{
        Context c=h.inst.getTargetContext();
        assertEquals("com.blackice.bc1.testapp01",c.getPackageName());
        assertEquals("TEST APP01",c.getApplicationInfo().loadLabel(c.getPackageManager()).toString());
        try(ProjectFixtureScope fixtures=new ProjectFixtureScope(c,EditorActivity.PREFS)){
            EditProject p=fixtures.track(new EditProject());
            p.name="Test effects fixture";
            EditProject.Clip clip=new EditProject.Clip();
            clip.image=true;clip.name="Chart";clip.uri=android.net.Uri.fromFile(fixture("qc-chart.png")).toString();
            clip.width=320;clip.height=180;clip.outMs=clip.sourceDurationMs=4000;p.clips.add(clip);
            new ProjectStore(c).save(p);
            c.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",p.id)
                    .putString("mode","PHONE").putBoolean("ui-locked",false).commit();
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                h.waitLoaded(scene);
                scene.onActivity(a->{
                    assertNull(WorkspaceV2Test.described(a.getWindow().getDecorView(),"BLACK ICE BI logo"));
                    a.selectClip(0,false);a.panels.category("Effects");
                    choose(a,"Fine Grain","Fine Grain. Apply effect.");
                    assertEquals(42,a.clip().effect);
                    assertEquals(.45f,a.clip().effectParams()[0],.0001f);
                    String slot=a.clip().effects().get(0).id;
                    choose(a,"Coarse Grain","Coarse Grain. Applied. Open settings.");
                    assertEquals(1,a.clip().effects().size());
                    assertEquals(slot,a.clip().effects().get(0).id);
                    assertEquals(.95f,a.clip().effectParams()[0],.0001f);
                    a.undo(false);
                    assertEquals(.45f,a.clip().effectParams()[0],.0001f);
                });
            }
        }
    }
    // Exercise a real screen tap, not View.performClick(), which bypasses
    // hit testing, clipping, scrolling, and parent touch interception.
    private void tapCardLabel(ActivityScenario<EditorActivity> scene,String description,String label)throws Exception {
        h.waitPresented(scene);
        scene.onActivity(a->{
            View card=WorkspaceV2Test.described(a.getWindow().getDecorView(),description);
            assertNotNull(description,card);
            assertTrue("The selected layer must enable the card",card.isEnabled());
            View name=WorkspaceV2Test.text(card,label);
            assertNotNull(label,name);
            name.requestRectangleOnScreen(new android.graphics.Rect(0,0,name.getWidth(),name.getHeight()),true);
        });
        h.inst.waitForIdleSync();
        int[] point=new int[2];
        scene.onActivity(a->{
            View card=WorkspaceV2Test.described(a.getWindow().getDecorView(),description);
            assertNotNull(description,card);
            View name=WorkspaceV2Test.text(card,label);
            assertNotNull(label,name);
            android.graphics.Rect visible=new android.graphics.Rect();
            assertTrue("The name has an actual visible touch target",name.getLocalVisibleRect(visible));
            assertTrue("The visible touch target must be nonempty",visible.width()>0&&visible.height()>0);
            name.getLocationOnScreen(point);
            point[0]+=visible.centerX();point[1]+=visible.centerY();
        });
        h.shell("input tap "+point[0]+" "+point[1]);
        h.inst.waitForIdleSync();
    }
    private void nativeImageLayerTap(boolean overlay)throws Exception {
        Context c=h.inst.getTargetContext();
        try(ProjectFixtureScope fixtures=new ProjectFixtureScope(c,EditorActivity.PREFS)){
            EditProject p=fixtures.track(new EditProject());
            p.name="Physical image tap fixture";
            String uri=android.net.Uri.fromFile(fixture("qc-chart.png")).toString();
            EditProject.Clip clip=new EditProject.Clip();
            clip.image=true;clip.name="Chart";clip.uri=uri;clip.width=320;clip.height=180;
            clip.outMs=clip.sourceDurationMs=4000;p.clips.add(clip);
            if(overlay){
                EditProject.Overlay img=new EditProject.Overlay();
                img.imageUri=uri;img.text="";img.name="Chart overlay";img.endMs=4000;p.overlays.add(img);
            }
            new ProjectStore(c).save(p);
            c.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",p.id)
                .putString("mode","PHONE").putBoolean("ui-locked",false).commit();
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                h.waitPresented(scene);
                scene.onActivity(a->{
                    if(overlay)a.selectOverlay(0);else a.selectClip(0,false);
                    a.panels.category("Effects");
                    assertTrue("The real Effects catalog should open",a.effectCatalog.showing);
                    assertNotNull(a.effectCatalog.target());
                });
                // A user browsing the actual catalog without searching should be able
                // to tap the visible grain name and have it applied immediately.
                h.capture(overlay?"before-overlay-effect-tap":"before-image-effect-tap");
                tapCardLabel(scene,"Fine Grain. Apply effect.","Fine Grain");
                h.capture(overlay?"after-overlay-effect-tap":"after-image-effect-tap");
                scene.onActivity(a->{
                    EditProject.EffectLayer target=overlay?a.overlay():a.clip();
                    assertNotNull(target);
                    assertEquals("A physical tap must add to the selected image layer",1,target.effects().size());
                    assertEquals(42,target.effects().get(0).type);
                    assertEquals(.45f,target.effectParams()[0],.0001f);
                    if(overlay)assertFalse("Do not alter the background",a.project.clips.get(0).hasEffects());
                    assertFalse("The phone must reveal the applied controls",a.effectCatalog.showing);
                    a.effectCatalog.chooseFor(null);
                    WorkspaceV2Test.field(a.getWindow().getDecorView(),"Search effects...").setText("RGB Split");
                });
                tapCardLabel(scene,"RGB Split. Apply effect.","RGB Split");
                scene.onActivity(a->{
                    EditProject.EffectLayer target=overlay?a.overlay():a.clip();
                    assertEquals("Second tap must append rather than replace",2,target.effects().size());
                    assertEquals(42,target.effects().get(0).type);
                    assertEquals(46,target.effects().get(1).type);
                    if(overlay)assertFalse(a.project.clips.get(0).hasEffects());
                });
            }
        }
    }
    @Test public void physicalTapAppliesEffectsToImageClip()throws Exception{nativeImageLayerTap(false);}
    @Test public void physicalTapAppliesEffectsToImageOverlay()throws Exception{nativeImageLayerTap(true);}
    private void media(String variant,String source)throws Exception{
        File root=new File(h.inst.getTargetContext().getFilesDir(),"qa/test-app01-"+variant+"-"+source);
        assertTrue(root.mkdirs());
        new VisualMediaCase(h.inst).run("effect/42/"+source+"/"+variant+"/static",
                fixture("qc-chart.png"),fixture("qc-chart.mp4"),root);
    }
    @Test public void fineGrainImagePlayAndDecodedExport()throws Exception{media("fine-grain","image");}
    @Test public void fineGrainVideoPlayAndDecodedExport()throws Exception{media("fine-grain","video");}
    @Test public void coarseGrainImagePlayAndDecodedExport()throws Exception{media("coarse-grain","image");}
    @Test public void coarseGrainVideoPlayAndDecodedExport()throws Exception{media("coarse-grain","video");}
}
