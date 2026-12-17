package com.blackice.bc1;
import android.graphics.*;
import android.view.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.*;
import com.blackice.bc1.engine.bc.BcExporter;
import java.io.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
@RunWith(AndroidJUnit4.class)
public class MobileSheetTest {
 @Test public void emptyProjectShapeSheetPreservesFrameAndPersistsVectors()throws Exception{
  WorkspaceV2Test h=new WorkspaceV2Test();String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
  try{h.shell("wm size 1080x1920");h.shell("wm density 480");EditProject p=new EditProject();p.name="Mobile V1";new ProjectStore(h.inst.getTargetContext()).save(p);h.inst.getTargetContext().getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",p.id).putString("mode","PHONE").putBoolean("ui-locked",false).commit();
   try(ActivityScenario<EditorActivity> scenario=ActivityScenario.launch(EditorActivity.class)){
    h.waitLoaded(scenario);Thread.sleep(250);
    scenario.onActivity(a->{assertNotNull(a.mobile);assertEquals(View.GONE,a.mobile.sheet.getVisibility());assertEquals("Tap + to add media.",a.emptyPreview.getText().toString());a.mobile.openAdd(3);});Thread.sleep(300);h.capture("v130-add-shapes");
    scenario.onActivity(a->{assertEquals(3,a.addDrawer.category);int preview=a.phonePreview.getHeight();View surface=a.surface;long at=a.project.playheadMs;assertEquals(View.VISIBLE,a.mobile.sheet.getVisibility());a.mobile.dismiss();assertEquals(at,a.project.playheadMs);assertSame(surface,a.surface);assertEquals(preview,a.phonePreview.getHeight());a.mobile.openAdd(3);a.addOverlay(2,"",1);assertEquals(1,a.project.overlays.size());assertEquals(0,a.project.overlays.get(0).startMs);assertEquals(3000,a.project.overlays.get(0).endMs);a.undo(false);assertTrue(a.project.overlays.isEmpty());a.undo(true);assertEquals(1,a.project.overlays.size());a.seek(500);a.mobile.openAdd(0);a.onKeyDown(KeyEvent.KEYCODE_BACK,new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_BACK));assertEquals(500,a.project.playheadMs);assertEquals(View.GONE,a.mobile.sheet.getVisibility());a.saveNow();});
    Thread.sleep(700);scenario.recreate();h.waitLoaded(scenario);Thread.sleep(300);scenario.onActivity(a->{assertEquals(1,a.project.overlays.size());assertEquals(2,a.project.overlays.get(0).shape);assertEquals(3000,a.project.durationMs());a.mobile.dismiss();});
    AtomicBoolean rendered=new AtomicBoolean();long until=android.os.SystemClock.elapsedRealtime()+30000;
    while(!rendered.get()&&android.os.SystemClock.elapsedRealtime()<until){scenario.onActivity(a->{Bitmap frame=a.liveView.getBitmap();if(frame!=null){int pixel=frame.getPixel(frame.getWidth()/2,frame.getHeight()/2);rendered.set(a.live.lastFrameMs()==500&&Color.blue(pixel)>100&&Color.green(pixel)>70);frame.recycle();}});Thread.sleep(100);}
    scenario.onActivity(a->assertTrue("Reopened vector must be visibly rendered: "+a.live.debug(),rendered.get()));h.capture("v130-main-workspace");
   }
   // All shape IDs persist, have nonempty vector geometry, and render through the shared painter.
   // A single preview supports 20 simultaneous overlays. Keep the full capacity
   // test and use another real export for the remaining shapes, including Cinema.
   int tested=0;
   for(int first=1;first<EditProject.SHAPES.length;first+=20){
    EditProject vectors=new EditProject();
    int limit=Math.min(first+20,EditProject.SHAPES.length);
    for(int id=first;id<limit;id++){
     EditProject.Overlay o=ShapeCatalog.create(id,0);o.endMs=1000;vectors.overlays.add(o);
     RectF bounds=new RectF();ShapePaths.create(id,50,2).computeBounds(bounds,true);
     assertTrue(EditProject.SHAPES[id],bounds.width()>0&&bounds.height()>0);
    }
    EditProject loaded=ProjectStore.decode(ProjectStore.encode(vectors));
    assertEquals(limit-first,loaded.overlays.size());
    if(first==1)assertEquals(20,loaded.overlays.size());
    for(int i=0;i<loaded.overlays.size();i++)assertEquals(first+i,loaded.overlays.get(i).shape);
    File out=new File(h.inst.getTargetContext().getFilesDir(),first==1?"qa/v130-shapes-only.mp4":"qa/v130-shapes-"+first+".mp4");
    out.getParentFile().mkdirs();new BcExporter(h.inst.getTargetContext(),loaded,180,new AtomicBoolean(),n->{}).export(out);
    assertTrue(out.length()>1000);tested+=loaded.overlays.size();
   }
   assertEquals(EditProject.SHAPES.length-1,tested);
  }finally{h.shell("wm size "+size);h.shell("wm density "+density);h.inst.getTargetContext().getSharedPreferences(EditorActivity.PREFS,0).edit().putString("mode","AUTO").commit();}
 }
}
