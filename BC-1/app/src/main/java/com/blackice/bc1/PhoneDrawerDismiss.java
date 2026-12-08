package com.blackice.bc1;

import android.graphics.Rect;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;

/** Dismiss the Add drawer without forwarding any part of that gesture to the timeline. */
final class PhoneDrawerDismiss {
    private final EditorActivity a;
    private final Rect visible=new Rect();
    private boolean consuming,sawTouchDown,suppressMouseRelease;

    PhoneDrawerDismiss(EditorActivity activity){a=activity;}

    /** Android may end a pointer stream by moving focus away rather than delivering UP. */
    void reset(){consuming=false;sawTouchDown=false;suppressMouseRelease=false;}

    /** Called before custom input mappings in both touch and generic-motion dispatch. */
    boolean handle(MotionEvent event){
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            suppressMouseRelease=false;
            if(consuming){sawTouchDown=true;return true;}
            if(dismissAt(event.getRawX(),event.getRawY())){consuming=true;sawTouchDown=true;return true;}
            return false;
        }
        if(action==MotionEvent.ACTION_BUTTON_PRESS){
            if(consuming)return true;
            if(dismissAt(event.getRawX(),event.getRawY())){consuming=true;sawTouchDown=false;return true;}
            return false;
        }
        if(action==MotionEvent.ACTION_BUTTON_RELEASE){
            if(suppressMouseRelease){suppressMouseRelease=false;return true;}
            if(!consuming)return false;
            // Button-only drivers need no following touch UP. Drivers that sent DOWN
            // retain capture until UP, regardless of the order of their release events.
            if(!sawTouchDown)consuming=false;
            return true;
        }
        if(!consuming)return false;
        if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL){
            consuming=false;sawTouchDown=false;
            suppressMouseRelease=action==MotionEvent.ACTION_UP&&event.isFromSource(InputDevice.SOURCE_MOUSE);
        }
        return true;
    }

    private boolean dismissAt(float x,float y){
        MobileChrome mobile=a.mobile;
        if(a.wideLayout||mobile==null||a.tab!=0||mobile.dismissed||a.effectCatalog.showing
            ||a.mediaImportWindow.showing()||a.mediaImportWindow.restoreOpen||mobile.sheet==null
            ||mobile.sheet.getVisibility()!=View.VISIBLE)return false;
        if(contains(mobile.sheet,x,y)||!contains(a.phoneTimelineArea,x,y))return false;
        return mobile.dismiss();
    }

    private boolean contains(View view,float x,float y){
        return view!=null&&view.isShown()&&view.getGlobalVisibleRect(visible)&&visible.contains((int)x,(int)y);
    }
}
