package com.blackice.bc1.editor;

import android.content.Context;
import android.graphics.*;
import android.net.Uri;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Draws text, shape and image overlays with Android Canvas. Shared by the Media3 graph and ICE Lite,
 * so both engines produce the same titles and graphics. Images are decoded once and cached. */
public final class OverlayPainter {
    private final Context context;
    private final Map<String,Bitmap> images=new HashMap<>();
    private final Map<String,float[]> waveforms=new HashMap<>();
    private EditProject project;
    public OverlayPainter(Context context){this(context,null);}
    public OverlayPainter(Context context,EditProject project){this.context=context.getApplicationContext();this.project=project;}
    /** Live preview supplies a fresh immutable snapshot for each requested frame. */
    public void project(EditProject project){this.project=project;}
    /** Draws one text, image or shape layer through the same transform as video layers (y-down pixels). */
    private static final int TILE=512,SAMPLES=2,GUTTER=2;
    private Bitmap shapeTile;
    private final Paint downsample=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    /** Supersample vector edges in bounded, reusable tiles. Logical geometry and video resolution
     * stay unchanged. A tile (including filter gutters) uses at most 4.1 MiB, even at 70× scale/4K.
     * Blend modes retain their existing destination-dependent Canvas path. */
    public void draw(Canvas canvas,int width,int height,EditProject.Overlay o,long local) throws IOException {draw(canvas,width,height,o,local,null);}
    /** {@code world} is the pose composed with its Joint Movement parents, or null to use the layer's own transform. */
    public void draw(Canvas canvas,int width,int height,EditProject.Overlay o,long local,TransformMath.Transform world) throws IOException {
        if(o.adjustment)return; // Rendered directly by the compositor, never as empty text.
        if(o.shape<=0||o.blend!=0||o.visualizerClipId!=null){drawDirect(canvas,width,height,o,local,world);return;}
        RectF bounds=new RectF();LayerGeometry.shapePath(o,width,height,local).computeBounds(bounds,true);
        Matrix matrix=LayerGeometry.canvasMatrix(world!=null?world:TransformMath.of(o,local),width,height);matrix.mapRect(bounds);
        if(LayerGeometry.borderWidth(o,local)>0||LayerGeometry.shadow(o,local)>0)bounds.set(0,0,width,height);else bounds.inset(-2,-2);
        if(!bounds.intersect(0,0,width,height))return;
        int left=Math.max(0,(int)Math.floor(bounds.left)),top=Math.max(0,(int)Math.floor(bounds.top));
        int right=Math.min(width,(int)Math.ceil(bounds.right)),bottom=Math.min(height,(int)Math.ceil(bounds.bottom));
        int edge=TILE*SAMPLES+GUTTER*2;
        if(shapeTile==null)shapeTile=Bitmap.createBitmap(edge,edge,Bitmap.Config.ARGB_8888);
        Canvas raster=new Canvas(shapeTile);Rect source=new Rect();RectF target=new RectF();
        for(int y=top;y<bottom;y+=TILE)for(int x=left;x<right;x+=TILE){
            int w=Math.min(TILE,right-x),h=Math.min(TILE,bottom-y);target.set(x,y,x+w,y+h);if(canvas.quickReject(target,Canvas.EdgeType.AA))continue;
            shapeTile.eraseColor(Color.TRANSPARENT);raster.save();raster.translate(GUTTER-x*SAMPLES,GUTTER-y*SAMPLES);raster.scale(SAMPLES,SAMPLES);
            drawDirect(raster,width,height,o,local,world);raster.restore();source.set(GUTTER,GUTTER,GUTTER+w*SAMPLES,GUTTER+h*SAMPLES);canvas.drawBitmap(shapeTile,source,target,downsample);
        }
    }
    private void drawDirect(Canvas canvas,int width,int height,EditProject.Overlay o,long local,TransformMath.Transform world) throws IOException {
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
        TransformMath.Transform t=world!=null?world:TransformMath.of(o,local);float opacity=o.motion.value(Motion.OPACITY,local,o.opacity);
        Matrix matrix=LayerGeometry.canvasMatrix(t,width,height);
        canvas.save();canvas.concat(matrix);
        paint.reset();paint.setFlags(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);paint.setAlpha(Math.round(opacity*255));
        if(o.blend>0) paint.setXfermode(new PorterDuffXfermode(new PorterDuff.Mode[]{PorterDuff.Mode.SRC_OVER,PorterDuff.Mode.MULTIPLY,PorterDuff.Mode.SCREEN,PorterDuff.Mode.OVERLAY,PorterDuff.Mode.ADD,PorterDuff.Mode.DARKEN,PorterDuff.Mode.LIGHTEN}[o.blend]));
        float unit=Math.min(width,height),stroke=LayerGeometry.borderWidth(o,local)*unit*.05f,shadow=LayerGeometry.shadow(o,local);
        if(shadow>0) paint.setShadowLayer(shadow*unit*.04f,0,shadow*unit*.015f,Color.argb(Math.round(200*opacity),0,0,0));
        if(o.visualizerClipId!=null) {
            drawVisualizer(canvas,paint,o,o.startMs+local,opacity,unit);
        } else if(o.imageUri!=null) {
            Bitmap image=images.get(o.imageUri);
            if(image==null) try(java.io.InputStream in=context.getContentResolver().openInputStream(Uri.parse(o.imageUri))) {
                image=BitmapFactory.decodeStream(in); if(image==null) throw new java.io.IOException("Cannot decode overlay image"); images.put(o.imageUri,image);
            }
            RectF r=LayerGeometry.imageRect(width,image.getWidth(),image.getHeight());
            canvas.drawBitmap(image,null,r,paint);
            if(stroke>0){paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(stroke);paint.setColor(o.borderColor);paint.setAlpha(Math.round(opacity*255));canvas.drawRect(r,paint);}
        } else if(o.shape>0) {
            float half=unit*.2f;fill(paint,o,local,opacity,half,half);
            Path path=LayerGeometry.shapePath(o,width,height,local);
            canvas.drawPath(path,paint);
            if(stroke>0&&o.shape!=4){paint.clearShadowLayer();paint.setShader(null);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(stroke);paint.setColor(o.borderColor);paint.setAlpha(Math.round(opacity*255));canvas.drawPath(path,paint);}
        } else {
            fill(paint,o,local,opacity,width*.45f,unit*.1f); paint.setTypeface(Typeface.create(o.font,Typeface.BOLD));
            paint.setTextAlign(new Paint.Align[]{Paint.Align.LEFT,Paint.Align.CENTER,Paint.Align.RIGHT}[o.alignment]);
            // Size and the 90%-width fit are computed at the displayed scale, then drawn through the matrix.
            float scale=Math.max(.05f,t.scale),size=unit*.065f*scale;
            if(shadow<=0) paint.setShadowLayer(3/scale,0,2/scale,Color.BLACK);
            String[] lines=o.text.split("\n",-1);
            for(int line=0;line<lines.length;line++) {
                String text=lines[line]; paint.setTextSize(size); float measure=paint.measureText(text);
                float fitted=measure>width*.9f?size*width*.9f/measure:size;paint.setTextSize(fitted/scale);
                float y=(line-(lines.length-1)/2f)*size*1.25f/scale;
                TextPathLayout path=o.textPath==null||text.isEmpty()?null:new TextPathLayout(o.textPath,paint,text,y,o.alignment);
                if(stroke>0){Paint outline=new Paint(paint);outline.clearShadowLayer();outline.setShader(null);outline.setStyle(Paint.Style.STROKE);outline.setStrokeWidth(stroke/scale);outline.setColor(o.borderColor);outline.setAlpha(Math.round(opacity*255));if(path==null)canvas.drawText(text,0,y,outline);else path.draw(canvas,text,outline);}
                if(path==null)canvas.drawText(text,0,y,paint);else path.draw(canvas,text,paint);
            }
        }
        paint.reset();canvas.restore();
    }
    private void drawVisualizer(Canvas canvas,Paint paint,EditProject.Overlay o,long timelineMs,float opacity,float unit)throws IOException{
        EditProject.Placement placement=AudioVisualizer.placement(project,o.visualizerClipId);
        if(placement==null)throw new IOException("Audio visualizer source is missing.");
        EditProject.Clip clip=placement.clip;
        String key=clip.uri+"|"+clip.sourceDurationMs;
        float[] peaks=waveforms.get(key);
        if(peaks==null){
            try{peaks=AudioWaveform.read(context,clip.uri,clip.sourceDurationMs);}
            catch(Exception failure){throw new IOException("Cannot decode audio visualizer source.",failure);}
            waveforms.put(key,peaks);
        }
        int bars=32;
        float[] values=AudioVisualizer.window(peaks,AudioVisualizer.sourceTime(placement,timelineMs),clip.sourceDurationMs,bars);
        fill(paint,o,Math.max(0,timelineMs-o.startMs),opacity,unit*.36f,unit*.18f);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.ROUND);
        float left=-unit*.36f,right=unit*.36f,height=unit*.28f;
        if(o.visualizerStyle==1){
            paint.setStrokeWidth(Math.max(1,unit*.008f));Path path=new Path();
            for(int i=0;i<values.length;i++){
                float x=left+(right-left)*i/(values.length-1),y=-height*values[i];
                if(i==0)path.moveTo(x,y);else path.lineTo(x,y);
            }
            canvas.drawPath(path,paint);
        }else{
            paint.setStrokeWidth(Math.max(1,(right-left)/bars*.55f));
            for(int i=0;i<values.length;i++){
                float x=left+(right-left)*(i+.5f)/values.length,h=Math.max(unit*.008f,height*values[i]);
                canvas.drawLine(x,-h,x,h,paint);
            }
        }
    }
    private static void fill(Paint paint,EditProject.Overlay o,long time,float opacity,float halfW,float halfH){
        FillStyle f=o.fill;if(f==null||!f.gradient){int color=f==null?o.color:(int)f.solid.at(time);paint.setColor(color);paint.setAlpha(Math.round(opacity*Color.alpha(color)));return;}
        java.util.List<FillStyle.Stop> stops=f.ordered(time);int[] colors=new int[stops.size()];float[] positions=new float[stops.size()];for(int i=0;i<stops.size();i++){colors[i]=(int)stops.get(i).color.at(time);positions[i]=(float)stops.get(i).position.at(time);}
        double angle=Math.toRadians(f.angle.at(time));float dx=(float)Math.cos(angle),dy=(float)Math.sin(angle),extent=Math.abs(dx)*halfW+Math.abs(dy)*halfH;
        paint.setColor(Color.WHITE);paint.setShader(new LinearGradient(-dx*extent,-dy*extent,dx*extent,dy*extent,colors,positions,Shader.TileMode.CLAMP));paint.setAlpha(Math.round(opacity*255));
    }
    public void release(){for(Bitmap b:images.values())b.recycle();images.clear();waveforms.clear();if(shapeTile!=null){shapeTile.recycle();shapeTile=null;}}
}
