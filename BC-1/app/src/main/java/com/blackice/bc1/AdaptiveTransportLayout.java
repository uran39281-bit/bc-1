package com.blackice.bc1;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/** Reflows the existing preview controls without replacing views or playback resources. */
final class AdaptiveTransportLayout extends ViewGroup {
    private final TextView time;
    private final View[] actions;
    private final Paint textMeasure = new Paint();
    private final float textSizeSp;
    private final Rect[] bounds = new Rect[8];
    private boolean stacked;

    AdaptiveTransportLayout(Context context,TextView time,View[] playback,View marker,View fullscreen,float textSizeSp) {
        super(context);
        this.time=time;this.textSizeSp=textSizeSp;
        actions=new View[]{playback[0],playback[1],playback[2],playback[3],playback[4],marker,fullscreen};
        for(int i=0;i<bounds.length;i++)bounds[i]=new Rect();
        addView(time,new LayoutParams(0,0));
        for(View action:actions)addView(action,new LayoutParams(0,0));
        setTag("workspace-transport-controls");
    }

    private int dp(float value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private int actionWidth(int index){return dp(index==2?48:44);}

    /** Also used by the timeline clamp before a new panel width has been laid out. */
    int requiredHeightForWidth(int width){return arrange(width);}

    private int arrange(int width) {
        int inset=dp(6),available=Math.max(1,width-2*inset),rowHeight=dp(56);
        int groupWidth=4*actionWidth(0)+actionWidth(2)+2*dp(8);
        textMeasure.set(time.getPaint());
        // Auto-size changes TextView's current paint. Use the intended size for a stable
        // breakpoint, so a shrunken font cannot make the row oscillate during a drag.
        textMeasure.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP,
            textSizeSp,getResources().getDisplayMetrics()));
        String value=time.length()==0?"00:00.00  /  00:00.00":time.getText().toString();
        int timeWidth=(int)Math.ceil(textMeasure.measureText(value))+time.getCompoundPaddingLeft()+time.getCompoundPaddingRight();
        int sideWidth=Math.max(actionWidth(5)+actionWidth(6),timeWidth);
        stacked=available<groupWidth+2*sideWidth;
        if(!stacked){
            int slot=(available-groupWidth)/2;
            bounds[0].set(inset,dp(4),inset+slot,dp(52));
            playbackBounds(inset+slot,0);
            sideActions(width-inset,0);
            return rowHeight;
        }

        int lines=timeWidth>available?2:1;
        int timeHeight=Math.max(dp(32),(int)Math.ceil(textMeasure.getFontSpacing()*lines)+dp(4)
            +time.getCompoundPaddingTop()+time.getCompoundPaddingBottom());
        bounds[0].set(inset,0,width-inset,timeHeight);
        // Keep the play control centered when a complete playback row and the separate
        // marker and fullscreen actions fit. Only the timecode moves to its own row.
        if(available>=groupWidth+2*(actionWidth(5)+actionWidth(6))){
            playbackBounds(inset+(available-groupWidth)/2,timeHeight);
            sideActions(width-inset,timeHeight);
            return timeHeight+rowHeight;
        }

        // Keep Previous / Play / Next together and centered. Sequential wrapping put
        // Play at the right edge of the first row at the supported 160dp center width.
        // Jump-to-start, jump-to-end, marker and fullscreen share the compact rows.
        int y=timeHeight,primaryWidth=actionWidth(1)+actionWidth(2)+actionWidth(3);
        if(available>=primaryWidth){
            int playLeft=(width-actionWidth(2))/2,gap=Math.min(dp(8),(available-primaryWidth)/2);
            actionBounds(1,playLeft-actionWidth(1)-gap,y);
            actionBounds(2,playLeft,y);
            actionBounds(3,playLeft+actionWidth(2)+gap,y);
            y+=rowHeight;
        }else{
            // Retain complete touch targets and the Play center even during a narrower
            // transient measure, without allowing the playback actions to overlap.
            for(int index=1;index<=3;index++){
                actionBounds(index,(width-actionWidth(index))/2,y);y+=rowHeight;
            }
        }
        int[] secondary={0,4,5,6};
        int first=0;
        while(first<secondary.length){
            int end=first,total=0;
            while(end<secondary.length&&(end==first||total+actionWidth(secondary[end])<=available))
                total+=actionWidth(secondary[end++]);
            int x=inset+Math.max(0,(available-total)/2);
            for(int index=first;index<end;index++){
                int action=secondary[index];actionBounds(action,x,y);x+=actionWidth(action);
            }
            first=end;y+=rowHeight;
        }
        return y;
    }

    private void sideActions(int right,int y){
        actionBounds(5,right-actionWidth(6)-actionWidth(5),y);
        actionBounds(6,right-actionWidth(6),y);
    }

    private void playbackBounds(int x,int y){
        for(int i=0;i<5;i++){
            if(i==2)x+=dp(8);
            actionBounds(i,x,y);x+=actionWidth(i);
            if(i==2)x+=dp(8);
        }
    }

    private void actionBounds(int index,int x,int rowY){
        int size=actionWidth(index),top=rowY+(dp(56)-size)/2;
        bounds[index+1].set(x,top,x+size,top+size);
    }

    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int width=MeasureSpec.getSize(widthSpec);
        if(MeasureSpec.getMode(widthSpec)==MeasureSpec.UNSPECIFIED)width=dp(640);
        int height=arrange(width);
        int gravity=stacked?Gravity.CENTER:Gravity.CENTER_VERTICAL;
        if(time.getGravity()!=gravity)time.setGravity(gravity);
        for(int i=0;i<getChildCount();i++){
            Rect rect=bounds[i];
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(Math.max(1,rect.width()),MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.max(1,rect.height()),MeasureSpec.EXACTLY));
        }
        setMeasuredDimension(resolveSize(width,widthSpec),resolveSize(height,heightSpec));
    }

    @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom){
        arrange(right-left);
        for(int i=0;i<getChildCount();i++){
            Rect rect=bounds[i];getChildAt(i).layout(rect.left,rect.top,rect.right,rect.bottom);
        }
    }
}
