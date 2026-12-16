package com.blackice.bc1;

import android.content.Context;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/** Equal sidebar filter cells reflow from their actual label/icon width as the pane resizes. */
final class MediaFilterGrid extends ViewGroup {
    private final int gap,minimumHeight;
    private int columns=1,cellWidth,cellHeight;

    MediaFilterGrid(Context context){
        super(context);float density=getResources().getDisplayMetrics().density;
        gap=Math.round(4*density);minimumHeight=Math.round(48*density);
        int edge=Math.round(2*density);setPadding(edge,edge,edge,edge);
        setTag("project-media-filters");
    }

    int columns(){return columns;}

    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int needed=0,rounding=Math.max(1,Math.round(2*getResources().getDisplayMetrics().density));
        for(int i=0;i<getChildCount();i++){
            View child=getChildAt(i);int width=child.getMinimumWidth();
            if(child instanceof TextView){
                TextView text=(TextView)child;
                width=Math.max(width,(int)Math.ceil(Layout.getDesiredWidth(text.getText(),text.getPaint()))
                    +text.getCompoundPaddingLeft()+text.getCompoundPaddingRight()+rounding);
            }
            needed=Math.max(needed,width);
        }
        int maximum=Math.max(1,Math.min(3,getChildCount()));
        int width=MeasureSpec.getMode(widthSpec)==MeasureSpec.UNSPECIFIED
            ?getPaddingLeft()+getPaddingRight()+maximum*needed+(maximum-1)*gap:MeasureSpec.getSize(widthSpec);
        int available=Math.max(1,width-getPaddingLeft()-getPaddingRight());
        columns=Math.max(1,Math.min(maximum,(available+gap)/Math.max(1,needed+gap)));
        cellWidth=Math.max(1,(available-(columns-1)*gap)/columns);
        int childWidth=MeasureSpec.makeMeasureSpec(cellWidth,MeasureSpec.EXACTLY);
        cellHeight=minimumHeight;
        for(int i=0;i<getChildCount();i++){
            View child=getChildAt(i);child.measure(childWidth,MeasureSpec.makeMeasureSpec(0,MeasureSpec.UNSPECIFIED));
            cellHeight=Math.max(cellHeight,child.getMeasuredHeight());
        }
        int childHeight=MeasureSpec.makeMeasureSpec(cellHeight,MeasureSpec.EXACTLY);
        for(int i=0;i<getChildCount();i++)getChildAt(i).measure(childWidth,childHeight);
        int rows=(getChildCount()+columns-1)/columns;
        int height=getPaddingTop()+getPaddingBottom()+rows*cellHeight+Math.max(0,rows-1)*gap;
        setMeasuredDimension(resolveSize(width,widthSpec),resolveSize(height,heightSpec));
    }

    @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom){
        boolean rtl=getLayoutDirection()==LAYOUT_DIRECTION_RTL;
        for(int i=0;i<getChildCount();i++){
            int column=rtl?columns-1-i%columns:i%columns;
            int x=getPaddingLeft()+column*(cellWidth+gap),y=getPaddingTop()+(i/columns)*(cellHeight+gap);
            getChildAt(i).layout(x,y,x+cellWidth,y+cellHeight);
        }
    }

    @Override protected LayoutParams generateDefaultLayoutParams(){return new LayoutParams(LayoutParams.MATCH_PARENT,LayoutParams.WRAP_CONTENT);}
}
