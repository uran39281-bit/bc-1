package com.blackice.bc1.editor;

import android.graphics.*;

/** Shared native Canvas geometry for title rendering and selection bounds. */
final class TextPathLayout {
    final Path path=new Path();
    final float start,advance;
    TextPathLayout(TextPath style,Paint paint,String text,float y,int alignment){
        advance=paint.measureText(text);
        float[] p=style.points(advance,paint.getTextSize(),y,alignment);
        path.moveTo(p[0],p[1]);path.quadTo(p[2],p[3],p[4],p[5]);
        start=style.start(new PathMeasure(path,false).getLength(),advance);
    }
    void draw(Canvas canvas,String text,Paint paint){
        Paint.Align previous=paint.getTextAlign();paint.setTextAlign(Paint.Align.LEFT);
        canvas.drawTextOnPath(text,path,start,0,paint);
        paint.setTextAlign(previous);
    }
    RectF bounds(Paint paint){
        Path segment=new Path();new PathMeasure(path,false).getSegment(start,start+advance,segment,true);
        RectF b=new RectF();segment.computeBounds(b,true);
        Paint.FontMetrics fm=paint.getFontMetrics();
        float padding=Math.max(Math.abs(fm.top),Math.abs(fm.bottom));
        b.inset(-padding,-padding);
        return b;
    }
}
