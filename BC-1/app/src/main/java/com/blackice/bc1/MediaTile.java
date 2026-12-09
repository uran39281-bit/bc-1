package com.blackice.bc1;

import android.view.Gravity;
import android.widget.TextView;

/** One shared square tile geometry on phone and DeX, for the contextual media tools. */
final class MediaTile extends TextView {
    private final EditorActivity a;
    MediaTile(EditorActivity a,String label,String glyph){
        super(a);this.a=a;setText(label);setTextSize(12);setGravity(Gravity.CENTER);setPadding(a.dp(10),a.dp(12),a.dp(10),a.dp(12));setMinHeight(a.dp(120));setLines(3);setClickable(true);setFocusable(true);setBackground(a.buttonBackground(false));
        V1Icon icon=new V1Icon(glyph,BlackIceTheme.ICE);icon.setBounds(0,0,a.dp(34),a.dp(34));setCompoundDrawables(null,icon,null,null);setCompoundDrawablePadding(a.dp(12));BlackIceTheme.styleTab(this,false);
    }
    @Override protected void onMeasure(int w,int h){super.onMeasure(w,h);int side=Math.max(a.dp(120),getMeasuredWidth());setMeasuredDimension(getMeasuredWidth(),side);}
}
