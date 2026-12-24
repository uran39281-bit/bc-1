package com.blackice.bc1;

import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

/** Short painted frame inside a nonoverlapping 48dp-or-larger native touch target. */
final class PhoneActionView extends FrameLayout {
    final TextView text;
    static int touchHeight(EditorActivity a){return a.dp(Math.max(48,44*a.getResources().getConfiguration().fontScale));}
    PhoneActionView(EditorActivity a,String name,String icon,boolean above,int paintedHeight,Runnable action){
        super(a);setFocusable(true);setClickable(true);setMinimumWidth(a.dp(48));setMinimumHeight(touchHeight(a));setContentDescription(name);setTooltipText(name);
        // This child is already inset inside the touch target; use the full shared surface.
        text=new TextView(a);text.setTag("phone-action-artwork");text.setText(name);text.setTextSize(above?10:11);text.setTypeface(Typeface.DEFAULT,Typeface.BOLD);text.setGravity(Gravity.CENTER);text.setMaxLines(2);text.setEllipsize(android.text.TextUtils.TruncateAt.END);text.setPadding(a.dp(5),a.dp(2),a.dp(5),a.dp(2));text.setBackground(a.buttonBackground(false));
        if(icon!=null){android.graphics.drawable.Drawable art=a.icon(icon,BlackIceTheme.ICE);art.setBounds(0,0,a.dp(above?16:20),a.dp(above?16:20));if(above)text.setCompoundDrawables(null,art,null,null);else text.setCompoundDrawables(art,null,null,null);text.setCompoundDrawablePadding(a.dp(above?1:5));}
        BlackIceTheme.styleTab(text,false);
        text.setDuplicateParentStateEnabled(true);text.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);addView(text,new FrameLayout.LayoutParams(-1,Math.min(touchHeight(a)-a.dp(4),a.dp(paintedHeight*a.getResources().getConfiguration().fontScale)),Gravity.CENTER));
        setForeground(new RippleDrawable(ColorStateList.valueOf(0x337CD5F3),null,null));setOnClickListener(v->action.run());text.setOnClickListener(v->performClick());
        // Artwork forwards existing explicit clicks, but is never a second navigation stop.
        // setOnClickListener can make a TextView focusable (FOCUSABLE_AUTO).
        text.setFocusableInTouchMode(false);text.setFocusable(false);
        setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);
    }
    // Text artwork and programmatic activation both forward here. Framework
    // performClick alone does not guard disabled views as native input does.
    @Override public boolean performClick(){return isEnabled()&&super.performClick();}
    @Override public boolean onInterceptTouchEvent(android.view.MotionEvent event){return true;}
    void active(EditorActivity a,boolean on){setSelected(on);BlackIceTheme.styleTab(text,on);text.setBackground(a.buttonBackground(on));}
    @Override public void setEnabled(boolean enabled){super.setEnabled(enabled);if(text!=null)text.setEnabled(enabled);}
}
