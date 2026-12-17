package com.blackice.bc1.menu;

import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import java.util.function.IntConsumer;

/** Dedicated drag handles leave ordinary scrolling available on the rest of the stack. */
final class StackDrag implements View.OnTouchListener {
    private final LinearLayout rows;
    private final int from;
    private final IntConsumer move;
    private boolean active, dragging;
    private float start;
    private int target;

    StackDrag(LinearLayout rows, int from, IntConsumer move) {
        this.rows=rows;
        this.from=from;
        this.move=move;
    }

    private int nearest(float screenY) {
        int[] origin=new int[2];
        rows.getLocationOnScreen(origin);
        int index=from;
        float min=Float.MAX_VALUE;
        for(int i=0;i<rows.getChildCount();i++){
            View row=rows.getChildAt(i);
            float distance=Math.abs(screenY-origin[1]-(row.getTop()+row.getBottom())/2f);
            if(distance<min){min=distance;index=i;}
        }
        return index;
    }

    @Override public boolean onTouch(View handle, MotionEvent event){
        if(!handle.isEnabled())return false;
        if(!active&&event.getActionMasked()!=MotionEvent.ACTION_DOWN)return false;
        switch(event.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                rows.requestDisallowInterceptTouchEvent(true);
                start=event.getRawY();target=from;dragging=false;active=true;
                handle.setPressed(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                if(!dragging&&Math.abs(event.getRawY()-start)>ViewConfiguration.get(rows.getContext()).getScaledTouchSlop())dragging=true;
                if(dragging){
                    target=nearest(event.getRawY());
                    // Translate the source row and shift other rows to show where it will be dropped.
                    for(int i=0;i<rows.getChildCount();i++){
                        View row=rows.getChildAt(i);
                        if(i==from){
                            row.setTranslationZ(MenuPalette.dp(rows.getContext(),4));
                            row.setTranslationY(Math.max(-row.getTop(),Math.min(rows.getHeight()-row.getBottom(),event.getRawY()-start)));
                        }else{
                            int slot=i>from&&i<=target?i-1:i<from&&i>=target?i+1:i;
                            row.setTranslationY(rows.getChildAt(slot).getTop()-row.getTop());
                        }
                    }
                }
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
            case MotionEvent.ACTION_UP:
                active=false;
                handle.setPressed(false);
                rows.requestDisallowInterceptTouchEvent(false);
                for(int i=0;i<rows.getChildCount();i++){
                    rows.getChildAt(i).setTranslationZ(0);
                    rows.getChildAt(i).setTranslationY(0);
                }
                if(event.getActionMasked()==MotionEvent.ACTION_UP){
                    if(!dragging)handle.performClick();
                    else if(target!=from)move.accept(target);
                }
                dragging=false;
                return true;
            default:return true;
        }
    }
}
