package com.blackice.bc1;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

/** Category headings stay separate, while every result card shares the same measured height. */
final class EffectResultsLayout extends LinearLayout {
    EffectResultsLayout(Context context){super(context);setOrientation(VERTICAL);}
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        for(int i=0;i<getChildCount();i++)if(getChildAt(i) instanceof EffectCardGrid)
            ((EffectCardGrid)getChildAt(i)).minimumCardHeight=0;
        super.onMeasure(widthSpec,heightSpec);
        int height=0;
        for(int i=0;i<getChildCount();i++)if(getChildAt(i) instanceof EffectCardGrid)
            height=Math.max(height,((EffectCardGrid)getChildAt(i)).cardHeight());
        boolean changed=false;
        for(int i=0;i<getChildCount();i++){
            View view=getChildAt(i);if(!(view instanceof EffectCardGrid))continue;
            EffectCardGrid grid=(EffectCardGrid)view;grid.minimumCardHeight=height;changed|=height!=grid.cardHeight();
        }
        if(changed)super.onMeasure(widthSpec,heightSpec);
    }
}
