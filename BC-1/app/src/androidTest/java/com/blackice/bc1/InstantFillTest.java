package com.blackice.bc1;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import static org.junit.Assert.*;
@RunWith(AndroidJUnit4.class)
public class InstantFillTest {
 EditProject prepare(WorkspaceV2Test h)throws Exception{EditProject p=new EditProject();p.name="1.4.3 • Fill & motion";for(int i=0;i<5;i++){EditProject.Overlay o=ShapeCatalog.create(i==0?26:1,0);o.endMs=10000;o.x=(i-2)*.3f;o.y=(i%2)*.25f;o.scale=.5f;p.overlays.add(o);}new ProjectStore(h.inst.getTargetContext()).save(p);h.inst.getTargetContext().getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",p.id).putString("mode","AUTO").putBoolean("ui-locked",false).putInt("workspace-focus",0).putInt("timeline-height",0).commit();return p;}
 @Test public void instantInsertionClockAndEffectsInBothLayouts()throws Exception{
  WorkspaceV2Test h=new WorkspaceV2Test();String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));
  try{for(boolean wide:new boolean[]{true,false}){h.shell("wm size "+(wide?"1920x1080":"1080x1920"));h.shell("wm density "+(wide?"160":"320"));EditProject p=prepare(h);h.inst.getTargetContext().getSharedPreferences("project-work-clocks",0).edit().putLong(p.id,123456).putBoolean(p.id+"-paused",true).commit();try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){h.waitLoaded(scene);Thread.sleep(1100);
   scene.onActivity(a->{assertTrue("Migrated time is preserved and accrual continues",a.workClock.elapsedMs()>=123456);assertFalse(a.workClock.label.isClickable());ViewGroup parent=(ViewGroup)a.workClock.label.getParent();int i=parent.indexOfChild(a.workClock.label);assertEquals(wide?"Save project":"Save project. "+a.projectSession.status(),parent.getChildAt(i+1).getContentDescription());assertNotNull("Existing Undo command",WorkspaceV2Test.described(a.timelineTools,"Undo"));assertNotNull("Existing Redo command",WorkspaceV2Test.described(a.timelineTools,"Redo"));assertFalse(a.workClock.label.getParent()==a.monitor);assertEquals(1,countClock(a.getWindow().getDecorView()));a.seek(5000);a.tab=0;a.addDrawer.category=3;a.mediaKind=MediaFilter.Kind.SHAPES;a.renderInspector();if(a.mediaGrid!=null)a.renderMediaGrid();});
   java.util.concurrent.atomic.AtomicBoolean circleReady=new java.util.concurrent.atomic.AtomicBoolean();
   for(int attempt=0;attempt<60&&!circleReady.get();attempt++){scene.onActivity(a->{View list=WorkspaceV2Test.described(a.inspector,"Project media library");if(list instanceof ListView)((ListView)list).setSelectionFromTop(1,0);circleReady.set(WorkspaceV2Test.described(a.getWindow().getDecorView(),"Insert shape: Circle")!=null);});if(!circleReady.get())Thread.sleep(50);}
   assertTrue("The actual Circle row must be bound before activating it",circleReady.get());
   scene.onActivity(a->{View shape=WorkspaceV2Test.described(a.getWindow().getDecorView(),"Insert shape: Circle");assertNotNull("Visible Circle insertion action",shape);int undo=a.undo.size();shape.performClick();shape.performClick();assertEquals(6,a.project.overlays.size());assertEquals(3500,a.overlay().startMs);assertEquals(6500,a.overlay().endMs);assertEquals(5000,a.project.playheadMs);assertEquals(0,a.overlay().x,0);assertEquals(0,a.overlay().y,0);assertEquals(undo+1,a.undo.size());a.undo(false);assertEquals(5,a.project.overlays.size());a.undo(true);assertEquals(6,a.project.overlays.size());a.selectOverlay(5);a.panels.category("Effects");long t=a.project.playheadMs;String before;try{before=ProjectStore.encode(a.project);}catch(Exception e){throw new RuntimeException(e);}View add=WorkspaceV2Test.described(a.inspector,"Add Effects");assertNotNull("Effects catalog action remains reachable",add);assertTrue(add.isEnabled());add.performClick();assertTrue(a.effectCatalog.showing);a.effectCatalog.close();try{assertEquals(before,ProjectStore.encode(a.project));}catch(Exception e){throw new RuntimeException(e);}assertNull(WorkspaceV2Test.text(a.inspector,"No effects applied"));a.panels.back();assertEquals(t,a.project.playheadMs);a.panels.category("Effects");});Thread.sleep(500);h.capture(wide?"v143-wide-effects":"v143-phone-effects");
   scene.onActivity(a->{a.panels.back();a.selectOverlay(0);a.panels.category("Color & Fill");WorkspaceV2Test.text(a.inspector,"Linear gradient").performClick();a.fillPanel.commit("Gradient fixture",()->{FillStyle f=a.overlay().fill;f.stops.get(f.active.get(0)).color.base=0xFF0088FF;f.stops.get(f.active.get(1)).color.base=0xFF77F5FF;f.angle.base=45;});});Thread.sleep(350);h.capture(wide?"v143-wide-fill-ramp":"v143-phone-fill-ramp");
   scene.onActivity(a->{ViewParent parent=a.inspector.getParent();if(parent instanceof ScrollView)((ScrollView)parent).scrollTo(0,Math.max(0,a.fillPanel.wheel.getTop()-a.dp(42)));});Thread.sleep(600);h.capture(wide?"v143-wide-color-wheel":"v143-phone-color-wheel");scene.onActivity(a->{Bitmap rendered=a.liveView.getBitmap();assertNotNull(rendered);int center=rendered.getPixel(Math.round(rendered.getWidth()*.2f),rendered.getHeight()/2);assertTrue("Resized preview keeps the clover aligned with its transform center",Color.blue(center)>100);rendered.recycle();});
   scene.onActivity(a->{int before=a.undo.size();a.fillPanel.begin();a.fillPanel.live(()->a.fillPanel.color().set(a.fillPanel.time(),0x8044AAEE));a.fillPanel.live(()->a.fillPanel.color().set(a.fillPanel.time(),0x8055BBFF));a.fillPanel.end(false);assertEquals(before+1,a.undo.size());a.undo(false);a.undo(true);a.saveNow();if(wide){assertTrue("Five complete rows plus ruler fit",((View)a.timelineScroll.getParent()).getHeight()>=a.dp(TimelineView.RULER_DP+5*TimelineView.ROW_DP));verifyFifthRow(a);}});Thread.sleep(600);scene.recreate();h.waitLoaded(scene);scene.onActivity(a->{assertEquals(6,a.project.overlays.size());assertTrue(a.project.overlays.get(0).fill.gradient);assertEquals(0x8055BBFF,(int)a.project.overlays.get(0).fill.stops.get(a.project.overlays.get(0).fill.active.get(0)).color.at(5000));});
  }}}finally{h.shell("wm size "+size);h.shell("wm density "+density);}
 }
 static void verifyFifthRow(EditorActivity a){TimelineView.Row row=a.timeline.rows().get(4);assertEquals(1,row.kind);float y=row.top+a.dp(TimelineView.ROW_DP/2f);assertEquals(row.index,a.timeline.hitOverlay(a.timeline.x(5000),y));android.view.accessibility.AccessibilityNodeInfo node=a.timeline.getAccessibilityNodeProvider().createAccessibilityNodeInfo(4);Rect bounds=new Rect();node.getBoundsInParent(bounds);assertEquals(a.dp(TimelineView.ROW_DP),bounds.height());node.recycle();a.selectOverlay(row.index);a.snapping=false;long old=a.overlay().endMs,down=android.os.SystemClock.uptimeMillis();touch(a.timeline,down,MotionEvent.ACTION_DOWN,a.timeline.x(old),y);touch(a.timeline,down,MotionEvent.ACTION_MOVE,a.timeline.x(old-500),y);touch(a.timeline,down,MotionEvent.ACTION_UP,a.timeline.x(old-500),y);assertEquals(old-500,a.overlay().endMs,34);a.undo(false);assertEquals(old,a.project.overlays.get(row.index).endMs);a.selectOverlay(0);a.saveNow();}
 static int countClock(View v){int n=v.getContentDescription()!=null&&v.getContentDescription().toString().startsWith("Project work clock")?1:0;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)n+=countClock(((ViewGroup)v).getChildAt(i));return n;}
 @Test public void mediaDoubleActivationAndMarkerDragsAreSingleUndoActions()throws Exception{
  WorkspaceV2Test h=new WorkspaceV2Test();String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));try{h.shell("wm size 1920x1080");h.shell("wm density 160");prepare(h);Bitmap fixture=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888);fixture.eraseColor(Color.CYAN);try(OutputStream out=new FileOutputStream(new File(h.inst.getTargetContext().getFilesDir(),"quick-fixture.png"))){fixture.compress(Bitmap.CompressFormat.PNG,100,out);}fixture.recycle();try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){h.waitLoaded(scene);scene.onActivity(a->{EditProject.Clip asset=new EditProject.Clip();asset.image=true;asset.name="Quick image";asset.uri=android.net.Uri.fromFile(new File(a.getFilesDir(),"quick-fixture.png")).toString();asset.outMs=asset.sourceDurationMs=3000;a.project.library.add(asset);a.seek(5000);a.mediaKind=MediaFilter.Kind.ALL;a.renderMediaGrid();View card=WorkspaceV2Test.described(a.mediaGrid,"Media Quick image");card.performClick();assertTrue(a.project.clips.isEmpty());WorkspaceV2Test.described(a.mediaGrid,"Media Quick image").performClick();assertEquals(1,a.project.clips.size());assertEquals(3500,a.clip().startMs);assertEquals(5000,a.project.playheadMs);a.undo(false);assertTrue(a.project.clips.isEmpty());
   LandmarkControls.add(a,1000);LandmarkControls.add(a,1001);assertEquals(1,a.project.landmarks.size());String id=a.project.landmarks.get(0).id;a.seek(1000);a.zoomTimeline(2,Float.NaN);a.timeline.syncScroll();long down=android.os.SystemClock.uptimeMillis();float x=a.timeline.x(1000),to=a.timeline.x(1800);touch(a.timeline,down,MotionEvent.ACTION_DOWN,x,10);touch(a.timeline,down,MotionEvent.ACTION_MOVE,to,10);touch(a.timeline,down,MotionEvent.ACTION_UP,to,10);assertEquals(id,a.project.landmarks.get(0).id);assertEquals(1800,a.project.landmarks.get(0).timeMs,34);a.undo(false);assertEquals(1000,a.project.landmarks.get(0).timeMs);for(int i=2;i<=5;i++)LandmarkControls.add(a,i*1000);assertEquals(5,a.project.landmarks.size());LandmarkControls.add(a,9000);assertEquals(5,a.project.landmarks.size());a.edit("Delete marker",()->a.project.landmarks.remove(0));LandmarkControls.add(a,9000);assertEquals(5,a.project.landmarks.size());});
  }}finally{h.shell("wm size "+size);h.shell("wm density "+density);}
 }
 @Test public void toolbarMarkerDragCreatesOnceAndCancelLeavesProjectUntouched()throws Exception{
  WorkspaceV2Test h=new WorkspaceV2Test();String size=h.override(h.shell("wm size")),density=h.override(h.shell("wm density"));try{h.shell("wm size 1920x1080");h.shell("wm density 160");prepare(h);try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){h.waitLoaded(scene);Thread.sleep(600);final float[] xy=new float[4];scene.onActivity(a->{a.seek(0);int[] loc=new int[2];a.markerCount.getLocationOnScreen(loc);xy[0]=loc[0]+a.markerCount.getWidth()/2f;xy[1]=loc[1]+a.markerCount.getHeight()/2f;a.timeline.getLocationOnScreen(loc);xy[2]=loc[0]+a.timeline.x(2000);xy[3]=loc[1]+a.dp(12);});pointerDrag(h,scene,xy,false);scene.onActivity(a->{assertEquals(1,a.project.landmarks.size());assertEquals(2000,a.project.landmarks.get(0).timeMs,80);assertEquals(1,a.undo.size());a.undo(false);assertTrue(a.project.landmarks.isEmpty());});pointerDrag(h,scene,xy,true);scene.onActivity(a->{assertTrue(a.project.landmarks.isEmpty());assertTrue(a.undo.isEmpty());a.tab=0;a.addDrawer.category=1;a.renderInspector();TextView speech=WorkspaceV2Test.text(a.inspector,"Speech to Text");assertNotNull(speech);speech.performClick();assertTrue(a.message.contains("Select"));assertTrue(a.undo.isEmpty());});}
  }finally{h.shell("wm size "+size);h.shell("wm density "+density);}
 }
 static void pointerDrag(WorkspaceV2Test h,ActivityScenario<EditorActivity> scene,float[] p,boolean cancel)throws Exception{
  java.util.concurrent.atomic.AtomicBoolean started=new java.util.concurrent.atomic.AtomicBoolean(),ended=new java.util.concurrent.atomic.AtomicBoolean(),dropped=new java.util.concurrent.atomic.AtomicBoolean();
  scene.onActivity(a->a.timeline.setOnDragListener((v,e)->{if(e.getLocalState() instanceof LandmarkControls.Drag){if(e.getAction()==DragEvent.ACTION_DRAG_STARTED)started.set(true);if(e.getAction()==DragEvent.ACTION_DROP)dropped.set(true);if(e.getAction()==DragEvent.ACTION_DRAG_ENDED)ended.set(true);}return false;}));
  try{long down=android.os.SystemClock.uptimeMillis();
   // Waiting for each injected event's compositor fences stretched this short swipe beyond the
   // platform long-press timeout. Queue a real continuous touch gesture; observe actual drag events.
   for(int i=0;i<=12;i++){float t=i/12f;MotionEvent e=MotionEvent.obtain(down,android.os.SystemClock.uptimeMillis(),i==0?MotionEvent.ACTION_DOWN:MotionEvent.ACTION_MOVE,p[0]+(p[2]-p[0])*t,p[1]+(p[3]-p[1])*t,0);e.setSource(InputDevice.SOURCE_TOUCHSCREEN);assertTrue(h.inst.getUiAutomation().injectInputEvent(e,false));e.recycle();Thread.sleep(8);}
   long deadline=android.os.SystemClock.uptimeMillis()+2000;while(!started.get()&&android.os.SystemClock.uptimeMillis()<deadline)Thread.sleep(10);assertTrue("The toolbar must start a real marker drag",started.get());
   MotionEvent end=MotionEvent.obtain(down,android.os.SystemClock.uptimeMillis(),cancel?MotionEvent.ACTION_CANCEL:MotionEvent.ACTION_UP,p[2],p[3],0);end.setSource(InputDevice.SOURCE_TOUCHSCREEN);assertTrue(h.inst.getUiAutomation().injectInputEvent(end,false));end.recycle();
   deadline=android.os.SystemClock.uptimeMillis()+2000;while(!ended.get()&&android.os.SystemClock.uptimeMillis()<deadline)Thread.sleep(10);assertTrue("The actual marker drag must finish",ended.get());h.inst.waitForIdleSync();assertEquals("Cancellation never dispatches a drop",!cancel,dropped.get());
  }finally{scene.onActivity(a->a.timeline.setOnDragListener(null));}
 }

 static void touch(View v,long down,int action,float x,float y){MotionEvent e=MotionEvent.obtain(down,down+100,action,x,y,0);v.onTouchEvent(e);e.recycle();}
 @Test public void cloverIsSolidAndHugeShapesRemainFrameBounded()throws Exception{
  WorkspaceV2Test h=new WorkspaceV2Test();OverlayPainter painter=new OverlayPainter(h.inst.getTargetContext());try{for(int shape:new int[]{26,1,2}){EditProject.Overlay o=ShapeCatalog.create(shape,0);o.scale=shape==26?1:70;o.rotation=27;o.color=0x80FF0000;o.opacity=.5f;Bitmap b=Bitmap.createBitmap(640,360,Bitmap.Config.ARGB_8888);painter.draw(new Canvas(b),640,360,o,0);assertEquals("Fill alpha applied once",64,Color.alpha(b.getPixel(320,180)),3);if(shape!=26)for(int[] pt:new int[][]{{0,0},{639,0},{0,359},{639,359}})assertEquals(64,Color.alpha(b.getPixel(pt[0],pt[1])),3);b.recycle();}
   EditProject.Overlay o=ShapeCatalog.create(1,0);o.scale=5;o.fill=new FillStyle(Color.RED);o.fill.gradient=true;o.fill.stops.get(o.fill.active.get(1)).color.base=Color.BLUE;Bitmap b=Bitmap.createBitmap(320,180,Bitmap.Config.ARGB_8888);painter.draw(new Canvas(b),320,180,o,0);assertTrue(Color.red(b.getPixel(30,90))>Color.red(b.getPixel(290,90)));assertTrue(Color.blue(b.getPixel(30,90))<Color.blue(b.getPixel(290,90)));b.recycle();
  }finally{painter.release();}
 }
 private static void submitStyleValue(EditText field,String text){
  assertNotNull(field);
  field.setText(text);
  field.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
 }
 @Test public void shapeChoicesFillAndBorderRemainIndependentAfterReopen()throws Exception{
  WorkspaceV2Test h=new WorkspaceV2Test();prepare(h);
  try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
   h.waitLoaded(scene);
   scene.onActivity(a->{
    a.selectOverlay(0);a.seek(0);a.panels.reset();a.panels.category("Shape & Style");
    String id=a.overlay().id;
    assertTrue(WorkspaceV2Test.text(a.inspector,"All Shapes").isClickable());
    assertTrue(WorkspaceV2Test.described(a.inspector,"About shape proportions").isClickable());
    for(String name:new String[]{"Square","Circle","Triangle","Star","Heart","Hexagon"})
     assertTrue(WorkspaceV2Test.described(a.inspector,"Change shape to "+name).isClickable());
    assertTrue(WorkspaceV2Test.described(a.inspector,"Change shape to Heart").performClick());
    assertEquals(id,a.overlay().id);assertEquals(23,a.overlay().shape);
    assertTrue(WorkspaceV2Test.text(a.inspector,"Color & Fill").performClick());
    assertTrue(WorkspaceV2Test.described(a.inspector,"Fill eyedropper").isClickable());
    submitStyleValue(a.fillPanel.hex,"#FF000080");
    assertEquals(0x80ff0000,(int)a.overlay().fill.solid.at(0));
    assertEquals("255, 0, 0, 128",a.fillPanel.rgba.getText().toString());
    submitStyleValue(a.fillPanel.rgba,"255, 0, 0, 255");
    assertEquals("#FF0000FF",a.fillPanel.hex.getText().toString());
    assertTrue(WorkspaceV2Test.described(a.inspector,"Brightness keyframe").performClick());
    a.seek(1000);
    submitStyleValue(WorkspaceV2Test.field(a.inspector,"Brightness exact value in percent"),"50");
    submitStyleValue(WorkspaceV2Test.field(a.inspector,"Fill alpha exact value in percent"),"50");
    FillStyle.Track solid=a.overlay().fill.solid;
    assertEquals(2,solid.brightness.keys.size());assertTrue(solid.alpha.keys.isEmpty());
    assertEquals(0x80ff0000,(int)solid.at(0));assertEquals(0x80800000,(int)solid.at(1000));
    assertTrue(WorkspaceV2Test.described(a.inspector,"Reset Fill alpha").performClick());
    assertEquals(0xff800000,(int)a.overlay().fill.solid.at(1000));
    a.panels.back();
    assertTrue(WorkspaceV2Test.text(a.inspector,"Border & Shadow").performClick());
    assertTrue(WorkspaceV2Test.described(a.inspector,"Border eyedropper").isClickable());
    assertTrue(WorkspaceV2Test.described(a.inspector,"Border color #40BFFF").performClick());
    assertEquals(0xff40bfff,a.overlay().borderColor);
    assertTrue(WorkspaceV2Test.described(a.inspector,"Border width keyframe").performClick());
    a.seek(2000);
    submitStyleValue(WorkspaceV2Test.field(a.inspector,"Border width exact value in percent"),"8.5");
    submitStyleValue(WorkspaceV2Test.field(a.inspector,"Shadow exact value in percent"),"20");
    assertEquals(.085,LayerGeometry.borderWidth(a.overlay(),2000),1e-5);
    assertEquals(0,LayerGeometry.borderWidth(a.overlay(),1000),0);
    assertEquals(.2,LayerGeometry.shadow(a.overlay(),1000),1e-5);
    a.undo(false);assertEquals(0,LayerGeometry.shadow(a.overlay(),1000),0);
    a.undo(true);a.saveNow();
   });
   h.inst.waitForIdleSync();scene.recreate();h.waitLoaded(scene);
   scene.onActivity(a->{
    EditProject.Overlay o=a.project.overlays.get(0);
    assertEquals(23,o.shape);
    assertEquals(0xff800000,(int)o.fill.solid.at(1000));
    assertEquals(0xff40bfff,o.borderColor);
    assertEquals(.085,LayerGeometry.borderWidth(o,2000),1e-5);
    assertEquals(.2,LayerGeometry.shadow(o,1000),1e-5);
   });
  }
 }
 @Test public void localTimeControlsRenderedFillAlphaBrightnessAndBorder()throws Exception{
  WorkspaceV2Test h=new WorkspaceV2Test();
  OverlayPainter painter=new OverlayPainter(h.inst.getTargetContext());
  Bitmap frame=Bitmap.createBitmap(320,180,Bitmap.Config.ARGB_8888);
  try{
   EditProject.Overlay o=ShapeCatalog.create(1,900);o.scale=1;o.borderColor=Color.BLUE;
   o.fill=new FillStyle(Color.RED);
   for(FillStyle.Track track:new FillStyle.Track[]{o.fill.solid.alpha,o.fill.solid.brightness}){
    track.base=1;track.toggle(0);track.set(1000,.5);
   }
   o.fill.borderWidth.base=0;o.fill.borderWidth.toggle(0);o.fill.borderWidth.set(1000,.8);
   Canvas canvas=new Canvas(frame);painter.draw(canvas,320,180,o,0);
   assertEquals(Color.RED,frame.getPixel(160,90));
   assertEquals(0,Color.alpha(frame.getPixel(197,90)));
   frame.eraseColor(Color.TRANSPARENT);painter.draw(canvas,320,180,o,1000);
   int center=frame.getPixel(160,90);
   assertEquals(128,Color.alpha(center),1);
   assertEquals(128,Color.red(center),2);
   assertEquals(0,Color.blue(center));
   assertEquals(Color.BLUE,frame.getPixel(197,90));
  }finally{frame.recycle();painter.release();}
 }
}
