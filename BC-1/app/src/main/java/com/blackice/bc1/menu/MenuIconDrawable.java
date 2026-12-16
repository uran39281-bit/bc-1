package com.blackice.bc1.menu;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.widget.TextView;
/** Small scalable path icons. Replace with equivalent existing V1Icon assets on integration. */
public final class MenuIconDrawable extends Drawable {
 public enum Kind {BACK,NEXT,SETTINGS,ADD,DIAMOND,LINK,EXPAND,RESET,TRASH,CURVE,SPARKLE,DOUBLE_BACK,DOUBLE_NEXT,INFO,TOGGLE}
 private final Kind kind;private final Paint paint=new Paint(3);private final int size;private int color,alpha=255;private boolean filled,dot;
 private ColorStateList tint;
 public MenuIconDrawable(Context c,Kind kind,int color){this.kind=kind;this.color=color;size=MenuPalette.dp(c,24);}
 public void mark(int color,boolean filled,boolean dot){this.color=color;this.filled=filled;this.dot=dot;invalidateSelf();}
 @Override public int getIntrinsicWidth(){return size;}@Override public int getIntrinsicHeight(){return size;}
 private ColorStateList effectiveTint(){
  if(getCallback() instanceof TextView){ColorStateList compound=((TextView)getCallback()).getCompoundDrawableTintList();if(compound!=null)return compound;}
  return tint;
 }
 private int displayedColor(){
  ColorStateList colors=effectiveTint();if(colors==null)return color;
  // Relative compound icons can precede TextView's resolved left/right drawables.
  // Read the owner's current state so a rebuilt or toggled action never paints an
  // enabled icon until the next layout catches up with its disabled text/frame.
  int[] state=getCallback() instanceof TextView?((TextView)getCallback()).getDrawableState():getState();
  return colors.getColorForState(state,colors.getDefaultColor());
 }
 @Override public void draw(Canvas c){int save=c.save();Rect b=getBounds();float side=Math.min(b.width(),b.height());c.translate(b.exactCenterX()-side/2,b.exactCenterY()-side/2);c.scale(side/24f,side/24f);int shown=displayedColor();paint.setColor(shown);paint.setAlpha(Math.round(Color.alpha(shown)*alpha/255f));paint.setStrokeWidth(1.7f);paint.setStrokeCap(Paint.Cap.ROUND);paint.setStrokeJoin(Paint.Join.ROUND);paint.setStyle(Paint.Style.STROKE);Path p=new Path();
  switch(kind){
   case BACK:p.moveTo(14,5);p.lineTo(7,12);p.lineTo(14,19);c.drawPath(p,paint);break;
   case NEXT:p.moveTo(10,5);p.lineTo(17,12);p.lineTo(10,19);c.drawPath(p,paint);break;
   case ADD:c.drawLine(12,4,12,20,paint);c.drawLine(4,12,20,12,paint);break;
   case DIAMOND:p.moveTo(12,4);p.lineTo(20,12);p.lineTo(12,20);p.lineTo(4,12);p.close();if(filled)paint.setStyle(Paint.Style.FILL);c.drawPath(p,paint);if(dot){paint.setStyle(Paint.Style.FILL);c.drawCircle(22,12,1,paint);}break;
   case SETTINGS:c.drawCircle(12,12,6.5f,paint);c.drawCircle(12,12,2.5f,paint);for(int i=0;i<8;i++){c.save();c.rotate(i*45,12,12);c.drawLine(12,1.5f,12,4,paint);c.restore();}break;
   case LINK:c.drawRoundRect(new RectF(2,7,15,17),5,5,paint);c.drawRoundRect(new RectF(9,7,22,17),5,5,paint);break;
   case EXPAND:c.drawLine(4,10,4,4,paint);c.drawLine(4,4,10,4,paint);c.drawLine(14,4,20,4,paint);c.drawLine(20,4,20,10,paint);c.drawLine(4,14,4,20,paint);c.drawLine(4,20,10,20,paint);c.drawLine(14,20,20,20,paint);c.drawLine(20,20,20,14,paint);break;
   case RESET:c.drawArc(new RectF(4,5,21,22),-105,295,false,paint);p.moveTo(6,2);p.lineTo(5,8);p.lineTo(11,7);c.drawPath(p,paint);break;
   case TRASH:c.drawLine(3,6,21,6,paint);c.drawRoundRect(new RectF(7,2,17,6),2,2,paint);p.moveTo(5,7);p.lineTo(6,21);p.lineTo(18,21);p.lineTo(19,7);c.drawPath(p,paint);c.drawLine(10,10,10,18,paint);c.drawLine(14,10,14,18,paint);break;
   case SPARKLE:p.moveTo(12,2);p.lineTo(14.6f,9.4f);p.lineTo(22,12);p.lineTo(14.6f,14.6f);p.lineTo(12,22);p.lineTo(9.4f,14.6f);p.lineTo(2,12);p.lineTo(9.4f,9.4f);p.close();paint.setStyle(Paint.Style.FILL);c.drawPath(p,paint);break;
   case DOUBLE_BACK:p.moveTo(11,5);p.lineTo(4,12);p.lineTo(11,19);p.moveTo(20,5);p.lineTo(13,12);p.lineTo(20,19);c.drawPath(p,paint);break;
   case DOUBLE_NEXT:p.moveTo(4,5);p.lineTo(11,12);p.lineTo(4,19);p.moveTo(13,5);p.lineTo(20,12);p.lineTo(13,19);c.drawPath(p,paint);break;
   case INFO:c.drawCircle(12,12,9,paint);c.drawLine(12,11,12,17,paint);paint.setStyle(Paint.Style.FILL);c.drawCircle(12,7.6f,1.2f,paint);break;
   case TOGGLE:c.drawRoundRect(new RectF(1,6,23,18),6,6,paint);paint.setStyle(Paint.Style.FILL);c.drawCircle(16.5f,12,3.4f,paint);break;
   case CURVE:p.moveTo(3,20);p.cubicTo(13,20,9,4,21,4);c.drawPath(p,paint);paint.setStyle(Paint.Style.FILL);c.drawCircle(3,20,2,paint);c.drawCircle(21,4,2,paint);break;
  }c.restoreToCount(save);
 }
 @Override public void setAlpha(int alpha){this.alpha=alpha;invalidateSelf();}
 @Override public int getAlpha(){return alpha;}
 @Override public void setTint(int color){setTintList(ColorStateList.valueOf(color));}
 @Override public void setTintList(ColorStateList colors){tint=colors;invalidateSelf();}
 @Override public boolean isStateful(){ColorStateList colors=effectiveTint();return colors!=null&&colors.isStateful();}
 @Override protected boolean onStateChange(int[] state){if(effectiveTint()==null)return false;invalidateSelf();return true;}
 @Override public void setColorFilter(ColorFilter filter){paint.setColorFilter(filter);invalidateSelf();}
 @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
