package com.blackice.bc1;

import android.content.res.ColorStateList;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

/** Equal Back/Save artwork and touch targets, with a second row only when text needs it. */
final class PhoneHeader extends ViewGroup {
    private final EditorActivity a;
    private final View back,save,settings,export;
    private final TextView title,clock;
    private int buttonWidth,clockWidth,exportWidth,rowHeight;
    private boolean stacked;

    PhoneHeader(MobileChrome mobile){
        super(mobile.a);a=mobile.a;setTag("phone-header-controls");
        back=backButton(mobile);addView(back);
        title=a.projectLabel=a.label(a.project.name,12,EditorActivity.TEXT,true);
        title.setSingleLine(true);title.setEllipsize(TextUtils.TruncateAt.END);title.setGravity(Gravity.CENTER_VERTICAL);
        title.setContentDescription("Project menu: "+a.project.name);title.setFocusable(true);
        title.setTooltipText(a.project.name+" • project menu");
        title.setOnClickListener(v->mobile.portrait.projectMenu());
        title.setOnLongClickListener(v->{mobile.portrait.projectMenu();return true;});addView(title);
        clock=a.workClockView();clock.setTextSize(11);clock.setPadding(a.dp(3),0,a.dp(3),0);clock.setBackground(null);addView(clock);
        save=saveButton(mobile);addView(save);
        TextView settingsButton=mobile.control("Settings","Settings",v->a.showSettingsWindow());
        settingsButton.setPadding(a.dp(13),0,a.dp(13),0);settingsButton.setBackground(null);settings=settingsButton;addView(settings);
        a.exportButton=a.button("Export",v->a.exportMenu());a.exportButton.setTextSize(12);a.exportButton.setSingleLine(true);
        clearMinimum(a.exportButton);a.exportButton.setPadding(a.dp(6),0,a.dp(6),0);
        a.exportButton.setTextColor(BlackIceTheme.ON_ACCENT);a.exportButton.setBackground(BlackIceTheme.primary(a.getResources().getDisplayMetrics().density));
        export=new ActionHit(a,a.exportButton,"Export video",a::exportMenu,Math.max(a.dp(30),textHeight(a.exportButton)+a.dp(6)));
        export.setTag("phone-header-export");addView(export);
    }

    static View backButton(MobileChrome mobile){
        EditorActivity a=mobile.a;TextView art=mobile.control("Back","Back to Projects",v->mobile.saveAndProjects());
        clearMinimum(art);art.setPadding(a.dp(13),0,a.dp(13),0);art.setGravity(Gravity.CENTER);
        art.setBackground(outline(a));art.setTag("phone-header-back-artwork");
        View hit=new ActionHit(a,art,"Back to Projects",mobile::saveAndProjects,buttonHeight(a));
        hit.setTag("phone-header-back");return hit;
    }

    static View saveButton(MobileChrome mobile){
        EditorActivity a=mobile.a;boolean failed=a.projectSession!=null&&a.projectSession.saveFailure!=null;
        TextView art=a.label(failed?"Retry":"Save",11,EditorActivity.TEXT,true);art.setSingleLine(true);art.setGravity(Gravity.CENTER);
        clearMinimum(art);art.setPadding(a.dp(4),0,a.dp(4),0);art.setBackground(outline(a));art.setTag("phone-header-save-artwork");
        String description=(failed?"Retry saving project":"Save project")+". "+(a.projectSession==null?"Loading project":a.projectSession.status());
        View hit=new ActionHit(a,art,description,a::saveNow,buttonHeight(a));
        hit.setTag("phone-header-save");hit.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);return hit;
    }

    private static GradientDrawable outline(EditorActivity a){
        GradientDrawable border=a.buttonBackground(false);border.setStroke(a.dp(1),0xFFAABDCB);return border;
    }

    static int buttonWidth(EditorActivity a){
        Paint paint=buttonPaint(a);return Math.max(a.dp(48),(int)Math.ceil(Math.max(paint.measureText("Save"),paint.measureText("Retry")))+a.dp(12));
    }
    static int buttonTargetHeight(EditorActivity a){return Math.max(a.dp(48),buttonHeight(a)+a.dp(8));}
    private static int buttonHeight(EditorActivity a){return Math.max(a.dp(32),(int)Math.ceil(buttonPaint(a).getFontSpacing())+a.dp(10));}
    private static Paint buttonPaint(EditorActivity a){
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP,11,a.getResources().getDisplayMetrics()));return paint;
    }
    private static int textHeight(TextView text){return (int)Math.ceil(text.getPaint().getFontSpacing());}
    private static void clearMinimum(TextView view){view.setMinWidth(0);view.setMinimumWidth(0);view.setMinHeight(0);view.setMinimumHeight(0);}

    private static final class ActionHit extends FrameLayout {
        ActionHit(EditorActivity a,TextView art,String description,Runnable action,int visibleHeight){
            super(a);setFocusable(true);setClickable(true);setContentDescription(description);
            setForeground(new RippleDrawable(ColorStateList.valueOf(0x337CD5F3),null,null));
            setOnClickListener(v->action.run());
            art.setFocusable(false);art.setClickable(false);art.setLongClickable(false);art.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(art,new LayoutParams(-1,visibleHeight,Gravity.CENTER));
        }
        @Override public boolean onInterceptTouchEvent(MotionEvent event){return true;}
        @Override public CharSequence getAccessibilityClassName(){return android.widget.Button.class.getName();}
    }

    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int width=MeasureSpec.getSize(widthSpec);if(MeasureSpec.getMode(widthSpec)==MeasureSpec.UNSPECIFIED)width=a.dp(412);
        buttonWidth=buttonWidth(a);
        clockWidth=clock.getVisibility()==GONE?0:Math.max(a.dp(89),(int)Math.ceil(clock.getPaint().measureText("◷ 00:00:00"))+a.dp(6));
        exportWidth=Math.max(a.dp(62),(int)Math.ceil(a.exportButton.getPaint().measureText("Export"))+a.dp(12));
        rowHeight=Math.max(a.dp(48),Math.max(buttonHeight(a),textHeight(clock))+a.dp(8));
        int usable=Math.max(1,width-a.dp(8));
        int titleWidth=usable-(2*buttonWidth+clockWidth+a.dp(48)+exportWidth+a.dp(18));
        stacked=titleWidth<a.dp(32*Math.max(1,a.getResources().getConfiguration().fontScale));
        if(stacked)titleWidth=Math.max(1,usable-buttonWidth-exportWidth-a.dp(16));
        int[] widths={buttonWidth,Math.max(1,titleWidth),clockWidth,buttonWidth,a.dp(48),exportWidth};
        for(int i=0;i<getChildCount();i++)getChildAt(i).measure(MeasureSpec.makeMeasureSpec(widths[i],MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(rowHeight,MeasureSpec.EXACTLY));
        setMeasuredDimension(resolveSize(width,widthSpec),resolveSize(rowHeight*(stacked?2:1),heightSpec));
    }

    @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom){
        int usable=right-left-a.dp(8),x=0;
        back.layout(0,0,buttonWidth,rowHeight);
        x=buttonWidth+a.dp(8);title.layout(x,0,x+title.getMeasuredWidth(),rowHeight);
        if(!stacked){
            x+=title.getMeasuredWidth()+a.dp(4);clock.layout(x,0,x+clockWidth,rowHeight);x+=clockWidth;
            save.layout(x,0,x+buttonWidth,rowHeight);x+=buttonWidth;
            settings.layout(x,0,x+a.dp(48),rowHeight);x+=a.dp(48+6);
            export.layout(x,0,x+exportWidth,rowHeight);
        }else{
            export.layout(usable-exportWidth,0,usable,rowHeight);
            x=Math.max(0,usable-clockWidth-buttonWidth-a.dp(48+8));
            clock.layout(x,rowHeight,x+clockWidth,2*rowHeight);x+=clockWidth+a.dp(4);
            save.layout(x,rowHeight,x+buttonWidth,2*rowHeight);x+=buttonWidth+a.dp(4);
            settings.layout(x,rowHeight,x+a.dp(48),2*rowHeight);
        }
    }
}
