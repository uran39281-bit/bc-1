package com.blackice.bc1;

import android.app.AlertDialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import com.blackice.bc1.editor.*;

/** Phone presentation only. All edits, media access, preview and persistence stay in EditorActivity. */
final class MobileChrome {
    final EditorActivity a;
    PortraitChrome portrait;
    PhonePlaybackRow playbackRow;
    FrameLayout stage,catalogHost;LinearLayout sheet,content,previewColumn,previewTools;HorizontalScrollView nav;TextView add,undo,redo,duplicate,badge,clock,snap,handle;
    final java.util.List<TextView> navigation=new java.util.ArrayList<>();
    boolean dismissed,overlayInsert;int activeNav;int selection=Integer.MIN_VALUE;float sheetFraction=.48f;
    MobileChrome(EditorActivity activity){a=activity;sheetFraction=a.workspace.savedSheetFraction();}
    int dp(float n){return a.dp(n);}
    TextView control(String icon,String label,View.OnClickListener action){TextView b=a.transportIcon(icon,label,action);b.setMinWidth(dp(48));b.setMinHeight(dp(48));b.setPadding(dp(12),0,dp(12),0);return b;}
    void build(LinearLayout root){
        if(a.getResources().getConfiguration().screenHeightDp>a.getResources().getConfiguration().screenWidthDp){portrait=new PortraitChrome(this);portrait.build(root);return;}
        stage=new FrameLayout(a);root.addView(stage,new LinearLayout.LayoutParams(-1,0,1));
        content=a.column();content.setPadding(dp(8),0,dp(8),dp(68));stage.addView(content,new FrameLayout.LayoutParams(-1,-1));
        previewColumn=a.column();content.addView(previewColumn,new LinearLayout.LayoutParams(-1,-2));a.phonePreview=a.buildMonitor();previewColumn.addView(a.phonePreview,new LinearLayout.LayoutParams(-1,dp(220)));
        PhonePreviewFrame.install(a.monitor,12);
        // Actual preview resolution, never an AI or export-quality claim.
        badge=a.button("",v->quality());badge.setTextSize(11);badge.setSingleLine(true);badge.setContentDescription("Preview resolution");
        FrameLayout.LayoutParams bp=new FrameLayout.LayoutParams(dp(76),dp(48),Gravity.TOP|Gravity.END);bp.setMargins(0,dp(4),dp(4),0);a.monitor.addView(badge,bp);
        clock=a.label("",11,EditorActivity.TEXT,false);clock.setPadding(dp(10),0,0,0);clock.setGravity(Gravity.CENTER_VERTICAL);clock.setMaxLines(2);clock.setShadowLayer(dp(2),0,0,0xFF000000);FrameLayout.LayoutParams timeLp=new FrameLayout.LayoutParams(-1,dp(48),Gravity.BOTTOM|Gravity.START);timeLp.rightMargin=dp(48);a.monitor.addView(clock,timeLp);
        a.monitor.addView(control("Fullscreen","Fullscreen preview",v->{a.fullscreenPreview=true;a.buildWorkspace();}),new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.BOTTOM|Gravity.END));
        a.phoneTransport=transport();previewColumn.addView(a.phoneTransport,new LinearLayout.LayoutParams(-1,dp(56)));
        a.phoneTimelineTools=a.buildTimelineTools();previewTools=a.row();previewTools.setTag("phone-preview-tools");previewTools.setGravity(Gravity.CENTER_VERTICAL);previewTools.setBackgroundColor(0xFF07101A);
        previewTools.addView(a.phoneTimelineTools,new LinearLayout.LayoutParams(0,-1,1));previewColumn.addView(previewTools,new LinearLayout.LayoutParams(-1,dp(52)));
        a.phoneTimelineArea=a.buildTimeline();content.addView(a.phoneTimelineArea,new LinearLayout.LayoutParams(-1,0,1));
        add=a.button("+",v->openAdd(0));add.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,32);add.setPadding(0,0,0,0);add.setContentDescription("Add content");GradientDrawable circle=BlackIceTheme.primary(a.getResources().getDisplayMetrics().density);circle.setCornerRadius(dp(12));add.setTextColor(BlackIceTheme.ON_ACCENT);add.setBackground(circle);add.setElevation(dp(2));
        FrameLayout.LayoutParams ap=new FrameLayout.LayoutParams(dp(56),dp(56),Gravity.BOTTOM|Gravity.END);ap.setMargins(0,0,dp(6),dp(6));stage.addView(add,ap);
        nav=new HorizontalScrollView(a);nav.setHorizontalScrollBarEnabled(false);nav.setFillViewport(true);LinearLayout tabs=a.row();nav.addView(tabs);String[] labels={"Edit","Audio","Text","Effects","Overlay","Captions"};String[] icons={"Edit","Audio","Text","Effects","Media","Captions"};
        for(int i=0;i<labels.length;i++){final int index=i;TextView b=a.iconButton(labels[i],v->navigate(index));b.setTextSize(11);b.setCompoundDrawables(null,a.icon(icons[i],EditorActivity.TEXT),null,null);b.setContentDescription(labels[i].equals("Captions")?"Add manual caption":labels[i]);navigation.add(b);
            int labelWidth=(int)Math.ceil(b.getPaint().measureText(labels[i]))+b.getPaddingLeft()+b.getPaddingRight();
            tabs.addView(b,new LinearLayout.LayoutParams(Math.max(dp(64),labelWidth),dp(68)));}
        // Reserve a fixed slot for Add in the bottom bar, outside the scrolling tabs and timeline.
        FrameLayout.LayoutParams navLp=new FrameLayout.LayoutParams(-1,dp(68),Gravity.BOTTOM);
        navLp.setMarginEnd(dp(68));stage.addView(nav,navLp);
        sheet=a.column();sheet.setElevation(dp(12));GradientDrawable bg=new GradientDrawable();bg.setColor(BlackIceTheme.SECONDARY);bg.setStroke(dp(1),BlackIceTheme.BORDER);bg.setCornerRadii(new float[]{dp(24),dp(24),dp(24),dp(24),0,0,0,0});sheet.setBackground(bg);
        handle=a.label("━━",16,BlackIceTheme.ICE,true);handle.setGravity(Gravity.CENTER);handle.setContentDescription("Resize add and editing panel");handle.setFocusable(true);handle.setOnClickListener(v->{sheetFraction=sheetFraction<.55f?.64f:.48f;update();});sheet.addView(handle,new LinearLayout.LayoutParams(-1,dp(48)));
        handle.setPointerIcon(PointerIcon.getSystemIcon(a,PointerIcon.TYPE_VERTICAL_DOUBLE_ARROW));
        handle.setOnTouchListener(new View.OnTouchListener(){float y,f;boolean moved;public boolean onTouch(View v,MotionEvent e){if(a.uiLocked)return true;if(e.getActionMasked()==MotionEvent.ACTION_DOWN){y=e.getRawY();f=sheetFraction;moved=false;return true;}if(e.getActionMasked()==MotionEvent.ACTION_MOVE){float dy=y-e.getRawY();moved|=Math.abs(dy)>dp(8);sheetFraction=Math.max(.32f,Math.min(.66f,f+dy/Math.max(1,stage.getHeight())));update();return true;}if(e.getActionMasked()==MotionEvent.ACTION_UP){if(!moved)v.performClick();else if(e.getRawY()-y>dp(100)&&sheetFraction<=.34f)dismiss();a.workspace.saveSheetFraction(sheetFraction);return true;}if(e.getActionMasked()==MotionEvent.ACTION_CANCEL){sheetFraction=f;update();}return true;}});
        catalogHost=new FrameLayout(a);catalogHost.setVisibility(View.GONE);sheet.addView(catalogHost,new LinearLayout.LayoutParams(-1,0,1));
        a.inspector=a.column();a.inspector.setPadding(dp(8),0,dp(8),dp(10));a.phoneDrawer=new ScrollView(a);a.phoneDrawer.setContentDescription("Phone editing drawer");a.phoneDrawer.setFillViewport(true);a.phoneDrawer.addView(a.inspector);sheet.addView(a.phoneDrawer,new LinearLayout.LayoutParams(-1,0,1));
        stage.addView(sheet,new FrameLayout.LayoutParams(-1,dp(300),Gravity.BOTTOM));sheet.setVisibility(View.GONE);
        stage.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(b-t!=ob-ot||r-l!=or-ol)update();});
    }
    View transport(){playbackRow=new PhonePlaybackRow(this);return playbackRow;}
    /** Short monitors cannot stack two 48dp actions; reuse the existing tools row. */
    private void positionPreviewBadge(int previewHeight){
        boolean compact=previewHeight<dp(100);ViewGroup target=compact?previewTools:a.monitor;
        if(badge==null||target==null)return;
        int width=Math.max(dp(76),(int)Math.ceil(badge.getPaint().measureText(a.project.previewHeight+"P ▾"))+badge.getCompoundPaddingLeft()+badge.getCompoundPaddingRight());
        if(badge.getParent()==target){if(badge.getLayoutParams().width!=width){badge.getLayoutParams().width=width;badge.requestLayout();}return;}
        if(badge.getParent() instanceof ViewGroup)((ViewGroup)badge.getParent()).removeView(badge);
        if(compact){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(width,dp(48));lp.gravity=Gravity.CENTER_VERTICAL;lp.leftMargin=dp(6);lp.rightMargin=dp(4);
            target.addView(badge,lp);
        }else{
            FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(width,dp(48),Gravity.TOP|Gravity.END);lp.setMargins(0,dp(4),dp(4),0);
            target.addView(badge,lp);
        }
    }
    void header(){if(portrait!=null){portrait.header();return;}
        int targetHeight=PhoneHeader.buttonTargetHeight(a),actionsHeight=targetHeight+dp(4);
        a.header.removeAllViews();a.header.setOrientation(LinearLayout.VERTICAL);a.header.getLayoutParams().height=targetHeight+actionsHeight+dp(4);
        LinearLayout title=a.row();title.setGravity(Gravity.CENTER_VERTICAL);title.addView(PhoneHeader.backButton(this),new LinearLayout.LayoutParams(PhoneHeader.buttonWidth(a),targetHeight));
        a.projectLabel=a.label(a.project.name+(a.dirty?" •":""),14,EditorActivity.TEXT,true);a.projectLabel.setSingleLine(true);a.projectLabel.setEllipsize(android.text.TextUtils.TruncateAt.END);LinearLayout.LayoutParams titleLp=new LinearLayout.LayoutParams(0,targetHeight,1);titleLp.leftMargin=dp(8);title.addView(a.projectLabel,titleLp);a.header.addView(title,new LinearLayout.LayoutParams(-1,targetHeight));
        LinearLayout actions=a.row();actions.setBaselineAligned(false);actions.setGravity(Gravity.CENTER_VERTICAL);HorizontalScrollView scroll=new HorizontalScrollView(a);scroll.setHorizontalScrollBarEnabled(false);LinearLayout tools=a.row();tools.setBaselineAligned(false);tools.setGravity(Gravity.CENTER_VERTICAL);tools.addView(a.workClockView());tools.addView(PhoneHeader.saveButton(this),new LinearLayout.LayoutParams(PhoneHeader.buttonWidth(a),targetHeight));tools.addView(a.saveStatusView());TextView settings=control("Settings","Settings",v->a.showSettingsWindow());settings.setText("Settings");settings.setTextSize(10);settings.setPadding(0,0,0,0);settings.setCompoundDrawables(null,a.icon("Settings",EditorActivity.TEXT),null,null);tools.addView(settings,new LinearLayout.LayoutParams(dp(48),targetHeight));scroll.addView(tools);actions.addView(scroll,new LinearLayout.LayoutParams(0,actionsHeight,1));
        a.exportButton=a.button("Export",v->a.exportMenu());a.exportButton.setSingleLine(true);a.exportButton.setTextSize(13);a.exportButton.setPadding(dp(8),0,dp(8),0);a.exportButton.setTextColor(BlackIceTheme.ON_ACCENT);a.exportButton.setBackground(BlackIceTheme.primary(a.getResources().getDisplayMetrics().density));actions.addView(a.exportButton,new LinearLayout.LayoutParams(Math.max(dp(80),(int)Math.ceil(a.exportButton.getPaint().measureText("Export"))+dp(16)),targetHeight));a.header.addView(actions,new LinearLayout.LayoutParams(-1,actionsHeight));
        a.projectLabel.setTooltipText(a.project.name);
        int available=dp(a.getResources().getConfiguration().screenWidthDp)-a.header.getPaddingLeft()-a.header.getPaddingRight();
        int titleMin=PhoneHeader.buttonWidth(a)+dp(112);
        int exportWidth=a.exportButton.getLayoutParams().width;
        tools.measure(View.MeasureSpec.UNSPECIFIED,View.MeasureSpec.UNSPECIFIED);
        int actionsWidth=tools.getMeasuredWidth()+exportWidth+dp(12);
        // In short landscape windows keep the clock in project details if it would force a second row.
        if(titleMin+actionsWidth>available&&a.workClock.label.getVisibility()==View.VISIBLE){
            int withoutClock=actionsWidth-a.workClock.label.getMeasuredWidth();
            if(titleMin+withoutClock<=available){
                a.workClock.label.setVisibility(View.GONE);actionsWidth=withoutClock;
            }
        }
        if(titleMin+actionsWidth<=available){
            a.header.setOrientation(LinearLayout.HORIZONTAL);
            a.header.getLayoutParams().height=actionsHeight;
            title.setLayoutParams(new LinearLayout.LayoutParams(0,targetHeight,1));
            actions.setLayoutParams(new LinearLayout.LayoutParams(actionsWidth,actionsHeight));
        }
        sync();
    }
    void back(){if(portrait!=null){portrait.back();return;}if(a.effectCatalog.showing){a.effectCatalog.back();return;}if(a.fullscreenPreview){a.fullscreenPreview=false;a.buildWorkspace();return;}if(a.panels.showing()){a.panels.back();return;}if(a.tab==0||a.tab==4||a.tab==3){dismiss();return;}if(a.clip()!=null||a.overlay()!=null||a.multiCount()>0){a.deselect();return;}if(dismiss())return;saveAndProjects();}
    void saveAndProjects(){a.saveAndProjects();}
    void quality(){new com.blackice.bc1.TraceDialogBuilder(a).setTitle("Preview quality (export unchanged)").setSingleChoiceItems(new String[]{"360p","540p","1080p"},a.project.previewHeight==360?0:a.project.previewHeight==540?1:2,(d,i)->{if(a.editable())a.edit("Preview quality changed",()->a.project.previewHeight=new int[]{360,540,1080}[i]);d.dismiss();}).setNeutralButton("Framing / volume",(d,w)->a.previewOptions()).setNegativeButton("Back",null).show();}
    void openAdd(int category){if(portrait!=null){portrait.openAdd(category);return;}overlayInsert=false;dismissed=false;a.addDrawer.category=category;a.mediaKind=category==3?MediaFilter.Kind.SHAPES:category==1?MediaFilter.Kind.AUDIO:MediaFilter.Kind.ALL;a.tab=0;a.renderInspector();}
    void navigate(int index){activeNav=index;dismissed=false;a.panels.reset();switch(index){case 0:a.tab=1;break;case 1:openAdd(1);return;case 2:a.openTextSettings();return;case 3:a.panels.openEffectsTab();return;case 4:openAdd(0);overlayInsert=true;return;case 5:inputText(true);return;default:a.tab=3;}a.renderInspector();}
    void inputText(boolean caption){
        if(!caption){a.openTextSettings(true);return;}
        a.numberDialog("Add manual caption","",value->{if(value.isBlank())throw new IllegalArgumentException("Enter text");a.addOverlay(0,value,.5f);});
    }
    void boundary(boolean next){long now=a.project.playheadMs,best=next?a.project.durationMs():0;for(EditProject.Placement p:a.project.placements())for(long t:new long[]{p.startMs,p.endMs})if(next?t>now&&t<best:t<now&&t>best)best=t;for(EditProject.Overlay o:a.project.overlays)for(long t:new long[]{o.startMs,o.endMs})if(next?t>now&&t<best:t<now&&t>best)best=t;for(long t:a.project.markers)if(next?t>now&&t<best:t<now&&t>best)best=t;a.seek(best);}
    boolean dismiss(){if(portrait!=null){return portrait.dismiss();}if(sheet.getVisibility()!=View.VISIBLE)return false;dismissed=true;a.tab=1;a.renderInspector();return true;}
    void inspectorTitle(LinearLayout into){if(portrait!=null){return;}if(a.tab==0||a.panels.footage())return;LinearLayout title=a.row();TextView label=a.label(a.tab==0?"ADD CONTENT":a.tab==4?"SETTINGS":"Text settings".equals(a.panels.title())?"TEXT":"SELECTED LAYER",12,EditorActivity.CYAN,true);title.addView(label,new LinearLayout.LayoutParams(0,dp(48),1));if(a.tab!=0&&(a.clip()!=null||a.overlay()!=null)){TextView compare=a.button("Compare",v->a.compare(!a.comparing));compare.setTextSize(11);compare.setContentDescription("Hold to compare before adjustments; activate to toggle with keyboard");compare.setTooltipText("Hold to compare before adjustments");compare.setOnTouchListener((v,e)->{if(e.getActionMasked()==MotionEvent.ACTION_DOWN)a.compare(true);else if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL)a.compare(false);return true;});title.addView(compare,new LinearLayout.LayoutParams(dp(72),dp(48)));}title.addView(control("Close","Close media browser and return to timeline",v->dismiss()),new LinearLayout.LayoutParams(dp(48),dp(48)));into.addView(title);}
    void update(){if(portrait!=null){portrait.update();return;}if(stage==null)return;if(a.tab==1)activeNav=0;else if(a.tab==2)activeNav=3;else if(a.tab==0)activeNav=overlayInsert?4:a.addDrawer.category==1?1:a.addDrawer.category==2?2:0;for(int i=0;i<navigation.size();i++){TextView b=navigation.get(i);boolean on=i==activeNav;BlackIceTheme.styleControl(b,on);}int selected=a.selected*1000+a.selectedOverlay;if(selection!=selected){selection=selected;dismissed=false;}
        boolean catalog=a.effectCatalog.showing;catalogHost.setVisibility(catalog?View.VISIBLE:View.GONE);a.phoneDrawer.setVisibility(catalog?View.GONE:View.VISIBLE);
        boolean visible=!MarqueeActions.active(a)&&!dismissed&&(catalog||a.panels.showing()||a.tab!=1||a.clip()!=null||a.overlay()!=null||a.multiCount()>1);int h=stage.getHeight();if(h<=0)h=dp(a.getResources().getConfiguration().screenHeightDp-150);
        boolean landscape=stage.getWidth()>h;boolean footage=visible&&!catalog&&a.panels.footage();handle.setVisibility(footage||catalog&&landscape?View.GONE:View.VISIBLE);
        int preview=Math.min(dp(a.workspaceFocus==2?320:a.workspaceFocus==1?130:250),Math.max(dp(100),(int)(h*(a.workspaceFocus==2?.50f:a.workspaceFocus==1?.23f:.40f))));int height=Math.min(Math.max(dp(210),(int)(h*sheetFraction)),Math.max(dp(160),h-dp(220)));
        // The transform, blending and effects menus are tall (value cards plus a graph): give them more of the screen.
        if(visible&&!landscape&&a.panels.showing()&&ToolPanels.drawsOwnHeader(a.panels.title()))height=Math.min(Math.max(height,(int)(h*.62f)),Math.max(dp(160),h-dp(220)));
        if(footage&&!landscape){
            if(a.workspaceFocus==2)height=Math.max(dp(160),(int)(h*.32f));
            height=Math.min(height,Math.max(dp(160),h-dp(338)));
            preview=Math.min(preview,Math.max(dp(80),h-height-dp(a.workspaceFocus==2?184:238)));
            if(a.workspaceFocus==1)preview=Math.min(preview,dp(60));
        }
        int sheetWidth=landscape?a.workspace.mobilePanelWidth(Math.min(dp(320),stage.getWidth()/2),stage.getWidth()):-1;
        content.setOrientation(landscape?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        content.setPadding(dp(8),0,landscape&&visible?sheetWidth:dp(8),landscape?(visible?0:dp(68)):footage?height:dp(68));
        if(landscape){
            height=h;
            int available=Math.max(1,stage.getWidth()-content.getPaddingLeft()-content.getPaddingRight());
            // A centered Play with three actions before it needs seven target widths.
            // Use one row when it fits beside the 64dp timeline; narrower windows wrap.
            int transportMinimum=available>=7*dp(48)+dp(64)?7*dp(48):dp(240);
            int previewWidth=Math.min(Math.max(transportMinimum,available/2),Math.max(dp(144),available-dp(64)));
            previewWidth=Math.min(available,previewWidth);
            int transportHeight=Math.max(dp(56),playbackRow.requiredHeightForWidth(previewWidth));
            if(a.phoneTransport.getLayoutParams().height!=transportHeight){a.phoneTransport.getLayoutParams().height=transportHeight;a.phoneTransport.requestLayout();}
            preview=Math.max(dp(60),h-(visible?0:dp(68))-dp(52)-transportHeight);
            previewColumn.setLayoutParams(new LinearLayout.LayoutParams(previewWidth,-1));
            int timelineHeight=a.workspace.mobileLandscapeTimelineHeight(Math.max(dp(44),h-(visible?0:dp(68))));a.phoneTimelineArea.setLayoutParams(new LinearLayout.LayoutParams(0,timelineHeight,1));
        }
        else{previewColumn.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));a.phoneTimelineArea.setLayoutParams(new LinearLayout.LayoutParams(-1,0,1));}
        positionPreviewBadge(preview);
        FrameLayout.LayoutParams sheetLp=(FrameLayout.LayoutParams)sheet.getLayoutParams();sheetLp.width=sheetWidth;sheetLp.gravity=Gravity.BOTTOM|Gravity.END;
        nav.setVisibility(visible?View.GONE:View.VISIBLE);
        a.phonePreview.getLayoutParams().height=preview;a.phonePreview.requestLayout();
        if(sheet.getLayoutParams().height!=height){sheet.getLayoutParams().height=height;sheet.requestLayout();}
        if(visible&&sheet.getVisibility()!=View.VISIBLE){sheet.setVisibility(View.VISIBLE);sheet.setTranslationY(a.reducedMotion?0:dp(32));if(!a.reducedMotion&&android.animation.ValueAnimator.areAnimatorsEnabled())sheet.animate().translationY(0).setDuration(240).start();else sheet.setTranslationY(0);}else if(!visible){sheet.animate().cancel();sheet.setTranslationY(0);sheet.setVisibility(View.GONE);}
        add.setVisibility(visible?View.GONE:View.VISIBLE);if((a.project.clips.isEmpty()&&a.project.overlays.isEmpty())){android.text.SpannableString hint=new android.text.SpannableString("Tap + to add media.");hint.setSpan(new android.text.style.ForegroundColorSpan(EditorActivity.CYAN),4,5,0);a.emptyPreview.setTextColor(EditorActivity.MUTED);a.emptyPreview.setText(hint);}sync();a.workspace.positionMobileHandles(this);
    }
    void sync(){if(portrait!=null){portrait.sync();return;}if(playbackRow!=null)playbackRow.sync();if(clock!=null)clock.setText(a.positionLabel());if(badge!=null)badge.setText(a.project.previewHeight+"P ▾");}
}
