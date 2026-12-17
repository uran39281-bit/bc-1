package com.blackice.bc1;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import com.blackice.bc1.editor.GradeLut;
import com.blackice.bc1.menu.MenuPalette;
import java.util.Locale;

/** Local, bounded proofing views. No frame decoding, project edits or GL work while dragging points. */
final class GradeViews {
    private GradeViews(){}

    private static int[] pixels(Bitmap b) {
        int[] data=new int[b.getWidth()*b.getHeight()];
        b.getPixels(data,0,b.getWidth(),0,0,b.getWidth(),b.getHeight());
        return data;
    }

    static GradeLut.Stats stats(Bitmap b){
        return GradeLut.Stats.measure(pixels(b),b.getWidth(),0,0,b.getWidth(),b.getHeight());
    }

    static final class Region extends View {
        private final Bitmap image;
        private final RectF bounds=new RectF(), region=new RectF();
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        private final int stroke;
        private float x0,y0;
        Runnable changed;
        Region(EditorActivity a,Bitmap bitmap){
            super(a);image=bitmap;stroke=a.dp(2);
            setContentDescription("Reference area. Drag to select a region, or tap for the full image.");
            setFocusable(true);setClickable(true);
        }
        private Rect crop(){
            int w=image.getWidth(),h=image.getHeight();
            if(region.isEmpty() || bounds.isEmpty())return new Rect(0,0,w,h);
            float scaleX=w/bounds.width(), scaleY=h/bounds.height();
            return new Rect(Math.max(0,(int)((region.left-bounds.left)*scaleX)),
                    Math.max(0,(int)((region.top-bounds.top)*scaleY)),
                    Math.min(w,(int)Math.ceil((region.right-bounds.left)*scaleX)),
                    Math.min(h,(int)Math.ceil((region.bottom-bounds.top)*scaleY)));
        }
        GradeLut.Stats stats(){
            Rect r=crop();
            return GradeLut.Stats.measure(pixels(image),image.getWidth(),r.left,r.top,r.right,r.bottom);
        }
        String describe(){
            Rect r=crop();
            return region.isEmpty()?"Full photo selected":"Sample area · "+r.width()+" × "+r.height();
        }
        void reset(){region.setEmpty();invalidate();if(changed!=null)changed.run();}
        @Override public boolean performClick(){super.performClick();return true;}
        @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){
            float scale=Math.min(w/(float)image.getWidth(),h/(float)image.getHeight());
            float left=(w-image.getWidth()*scale)*.5f,top=(h-image.getHeight()*scale)*.5f;
            bounds.set(left,top,w-left,h-top);
            if(!region.isEmpty())reset();
        }
        @Override protected void onDraw(Canvas canvas){
            canvas.drawColor(Color.BLACK);
            p.setStyle(Paint.Style.FILL);p.setColor(Color.WHITE);
            canvas.drawBitmap(image,null,bounds,p);
            if(region.isEmpty())return;
            canvas.save();canvas.clipOutRect(region);canvas.drawColor(0x94000000);canvas.restore();
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(stroke);p.setColor(MenuPalette.ACCENT);
            canvas.drawRect(region,p);
        }
        @Override public boolean onTouchEvent(MotionEvent event){
            int action=event.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){
                if(!bounds.contains(event.getX(),event.getY()))return false;
                x0=event.getX();y0=event.getY();
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            }
            if(action==MotionEvent.ACTION_MOVE || action==MotionEvent.ACTION_UP){
                float x=Math.max(bounds.left,Math.min(bounds.right,event.getX()));
                float y=Math.max(bounds.top,Math.min(bounds.bottom,event.getY()));
                region.set(Math.min(x0,x),Math.min(y0,y),Math.max(x0,x),Math.max(y0,y));
                if(region.width()<stroke || region.height()<stroke)region.setEmpty();
                invalidate();
                if(action==MotionEvent.ACTION_UP){
                    getParent().requestDisallowInterceptTouchEvent(false);changed.run();performClick();
                }
            }
            if(action==MotionEvent.ACTION_CANCEL){reset();getParent().requestDisallowInterceptTouchEvent(false);}
            return true;
        }
    }

    static final class Proof {
        final ImageView view;
        final TextView status;
        final int[][] histogram=new int[4][256];
        private final int[] input,output;
        private final Bitmap image;
        private final GradeLut.Mapping transform;
        private final float mix;
        Proof(EditorActivity a,Bitmap before,GradeLut.Mapping mapping,float amount){
            transform=mapping;mix=amount;
            image=Bitmap.createBitmap(before.getWidth(),before.getHeight(),Bitmap.Config.ARGB_8888);
            view=new ImageView(a){
                @Override public boolean performClick(){super.performClick();return true;}
                @Override public boolean onTouchEvent(MotionEvent event){
                    switch(event.getActionMasked()){
                        case MotionEvent.ACTION_DOWN: setImageBitmap(before);return true;
                        case MotionEvent.ACTION_UP: performClick();setImageBitmap(image);return true;
                        case MotionEvent.ACTION_CANCEL: setImageBitmap(image);return true;
                        default:return true;
                    }
                }
            };
            view.setContentDescription("Current frame. Hold for the ungraded input.");
            view.setScaleType(ImageView.ScaleType.FIT_CENTER);
            view.setBackgroundColor(Color.BLACK);
            view.setClickable(true);
            view.setImageBitmap(image);
            status=a.note("");
            input=pixels(before);output=new int[input.length];
            for(int value:input)if((value>>>24)>24){
                int r=(value>>16)&255,g=(value>>8)&255,b=value&255;
                histogram[0][(54*r+183*g+19*b)>>8]++;
                histogram[1][r]++;histogram[2][g]++;histogram[3][b]++;
            }
        }
        void update(){
            int visible=0, black=0, white=0;
            for(int i=0;i<input.length;i++){
                int value=input[i];
                if((value>>>24)<=24)continue;
                int mapped=transform.preview(value,mix);output[i]=mapped;
                visible++;
                int r=(mapped>>16)&255,g=(mapped>>8)&255,b=mapped&255;
                if(r==0 || g==0 || b==0)black++;
                if(r==255 || g==255 || b==255)white++;
            }
            image.setPixels(output,0,image.getWidth(),0,0,image.getWidth(),image.getHeight());
            view.invalidate();
            status.setTextColor(black+white>0?0xffffc973:MenuPalette.MUTED);
            status.setText(visible==0?"No visible pixels here.":String.format(Locale.US,
                    "Preview · %.0f%%   RGB clipping · %.1f%% dark / %.1f%% bright",
                    mix*100,black*100d/visible,white*100d/visible));
        }
    }

    static final class Graph extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bounds=new RectF();
        private final GradeLut.Curves curves;
        private final int[][] histogram;
        private final int[] colors={MenuPalette.ACCENT,0xffff6f75,0xff6ee89f,0xff76b8ff};
        private final int unit;
        private final Runnable changed;
        final TextView position;
        private int channel,index;
        private boolean dragging,inserted;
        private int oldX,oldY;

        Graph(EditorActivity a,GradeLut.Curves curves,int[][] histogram,Runnable changed){
            super(a);this.curves=curves;this.histogram=histogram;this.changed=changed;
            unit=Math.max(1,a.dp(1));position=a.note("");
            setContentDescription("RGB curve. Tap to add, drag points, or use arrow keys to adjust.");
            setFocusable(true);setFocusableInTouchMode(true);setClickable(true);readout();
        }
        void select(int c){channel=c;index=0;invalidate();readout();}
        void remove(){
            if(index==0 || index==curves.count(channel)-1){
                position.setText("Endpoints stay in place. Select an interior point to remove it.");
                return;
            }
            curves.remove(channel,index);select(channel);changed.run();
        }
        void reset(){curves.reset(channel);select(channel);changed.run();}
        private void readout(){
            position.setText("Input "+curves.x(channel,index)+"   Output "+curves.y(channel,index)
                    +"   ·   "+curves.count(channel)+" / "+GradeLut.Curves.LIMIT+" points");
        }
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
            bounds.set(12*unit,12*unit,w-12*unit,h-12*unit);
        }
        private float px(int v){return bounds.left+bounds.width()*(v/255f);}
        private float py(int v){return bounds.bottom-bounds.height()*(v/255f);}
        private int x(float point){return Math.max(0,Math.min(255,Math.round((point-bounds.left)*255/bounds.width())));}
        private int y(float point){return Math.max(0,Math.min(255,Math.round((bounds.bottom-point)*255/bounds.height())));}
        @Override protected void onDraw(Canvas canvas){
            canvas.drawColor(MenuPalette.BACKGROUND);
            p.setStyle(Paint.Style.FILL);p.setStrokeWidth(unit);p.setColor(MenuPalette.BORDER);
            for(int i=0;i<=4;i++){
                float x=bounds.left+i*bounds.width()/4, y=bounds.top+i*bounds.height()/4;
                canvas.drawLine(bounds.left,y,bounds.right,y,p);canvas.drawLine(x,bounds.top,x,bounds.bottom,p);
            }
            canvas.drawLine(bounds.left,bounds.bottom,bounds.right,bounds.top,p);
            int peak=1;
            for(int v:histogram[channel])peak=Math.max(peak,v);
            p.setColor(colors[channel]);p.setAlpha(58);p.setStrokeWidth(Math.max(1,bounds.width()/255f));
            for(int i=0;i<256;i++){
                float h=(float)Math.sqrt(histogram[channel][i]/(float)peak)*bounds.height();
                if(h>0)canvas.drawLine(px(i),bounds.bottom,px(i),bounds.bottom-h,p);
            }
            p.setColor(colors[channel]);p.setStrokeWidth(2f*unit);
            for(int i=1;i<curves.count(channel);i++)canvas.drawLine(px(curves.x(channel,i-1)),py(curves.y(channel,i-1)),
                    px(curves.x(channel,i)),py(curves.y(channel,i)),p);
            for(int i=0;i<curves.count(channel);i++){
                float x=px(curves.x(channel,i)),y=py(curves.y(channel,i));
                p.setColor(colors[channel]);canvas.drawCircle(x,y,(i==index?8:5)*unit,p);
                if(i==index){p.setColor(MenuPalette.TEXT);canvas.drawCircle(x,y,4*unit,p);}
            }
        }
        private int nearest(float x,float y){
            float best=18*unit;int found=-1;
            for(int i=0;i<curves.count(channel);i++){
                float distance=(float)Math.hypot(x-px(curves.x(channel,i)),y-py(curves.y(channel,i)));
                if(distance<best){found=i;best=distance;}
            }
            return found;
        }
        @Override public boolean performClick(){super.performClick();return true;}
        @Override public boolean onTouchEvent(MotionEvent event){
            float x=event.getX(),y=event.getY();
            switch(event.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    requestFocus();
                    int point=nearest(x,y);
                    inserted=point<0;
                    if(inserted){
                        int count=curves.count(channel);
                        point=curves.insert(channel,x(x),y(y));
                        inserted=count!=curves.count(channel);
                    }
                    if(point<0){position.setText("Point limit reached. Delete one to add another.");return false;}
                    index=point;oldX=curves.x(channel,index);oldY=curves.y(channel,index);
                    dragging=true;getParent().requestDisallowInterceptTouchEvent(true);
                    readout();invalidate();return true;
                case MotionEvent.ACTION_MOVE:
                    if(dragging){curves.move(channel,index,x(x),y(y));readout();invalidate();}
                    return true;
                case MotionEvent.ACTION_UP:
                    dragging=false;getParent().requestDisallowInterceptTouchEvent(false);
                    changed.run();performClick();return true;
                case MotionEvent.ACTION_CANCEL:
                    if(dragging){
                        if(inserted){curves.remove(channel,index);index=0;}
                        else curves.move(channel,index,oldX,oldY);
                        dragging=false;getParent().requestDisallowInterceptTouchEvent(false);
                        readout();invalidate();
                    }
                    return true;
                default:return true;
            }
        }
        @Override public boolean onKeyDown(int code,KeyEvent event){
            int dx=0,dy=0;
            switch(code){
                case KeyEvent.KEYCODE_DPAD_UP:dy=1;break;
                case KeyEvent.KEYCODE_DPAD_DOWN:dy=-1;break;
                case KeyEvent.KEYCODE_DPAD_LEFT:dx=-1;break;
                case KeyEvent.KEYCODE_DPAD_RIGHT:dx=1;break;
                case KeyEvent.KEYCODE_DEL:remove();return true;
                default:return super.onKeyDown(code,event);
            }
            int step=event.isShiftPressed()?10:1;
            curves.move(channel,index,curves.x(channel,index)+dx*step,curves.y(channel,index)+dy*step);
            readout();invalidate();changed.run();return true;
        }
    }
}
