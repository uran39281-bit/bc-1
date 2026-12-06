package com.blackice.bc1;

import android.graphics.*;
import android.graphics.drawable.*;

/** Shared presentation tokens. No rendering or project state belongs in this class. */
public final class BlackIceTheme {
    private BlackIceTheme(){}
    public static final int SPACE=8,CONTROL=48,RADIUS=8;
    public static final int BACKGROUND=0xFF07111B,PRIMARY=0xFF0C1825,SECONDARY=0xFF0C1825,
        ELEVATED=0xFF101E2C,ACCENT=0xFF48E59F,ICE=0xFF7CD5F3,
        ON_ACCENT=0xFF03130D,DISABLED=0xFF526174,TEXT=0xFFF2F6FA,MUTED=0xFF97A8BA,BORDER=0xFF213548;
    public static final int TAB_TITLE=ACCENT;
    public static android.content.res.ColorStateList tabTextColors(){
        return new android.content.res.ColorStateList(new int[][]{
            new int[]{-android.R.attr.state_enabled},new int[]{}
        },new int[]{DISABLED,ACCENT});
    }
    public static void styleTab(android.widget.TextView view,boolean selected){
        view.setTextColor(tabTextColors());view.setSelected(selected);
        view.setTypeface(Typeface.DEFAULT,selected?Typeface.BOLD:Typeface.NORMAL);
        view.setGravity(android.view.Gravity.CENTER);
        view.setBackground(tab(view.getResources().getDisplayMetrics().density,selected));
    }
    /** Shared single-outline selection treatment. */
    public static GradientDrawable surface(float density,boolean active){
        GradientDrawable d=new GradientDrawable();
        d.setColor(active?0xFF103A35:PRIMARY);
        d.setCornerRadius(RADIUS*density);
        d.setStroke(Math.max(1,Math.round(density)),active?ACCENT:BORDER);
        return d;
    }
    /** The single primary action (Export): restrained mint fill. */
    static GradientDrawable primary(float density){
        GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xFF48E59F,0xFF36D991});
        d.setCornerRadius(7*density);d.setStroke(Math.max(1,(int)density),ACCENT);return d;
    }
    static Drawable tab(float density,boolean active){
        return new Drawable(){final Paint p=new Paint(3);
            public void draw(Canvas c){Rect b=getBounds();p.setColor(active?0x1248E59F:0x00000000);c.drawRect(b,p);if(active){p.setColor(ACCENT);c.drawRect(b.left+8*density,b.bottom-2*density,b.right-8*density,b.bottom,p);}}
            public void setAlpha(int a){}public void setColorFilter(ColorFilter f){}public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        };
    }
    /** Static decoration only on workspace chrome, never on top of preview or clips. */
    static Drawable backdrop(){return new Drawable(){final Paint p=new Paint(3);
        public void draw(Canvas c){Rect b=getBounds();p.setShader(new LinearGradient(0,0,b.width(),b.height(),new int[]{BACKGROUND,0xFF122338,BACKGROUND},null,Shader.TileMode.CLAMP));c.drawRect(b,p);p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1);p.setColor(0x107CD5F3);float x=b.width()*.72f,y=b.height()*.12f;for(int i=0;i<3;i++)c.drawCircle(x,y,b.width()*(.12f+i*.045f),p);p.setStyle(Paint.Style.FILL);}
        public void setAlpha(int a){}public void setColorFilter(ColorFilter f){}public int getOpacity(){return PixelFormat.OPAQUE;}
    };}
}
