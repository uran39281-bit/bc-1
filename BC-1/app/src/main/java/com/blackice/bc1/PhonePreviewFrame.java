package com.blackice.bc1;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

/** Phone monitor chrome stays above both preview surfaces and the selection overlay. */
final class PhonePreviewFrame {
    static final int CONTENT_INSET_DP=3;
    static final int STROKE_DP=1;
    static final int OUTLINE_INSET_DP=1;
    /** Subdued blue-gray frame; distinct from the brighter icon/handle accent. */
    static final int OUTLINE_COLOR=0xFF355467;

    private PhonePreviewFrame(){}

    static void install(FrameLayout monitor,int radiusDp){
        float density=monitor.getResources().getDisplayMetrics().density;
        GradientDrawable background=new GradientDrawable();
        background.setColor(Color.BLACK);background.setCornerRadius(radiusDp*density);
        monitor.setBackground(background);
        monitor.setClipToOutline(true);
        monitor.setForeground(new Outline(density,radiusDp));
        monitor.setForegroundGravity(Gravity.FILL);
        monitor.setTag("phone-preview-frame");
    }

    static int contentInset(View monitor){
        return monitor.getForeground() instanceof Outline
            ?Math.round(CONTENT_INSET_DP*monitor.getResources().getDisplayMetrics().density):0;
    }

    /** A zero inset reproduces the existing wide monitor's fit, zoom and pan math. */
    static Rect contentBounds(View monitor,int width,int height,float ratio,float zoom,float panX,float panY){
        int inset=contentInset(monitor),innerWidth=Math.max(1,width-2*inset),innerHeight=Math.max(1,height-2*inset);
        float fit=Math.min(innerWidth,innerHeight*ratio);
        int frameWidth=Math.max(1,Math.round(fit*zoom)),frameHeight=Math.max(1,Math.round(frameWidth/ratio));
        int x=inset+Math.round((innerWidth-frameWidth)/2f+panX*frameWidth);
        int y=inset+Math.round((innerHeight-frameHeight)/2f+panY*frameHeight);
        return new Rect(x,y,x+frameWidth,y+frameHeight);
    }

    private static final class Outline extends Drawable {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF outline=new RectF();
        private final float inset,stroke,radius;

        Outline(float density,int radiusDp){
            stroke=Math.max(1,Math.round(STROKE_DP*density));
            inset=Math.max(1,Math.round(OUTLINE_INSET_DP*density))+stroke/2f;
            radius=Math.max(0,radiusDp*density-inset);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(stroke);paint.setColor(OUTLINE_COLOR);
        }
        @Override public void draw(Canvas canvas){
            Rect b=getBounds();outline.set(b.left+inset,b.top+inset,b.right-inset,b.bottom-inset);
            if(outline.width()>0&&outline.height()>0)canvas.drawRoundRect(outline,radius,radius,paint);
        }
        @Override public void setAlpha(int alpha){paint.setAlpha(alpha);invalidateSelf();}
        @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
