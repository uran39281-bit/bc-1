package com.blackice.bc1;

import android.content.Context;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.PointerIcon;
import android.widget.LinearLayout;

/** Routes the transparent splitter hit regions before neighboring scrollable panels see DOWN. */
final class WorkspaceLayout extends LinearLayout {
    private WorkspaceDivider[] dividers=new WorkspaceDivider[0];
    private WorkspaceDivider activeDivider;

    WorkspaceLayout(Context context,int orientation){super(context);setOrientation(orientation);}

    void setDividers(WorkspaceDivider... value){dividers=value;}

    boolean hasResizeTarget(float screenX,float screenY){
        if(activeDivider!=null)return true;
        if(!isShown())return false;
        int[] origin=new int[2];getLocationOnScreen(origin);
        return hit(screenX-origin[0],screenY-origin[1])!=null;
    }

    private WorkspaceDivider hit(float x,float y){
        float density=getResources().getDisplayMetrics().density;
        for(WorkspaceDivider divider:dividers){
            if(divider==null||divider.getParent()!=this||!divider.isShown())continue;
            Rect region=new Rect();divider.getHitRect(region);
            if(divider.vertical)region.inset(-Math.max(0,(Math.round(32*density)-region.width())/2),0);
            else region.inset(0,-Math.max(0,(Math.round(24*density)-region.height())/2));
            if(region.contains((int)x,(int)y))return divider;
        }
        return null;
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event){
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            // Secondary mouse clicks retain their normal menu behavior.
            activeDivider=(event.getButtonState()&MotionEvent.BUTTON_SECONDARY)==0?hit(event.getX(),event.getY()):null;
        }
        WorkspaceDivider target=activeDivider;
        if(target==null)return super.dispatchTouchEvent(event);
        // The captured view survives every resize-induced layout. Recomputing the hit region
        // on MOVE would lose drags that started outside the thin visible divider.
        MotionEvent forwarded=MotionEvent.obtain(event);
        forwarded.offsetLocation(-target.getLeft(),-target.getTop());
        try{target.dispatchTouchEvent(forwarded);}finally{forwarded.recycle();}
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL)activeDivider=null;
        return true;
    }

    @Override public PointerIcon onResolvePointerIcon(MotionEvent event,int pointerIndex){
        WorkspaceDivider target=hit(event.getX(pointerIndex),event.getY(pointerIndex));
        return target==null?super.onResolvePointerIcon(event,pointerIndex):target.getPointerIcon();
    }
}
