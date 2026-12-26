package com.blackice.bc1;

import android.app.AlertDialog;
import android.graphics.*;
import android.graphics.drawable.*;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import com.blackice.bc1.editor.*;
import java.util.*;

/** Native portrait presentation. Wide/DeX and phone-landscape continue through MobileChrome. */
final class PortraitChrome {
    final MobileChrome m;final EditorActivity a;final PhoneWorkspaceState state;
    int rowHeight;private ListView mediaList;private MediaRows adapter;
    private final ArrayList<PhoneActionView> filters=new ArrayList<>();
    private LinearLayout audioActions;
    private boolean updating;
    PortraitChrome(MobileChrome owner){m=owner;a=m.a;state=a.phoneState;rowHeight=a.dp(46);m.dismissed=state.dismissed;float saved=a.workspace.savedDrawerHeight();if(saved>0)state.drawerHeightDp=saved;}
    int dp(float n){return a.dp(n);}
    private int transportHeight(int stageWidth){
        int width=Math.max(1,stageWidth-m.content.getPaddingLeft()-m.content.getPaddingRight());
        return m.playbackRow.requiredHeightForWidth(width);
    }
    void build(LinearLayout root){
        m.stage=new FrameLayout(a);root.addView(m.stage,new LinearLayout.LayoutParams(-1,0,1));
        m.content=a.column();m.content.setPadding(dp(8),dp(4),dp(8),0);m.stage.addView(m.content,new FrameLayout.LayoutParams(-1,-1));
        m.previewColumn=a.column();m.content.addView(m.previewColumn,new LinearLayout.LayoutParams(-1,-2));
        a.phonePreview=a.buildMonitor();m.previewColumn.addView(a.phonePreview,new LinearLayout.LayoutParams(-1,dp(223)));
        PhonePreviewFrame.install(a.monitor,16);
        // The phone reference has an uncluttered player; its options remain in the project menu.
        a.monitorInfo.setVisibility(View.GONE);a.emptyPreview.setTextSize(12);a.emptyPreview.setTextColor(EditorActivity.MUTED);
        m.clock=a.label("",12,EditorActivity.TEXT,false);m.clock.setPadding(dp(8),0,dp(4),0);m.clock.setGravity(Gravity.CENTER_VERTICAL);m.clock.setMaxLines(2);FrameLayout.LayoutParams timeLp=new FrameLayout.LayoutParams(-1,dp(44),Gravity.BOTTOM|Gravity.START);timeLp.rightMargin=dp(44);a.monitor.addView(m.clock,timeLp);
        TextView fullscreen=m.control("Fullscreen","Fullscreen preview",v->{a.fullscreenPreview=true;a.buildWorkspace();});fullscreen.setBackground(null);fullscreen.setPadding(dp(10),0,dp(10),0);a.monitor.addView(fullscreen,new FrameLayout.LayoutParams(dp(44),dp(44),Gravity.BOTTOM|Gravity.END));
        a.phoneTransport=m.transport();m.previewColumn.addView(a.phoneTransport,new LinearLayout.LayoutParams(-1,transportHeight(dp(a.getResources().getConfiguration().screenWidthDp))));
        // No idle editing toolbar. Commands remain in the project/context menus.
        a.phoneTimelineTools=a.buildTimelineTools();a.phoneTimelineTools.setVisibility(View.GONE);
        m.stage.addView(a.phoneTimelineTools,new FrameLayout.LayoutParams(-1,dp(56),Gravity.BOTTOM));
        a.phoneTimelineArea=a.buildTimeline();a.phoneTimelineArea.setBackgroundColor(0xFF07111B);a.phoneTimelineArea.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(t!=ot||b-t!=ob-ot)m.stage.post(this::update);});m.content.addView(a.phoneTimelineArea,new LinearLayout.LayoutParams(-1,dp(306)));
        if(a.phoneTimelineArea instanceof ScrollView){((ScrollView)a.phoneTimelineArea).setVerticalScrollBarEnabled(false);ScrollView tracks=(ScrollView)a.phoneTimelineArea;int restoreY=state.timelineScroll;tracks.post(()->{if(a.mobile==m&&a.phoneTimelineArea==tracks)tracks.scrollTo(0,restoreY);});}
        m.add=a.button("+",v->openAdd(0));m.add.setTextSize(32);m.add.setContentDescription("Add content");m.add.setTextColor(BlackIceTheme.ON_ACCENT);m.add.setBackground(BlackIceTheme.primary(a.getResources().getDisplayMetrics().density));m.add.setElevation(dp(2));
        m.stage.addView(m.add,new FrameLayout.LayoutParams(dp(56),dp(56),Gravity.BOTTOM|Gravity.END));
        m.sheet=a.column();m.sheet.setElevation(dp(12));m.sheet.setClickable(true);GradientDrawable bg=a.buttonBackground(false);bg.setColor(BlackIceTheme.SECONDARY);bg.setCornerRadii(new float[]{dp(24),dp(24),dp(24),dp(24),0,0,0,0});m.sheet.setBackground(bg);
        m.handle=a.label("",10,BlackIceTheme.ICE,true);m.handle.setContentDescription("Dismiss editing drawer");m.handle.setFocusable(true);m.handle.setOnClickListener(v->dismiss());
        FrameLayout grip=new FrameLayout(a){@Override public boolean onInterceptTouchEvent(MotionEvent e){return true;}};grip.addView(m.handle,new FrameLayout.LayoutParams(-1,-1));View line=new View(a);GradientDrawable pill=new GradientDrawable();pill.setCornerRadius(dp(2));pill.setColor(BlackIceTheme.ICE);line.setBackground(pill);grip.addView(line,new FrameLayout.LayoutParams(dp(40),dp(3),Gravity.CENTER));m.sheet.addView(grip,new LinearLayout.LayoutParams(-1,dp(24)));
        grip.setContentDescription("Resize editing drawer. Double tap to dismiss.");grip.setFocusable(true);
        grip.setPointerIcon(PointerIcon.getSystemIcon(a,PointerIcon.TYPE_VERTICAL_DOUBLE_ARROW));
        grip.setOnClickListener(v->dismiss());
        grip.setOnTouchListener(new View.OnTouchListener(){
            float downY,initialHeight,original;
            boolean moved;
            ActionTrace.Span span;
            public boolean onTouch(View v,MotionEvent e){
                int action=e.getActionMasked();
                if(action==MotionEvent.ACTION_DOWN){
                    if(a.uiLocked)return true;
                    downY=e.getRawY();initialHeight=m.sheet.getHeight();original=state.drawerHeightDp;
                    moved=false;span=ActionTrace.begin("drawer_resize");
                    v.getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                }
                if(span==null)return true;
                if(action==MotionEvent.ACTION_CANCEL||a.uiLocked||e.getPointerCount()>1){
                    state.drawerHeightDp=original;update();
                    v.getParent().requestDisallowInterceptTouchEvent(false);
                    span.end("cancelled");span=null;
                    return true;
                }
                // Layout can lag several move events. Measure from DOWN so quick drags
                // reach the same height as slow drags, including the final UP position.
                float delta=downY-e.getRawY();
                if(moved||Math.abs(delta)>ViewConfiguration.get(a).getScaledTouchSlop()){
                    moved=true;resizeTo(initialHeight+delta);
                    ActionTrace.event("drawer_resize","sample",span.id,"height_dp",state.drawerHeightDp);
                }
                if(action==MotionEvent.ACTION_UP){
                    v.getParent().requestDisallowInterceptTouchEvent(false);
                    span.end("success");span=null;
                    if(moved)a.workspace.saveDrawerHeight(state.drawerHeightDp);
                    else v.performClick();
                }
                return true;
            }
        });
        m.catalogHost=new FrameLayout(a);m.catalogHost.setVisibility(View.GONE);m.sheet.addView(m.catalogHost,new LinearLayout.LayoutParams(-1,0,1));
        a.inspector=a.column();a.inspector.setPadding(dp(8),0,dp(8),dp(6));a.phoneDrawer=new ScrollView(a);a.phoneDrawer.setFillViewport(true);a.phoneDrawer.setOnScrollChangeListener((v,x,y,oldX,oldY)->ActionTrace.event("drawer_scroll","value","","before_y_px",oldY,"after_y_px",y));a.phoneDrawer.setContentDescription("Phone editing drawer");a.phoneDrawer.addView(a.inspector);m.sheet.addView(a.phoneDrawer,new LinearLayout.LayoutParams(-1,0,1));
        m.stage.addView(m.sheet,new FrameLayout.LayoutParams(-1,dp(260),Gravity.BOTTOM));m.sheet.setVisibility(View.GONE);
        // Kept as nonvisible compatibility references, never mounted as a second navigation surface.
        m.nav=new HorizontalScrollView(a);m.nav.setVisibility(View.GONE);
        m.stage.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{if(r-l!=or-ol||b-t!=ob-ot)update();});
    }
    void header(){
        a.header.removeAllViews();a.header.setOrientation(LinearLayout.HORIZONTAL);a.header.setPadding(0,0,0,0);a.header.getLayoutParams().height=-2;
        a.header.addView(new PhoneHeader(m),new LinearLayout.LayoutParams(-1,-2));
    }
    void projectMenu(){String[] commands={"Settings","Project Settings","Preview options","Undo","Redo","Add text","Add manual caption","Saved elements","Layer management","Effects","Snapping: "+(a.snapping?"on":"off"),"Selected layer actions","Media search and sorting","Fit timeline","Timeline markers"};new com.blackice.bc1.TraceDialogBuilder(a).setTitle(a.project.name).setItems(commands,(d,i)->{if(i==0){a.showSettingsWindow();return;}m.dismissed=false;switch(i){case 1:a.projectSettingsDialog();return;case 2:m.quality();return;case 3:a.undo(false);return;case 4:a.undo(true);return;case 5:m.inputText(false);return;case 6:m.inputText(true);return;case 7:a.tab=0;a.addDrawer.category=4;break;case 8:a.tab=3;break;case 9:a.panels.openEffectsTab();return;case 10:a.snapping=!a.snapping;a.getSharedPreferences(EditorActivity.PREFS,0).edit().putBoolean("snapping",a.snapping).apply();return;case 11:if(a.clip()!=null||a.overlay()!=null||a.multiCount()>1)a.moreMenu();else a.tell("Select a layer on the timeline first.");return;case 12:openAdd(0);libraryOptions();return;case 13:a.fitTimeline();return;case 14:LandmarkControls.show(a);return;}a.renderInspector();}).setNegativeButton("Back",null).show();}
    void capture(){state.dismissed=m.dismissed;if(mediaList!=null&&adapter!=null&&!a.loading&&adapter.projectId.equals(a.project.id)&&mediaList.getChildCount()>0){state.mediaOwner=a.project.id;state.mediaViewState=mediaList.onSaveInstanceState();state.firstMedia=mediaList.getFirstVisiblePosition();state.mediaOffset=mediaList.getChildCount()==0?0:mediaList.getChildAt(0).getTop();}if(a.phoneDrawer!=null&&!state.restoreDrawerScroll){state.drawerScroll=a.phoneDrawer.getScrollY();state.drawerOwner=a.inspectorOwner();}if(a.phoneTimelineArea instanceof ScrollView)state.timelineScroll=((ScrollView)a.phoneTimelineArea).getScrollY();}
    void openAdd(int category){capture();m.dismissed=false;m.overlayInsert=false;a.panels.reset();a.addDrawer.category=category;if(category==3){a.mediaKind=MediaFilter.Kind.SHAPES;a.favoritesOnly=false;}else if(category==1){a.mediaKind=MediaFilter.Kind.AUDIO;a.favoritesOnly=false;}a.tab=0;state.drawer=PhoneWorkspaceState.Drawer.ADD_MEDIA;a.renderInspector();}
    boolean dismiss(){if(m.sheet.getVisibility()!=View.VISIBLE)return false;capture();m.dismissed=true;state.dismissed=true;state.drawer=PhoneWorkspaceState.Drawer.BASE;a.tab=1;a.renderInspector();return true;}
    void back(){if(a.effectCatalog.showing){a.effectCatalog.back();return;}if(a.panels.showing()){a.panels.back();return;}if(dismiss())return;if(a.clip()!=null||a.overlay()!=null||a.multiCount()>1){a.deselect();return;}m.saveAndProjects();}
    void update(){if(updating||m.stage==null||a.mobile!=m||a.isDestroyed())return;updating=true;try{
        String selection=a.selected+":"+a.selectedOverlay+":"+a.multiCount();if(!selection.equals(state.selection)){state.selection=selection;m.dismissed=false;}
        boolean selected=a.clip()!=null||a.overlay()!=null||a.multiCount()>1;
        boolean visible=!MarqueeActions.active(a)&&!m.dismissed&&(a.tab!=1||selected||a.effectCatalog.showing||a.panels.showing());
        state.drawer=!visible?PhoneWorkspaceState.Drawer.BASE:a.tab==0?PhoneWorkspaceState.Drawer.ADD_MEDIA:PhoneWorkspaceState.Drawer.SELECTED_LAYER;state.dismissed=m.dismissed;
        int w=m.stage.getWidth(),h=m.stage.getHeight();if(w<=0||h<=0)return;
        // Six complete native lanes; reserve footer space independently of which drawer is showing.
        int transportHeight=transportHeight(w);
        int preview=Math.round((w-dp(16))*.65f),footer=dp(80),fixed=dp(4)+transportHeight+dp(30)+6*rowHeight+footer;
        preview=Math.max(dp(90),Math.min(preview,h-fixed));int balancedPreview=preview;
        // Portrait-specific choices start Balanced; legacy wide/landscape space stays untouched.
        // Opening/closing a drawer never changes these sizes.
        if(a.portraitWorkspaceFocus==1)preview=Math.max(dp(90),Math.round(balancedPreview*.6f));
        else if(a.portraitWorkspaceFocus==2)preview=Math.max(dp(90),Math.min(Math.round(balancedPreview*1.25f),h-fixed));
        int timelineHeight=dp(30)+6*rowHeight+(a.portraitWorkspaceFocus==1?balancedPreview-preview:0);
        // Short portrait windows keep the same genuine lanes inside a smaller scroll viewport.
        // Measuring an oversized ScrollView would clip tracks that it incorrectly considers visible.
        timelineHeight=Math.min(timelineHeight,Math.max(dp(44),h-dp(4)-preview-transportHeight-footer));
        int customizedTimeline=a.workspace.mobileTimelineHeight(timelineHeight,preview);preview+=timelineHeight-customizedTimeline;timelineHeight=customizedTimeline;
        boolean typing=visible&&a.keyboardVisible()&&(a.panels.textEntry()||a.effectCatalog.showing);
        // Include the drawer grip, which sits outside the catalog panel. Use the actual
        // row height at this width and font scale, including the 48dp mode selector.
        int catalogMinimum=a.effectCatalog.showing?dp(24)+a.effectCatalog.minimumBodyHeightPx(w):0;
        if(typing){
            if(catalogMinimum>0){
                preview=Math.max(1,Math.min(Math.round(w*.56f),Math.round(h*.42f)));
                preview=CatalogViewport.top(preview,Math.min(preview,dp(44)),h-dp(4),catalogMinimum);
            }else{
                // Keep the normal width-based monitor while typing. The grip, heading,
                // two-line field and action share a scrollable sheet on short screens.
                int entryHeight=Math.min(h/2,dp(172*Math.max(1f,a.getResources().getConfiguration().fontScale)));
                preview=Math.max(1,Math.min(Math.round((w-dp(16))*.65f),h-dp(4)-entryHeight));
            }
            timelineHeight=0;transportHeight=0;
        }
        if(a.phonePreview.getLayoutParams().height!=preview){a.phonePreview.getLayoutParams().height=preview;a.phonePreview.requestLayout();}
        if(a.phoneTransport.getLayoutParams().height!=transportHeight){a.phoneTransport.getLayoutParams().height=transportHeight;a.phoneTransport.requestLayout();}
        if(a.phoneTimelineArea.getLayoutParams().height!=timelineHeight){a.phoneTimelineArea.getLayoutParams().height=timelineHeight;a.phoneTimelineArea.requestLayout();}
        int bottom=Math.max(dp(8),h-(dp(4)+preview+transportHeight+timelineHeight)-dp(70));FrameLayout.LayoutParams ap=(FrameLayout.LayoutParams)m.add.getLayoutParams();ap.rightMargin=dp(16);ap.bottomMargin=bottom;m.add.setLayoutParams(ap);
        // Add starts at the actual third-row top. Selected tools are measured independently.
        int timelineTop=dp(4)+preview+transportHeight,scroll=a.phoneTimelineArea instanceof ScrollView?((ScrollView)a.phoneTimelineArea).getScrollY():0;
        int addTop=timelineTop+Math.round(a.timeline.rows().get(2).top)-scroll;
        if(a.timeline.getHeight()>0&&a.phoneTimelineArea.getHeight()>0){int[] timeOrigin=new int[2],stageOrigin=new int[2];a.timeline.getLocationOnScreen(timeOrigin);m.stage.getLocationOnScreen(stageOrigin);addTop=timeOrigin[1]-stageOrigin[1]+Math.round(a.timeline.rows().get(2).top);}
        int selectedHeight=Math.max(dp(256),Math.round(h*.34f));
        if("Text & Style".equals(a.panels.title()))selectedHeight=Math.max(selectedHeight,dp(344));
        int selectedTop=h-selectedHeight;
        int top=a.tab==0?addTop:selectedTop;
        if(state.drawerHeightDp>0)top=h-dp(state.drawerHeightDp);
        // The catalog has two fixed controls plus category and card rows. Reserve a
        // readable initial result row when room permits, without changing preview
        // or timeline dimensions or persisting a different selected-tool height.
        if(a.effectCatalog.showing){
            float font=Math.max(1f,a.getResources().getConfiguration().fontScale);
            int readableCatalogHeight=dp(280+Math.min(72,Math.round(80*(font-1))));
            top=Math.min(top,h-Math.max(readableCatalogHeight,catalogMinimum));
        }
        // At small heights the drawer scrolls below the player/transport/ruler instead of a
        // minimum sheet height pushing its top over those controls. Reference-sized windows
        // retain the measured row-three anchor and independent selected-layer height.
        int minimumTop=Math.min(h,timelineTop+dp(30)),minimumSheet=Math.min(dp(180),h-minimumTop);
        top=Math.max(minimumTop,Math.min(top,h-minimumSheet));
        // The selected-layer drawer floats over the timeline. Tell the scroller
        // how much is covered so a finger can still reach the bottom audio lanes
        // without dismissing the drawer or shrinking/replacing the preview.
        int covered=0;
        if(visible&&selected&&a.tab==1){
            // Reserve a lane on first open. A deliberate drag may cover New Layer
            // up to the ruler, matching the Import drawer without moving playback.
            if(state.drawerHeightDp<=0)
                top=Math.max(top,Math.min(h,timelineTop+Math.min(timelineHeight,dp(30)+rowHeight)));
            if(catalogMinimum>0)top=CatalogViewport.top(top,minimumTop,h,catalogMinimum);
            covered=Math.max(0,timelineTop+timelineHeight-top);
        }
        if(typing){top=dp(4)+preview;covered=0;}
        if(a.phoneTimelineArea.getPaddingBottom()!=covered)
            a.phoneTimelineArea.setPadding(0,0,0,covered);
        FrameLayout.LayoutParams sp=(FrameLayout.LayoutParams)m.sheet.getLayoutParams();sp.height=Math.max(1,h-top);sp.gravity=Gravity.BOTTOM;m.sheet.setLayoutParams(sp);
        m.sheet.setVisibility(visible?View.VISIBLE:View.GONE);m.add.setVisibility(visible||MarqueeActions.active(a)?View.GONE:View.VISIBLE);
        boolean catalog=a.effectCatalog.showing;m.catalogHost.setVisibility(catalog?View.VISIBLE:View.GONE);a.phoneDrawer.setVisibility(catalog?View.GONE:View.VISIBLE);
        if(a.project.clips.isEmpty()&&a.project.overlays.isEmpty()){android.text.SpannableString hint=new android.text.SpannableString("Tap + to add media.");hint.setSpan(new android.text.style.ForegroundColorSpan(EditorActivity.CYAN),4,5,0);a.emptyPreview.setText(hint);}sync();a.workspace.positionMobileHandles(m);
    }finally{updating=false;}}
    void resizeTo(float pixels){int h=m.stage.getHeight();int minimumTop=dp(4)+a.phonePreview.getHeight()+transportHeight(m.stage.getWidth())+dp(30);int max=Math.max(1,h-minimumTop),min=Math.min(dp(180),max);state.drawerHeightDp=Math.max(min,Math.min(max,pixels))/a.getResources().getDisplayMetrics().density;update();}
    void sync(){a.panels.syncPhoneControls();if(m.clock!=null)m.clock.setText(a.positionLabel());if(m.playbackRow!=null)m.playbackRow.sync();}
    void render(LinearLayout into){mediaList=null;adapter=null;filters.clear();
        if(a.tab==0&&(a.addDrawer.category==0||a.addDrawer.category==1||a.addDrawer.category==3)){library(into);return;}
        if(a.tab==0){a.addDrawer.render(into);return;}
        if(a.tab==1||a.tab==2)a.panels.render(into);else if(a.tab==3)a.layersPanel();else a.settingsPanel();
    }
    private void library(LinearLayout into){
        a.binGrid=null;PhoneActionView imp=new PhoneActionView(a,"Import Media",null,false,34,a::openMediaBrowser);android.text.SpannableString importTitle=new android.text.SpannableString("  Import Media");android.graphics.drawable.Drawable importIcon=a.icon("Add",BlackIceTheme.ICE);importIcon.setBounds(0,0,dp(18),dp(18));importTitle.setSpan(new android.text.style.ImageSpan(importIcon,android.text.style.ImageSpan.ALIGN_BOTTOM),0,1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);imp.text.setText(importTitle);into.addView(imp,new LinearLayout.LayoutParams(-1,PhoneActionView.touchHeight(a)));
        String[] names={"All","Video","Audio","Image","Shapes","Text"};String[] icons={"Grid","Video","Audio","Image","Shapes","Text"};
        for(int r=0;r<2;r++){LinearLayout row=a.row();into.addView(row,new LinearLayout.LayoutParams(-1,PhoneActionView.touchHeight(a)));for(int c=0;c<3;c++){int index=r*3+c;PhoneActionView f=new PhoneActionView(a,names[index],icons[index],false,36,()->{capture();state.mediaViewState=null;state.firstMedia=state.mediaOffset=0;if(index==5){a.favoritesOnly=false;a.openTextSettings();return;}else{a.favoritesOnly=false;a.mediaKind=MediaFilter.Kind.values()[index];}refreshLibrary(true);});if(index==5){f.setContentDescription("Text settings");f.setTag("text-settings");}
            else f.setContentDescription("Filter "+names[index]);
            filters.add(f);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-1,1);p.setMargins(c==0?0:dp(3),0,c==2?0:dp(3),0);row.addView(f,p);}}
        audioActions=a.row();
        audioActions.addView(a.button("Voice-over",v->a.voiceOver.request(a.project.playheadMs)),new LinearLayout.LayoutParams(0,dp(48),1));
        audioActions.addView(a.button("Music track",v->{if(a.project.music==null)a.pick(EditorActivity.MUSIC,"audio/*");else a.musicDialog();}),new LinearLayout.LayoutParams(0,dp(48),1));
        into.addView(audioActions);
        FrameLayout frame=new FrameLayout(a);frame.setMinimumHeight(dp(104));frame.setPadding(dp(6),dp(6),dp(6),dp(4));frame.setBackground(a.buttonBackground(false));LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,0,1);fp.topMargin=dp(8);into.addView(frame,fp);
        mediaList=new ListView(a);mediaList.setDivider(null);mediaList.setDividerHeight(0);mediaList.setClipToPadding(false);mediaList.setContentDescription("Project media library");mediaList.setItemsCanFocus(true);adapter=new MediaRows();mediaList.setAdapter(adapter);frame.addView(mediaList,new FrameLayout.LayoutParams(-1,-1));mediaList.setOnScrollListener(new AbsListView.OnScrollListener(){public void onScrollStateChanged(AbsListView v,int s){}public void onScroll(AbsListView v,int f,int count,int total){if(v!=mediaList)return;state.firstMedia=f;state.mediaOffset=v.getChildCount()==0?0:v.getChildAt(0).getTop();}});
        refreshLibrary();if(state.mediaViewState!=null&&state.mediaOwner.equals(a.project.id))mediaList.onRestoreInstanceState(state.mediaViewState);
        // Search/sort/view commands stay accessible without repeating a permanent toolbar in the tray.
        imp.setOnLongClickListener(v->{libraryOptions();return true;});imp.setTooltipText("Import media. Long press for search and sorting.");
    }
    private void libraryOptions(){new com.blackice.bc1.TraceDialogBuilder(a).setTitle("Project media").setItems(new String[]{"Search media","Clear search","Import order","Name","Duration","Saved elements","Add text","Add adjustment layer"},(d,i)->{if(i==0)a.numberDialog("Search media",a.mediaQuery,v->{a.mediaQuery=v;state.firstMedia=0;refreshLibrary();});else if(i==1){a.mediaQuery="";refreshLibrary();}else if(i<5){a.mediaSort=i-2;refreshLibrary();}else if(i==5){a.addDrawer.category=4;a.renderInspector();}else if(i==6)m.inputText(false);else a.addAdjustmentLayer();}).show();}
    void refreshLibrary(){refreshLibrary(false);}
    void refreshLibrary(boolean reset){if(adapter==null)return;if(audioActions!=null)audioActions.setVisibility(a.mediaKind==MediaFilter.Kind.AUDIO?View.VISIBLE:View.GONE);adapter.load();if(reset){state.mediaViewState=null;state.firstMedia=state.mediaOffset=0;mediaList.setSelectionFromTop(0,0);}for(int i=0;i<filters.size();i++)filters.get(i).active(a,i<5&&!a.favoritesOnly&&a.mediaKind.ordinal()==i);}
    void refreshThumbnails(){if(mediaList==null)return;for(int i=0;i<mediaList.getChildCount();i++)refreshImages(mediaList.getChildAt(i));}
    private void refreshImages(View v){if(v instanceof ImageView&&v.getTag() instanceof EditProject.Clip){EditProject.Clip c=(EditProject.Clip)v.getTag();if(!c.audioOnly){Bitmap b=a.thumbnails.peek(c);if(b!=null)((ImageView)v).setImageBitmap(b);}}if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)refreshImages(((ViewGroup)v).getChildAt(i));}
    /** Only visible rows are bound; thumbnail decoding stays in the existing asynchronous cache. */
    final class MediaRows extends BaseAdapter {
        final ArrayList<Object> items=new ArrayList<>();int columns=3;String projectId="";
        void load(){String previousProject=projectId;projectId=a.project.id;android.os.Parcelable scroll=mediaList.getChildCount()>0&&previousProject.equals(projectId)?mediaList.onSaveInstanceState():state.mediaOwner.equals(projectId)?state.mediaViewState:null;items.clear();columns=a.getResources().getConfiguration().fontScale>1.3f?2:3;
            if(a.mediaKind==MediaFilter.Kind.SHAPES){for(int id:ShapeCatalog.ids())if(EditProject.SHAPES[id].toLowerCase(Locale.ROOT).contains(a.mediaQuery.toLowerCase(Locale.ROOT)))items.add(id);if(a.mediaSort==1)items.sort((x,y)->EditProject.SHAPES[(Integer)x].compareToIgnoreCase(EditProject.SHAPES[(Integer)y]));}
            else{ArrayList<EditProject.Clip> matches=new ArrayList<>();for(EditProject.Clip c:a.project.library)if((!a.favoritesOnly||a.favoriteMedia.contains(c.uri))&&MediaFilter.matches(c,a.mediaKind,a.mediaQuery))matches.add(c);if(a.mediaSort==1)matches.sort((x,y)->x.name.compareToIgnoreCase(y.name));else if(a.mediaSort==2)matches.sort((x,y)->Long.compare(x.durationMs(),y.durationMs()));items.addAll(matches);}notifyDataSetChanged();if(scroll!=null)mediaList.onRestoreInstanceState(scroll);
        }
        public int getCount(){return Math.max(1,(items.size()+columns-1)/columns);}public Object getItem(int p){return p;}public long getItemId(int p){return p;}
        public View getView(int p,View convert,android.view.ViewGroup parent){LinearLayout row=convert instanceof LinearLayout?(LinearLayout)convert:a.row();row.removeAllViews();row.setPadding(0,0,0,dp(6));if(items.isEmpty()){TextView empty=a.note(a.loading?"Loading project media…":a.project.library.isEmpty()&&a.mediaKind!=MediaFilter.Kind.SHAPES?"Import media to get started.":"No matching media. Long press Import Media to clear search.");row.addView(empty,new LinearLayout.LayoutParams(-1,dp(68)));return row;}
            for(int col=0;col<columns;col++){int at=p*columns+col;Object item=at<items.size()?items.get(at):null;View cell=item==null?new View(a):item instanceof Integer?a.shapeCard((Integer)item,false):a.mediaCard((EditProject.Clip)item,columns,false);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(a.getResources().getConfiguration().fontScale>1.3f?116:96),1);if(col>0)lp.leftMargin=dp(6);row.addView(cell,lp);}return row;}
    }
}
