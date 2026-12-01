package com.blackice.bc1;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.PointerIcon;
import android.view.View;

/** One transport control for phone, desktop, fullscreen and the effects lab. */
final class PlaybackButton extends View {
    static final int SIZE_DP=48;
    private final V1Icon playIcon=new V1Icon("Play",BlackIceTheme.TEXT);
    private final V1Icon pauseIcon=new V1Icon("Pause",BlackIceTheme.TEXT);
    private final GradientDrawable surface=new GradientDrawable();
    private boolean playing;

    PlaybackButton(Context context){
        super(context);
        setMinimumWidth(diameterPx());setMinimumHeight(diameterPx());
        setPadding(0,0,0,0);setFocusable(true);setClickable(true);
        setContentDescription("Play");setTooltipText("Play / pause (Space)");
        setPointerIcon(PointerIcon.getSystemIcon(context,PointerIcon.TYPE_HAND));
        surface.setShape(GradientDrawable.OVAL);surface.setColor(0xFF0B1721);
        surface.setStroke(dp(2),BlackIceTheme.ACCENT);
        setBackground(new RippleDrawable(ColorStateList.valueOf(0x3348E59F),surface,null));
        setClipToOutline(true);
    }

    int diameterPx(){return dp(SIZE_DP);}
    private int dp(float value){return Math.round(value*getResources().getDisplayMetrics().density);}

    /** State changes redraw the glyph only: no text metrics, padding or layout changes. */
    void setPlaying(boolean value){
        if(playing==value)return;
        playing=value;setContentDescription(value?"Pause":"Play");invalidate();
    }

    @Override protected void onMeasure(int widthMeasureSpec,int heightMeasureSpec){
        setMeasuredDimension(resolveSize(diameterPx(),widthMeasureSpec),resolveSize(diameterPx(),heightMeasureSpec));
    }

    @Override protected void onSizeChanged(int width,int height,int oldWidth,int oldHeight){
        super.onSizeChanged(width,height,oldWidth,oldHeight);
        int size=dp(24);
        playIcon.setBounds(0,0,size,size);pauseIcon.setBounds(0,0,size,size);
    }

    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        canvas.save();
        canvas.translate((getWidth()-playIcon.getBounds().width())/2f,(getHeight()-playIcon.getBounds().height())/2f);
        (playing?pauseIcon:playIcon).draw(canvas);
        canvas.restore();
    }

    @Override protected void drawableStateChanged(){
        super.drawableStateChanged();
        if(surface!=null)surface.setStroke(dp(2),isFocused()?BlackIceTheme.ICE:BlackIceTheme.ACCENT);
    }

    @Override public CharSequence getAccessibilityClassName(){return android.widget.Button.class.getName();}
}
