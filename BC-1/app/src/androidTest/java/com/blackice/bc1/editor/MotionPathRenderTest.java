package com.blackice.bc1.editor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.RectF;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Exercises actual native Canvas rendering, not a second route implementation. */
@RunWith(AndroidJUnit4.class)
public class MotionPathRenderTest {
    private final Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Test public void fullyFadedTextLeavesNoGhostShadow()throws Exception{
        EditProject.Overlay title=new EditProject.Overlay();title.text="HIDDEN TITLE";title.x=title.y=0;title.scale=1;title.color=Color.BLACK;
        title.motion.put(Motion.OPACITY,new Motion.Key(0,0));title.motion.put(Motion.OPACITY,new Motion.Key(1000,1));
        Bitmap hidden=render(title,400,200,0),visible=render(title,400,200,1000);
        try{boolean painted=false;for(int y=0;y<200;y++)for(int x=0;x<400;x++){assertEquals("Zero-opacity text must not paint its shadow",0,Color.alpha(hidden.getPixel(x,y)));painted|=Color.alpha(visible.getPixel(x,y))>0;}assertTrue("The same title becomes visible after its entrance",painted);}
        finally{hidden.recycle();visible.recycle();}
    }

    private Bitmap render(EditProject.Overlay layer,int width,int height,long at)throws Exception{
        Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);
        OverlayPainter painter=new OverlayPainter(context);
        try{painter.draw(new Canvas(image),width,height,layer,at);}finally{painter.release();}
        return image;
    }
    private static void reveal(EditProject.Overlay layer){
        layer.motion.put(Motion.DRAW_PROGRESS,new Motion.Key(0,0));
        layer.motion.put(Motion.DRAW_PROGRESS,new Motion.Key(2000,1));
    }

    @Test public void strokeRevealsByDistanceWhileSelectionKeepsFullBounds()throws Exception{
        EditProject.Overlay layer=MotionPath.create(new float[]{-.75f,0,.75f,0},0,3000);
        layer.routeWidth=.04f;layer.color=Color.GREEN;reveal(layer);
        Bitmap start=render(layer,200,100,0),half=render(layer,200,100,1000),end=render(layer,200,100,2000);
        try{
            assertEquals(0,Color.alpha(start.getPixel(50,50)));
            assertTrue(Color.green(half.getPixel(50,50))>200);
            assertEquals(0,Color.alpha(half.getPixel(150,50)));
            assertTrue(Color.green(end.getPixel(150,50))>200);
            RectF bounds=LayerGeometry.shapeBounds(layer,200,100);
            assertTrue("Horizontal route remains selectable",bounds.height()>0);
            assertTrue("Bounds include the unrevealed end",bounds.right>.75f);
            assertTrue("Bounds include the complete starting end",bounds.left<-.75f);
        }finally{start.recycle();half.recycle();end.recycle();}
    }

    @Test public void arrowTracksRevealedTipAndFollowsTangent()throws Exception{
        EditProject.Overlay layer=MotionPath.create(new float[]{-.75f,0,.75f,0},0,3000);
        layer.routeWidth=.04f;layer.color=Color.GREEN;layer.routeProgress=.5f;
        Bitmap plain=render(layer,400,200,0);layer.routeArrow=true;Bitmap arrow=render(layer,400,200,0);
        try{
            assertEquals(0,Color.alpha(plain.getPixel(185,105)));
            assertTrue("Arrow widens behind the current tip",Color.green(arrow.getPixel(185,105))>150);
            assertEquals("Arrow does not jump to final destination",0,Color.alpha(arrow.getPixel(300,100)));
        }finally{plain.recycle();arrow.recycle();}
    }

    @Test public void filledRegionUsesWholePolygonAndFadesWithProgress()throws Exception{
        EditProject.Overlay layer=MotionPath.create(new float[]{-.5f,.5f,.5f,.5f,.5f,-.5f,-.5f,-.5f},0,3000);
        layer.routeClosed=true;layer.routeFilled=true;layer.color=0xff336699;reveal(layer);
        Bitmap start=render(layer,200,100,0),half=render(layer,200,100,1000),end=render(layer,200,100,2000);
        try{
            assertEquals(0,Color.alpha(start.getPixel(100,50)));
            assertEquals(128,Color.alpha(half.getPixel(100,50)),1);
            assertEquals(255,Color.alpha(end.getPixel(100,50)));
            assertEquals(0,Color.alpha(end.getPixel(10,10)));
        }finally{start.recycle();half.recycle();end.recycle();}
    }

    @Test public void pathUsesOrdinaryLayerTransformAndYAxis()throws Exception{
        EditProject.Overlay layer=MotionPath.create(new float[]{-.25f,0,.25f,0},0,3000);
        layer.x=.5f;layer.y=.5f;layer.routeWidth=.04f;layer.color=Color.GREEN;
        Bitmap image=render(layer,200,100,0);
        try{assertTrue(Color.green(image.getPixel(150,25))>200);assertEquals(0,Color.alpha(image.getPixel(100,50)));}
        finally{image.recycle();}
    }
}
