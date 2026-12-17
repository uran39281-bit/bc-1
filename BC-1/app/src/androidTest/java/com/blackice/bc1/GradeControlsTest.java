package com.blackice.bc1;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.*;
import com.blackice.bc1.engine.bc.LayerCapture;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Real Android bitmap input, point editing, snapshot persistence and GPU grade output. */
@RunWith(AndroidJUnit4.class)
public final class GradeControlsTest {
    private final WorkspaceV2Test h=new WorkspaceV2Test();

    private static void gesture(View view,float x,float y,float toX,float toY,boolean cancel) {
        long start=SystemClock.uptimeMillis();
        int[] actions={MotionEvent.ACTION_DOWN,MotionEvent.ACTION_MOVE,cancel?MotionEvent.ACTION_CANCEL:MotionEvent.ACTION_UP};
        for(int i=0;i<3;i++){
            MotionEvent e=MotionEvent.obtain(start,start+16*i,actions[i],i==0?x:toX,i==0?y:toY,0);
            try{assertTrue(view.dispatchTouchEvent(e));}
            finally{e.recycle();}
        }
    }

    @Test public void photoRegionAndPerChannelEditsKeepDraftUntilApply()throws Exception {
        Context context=h.inst.getTargetContext();
        try(ProjectFixtureScope fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS,ReleaseNotes.PREFS)){
            EditProject draft=fixtures.track(new EditProject());
            draft.overlays.add(ShapeCatalog.create(1,0));
            new ProjectStore(context).save(draft);
            context.getSharedPreferences(EditorActivity.PREFS,0).edit().putString("last-project",draft.id).commit();
            context.getSharedPreferences(ReleaseNotes.PREFS,0).edit().putLong(ReleaseNotes.ACK,ReleaseNotes.versionCode(context)).commit();
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(EditorActivity.class)){
                h.waitLoaded(scene);
                scene.onActivity(a->{
                    int edits=a.undo.size();
                    Bitmap stripes=Bitmap.createBitmap(100,50,Bitmap.Config.ARGB_8888);
                    for(int x=0;x<100;x++)for(int y=0;y<50;y++)stripes.setPixel(x,y,x<50?0xff5080b0:0xffcc5533);
                    FrameLayout parent=new FrameLayout(a);
                    GradeViews.Region area=new GradeViews.Region(a,stripes);
                    parent.addView(area);
                    area.changed=()->{};
                    area.layout(0,0,400,400);
                    gesture(area,20,120,175,270,false);
                    GradeLut.Stats gray=GradeLut.Stats.measure(new int[]{0xff808080},1,0,0,1,1);
                    GradeLut.Tone tone=new GradeLut.Tone(gray,area.stats());
                    tone.light=100;tone.color=100;
                    assertEquals(0xff5080b0,tone.preview(0xff808080,1));
                    area.reset();
                    assertEquals("Full photo selected",area.describe());

                    GradeLut.Curves c=new GradeLut.Curves();
                    GradeViews.Proof proof=new GradeViews.Proof(a,stripes,c,1f);
                    GradeViews.Graph graph=new GradeViews.Graph(a,c,proof.histogram,proof::update);
                    parent.addView(graph);
                    graph.layout(0,0,640,440);
                    graph.select(3);
                    gesture(graph,320,220,320,120,true);
                    assertEquals("Cancel removes new point",2,c.count(3));
                    gesture(graph,320,220,320,120,false);
                    assertEquals(3,c.count(3));
                    assertTrue((c.preview(0xff808080,1)&255)>170);
                    assertEquals(2,c.count(0));
                    assertTrue(proof.status.getText().toString().contains("RGB clipping"));
                    graph.remove();
                    assertEquals(2,c.count(3));
                    assertEquals(edits,a.undo.size());
                    stripes.recycle();
                });
            }
        }
    }

    @Test public void toneAndCurveRenderOnLayerInputWithAnimatedStrength()throws Exception{
        Context context=h.inst.getTargetContext();
        EditProject p=new EditProject();
        EditProject.Overlay box=ShapeCatalog.create(1,0);
        box.color=0xff808080;
        p.overlays.add(box);
        String id=box.addEffect(11);
        Bitmap frame=LayerCapture.effectInput(context,p.copy(),box.id,id,false,180);
        GradeLut.Stats source;
        try{source=GradeViews.stats(frame);}
        finally{frame.recycle();}
        GradeLut.Stats destination=GradeLut.Stats.measure(new int[]{0xff5080b0},1,0,0,1,1);
        GradeLut.Tone tone=new GradeLut.Tone(source,destination);
        tone.light=tone.color=100;
        EffectInstance e=box.effect(id);
        e.settings=GradeLut.settings(e,"tone",tone.json());
        e.motion.put(Motion.INTENSITY,new Motion.Key(0,0));
        e.motion.put(Motion.INTENSITY,new Motion.Key(1000,1));
        box.updateEffect(e);
        checkCenter(context,p,box.id,0,box.color);
        checkCenter(context,p,box.id,1000,0xff5080b0);
        box.replaceEffect(id,20);
        GradeLut.Curves curves=new GradeLut.Curves();
        curves.move(1,0,0,240);
        curves.move(1,1,255,240);
        e=box.effect(id);
        e.settings=GradeLut.settings(e,"curves",curves.json());
        e.intensity=1;
        box.updateEffect(e);
        checkCenter(context,p,box.id,500,0xfff08080);
    }

    private static void checkCenter(Context context,EditProject p,String layer,long at,int color)throws Exception{
        EditProject restored=ProjectStore.decode(ProjectStore.encode(p));
        Bitmap frame=LayerCapture.render(context,restored,layer,at,180);
        try{
            int result=frame.getPixel(frame.getWidth()/2,frame.getHeight()/2);
            assertEquals(Color.red(color),Color.red(result),4);
            assertEquals(Color.green(color),Color.green(result),4);
            assertEquals(Color.blue(color),Color.blue(result),4);
            assertEquals(0,Color.alpha(frame.getPixel(0,0)));
        }finally{frame.recycle();}
    }
}
