package com.blackice.bc1.menu;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import com.blackice.bc1.BlackIceTheme;
/** Presentation-only tokens sampled from the supplied menu references. */
public final class MenuPalette {
 private MenuPalette(){}
 public static android.graphics.drawable.Drawable interaction(Context c){android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();GradientDrawable focus=new GradientDrawable();focus.setColor(0);focus.setCornerRadius(dp(c,7));focus.setStroke(dp(c,1),CYAN);states.addState(new int[]{android.R.attr.state_focused},new android.graphics.drawable.InsetDrawable(focus,dp(c,3)));states.addState(new int[]{},new android.graphics.drawable.ColorDrawable(0));return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x3040bfff),states,null);}

 public static final int GAP_COMPACT=8,GAP_ROW=12,GAP_GROUP=16,PANEL_PADDING=16;
 public static final int BACKGROUND=BlackIceTheme.BACKGROUND,SURFACE=BlackIceTheme.PRIMARY,BORDER=BlackIceTheme.BORDER,TEXT=BlackIceTheme.TEXT,MUTED=BlackIceTheme.MUTED,GREEN=BlackIceTheme.ACCENT,ACCENT=BlackIceTheme.ICE,CYAN=BlackIceTheme.ICE,DANGER=0xffff6575;
 public static int dp(Context c,float n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
 public static GradientDrawable surface(Context c,boolean active){return BlackIceTheme.surface(c.getResources().getDisplayMetrics().density,active);}
 public static GradientDrawable controlSurface(Context c,boolean active){return BlackIceTheme.controlSurface(c.getResources().getDisplayMetrics().density,c.getResources().getConfiguration().fontScale,active);}
 public static GradientDrawable surfaceGreen(Context c){return surface(c,true);}
 public static GradientDrawable export(Context c){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xff03e6bb,0xff00d897});d.setCornerRadius(dp(c,10));return d;}
}
