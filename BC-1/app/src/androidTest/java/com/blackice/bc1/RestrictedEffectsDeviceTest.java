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
