package com.blackice.bc1;

import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/** User workspace preferences are deliberately separate from project persistence and undo. */
final class DynamicWorkspace {
    static final String PREFS = "bc1-workspace-layout";
    final EditorActivity a;
    View leftPanel, rightPanel, timelineArea;
    WorkspaceDivider leftHandle, rightHandle, timelineHandle;
    private LinearLayout root, body, center;
    private String profile = "desktop";
    private int requestedLeft, requestedRight, requestedTimeline, defaultTimeline;
    private boolean hiddenLeft, hiddenRight, inspectorPinned, resizingRight, applying, catalogShowing;
    private WorkspaceDivider mobilePanelHandle;
    private View.OnLayoutChangeListener boundsListener;

    DynamicWorkspace(EditorActivity activity) { a = activity; }
    private SharedPreferences preferences() { return a.getSharedPreferences(PREFS,0); }
    private String key(String name) { return profile + "." + name; }
    private int toDp(int pixels) { return Math.round(pixels / a.getResources().getDisplayMetrics().density); }

    void begin(boolean desktop) {
        if (root != null && boundsListener != null) root.removeOnLayoutChangeListener(boundsListener);
        if (body != null && boundsListener != null) body.removeOnLayoutChangeListener(boundsListener);
        root = body = center = null; leftPanel = rightPanel = timelineArea = null;
        leftHandle = rightHandle = timelineHandle = mobilePanelHandle = null; boundsListener = null;
        Configuration config = a.getResources().getConfiguration();
        profile = desktop ? "desktop" : config.screenHeightDp > config.screenWidthDp ? "mobile-portrait" : "mobile-landscape";
        load(); catalogShowing = a.effectCatalog.showing;
    }

    private void load() {
        SharedPreferences prefs = preferences();
        requestedLeft = Math.max(0,prefs.getInt(key("left"),0));
        requestedRight = Math.max(0,prefs.getInt(key("right"),0));
        requestedTimeline = Math.max(0,prefs.getInt(key("timeline"),0));
        hiddenLeft = prefs.getBoolean(key("left-collapsed"),false);
        hiddenRight = prefs.getBoolean(key("right-collapsed"),false);
        inspectorPinned = prefs.getBoolean(key("right-pinned"),false);
    }

    void save() {
        preferences().edit().putInt(key("left"),requestedLeft).putInt(key("right"),requestedRight)
            .putInt(key("timeline"),requestedTimeline).putBoolean(key("left-collapsed"),hiddenLeft)
            .putBoolean(key("right-collapsed"),hiddenRight).putBoolean(key("right-pinned"),inspectorPinned).apply();
    }

    int savedTimelineDp() { return requestedTimeline; }
    void useTimelinePreset(){requestedTimeline=0;a.customTimelineHeight=0;preferences().edit().remove(key("timeline")).apply();}
    boolean leftCollapsed() { return hiddenLeft; }
    // Temporary space savings must never overwrite a manual collapse or a restored width.
    boolean rightCollapsed() {
        return hiddenRight || (a.wideLayout && !a.fullscreenPreview && !inspectorPinned && requestedRight==0
            && a.getResources().getConfiguration().screenWidthDp<900 && a.tab==1
            && a.clip()==null && a.overlay()==null && a.multiCount()<=1
            && !a.panels.showing() && !a.effectCatalog.showing);
    }
    void revealInspector() {
        // Opening a tool may restore a manually closed inspector. It must not pin an idle one.
        if(a.wideLayout&&hiddenRight)setCollapsed(false,false);
    }
    void inspectorContentChanged() {
        if(a.wideLayout && rightPanel!=null && (rightPanel.getVisibility()==View.GONE)!=rightCollapsed())apply();
    }
    int leftWidthDp() { return leftPanel != null && leftPanel.getWidth()>0 ? toDp(leftPanel.getWidth()) : requestedLeft>0?requestedLeft:defaultLeft(); }
    int rightWidthDp() { return rightPanel != null && rightPanel.getWidth()>0 ? toDp(rightPanel.getWidth()) : requestedRight>0?requestedRight:defaultRight(); }
    int timelineHeightDp() { return timelineArea != null && timelineArea.getHeight()>0 ? toDp(timelineArea.getHeight()) : requestedTimeline>0?requestedTimeline:defaultTimeline; }

    /** Current content protection, including the active catalog's first complete row. */
    int minimumBodyHeightPx() {
        if(root==null||center==null)return 0;
        return a.dp(minimumWorkspaceHeightDp(toDp(availableWorkspacePixels()),center.getWidth(),leftPanel==null?0:leftPanel.getWidth()));
    }

    private int minimumWorkspaceHeightDp(int available,int centerWidthPixels,int leftWidthPixels) {
        // Fit ends at 42dp and Compare needs 40dp below it; keep separation
        // even when a stacked transport and maximized timeline reach the limit.
        int minimum=Math.max(Math.min(180,Math.max(100,available-88)),toDp(a.transportMinimumHeight(centerWidthPixels))+96);
        if(a.effectCatalog.showing&&!hiddenLeft){
            int catalogMinimum=(int)Math.ceil(a.effectCatalog.minimumBodyHeightPx(leftWidthPixels)/a.getResources().getDisplayMetrics().density);
            minimum=Math.max(minimum,catalogMinimum);
        }
        return minimum;
    }

    private int availableWorkspacePixels() {
        if(root==null)return 0;
        // A child layout callback can see a new body frame and an old timeline frame.
        // The root budget and current measured fixed siblings belong to the same pass.
        int available=root.getHeight()-root.getPaddingTop()-root.getPaddingBottom();
        for(int i=0;i<root.getChildCount();i++){
            View view=root.getChildAt(i);if(view.getVisibility()==View.GONE)continue;
            if(view!=body&&view!=timelineArea)available-=view.getMeasuredHeight();
            if(view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams){ViewGroup.MarginLayoutParams margins=(ViewGroup.MarginLayoutParams)view.getLayoutParams();available-=margins.topMargin+margins.bottomMargin;}
        }
        return Math.max(0,available);
    }

    private int defaultLeft() {
        int width = a.getResources().getConfiguration().screenWidthDp;
        return a.effectCatalog.showing ? LayoutPolicy.effectCatalogWidthDp(width) : LayoutPolicy.mediaPanelWidthDp(width);
    }
    private int defaultRight() {
        int width = a.getResources().getConfiguration().screenWidthDp;
        return Math.min(a.inspectorWidth,width<1100?216:360);
    }

    WorkspaceDivider makeLeftHandle() {
        return leftHandle = new WorkspaceDivider(a,true,1,"Resize Media Browser and Effect Catalog",new WorkspaceDivider.Resize(){
            int before;boolean collapsed,priority;
            public void begin(){before=requestedLeft;collapsed=hiddenLeft;priority=resizingRight;}
            public void cancel(int initial){requestedLeft=before;hiddenLeft=collapsed;resizingRight=priority;apply();}
            public int size(){return leftWidthDp();} public void change(int size){resizeLeft(size,false);} public void finish(){save();}
        },()->setCollapsed(true,!hiddenLeft));
    }

    WorkspaceDivider makeRightHandle() {
        float direction = a.getSharedPreferences(EditorActivity.PREFS,0).getBoolean("panel-left",false)?1:-1;
        return rightHandle = new WorkspaceDivider(a,true,direction,"Resize Inspector",new WorkspaceDivider.Resize(){
            int before;boolean collapsed,priority;
            public void begin(){before=requestedRight;collapsed=hiddenRight;priority=resizingRight;}
            public void cancel(int initial){requestedRight=before;hiddenRight=collapsed;resizingRight=priority;apply();}
            public int size(){return rightWidthDp();} public void change(int size){resizeRight(size,false);} public void finish(){save();}
        },()->setCollapsed(false,!rightCollapsed()));
    }

    WorkspaceDivider makeTimelineHandle() {
        return timelineHandle = new WorkspaceDivider(a,false,-1,"Resize timeline height",new WorkspaceDivider.Resize(){
            int before;public void begin(){before=requestedTimeline;}
            public void cancel(int initial){requestedTimeline=before;apply();}
            public int size(){return timelineHeightDp();} public void change(int size){resizeTimeline(size,false);} public void finish(){save();}
        },null);
    }

    void bindWide(LinearLayout root,LinearLayout body,LinearLayout center,View left,View right,View timeline,int timelineDefault) {
        this.root=root; this.body=body; this.center=center; leftPanel=left; rightPanel=right; timelineArea=timeline;
        defaultTimeline=timelineDefault;
        boundsListener=(v,l,t,r,b,ol,ot,or,ob)->{if(r-l!=or-ol||b-t!=ob-ot)apply();};
        root.addOnLayoutChangeListener(boundsListener);body.addOnLayoutChangeListener(boundsListener);
        root.post(this::apply);
    }

    void catalogChanged() {
        // Add Effects explicitly opens the browser, including its collapsed rail.
        if(a.effectCatalog.showing&&!catalogShowing&&hiddenLeft){hiddenLeft=false;save();}
        catalogShowing=a.effectCatalog.showing;apply();
    }

    void resizeLeftDp(int value) { resizeLeft(value,true); }
    void resizeRightDp(int value) { resizeRight(value,true); }
    void resizeTimelineDp(int value) { resizeTimeline(value,true); }

    private void resizeLeft(int value,boolean persist) {
        if(a.uiLocked)return;requestedLeft=Math.max(1,value);hiddenLeft=false;resizingRight=false;apply();
        if(a.wideLayout&&leftPanel!=null)requestedLeft=Math.max(1,toDp(leftPanel.getLayoutParams().width));
        if(persist)save();
    }
    private void resizeRight(int value,boolean persist) {
        if(a.uiLocked)return;requestedRight=Math.max(1,value);hiddenRight=false;resizingRight=true;apply();
        if(a.wideLayout&&rightPanel!=null)requestedRight=Math.max(1,toDp(rightPanel.getLayoutParams().width));
        if(persist)save();
    }
    private void resizeTimeline(int value,boolean persist) {
        if(a.uiLocked)return;requestedTimeline=Math.max(1,value);apply();
        if(a.wideLayout&&timelineArea!=null)requestedTimeline=Math.max(1,toDp(timelineArea.getLayoutParams().height));
        if(persist)save();
    }

    void setCollapsed(boolean left,boolean collapsed) {
        if(a.uiLocked)return;
        if(left)hiddenLeft=collapsed;else {hiddenRight=collapsed;inspectorPinned=!collapsed;}
        apply();save();
    }
    void inspectorMoved(boolean left){if(rightHandle!=null)rightHandle.direction(left?1:-1);apply();}
    boolean blocksMappedPointer(float screenX,float screenY){
        return root instanceof WorkspaceLayout&&((WorkspaceLayout)root).hasResizeTarget(screenX,screenY)
            ||body instanceof WorkspaceLayout&&((WorkspaceLayout)body).hasResizeTarget(screenX,screenY);
    }

    /** The only desktop resize path: retains the views, render engine, playback and edited document. */
    void apply() {
        if(applying)return;
        if(!a.wideLayout){if(a.mobile!=null)a.mobile.update();return;}
        if(root==null||body==null||body.getWidth()<=0)return;
        applying=true;
        try{
            int fixed=0;
            for(int i=0;i<body.getChildCount();i++){
                View view=body.getChildAt(i);if(view==leftPanel||view==rightPanel||view==center||view.getVisibility()==View.GONE)continue;
                int width=view.getLayoutParams().width;fixed+=width>=0?width:view.getWidth();
                if(view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams){ViewGroup.MarginLayoutParams margins=(ViewGroup.MarginLayoutParams)view.getLayoutParams();fixed+=margins.leftMargin+margins.rightMargin;}
            }
            boolean collapseInspector=rightCollapsed();
            // Collapsed rails are always reachable, including after an Android window resize.
            fixed+=a.dp((hiddenLeft?24:3)+(collapseInspector?24:8))-leftHandle.getLayoutParams().width-rightHandle.getLayoutParams().width;
            WorkspaceGeometry.Columns sizes=WorkspaceGeometry.columns(toDp(body.getWidth()),toDp(fixed),
                requestedLeft>0?requestedLeft:defaultLeft(),requestedRight>0?requestedRight:defaultRight(),
                hiddenLeft,collapseInspector,a.getResources().getConfiguration().fontScale,resizingRight);
            visibility(leftPanel,!hiddenLeft);visibility(rightPanel,!collapseInspector);
            width(leftPanel,a.dp(sizes.left));width(rightPanel,a.dp(sizes.right));
            width(leftHandle,a.dp(hiddenLeft?24:3));width(rightHandle,a.dp(collapseInspector?24:8));
            leftHandle.collapsed(hiddenLeft,hiddenLeft?"Restore Media Browser and Effect Catalog":"Resize Media Browser and Effect Catalog");
            rightHandle.collapsed(collapseInspector,collapseInspector?"Restore Inspector":"Resize Inspector");
            int available=toDp(availableWorkspacePixels());
            if(available>0){
                int wanted=requestedTimeline>0?requestedTimeline:defaultTimeline;
                int height=WorkspaceGeometry.timeline(wanted,available,minimumWorkspaceHeightDp(available,a.dp(sizes.center),a.dp(sizes.left)));
                height(timelineArea,a.dp(height));
            }
            if(a.mediaBrowser!=null&&!a.effectCatalog.showing){int columns=sizes.left>=240?2:1;if(a.mediaGridColumns!=columns){a.mediaGridColumns=columns;a.mediaColumns=a.mediaList?1:columns;a.renderMediaGrid();}}
            // Detached/hidden previews must not consume animation frames.
            if(a.effectCatalog.previews!=null)a.effectCatalog.previews.setEnabled(a.active&&!hiddenLeft);
            installTouchTargets(body,leftHandle,rightHandle);installTouchTargets(root,timelineHandle);
        }finally{applying=false;}
    }

    private static void width(View view,int value){ViewGroup.LayoutParams p=view.getLayoutParams();if(p.width!=value){p.width=value;view.setLayoutParams(p);}}
    private static void height(View view,int value){ViewGroup.LayoutParams p=view.getLayoutParams();if(p.height!=value){p.height=value;view.setLayoutParams(p);}}
    private static void visibility(View view,boolean visible){int value=visible?View.VISIBLE:View.GONE;if(view.getVisibility()!=value)view.setVisibility(value);}

    /** Capture enlarged targets before neighboring ScrollViews, retaining one target through UP. */
    private void installTouchTargets(ViewGroup parent,WorkspaceDivider... dividers){
        if(parent instanceof WorkspaceLayout)((WorkspaceLayout)parent).setDividers(dividers);
    }

    void reset() {
        if(a.uiLocked){a.tell("Unlock editing and layout before resetting the workspace.");return;}
        preferences().edit().clear().apply();load();
        a.getSharedPreferences(EditorActivity.PREFS,0).edit().remove("panel-width").remove("panel-left")
            .remove("workspace-focus").remove("portrait-workspace-focus").apply();
        a.inspectorWidth=300;a.customTimelineHeight=0;a.workspaceFocus=0;a.portraitWorkspaceFocus=0;
        a.phoneState.drawerHeightDp=0;
        if(a.mobile!=null)a.mobile.sheetFraction=.48f;
        if(body!=null&&rightPanel!=null){body.removeView(rightPanel);body.removeView(rightHandle);body.addView(rightHandle);body.addView(rightPanel);rightHandle.direction(-1);}
        if(a.wideLayout){Configuration c=a.getResources().getConfiguration();defaultTimeline=Math.min(c.screenHeightDp<650?180:240,a.timelineHeight(c,true));if(c.screenHeightDp<450)defaultTimeline=Math.min(88,defaultTimeline);}
        apply();a.tell("Workspace reset.");
    }

    float savedDrawerHeight() { return preferences().getFloat(key("drawer-height"),0); }
    void saveDrawerHeight(float value) { preferences().edit().putFloat(key("drawer-height"),Math.max(0,value)).apply(); }
    float savedSheetFraction() { return preferences().getFloat(key("sheet-fraction"),.48f); }
    void saveSheetFraction(float value) { preferences().edit().putFloat(key("sheet-fraction"),value).apply(); }

    /** Portrait redistributes the existing preview/timeline budget, leaving the default untouched. */
    int mobileTimelineHeight(int originalTimeline,int originalPreview) {
        if(requestedTimeline<=0)return originalTimeline;
        return a.dp(WorkspaceGeometry.timeline(requestedTimeline,toDp(originalTimeline+originalPreview),90));
    }

    int mobilePanelWidth(int original,int available) {
        int requested=a.effectCatalog.showing||a.tab==0?requestedLeft:requestedRight;
        return requested<=0?original:a.dp(WorkspaceGeometry.clamp(requested,Math.min(168,toDp(available)),Math.max(168,toDp(available)-240)));
    }
    int mobileLandscapeTimelineHeight(int maximum){return requestedTimeline<=0?maximum:a.dp(WorkspaceGeometry.clamp(requestedTimeline,Math.min(88,toDp(maximum)),toDp(maximum)));}

    void bindMobile(MobileChrome mobile) {
        timelineArea=a.phoneTimelineArea;
        makeTimelineHandle();
        if(mobile.portrait==null)timelineHandle.direction(1);
        mobile.stage.addView(timelineHandle,new FrameLayout.LayoutParams(1,a.dp(8)));
        if(mobile.portrait==null){
            mobilePanelHandle=new WorkspaceDivider(a,true,-1,"Resize mobile editing panel",new WorkspaceDivider.Resize(){
                int beforeLeft,beforeRight;public void begin(){beforeLeft=requestedLeft;beforeRight=requestedRight;}
                public void cancel(int initial){requestedLeft=beforeLeft;requestedRight=beforeRight;mobile.update();}
                public int size(){return toDp(mobile.sheet.getWidth());}
                public void change(int size){if(a.effectCatalog.showing||a.tab==0)requestedLeft=Math.max(1,size);else requestedRight=Math.max(1,size);mobile.update();}
                public void finish(){save();}
            },null);
            mobile.stage.addView(mobilePanelHandle,new FrameLayout.LayoutParams(a.dp(8),1));
        }
        mobile.stage.post(()->positionMobileHandles(mobile));
    }

    void positionMobileHandles(MobileChrome mobile) {
        if(timelineHandle==null||timelineHandle.getParent()!=mobile.stage||a.phoneTimelineArea==null)return;
        mobile.stage.post(()->{
            if(a.mobile!=mobile||!mobile.stage.isAttachedToWindow())return;
            int[] time=new int[2],stage=new int[2];a.phoneTimelineArea.getLocationOnScreen(time);mobile.stage.getLocationOnScreen(stage);
            FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)timelineHandle.getLayoutParams();
            p.width=a.phoneTimelineArea.getWidth();p.height=a.dp(8);p.leftMargin=time[0]-stage[0];
            p.topMargin=Math.max(0,time[1]-stage[1]-a.dp(4));timelineHandle.setLayoutParams(p);
            // A landscape phone retains the original side-by-side timeline; its horizontal
            // splitter is at the bottom of that timeline's viewport.
            if(mobile.portrait==null){p.topMargin=Math.max(0,time[1]-stage[1]+a.phoneTimelineArea.getHeight()-a.dp(8));timelineHandle.setLayoutParams(p);}
            if(mobilePanelHandle!=null){
                boolean shown=mobile.sheet.getVisibility()==View.VISIBLE;mobilePanelHandle.setVisibility(shown?View.VISIBLE:View.GONE);
                FrameLayout.LayoutParams panel=(FrameLayout.LayoutParams)mobilePanelHandle.getLayoutParams();panel.height=mobile.sheet.getHeight();panel.leftMargin=mobile.stage.getWidth()-mobile.sheet.getWidth()-a.dp(4);panel.topMargin=mobile.stage.getHeight()-mobile.sheet.getHeight();mobilePanelHandle.setLayoutParams(panel);
            }
        });
    }
}
