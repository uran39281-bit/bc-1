package com.blackice.bc1;

import android.graphics.Rect;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import java.util.HashSet;
import java.util.Set;

/** Per-Activity input state. Unassigned controls follow Android's normal event path unchanged. */
final class MappedInputDispatcher {
    private final Set<Integer> consumedKeys=new HashSet<>();
    private final Set<Integer> consumedMouseKeys=new HashSet<>();
    private int heldButtons;
    private boolean touchCaptured;
    private int wheelDevice=-1,wheelModifiers,wheelDirection;
    private float wheelRemainder;
    private long lastWheelAt;
    private float pointerX=Float.NaN,pointerY=Float.NaN;
    private int pointerDevice=-1;

    boolean key(EditorActivity a,KeyEvent event){
        int key=event.getKeyCode();
        // Android can send both a mouse button event and a source-MOUSE Back/Forward key.
        // Consume the synthesized key so it cannot navigate after the assigned command ran.
        int mouseButton=event.isFromSource(InputDevice.SOURCE_MOUSE)?key==KeyEvent.KEYCODE_BACK?MotionEvent.BUTTON_BACK:key==KeyEvent.KEYCODE_FORWARD?MotionEvent.BUTTON_FORWARD:0:0;
        if(mouseButton!=0){
            if(event.getAction()==KeyEvent.ACTION_UP){boolean consumed=consumedMouseKeys.remove(key);if(consumed)heldButtons&=~mouseButton;return consumed;}
            if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;
            if(consumedMouseKeys.contains(key))return true;
            if((heldButtons&mouseButton)!=0){consumedMouseKeys.add(key);return true;}
            Shortcuts.Command command=Shortcuts.resolve(a,InputBindings.mouse(mouseButton,Shortcuts.modifiers(event)));
            if(command==null||a.loading)return false;
            View target=pointerDevice==event.getDeviceId()&&!Float.isNaN(pointerX)?target(a,pointerX,pointerY):null;
            if(target==null)return false;
            heldButtons|=mouseButton;focusTarget(target);Shortcuts.execute(a,command);
            consumedMouseKeys.add(key);return true;
        }
        if(event.getAction()==KeyEvent.ACTION_UP)return consumedKeys.remove(key);
        if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;
        // Once a down was consumed, its repeat/release must not activate a newly focused control.
        if(consumedKeys.contains(key)&&event.getRepeatCount()>0){Shortcuts.dispatch(a,event);return true;}
        if(Shortcuts.dispatch(a,event)){consumedKeys.add(key);return true;}
        return false;
    }
    void reset(){consumedKeys.clear();consumedMouseKeys.clear();heldButtons=0;touchCaptured=false;wheelRemainder=0;wheelDevice=-1;pointerX=pointerY=Float.NaN;pointerDevice=-1;}

    boolean touch(EditorActivity a,MotionEvent event){
        if(!mouse(event))return false;
        rememberPointer(event);
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_CANCEL){boolean captured=touchCaptured;heldButtons=0;touchCaptured=false;return captured;}
        if(action==MotionEvent.ACTION_UP){boolean captured=touchCaptured;touchCaptured=false;heldButtons&=event.getButtonState();return captured;}
        if(action!=MotionEvent.ACTION_DOWN)return touchCaptured;
        int buttons=event.getButtonState();if(buttons==0)buttons=MotionEvent.BUTTON_PRIMARY;
        touchCaptured=(buttons&heldButtons)!=0;
        View target=target(a,event);if(target==null)return touchCaptured;
        for(int button:new int[]{MotionEvent.BUTTON_PRIMARY,MotionEvent.BUTTON_SECONDARY,MotionEvent.BUTTON_TERTIARY,MotionEvent.BUTTON_BACK,MotionEvent.BUTTON_FORWARD}){
            if((buttons&button)==0)continue;
            Shortcuts.Command command=Shortcuts.resolve(a,InputBindings.mouse(button,Shortcuts.modifiers(event.getMetaState())));
            if(command==null)continue;
            if((heldButtons&button)==0){heldButtons|=button;focusTarget(target);Shortcuts.execute(a,command);}
            touchCaptured=true;
        }
        return touchCaptured;
    }

    boolean motion(EditorActivity a,MotionEvent event){
        if(!mouse(event))return false;
        rememberPointer(event);
        int action=event.getActionMasked();
        if(action!=MotionEvent.ACTION_BUTTON_PRESS&&action!=MotionEvent.ACTION_BUTTON_RELEASE&&action!=MotionEvent.ACTION_SCROLL)return false;
        int button=event.getActionButton();
        if(action==MotionEvent.ACTION_BUTTON_RELEASE){
            boolean consumed=(heldButtons&button)!=0;heldButtons&=~button;
            // Some drivers send UP first, then BUTTON_RELEASE for the same click.
            return consumed||touchCaptured;
        }
        if(action==MotionEvent.ACTION_BUTTON_PRESS&&(heldButtons&button)!=0)return true;
        View target=target(a,event);if(target==null||a.loading)return false;
        int mod=Shortcuts.modifiers(event.getMetaState());
        if(action==MotionEvent.ACTION_BUTTON_PRESS){
            Shortcuts.Command command=Shortcuts.resolve(a,InputBindings.mouse(button,mod));if(command==null)return false;
            if((heldButtons&button)==0){heldButtons|=button;focusTarget(target);Shortcuts.execute(a,command);}
            return true;
        }
        if(action!=MotionEvent.ACTION_SCROLL)return false;
        float distance=event.getAxisValue(MotionEvent.AXIS_VSCROLL);if(!Float.isFinite(distance)||distance==0)return false;
        int direction=distance>0?InputBindings.WHEEL_UP:InputBindings.WHEEL_DOWN;
        Shortcuts.Command command=Shortcuts.resolve(a,InputBindings.mouse(direction,mod));if(command==null){wheelRemainder=0;return false;}
        // Preserve fractional movement from high-resolution wheels instead of triggering many edits.
        if(wheelDevice!=event.getDeviceId()||wheelModifiers!=mod||wheelDirection!=direction||event.getEventTime()-lastWheelAt>500)wheelRemainder=0;
        wheelDevice=event.getDeviceId();wheelModifiers=mod;wheelDirection=direction;lastWheelAt=event.getEventTime();
        wheelRemainder+=Math.abs(distance);int steps=Math.min(8,(int)wheelRemainder);wheelRemainder-=steps;
        if(wheelRemainder>8)wheelRemainder=0;
        if(steps>0){focusTarget(target);for(int i=0;i<steps;i++)Shortcuts.execute(a,command);}
        return true;
    }

    static boolean mouse(MotionEvent event){return event.isFromSource(InputDevice.SOURCE_MOUSE)||event.getToolType(0)==MotionEvent.TOOL_TYPE_MOUSE;}
    private static void focusTarget(View target){
        // A mouse command is aimed at this verified canvas even if a search field still owns
        // keyboard focus. Also supports Android's touch mode when switching from touch to mouse.
        target.setFocusableInTouchMode(true);target.requestFocus();
    }
    private void rememberPointer(MotionEvent event){
        pointerDevice=event.getDeviceId();
        if(event.getActionMasked()==MotionEvent.ACTION_HOVER_EXIT){pointerX=pointerY=Float.NaN;return;}
        pointerX=event.getRawX();pointerY=event.getRawY();
    }
    /** Only the preview/timeline accept custom pointer commands; menus retain ordinary clicking. */
    static View target(EditorActivity a,MotionEvent event){
        return target(a,event.getRawX(),event.getRawY());
    }
    private static View target(EditorActivity a,float x,float y){
        if(a.loading||a.getWindow()==null)return null;
        // Splitter hit regions extend into neighboring canvases. Layout gestures must win
        // over custom mouse commands there, including before the parent's DOWN dispatch.
        if(a.workspace.blocksMappedPointer(x,y))return null;
        View hit=hit(a.getWindow().getDecorView(),x,y);
        for(View view=hit;view!=null;view=view.getParent() instanceof View?(View)view.getParent():null){
            if(view==a.timeline||view==a.previewControls)return view;
        }
        return null;
    }
    private static View hit(View view,float x,float y){
        if(!view.isShown()||view.getAlpha()<=0)return null;
        Rect visible=new Rect();if(!view.getLocalVisibleRect(visible))return null;
        int[] location=new int[2];view.getLocationOnScreen(location);
        if(!visible.contains((int)(x-location[0]),(int)(y-location[1])))return null;
        if(view instanceof ViewGroup){ViewGroup parent=(ViewGroup)view;for(int i=parent.getChildCount()-1;i>=0;i--){View child=hit(parent.getChildAt(i),x,y);if(child!=null)return child;}}
        return view;
    }
}
