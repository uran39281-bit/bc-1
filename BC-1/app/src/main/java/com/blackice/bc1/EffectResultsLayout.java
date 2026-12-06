package com.blackice.bc1;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

/** Category headings stay separate, while every result card shares the same measured height. */
final class EffectResultsLayout extends LinearLayout {
    private int viewportHeight;
    EffectResultsLayout(Context context){super(context);setOrientation(VERTICAL);}

    int viewportHeight(){return viewportHeight;}
    void setViewportHeight(int height){
        if(viewportHeight==height)return;
        viewportHeight=height;
        // A height-only drawer/timeline resize leaves every card's width spec unchanged.
        // Cards still need to recalculate their preview cap before the next layout.
        for(int i=0;i<getChildCount();i++)if(getChildAt(i) instanceof EffectCardGrid)
            ((EffectCardGrid)getChildAt(i)).invalidateCardMeasurements();
        forceLayout();
    }

    @Override protected void onMeasure(int widthSpec,int heightSpec){
        for(int i=0;i<getChildCount();i++)if(getChildAt(i) instanceof EffectCardGrid)
            ((EffectCardGrid)getChildAt(i)).setMinimumCardHeight(0);
        super.onMeasure(widthSpec,heightSpec);
        int height=0;
        for(int i=0;i<getChildCount();i++)if(getChildAt(i) instanceof EffectCardGrid)
            height=Math.max(height,((EffectCardGrid)getChildAt(i)).cardHeight());
        boolean changed=false;
        for(int i=0;i<getChildCount();i++){
            View view=getChildAt(i);if(!(view instanceof EffectCardGrid))continue;
            EffectCardGrid grid=(EffectCardGrid)view;
            if(height!=grid.cardHeight()){grid.setMinimumCardHeight(height);changed=true;}
        }
        if(changed)super.onMeasure(widthSpec,heightSpec);
    }
}
