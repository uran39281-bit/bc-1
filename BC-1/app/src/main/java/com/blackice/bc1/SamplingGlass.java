package com.blackice.bc1;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.IntConsumer;

/** Inspect the actual source bitmap with a movable 11-pixel loupe; never sample the UI. */
final class SamplingGlass extends View {
    private final Bitmap picture;
    private final EditorActivity a;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path circle = new Path();
    private final RectF box = new RectF();
    private final TextView label;
    private final View chip;
    private int x,y,beforeX,beforeY,radius,selected;
    private boolean dragging;

    static android.app.AlertDialog open(EditorActivity a, Bitmap image, IntConsumer accept) {
        BlackIceDialog dialog = new BlackIceDialog(a,"Pick a color","Color",null);
        LinearLayout info = a.row();
        View swatch = new View(a);
        info.addView(swatch,new LinearLayout.LayoutParams(a.dp(32),a.dp(32)));
        TextView label = a.label("",14,EditorActivity.TEXT,true);
        label.setGravity(android.view.Gravity.CENTER);
        info.addView(label,new LinearLayout.LayoutParams(0,a.dp(48),1));
        SamplingGlass glass = new SamplingGlass(a,image,label,swatch);
        TextView average=a.button("1 px",v->{
            glass.radius=(glass.radius+1)%3;
            int n=2*glass.radius+1;
            ((TextView)v).setText(n==1?"1 px":n+" × "+n);
            v.setContentDescription("Sampling area "+n+" by "+n+". Tap to change.");
            glass.update();
        });
        average.setContentDescription("Sampling area 1 by 1. Tap to change.");
        info.addView(average,new LinearLayout.LayoutParams(-2,a.dp(48)));
        dialog.content.addView(info);
        int height=Math.min(450,Math.max(104,a.getResources().getConfiguration().screenHeightDp-260));
        dialog.content.addView(glass,new LinearLayout.LayoutParams(-1,a.dp(height)));
        dialog.content.addView(a.note("Drag to sample or use arrow keys. Tap the pixel size to average nearby colors."));
        dialog.footer("Use color",true,()->{
            if(glass.selected==0){a.tell("Pick a visible pixel first.");return;}
            int color=glass.selected;
            dialog.dialog.dismiss();
            accept.accept(color);
        });
        dialog.show();
        return dialog.dialog;
    }

    private SamplingGlass(EditorActivity a,Bitmap image,TextView label,View swatch) {
        super(a);
        this.a=a;
        this.picture=image;
        this.label=label;
        this.chip=swatch;
        x=image.getWidth()/2;
        y=image.getHeight()/2;
        setFocusable(true);
        setClickable(true);
        setBackgroundColor(Color.BLACK);
        update();
    }

    private void update() {
        // Weight by alpha so transparent pixels never drag the average toward black.
        long red=0,green=0,blue=0,weight=0;
        for(int row=Math.max(0,y-radius);row<=Math.min(picture.getHeight()-1,y+radius);row++){
            for(int col=Math.max(0,x-radius);col<=Math.min(picture.getWidth()-1,x+radius);col++){
                int pixel=picture.getPixel(col,row),alpha=Color.alpha(pixel);
                red+=Color.red(pixel)*alpha;green+=Color.green(pixel)*alpha;blue+=Color.blue(pixel)*alpha;
                weight+=alpha;
            }
        }
        selected=weight==0?0:Color.rgb((int)((red+weight/2)/weight),(int)((green+weight/2)/weight),(int)((blue+weight/2)/weight));
        String text=selected==0?"Transparent":UniversalColorPicker.hex(selected);
        chip.setBackgroundColor(selected);
        label.setText(text);
        setContentDescription("Eyedropper at "+x+", "+y+" · "+text+". Drag or use arrow keys to change.");
        invalidate();
    }

    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
        float scale=Math.min(w/(float)picture.getWidth(),h/(float)picture.getHeight());
        float width=picture.getWidth()*scale,height=picture.getHeight()*scale;
        box.set((w-width)/2f,(h-height)/2f,(w+width)/2f,(h+height)/2f);
    }

    @Override protected void onDraw(Canvas c) {
        if(box.isEmpty())return;
        paint.setStyle(Paint.Style.FILL);
        paint.setFilterBitmap(true);
        c.drawBitmap(picture,null,box,paint);
        float sx=box.left+box.width()*(x+.5f)/picture.getWidth();
        float sy=box.top+box.height()*(y+.5f)/picture.getHeight();
        ring(c,sx,sy,a.dp(7));
        float r=Math.min(a.dp(53),Math.min(getWidth(),getHeight())*.38f);
        float cx=sx<getWidth()*.5f?getWidth()-r-a.dp(6):r+a.dp(6),cy=r+a.dp(6);
        c.save();
        circle.rewind();
        circle.addCircle(cx,cy,r,Path.Direction.CW);
        c.clipPath(circle);
        c.drawColor(0xff172532);
        paint.setFilterBitmap(false);
        paint.setStyle(Paint.Style.FILL);
        float scale=2*r/11f;
        c.save();
        c.translate(cx-(x+.5f)*scale,cy-(y+.5f)*scale);
        c.scale(scale,scale);
        c.drawBitmap(picture,0,0,paint);
        c.restore();
        float edge=(radius+.5f)*scale;
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(Color.BLACK);
        paint.setStrokeWidth(a.dp(3));
        c.drawRect(cx-edge,cy-edge,cx+edge,cy+edge,paint);
        paint.setColor(Color.WHITE);
        paint.setStrokeWidth(a.dp(1));
        c.drawRect(cx-edge,cy-edge,cx+edge,cy+edge,paint);
        c.restore();
        ring(c,cx,cy,r);
    }

    private void ring(Canvas c,float x,float y,float radius) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(Color.BLACK);paint.setStrokeWidth(a.dp(4));c.drawCircle(x,y,radius,paint);
        paint.setColor(Color.WHITE);paint.setStrokeWidth(a.dp(2));c.drawCircle(x,y,radius,paint);
    }

    private void point(int px,int py) {
        x=Math.max(0,Math.min(picture.getWidth()-1,px));
        y=Math.max(0,Math.min(picture.getHeight()-1,py));
        update();
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN) {
            if(!box.contains(e.getX(),e.getY()))return false;
            requestFocus();
            dragging=true;
            beforeX=x;beforeY=y;
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        if(!dragging)return false;
        if(action==MotionEvent.ACTION_CANCEL)point(beforeX,beforeY);
        else point((int)((e.getX()-box.left)*picture.getWidth()/box.width()),
                   (int)((e.getY()-box.top)*picture.getHeight()/box.height()));
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL) {
            getParent().requestDisallowInterceptTouchEvent(false);
            dragging=false;
            if(action==MotionEvent.ACTION_UP)performClick();
        }
        return true;
    }
    @Override public boolean performClick(){super.performClick();return true;}
    @Override public boolean onKeyDown(int code,KeyEvent event) {
        int step=event.isShiftPressed()?10:1;
        switch(code){
            case KeyEvent.KEYCODE_DPAD_LEFT:point(x-step,y);return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:point(x+step,y);return true;
            case KeyEvent.KEYCODE_DPAD_UP:point(x,y-step);return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:point(x,y+step);return true;
            default:return super.onKeyDown(code,event);
        }
    }
}
