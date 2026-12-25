package com.blackice.bc1;

import android.graphics.*;
import android.os.Bundle;
import android.text.*;
import android.view.*;
import android.widget.*;
import com.blackice.bc1.core.*;
import com.blackice.bc1.editor.*;
import java.util.*;

/** In-place effect browsing; thumbnail playback never mutates the selected layer. */
final class EffectCatalogPanel {
    private static final int[] ART={0,5,2,1,4,3};
    final EditorActivity a;
    boolean showing;
    int category=-1,mediaScroll,catalogScroll;
    String query="";
    private LinearLayout host;
    private EffectResultsLayout results;
    private ScrollView scroll;
    private ScrollView outerViewport;
    private LinearLayout boundedContent;
    private View.OnLayoutChangeListener viewportBounds,contentBounds;
    private int originalHostHeight,pendingViewportScroll,appliedViewportScroll;
    private boolean originalFillViewport,pendingViewportRestore,viewportMeasured;
    private EditText search;
    private LinearLayout catalogHeader;
    private TextView catalogTitle;
    private int minimumResultsWidth=-1,minimumResultsHeight,regularResultsHeight;
    private int minimumBodyWidth=-1,minimumBodyHeight;
    private float minimumFontScale;
    private float minimumBodyFontScale;
    private boolean minimumUpdatePosted;
    private final Runnable minimumWorkspaceUpdate=this::updateMinimumWorkspace;
    private boolean foreground,searchOpen;
    private long resultGeneration;
    private View searchButton;
    private String selectionToken="";
    // An explicit Add or Replace is scoped to the selected layer, even while browsing.
    private String intentProject, intentLayer, replaceId;
    private final Map<Integer,Integer> previewModes=new HashMap<>();
    EffectPreviewPlayer previews;

    EffectCatalogPanel(EditorActivity activity){a=activity;}
    void save(Bundle b){
        capture();b.putBoolean("effect-catalog",showing);
        b.putString("effect-intent-project",intentProject);b.putString("effect-intent-layer",intentLayer);b.putString("effect-replace",replaceId);b.putInt("effect-category",category);
        b.putBoolean("effect-search-open",searchOpen);b.putString("effect-query",query);b.putInt("effect-scroll",catalogScroll);b.putInt("browser-scroll",mediaScroll);
        Bundle modes=new Bundle();for(Map.Entry<Integer,Integer> e:previewModes.entrySet())modes.putInt(String.valueOf(e.getKey()),e.getValue());
        b.putBundle("effect-preview-modes",modes);
    }
    void restore(Bundle b){
        if(b==null)return;showing=b.getBoolean("effect-catalog");category=b.getInt("effect-category",-1);
        intentProject=b.getString("effect-intent-project");intentLayer=b.getString("effect-intent-layer");replaceId=b.getString("effect-replace");
        query=b.getString("effect-query","");searchOpen=b.getBoolean("effect-search-open",!query.isEmpty());catalogScroll=b.getInt("effect-scroll");mediaScroll=b.getInt("browser-scroll");
        Bundle modes=b.getBundle("effect-preview-modes");if(modes!=null)for(String key:modes.keySet())try{previewModes.put(Integer.parseInt(key),modes.getInt(key));}catch(NumberFormatException ignored){}
    }
    void capture(){if(showing&&scroll!=null){if(!pendingViewportRestore)catalogScroll=outerViewport==null?scroll.getScrollY():CatalogViewport.scrollTarget(pendingViewportScroll,appliedViewportScroll,scroll.getScrollY());}else if(a.mediaBrowser!=null&&a.mediaBrowser.getParent() instanceof ScrollView)mediaScroll=((ScrollView)a.mediaBrowser.getParent()).getScrollY();}
    void refreshPreviews(){
        if(!showing||!foreground)return;
        if(previews==null||previews.isClosed())mount();
        else previews.setEnabled(true);
    }
    void setForeground(boolean value){foreground=value;if(previews!=null)previews.setEnabled(value);}
    private void releaseViews(){resultGeneration++;searchButton=null;if(previews!=null){previews.close();previews=null;}releaseViewportBounds();host=null;results=null;scroll=null;search=null;catalogHeader=null;catalogTitle=null;minimumResultsWidth=minimumBodyWidth=-1;a.main.removeCallbacks(minimumWorkspaceUpdate);minimumUpdatePosted=false;}

    private void updateMinimumWorkspace(){
        minimumUpdatePosted=false;
        if(!showing||host==null)return;
        if(a.wideLayout)a.workspace.apply();
        else if(a.mobile!=null&&a.mobile.portrait!=null)a.mobile.update();
    }
    private void scheduleMinimumWorkspace(){if(!minimumUpdatePosted&&(a.wideLayout||a.mobile!=null&&a.mobile.portrait!=null)){minimumUpdatePosted=true;a.main.post(minimumWorkspaceUpdate);}}
    private static int horizontalMargins(View view){ViewGroup.LayoutParams p=view.getLayoutParams();return p instanceof ViewGroup.MarginLayoutParams?((ViewGroup.MarginLayoutParams)p).leftMargin+((ViewGroup.MarginLayoutParams)p).rightMargin:0;}
    private static int verticalMargins(View view){ViewGroup.LayoutParams p=view.getLayoutParams();return p instanceof ViewGroup.MarginLayoutParams?((ViewGroup.MarginLayoutParams)p).topMargin+((ViewGroup.MarginLayoutParams)p).bottomMargin:0;}
    private static int horizontalPadding(View view){return view.getPaddingLeft()+view.getPaddingRight();}
    private static int verticalPadding(View view){return view.getPaddingTop()+view.getPaddingBottom();}
    private static int textHeight(TextView text,int width){
        int available=Math.max(1,width-text.getCompoundPaddingLeft()-text.getCompoundPaddingRight());
        CharSequence value=text.getText();
        android.text.StaticLayout layout=android.text.StaticLayout.Builder.obtain(value,0,value.length(),text.getPaint(),available)
            .setIncludePad(text.getIncludeFontPadding()).setLineSpacing(text.getLineSpacingExtra(),text.getLineSpacingMultiplier())
            .setBreakStrategy(text.getBreakStrategy()).setHyphenationFrequency(text.getHyphenationFrequency()).build();
        return layout.getHeight()+text.getCompoundPaddingTop()+text.getCompoundPaddingBottom();
    }

    /** True minimum at the requested outer panel width; never reads the current preview height. */
    int minimumBodyHeightPx(int panelWidth){
        if(!showing||host==null||search==null||results==null)return 0;
        float scale=a.getResources().getConfiguration().fontScale;
        if(minimumBodyWidth==panelWidth&&minimumBodyFontScale==scale)return minimumBodyHeight;
        // Mobile mounts directly into the drawer. Desktop wraps the same content in a bounded host.
        int insetX=horizontalMargins(host)+horizontalPadding(host);
        int insetY=verticalMargins(host)+verticalPadding(host);
        if(outerViewport!=null&&boundedContent!=null){
            insetX+=horizontalPadding(outerViewport)+horizontalMargins(boundedContent)+horizontalPadding(boundedContent);
            insetY+=verticalPadding(outerViewport)+verticalMargins(boundedContent)+verticalPadding(boundedContent);
        }
        int contentWidth=Math.max(1,panelWidth-insetX);
        int headerWidth=contentWidth-horizontalMargins(catalogHeader)-horizontalPadding(catalogHeader);
        int titleWidth=headerWidth-horizontalMargins(catalogTitle),headerHeight=0;
        for(int i=0;i<catalogHeader.getChildCount();i++){
            View child=catalogHeader.getChildAt(i);if(child==catalogTitle)continue;
            titleWidth-=child.getLayoutParams().width+horizontalMargins(child);
            headerHeight=Math.max(headerHeight,child.getLayoutParams().height+verticalMargins(child));
        }
        headerHeight=Math.max(headerHeight,textHeight(catalogTitle,titleWidth)+verticalMargins(catalogTitle));
        int resultsWidth=contentWidth-horizontalMargins(scroll)-horizontalPadding(scroll);
        measureMinimumResults(resultsWidth);
        minimumBodyHeight=insetY
            +headerHeight+verticalPadding(catalogHeader)+verticalMargins(catalogHeader)
            +(searchOpen?search.getLayoutParams().height+verticalMargins(search):0)+verticalPadding(scroll)+verticalMargins(scroll)
            +minimumResultsHeight;
        minimumBodyWidth=panelWidth;minimumBodyFontScale=scale;return minimumBodyHeight;
    }

    private void measureMinimumResults(int width){
        if(results==null)return;
        float scale=a.getResources().getConfiguration().fontScale;
        if(minimumResultsWidth==width&&minimumFontScale==scale)return;
        minimumResultsWidth=width;minimumFontScale=scale;
        int available=Math.max(1,width-horizontalPadding(results));
        int heading=0,gridInset=0,minimumRow=0,regularRow=0,message=0,notice=0;
        for(int i=0;i<results.getChildCount();i++){
            View view=results.getChildAt(i);
            if(view instanceof TextView){
                int height=textHeight((TextView)view,available-horizontalMargins(view))+verticalMargins(view);
                if("effect-target-hint".equals(view.getTag()))notice=height;
                else if("effect-category-name".equals(view.getTag()))heading=Math.max(heading,height);
                else message=Math.max(message,height);
            }
            if(!(view instanceof EffectCardGrid))continue;
            EffectCardGrid grid=(EffectCardGrid)view;
            ViewGroup.LayoutParams gp=grid.getLayoutParams();
            int top=gp instanceof ViewGroup.MarginLayoutParams?((ViewGroup.MarginLayoutParams)gp).topMargin:0;
            gridInset=Math.max(gridInset,top+grid.getPaddingTop());
            int cardWidth=grid.cardWidthFor(available-horizontalMargins(grid));
            for(int n=0;n<grid.getChildCount();n++){
                ViewGroup card=(ViewGroup)grid.getChildAt(n);TextView name=(TextView)card.findViewWithTag("effect-name");
                if(name==null)name=(TextView)card.getChildAt(1);
                boolean modes=card.findViewWithTag("effect-preview-mode")!=null;
                int natural=textHeight(name,Math.max(1,cardWidth-horizontalPadding(card)-horizontalMargins(name)-(modes?a.dp(48):0)));
                if(modes)natural=Math.max(natural,a.dp(48));
                boolean effect="effect-card".equals(card.getTag());
                if(!effect)natural=Math.max(a.dp(40),natural);
                int chrome=verticalPadding(card)+verticalMargins(name)+verticalMargins(card.getChildAt(0))+a.dp(48);
                minimumRow=Math.max(minimumRow,chrome+natural);
                regularRow=Math.max(regularRow,chrome+(effect?Math.max(a.dp(32),natural):natural));
            }
        }
        int prefix=results.getPaddingTop()+notice+heading+gridInset;
        minimumResultsHeight=prefix+(minimumRow>0?minimumRow:message);
        regularResultsHeight=prefix+(regularRow>0?regularRow:message);
        results.setMinimumViewportHeights(minimumResultsHeight,regularResultsHeight);
        scheduleMinimumWorkspace();
    }

    /** ScrollView measures its direct child without a height limit, regardless of that child's LP. */
    private LinearLayout boundedHost(LinearLayout into){
        if(!(into.getParent() instanceof ScrollView))return into;
        outerViewport=(ScrollView)into.getParent();originalHostHeight=into.getLayoutParams().height;
        originalFillViewport=outerViewport.isFillViewport();outerViewport.setFillViewport(true);
        boundedContent=a.column();into.addView(boundedContent,new LinearLayout.LayoutParams(-1,1));
        pendingViewportScroll=catalogScroll;appliedViewportScroll=-1;pendingViewportRestore=true;viewportMeasured=false;
        // The fixed-height grandchild is measured EXACTLY by LinearLayout. Its weighted list then
        // receives a real viewport instead of expanding to the height of every effect card.
        viewportBounds=(v,l,t,r,b,ol,ot,or,ob)->updateViewportBounds();
        outerViewport.addOnLayoutChangeListener(viewportBounds);
        contentBounds=(v,l,t,r,b,ol,ot,or,ob)->{
            if(pendingViewportRestore&&viewportMeasured&&scroll!=null&&scroll.getHeight()>0&&boundedContent!=null&&boundedContent.getHeight()==boundedContent.getLayoutParams().height){
                scroll.scrollTo(0,pendingViewportScroll);
                appliedViewportScroll=scroll.getScrollY();catalogScroll=pendingViewportScroll;pendingViewportRestore=false;
            }
        };
        boundedContent.addOnLayoutChangeListener(contentBounds);
        updateViewportBounds();outerViewport.scrollTo(0,0);
        return boundedContent;
    }
    private void updateViewportBounds(){
        if(outerViewport==null||host==null||boundedContent==null)return;
        int available=outerViewport.getHeight()-outerViewport.getPaddingTop()-outerViewport.getPaddingBottom();
        ViewGroup.LayoutParams hostParams=host.getLayoutParams();
        if(hostParams instanceof ViewGroup.MarginLayoutParams){ViewGroup.MarginLayoutParams margins=(ViewGroup.MarginLayoutParams)hostParams;available-=margins.topMargin+margins.bottomMargin;}
        if(available<=0)return;
        int contentHeight=Math.max(1,available-host.getPaddingTop()-host.getPaddingBottom());
        ViewGroup.LayoutParams contentParams=boundedContent.getLayoutParams();
        if(contentParams.height!=contentHeight){
            if(viewportMeasured&&!pendingViewportRestore&&scroll!=null)
                pendingViewportScroll=CatalogViewport.scrollTarget(pendingViewportScroll,appliedViewportScroll,scroll.getScrollY());
            catalogScroll=pendingViewportScroll;pendingViewportRestore=true;
        }
        viewportMeasured=true;
        if(hostParams.height!=available){hostParams.height=available;host.setLayoutParams(hostParams);}
        if(contentParams.height!=contentHeight){contentParams.height=contentHeight;boundedContent.setLayoutParams(contentParams);}
    }
    private void releaseViewportBounds(){
        if(outerViewport!=null){
            if(viewportBounds!=null)outerViewport.removeOnLayoutChangeListener(viewportBounds);
            if(boundedContent!=null&&contentBounds!=null)boundedContent.removeOnLayoutChangeListener(contentBounds);
            outerViewport.setFillViewport(originalFillViewport);
            if(host!=null&&host.getLayoutParams()!=null){ViewGroup.LayoutParams params=host.getLayoutParams();params.height=originalHostHeight;host.setLayoutParams(params);}
        }
        outerViewport=null;boundedContent=null;viewportBounds=null;contentBounds=null;pendingViewportRestore=viewportMeasured=false;
    }
    void destroy(){releaseViews();previewModes.clear();}
    void trimMemory(){if(previews!=null)previews.trim();}
    /** Resolve from the current project each time. Undo, reordering and recovery may replace objects. */
    EditProject.EffectLayer target(){
        if(a.multiCount()>1)return null;
        EditProject.EffectLayer layer=a.clip()!=null?a.clip():a.overlay();
        return layer!=null&&layer.supportsEffects()?layer:null;
    }
    private String selectionToken(){
        EditProject.EffectLayer clip=target();StringBuilder token=new StringBuilder(a.project.id).append(':').append(a.uiLocked).append(':').append(a.multiCount());
        if(clip!=null){token.append(':').append(clip.id).append(':').append(a.selectionLocked());for(EffectInstance effect:clip.effects())token.append(':').append(effect.id).append('/').append(effect.type);}
        else if(a.clip()!=null)token.append(":audio");
        return token.toString();
    }
    void refreshSelection(){if(showing&&results!=null&&!selectionToken.equals(selectionToken())){capture();renderResults();}}
    void prepareLayout(){capture();releaseViews();}
    private void clearIntent(){intentProject=intentLayer=replaceId=null;}
    private boolean intentValid(EditProject.EffectLayer layer){
        return layer!=null && layer.id.equals(intentLayer) && a.project.id.equals(intentProject)
            && (replaceId==null || layer.effect(replaceId)!=null);
    }
    void chooseFor(String effectToReplace){
        EditProject.EffectLayer layer=target();
        if(layer==null||!a.layerEditable())return;
        if(effectToReplace!=null&&layer.effect(effectToReplace)==null)return;
        intentProject=a.project.id;intentLayer=layer.id;replaceId=effectToReplace;
        boolean visible=showing;
        open();
        if(visible){
            capture();
            if(replaceId!=null){category=-1;catalogScroll=0;if(search!=null)search.setText("");}
            renderResults();
        }
    }
    void openKeyer(){
        EditProject.EffectLayer layer=target();
        if(layer==null){a.tell("Select one visual layer.");return;}
        clearIntent();
        apply(EffectGroups.entry(69),layer.id,69,null,false);
    }
    void open(){
        if(showing){
            // Add Effects should reveal the retained catalog without resetting its browser state.
            if(a.workspace.leftCollapsed())a.workspace.setCollapsed(true,false);
            return;
        }
        capture();showing=true;a.pauseWarmForCatalog();
        searchOpen=false;category=-1;query="";catalogScroll=0;a.updateCatalogWidth();mount();
    }
    void mount(){
        if(!showing){if(a.mediaBrowser!=null&&a.mediaBrowser.getParent() instanceof ScrollView){ScrollView s=(ScrollView)a.mediaBrowser.getParent();s.post(()->s.scrollTo(0,mediaScroll));}return;}
        if(a.mobile!=null){a.mobile.catalogHost.setVisibility(View.VISIBLE);LinearLayout panel=a.column();a.mobile.catalogHost.removeAllViews();a.mobile.catalogHost.addView(panel,new FrameLayout.LayoutParams(-1,-1));render(panel);a.mobile.dismissed=false;a.mobile.update();}
        else if(a.mediaBrowser!=null)render(a.mediaBrowser);
    }
    void back(){
        if(searchOpen){toggleSearch(false);return;}
        if(category>=0){category=-1;catalogScroll=0;renderResults();return;}
        close();
    }
    private void toggleSearch(boolean open){
        if(search==null)return;
        searchOpen=open;
        minimumBodyWidth=-1;
        search.setVisibility(open?View.VISIBLE:View.GONE);
        searchButton.setSelected(open);
        if(open){
            EditText field=search;
            field.requestFocus();
            field.post(()->{
                if(!foreground||!showing||!searchOpen||field!=search||!field.isAttachedToWindow()
                        ||!field.hasFocus()||!field.hasWindowFocus()||!field.isShown())return;
                android.view.inputmethod.InputMethodManager ime=a.getSystemService(android.view.inputmethod.InputMethodManager.class);
                if(ime!=null)ime.showSoftInput(field,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            });
        }else{
            a.hideEditorKeyboard();
            search.clearFocus();
            if(!query.isEmpty())search.setText("");
        }
        scheduleMinimumWorkspace();
    }
    void close(){
        clearIntent();if(!showing)return;if(searchOpen)a.hideEditorKeyboard();showing=false;releaseViews();a.updateCatalogWidth();
        if(a.mobile!=null){a.mobile.catalogHost.setVisibility(View.GONE);a.mobile.catalogHost.removeAllViews();}
        a.renderMediaBrowser();if(a.mobile!=null)a.mobile.update();
        if(a.mediaBrowser!=null&&a.mediaBrowser.getParent() instanceof ScrollView){ScrollView s=(ScrollView)a.mediaBrowser.getParent();s.post(()->s.scrollTo(0,mediaScroll));}
        a.scheduleWarm();
    }
    void render(LinearLayout into){
        if(host==into&&into.getChildCount()>0&&previews!=null&&!previews.isClosed()){previews.setEnabled(foreground);return;}
        releaseViews();host=into;into.removeAllViews();LinearLayout content=boundedHost(into);
        content.setTag("effect-catalog-surface");
        // Keep the horizontal gutter without starving a two-column phone grid of label width.
        if(a.mobile!=null)content.setPadding(a.dp(4),0,a.dp(4),0);
        content.setClipChildren(true);content.setClipToPadding(true);
        LinearLayout header=catalogHeader=a.row();header.setGravity(Gravity.CENTER_VERTICAL);header.setTag("effect-catalog-header");
        TextView title=catalogTitle=a.label("Effect Catalog",15,BlackIceTheme.ACCENT,true);title.setTag("effect-catalog-title");title.setPadding(a.dp(8),0,a.dp(8),0);title.setGravity(Gravity.CENTER_VERTICAL);header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        searchButton=a.headerIcon("Search","Search effects",v->toggleSearch(!searchOpen));
        searchButton.setSelected(searchOpen);
        header.addView(searchButton,new LinearLayout.LayoutParams(a.dp(48),a.dp(48)));content.addView(header);
        search=new EditText(a);search.setSingleLine(true);search.setTextSize(13);search.setTextColor(BlackIceTheme.TEXT);
        search.setHintTextColor(BlackIceTheme.MUTED);search.setHint("Search effects...");search.setContentDescription("Search effects...");
        search.setBackground(a.buttonBackground(false));search.setPadding(a.dp(10),0,a.dp(10),0);search.setText(query);
        LinearLayout.LayoutParams searchLp=new LinearLayout.LayoutParams(-1,a.dp(48));// Preserve a real 4dp search/list separation in a bounded, short drawer.
        search.setVisibility(searchOpen?View.VISIBLE:View.GONE);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v,action,event)->a.hideEditorKeyboard());
        searchLp.topMargin=0;searchLp.bottomMargin=a.dp(4);content.addView(search,searchLp);
        scroll=new ScrollView(a){
            @Override protected void onMeasure(int widthSpec,int heightSpec){
                int available=View.MeasureSpec.getMode(heightSpec)==View.MeasureSpec.UNSPECIFIED?0:
                    Math.max(0,View.MeasureSpec.getSize(heightSpec)-getPaddingTop()-getPaddingBottom());
                measureMinimumResults(Math.max(1,View.MeasureSpec.getSize(widthSpec)-getPaddingLeft()-getPaddingRight()));
                if(results!=null)results.setViewportHeight(available);
                super.onMeasure(widthSpec,heightSpec);
            }
        };scroll.setContentDescription("Effect preview list");scroll.setClipChildren(true);scroll.setClipToPadding(true);scroll.setFillViewport(false);results=new EffectResultsLayout(a);
        results.setPadding(0,a.dp(4),0,a.dp(8));scroll.addView(results,new ScrollView.LayoutParams(-1,-2));content.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        scroll.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(r-l!=or-ol||b-t!=ob-ot){
                if(previews!=null)previews.refreshSoon();
                if(host!=null)UiGuardian.schedule(host,"Effect catalog resize");
            }
        });
        previews=new EffectPreviewPlayer(a);previews.setViewport(scroll);previews.setEnabled(foreground);
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){query=s.toString();catalogScroll=0;
            // Browsing or reopening a group preserves its preview. An explicit mode or
            // preset search takes precedence only for the group it names.
            for(EffectGroups.Entry entry:EffectGroups.all()){
                if(!entry.name.equalsIgnoreCase(query.trim())&&entry.modeForSearch(query)!=0)
                    previewModes.remove(entry.defaultId());
            }
            renderResults();}public void afterTextChanged(Editable e){}});
        renderResults();
    }
    private void toolsShortcut(String title,Runnable open){
        String expected=selectionToken();
        TextView button=a.button(title,v->{
            if(!showing||!expected.equals(selectionToken())||target()==null||!a.layerEditable())return;
            close();open.run();
        });
        button.setTag("catalog-tools");
        button.setEnabled(target()!=null&&!a.uiLocked&&!a.selectionLocked());
        results.addView(button,new LinearLayout.LayoutParams(-1,-2));
    }
    private void renderResults(){
        if(results==null)return;
        resultGeneration++;
        minimumResultsWidth=minimumBodyWidth=-1;
        selectionToken=selectionToken();int restore=catalogScroll;
        if(outerViewport!=null)pendingViewportScroll=restore;
        results.removeAllViews();
        if(!intentValid(target()))clearIntent();
        catalogTitle.setText(replaceId!=null?"Replace effect":"Effect Catalog");
        String hint=null;
        if(target()==null)hint=a.multiCount()>1?"Select just one visual layer.":
                a.clip()!=null?"Use Audio for this layer.":
                "Select a visual layer in the timeline to apply effects.";
        else if(a.uiLocked||a.selectionLocked())hint="Unlock editing to apply effects.";
        else if(replaceId!=null)hint="Replace "+EffectGroups.title(target().effect(replaceId).type)+" · Go back to cancel";
        else if(intentLayer!=null&&target().hasEffects())hint="Choose another effect to add to this layer.";
        if(hint!=null){
            TextView notice=a.note(hint);notice.setTag("effect-target-hint");notice.setTextSize(12);
            results.addView(notice);
        }
        if(category<0&&query.trim().isEmpty()){
            EffectCardGrid grid=new EffectCardGrid(a);
            for(int i=0;i<EffectCatalogBrowser.CATEGORIES.length;i++){
                final int c=i,artHeight=a.dp(a.mobile==null?84:60);Illustration art=new Illustration(ART[i]);
                LinearLayout card=new CatalogCard(){
                    @Override protected void onMeasure(int widthSpec,int heightSpec){
                        int cap=results==null?0:results.previewHeightCap(a.dp(48));
                        art.getLayoutParams().height=cap>0?Math.min(artHeight,cap):artHeight;
                        super.onMeasure(widthSpec,heightSpec);
                    }
                };card.setOrientation(LinearLayout.VERTICAL);card.setGravity(Gravity.CENTER);card.setPadding(a.dp(5),a.dp(4),a.dp(5),a.dp(8));
                card.setBackground(a.buttonBackground(false));card.setFocusable(true);card.setClickable(true);
                card.setForeground(null);
                card.setContentDescription(EffectCatalogBrowser.CATEGORIES[i]);card.setOnClickListener(v->{if(c==1){
                    if(!a.panels.canTransition()){a.tell("Select a main-track clip with a following clip.");return;}
                    close();a.panels.openTransitions();return;
                }
                category=c;catalogScroll=0;renderResults();});
                card.addView(art,new LinearLayout.LayoutParams(-1,artHeight));
                TextView label=categoryLabel(EffectCatalogBrowser.CATEGORIES[i],12);label.setGravity(Gravity.CENTER);label.setMinHeight(a.dp(40));card.addView(label,new LinearLayout.LayoutParams(-1,-2));
                grid.addView(card);
            }
            results.addView(grid);

        }else{
            if(category>=0)results.addView(categoryLabel(EffectCatalogBrowser.CATEGORIES[category],14));
            java.util.List<EffectGroups.Entry> entries=EffectCatalogBrowser.entries(category,query);
            EditProject.EffectLayer clip=target();
            if(EffectGroups.opensLayerOpacity(query)){
                TextView opacity=a.button("Blending & Opacity",v->{
                    if(target()==null||clip==null||!target().id.equals(clip.id))return;
                    close();a.panels.category("Blending & Opacity");
                });
                opacity.setEnabled(clip!=null&&!a.uiLocked&&!a.selectionLocked());
                results.addView(opacity);
            }else if(replaceId==null&&(category==5&&query.isEmpty()||EffectCatalogBrowser.matchesMotionLab(query,Keyframes.MOTION_LAB)&&!query.toLowerCase(Locale.ROOT).contains("lab"))){
                if(a.panels.canUseMotionLab())toolsShortcut("Motion & Keyframe",()->a.panels.runTool("Animation"));
            }else if(!query.isEmpty()&&a.panels.matchesTransition(query)&&replaceId==null){
                toolsShortcut("Transitions",a.panels::openTransitions);
            }else if(entries.isEmpty())results.addView(a.note("No matching effects. Clear the search to browse again."));
            // Keep search results grouped under their original categories as well.
            int previousCategory=-1;EffectCardGrid grid=null;
            for(EffectGroups.Entry entry:entries){
                if(grid==null||category<0&&previousCategory!=entry.category){
                    if(category<0)results.addView(categoryLabel(EffectCatalogBrowser.CATEGORIES[entry.category],14));
                    grid=new EffectCardGrid(a);LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(-1,-2);gp.topMargin=a.dp(4);gp.bottomMargin=a.dp(8);results.addView(grid,gp);
                }
                grid.addView(effectCard(entry,clip));previousCategory=entry.category;
            }
        }
        if(!query.isEmpty())results.addView(a.button("Clear search",v->search.setText("")));
        TextView availability=a.note("Add up to three effects per visual layer. Previews use sample images. Tune the result in the Effects panel.");availability.setTextSize(11);results.addView(availability);
        if(scroll!=null){
            ScrollView current=scroll;long generation=resultGeneration;
            current.post(()->{
                if(scroll!=current||generation!=resultGeneration||pendingViewportRestore)return;
                current.scrollTo(0,restore);
                if(outerViewport!=null)appliedViewportScroll=current.getScrollY();
            });
        }
        if(previews!=null)previews.refreshSoon();
        if(host!=null)UiGuardian.schedule(host,"Effect catalog");
        scheduleMinimumWorkspace();
    }
    private TextView categoryLabel(String name,int size){
        TextView label=a.label(name,size,BlackIceTheme.ACCENT,true);
        label.setTag("effect-category-name");return label;
    }
    /** Child preview mode spinners may consume hover. Highlight the entire card even then. */
    private class CatalogCard extends LinearLayout {
        CatalogCard(){super(a);}
        @Override public boolean dispatchHoverEvent(MotionEvent e){
            boolean result=super.dispatchHoverEvent(e);
            if(!e.isFromSource(android.view.InputDevice.SOURCE_TOUCHSCREEN))
                setHovered(isEnabled()&&e.getActionMasked()!=MotionEvent.ACTION_HOVER_EXIT);
            return result;
        }
    }
    private View effectCard(EffectGroups.Entry entry,EditProject.EffectLayer clip){
        String targetId=clip==null?null:clip.id;EffectInstance current=clip==null?null:applied(clip,entry);
        java.util.List<EffectGroups.Mode> modes=entry.choices(current==null?entry.defaultId():current.type);
        boolean inserting=intentValid(clip), replacing=inserting&&replaceId!=null;
        final long generation=resultGeneration;
        final String projectId=a.project.id;
        int match=entry.name.equalsIgnoreCase(query.trim())?0:entry.modeForSearch(query);
        int initial=previewModes.containsKey(entry.defaultId())?previewModes.get(entry.defaultId()):match!=0?match:current==null||inserting?entry.defaultId():current.type;
        EffectGroups.Preset preset=entry.presetForSearch(query);
        boolean allowed=false;for(EffectGroups.Mode mode:modes)allowed|=mode.id==initial;if(!allowed)initial=entry.defaultId();
        final int[] selectedMode={initial};
        final EffectPreviewPlayer.Preview preview=previews.create(a,initial);preview.setReducedMotion(a.reducedMotion);
        FrameLayout picture=new FrameLayout(a);picture.setTag("effect-preview-frame");
        picture.addView(preview,new FrameLayout.LayoutParams(-1,-1,Gravity.CENTER));
        TextView action=a.label("",12,BlackIceTheme.TEXT,true);
        LinearLayout card=new CatalogCard(){
            @Override protected void onMeasure(int widthSpec,int heightSpec){
                int width=Math.max(1,View.MeasureSpec.getSize(widthSpec)-getPaddingLeft()-getPaddingRight());
                int thumbnail=width,nameMinimumHeight=results!=null&&results.compactNames()?0:a.dp(32);
                int cap=results==null?0:results.previewHeightCap(a.dp(48));
                if(cap>0)thumbnail=Math.min(thumbnail,Math.round(cap*16f/9f));
                if(action.getMinHeight()!=nameMinimumHeight)action.setMinHeight(nameMinimumHeight);
                int thumbnailHeight=Math.round(thumbnail*9f/16f);
                ViewGroup.LayoutParams p=picture.getLayoutParams();
                if(p!=null){p.width=thumbnail;p.height=Math.max(a.dp(48),thumbnailHeight);}
                ViewGroup.LayoutParams image=preview.getLayoutParams();
                image.width=thumbnail;image.height=thumbnailHeight;
                super.onMeasure(widthSpec,heightSpec);
            }
        };card.setOrientation(LinearLayout.VERTICAL);card.setGravity(Gravity.TOP|Gravity.CENTER_HORIZONTAL);card.setPadding(a.dp(6),a.dp(6),a.dp(6),a.dp(6));card.setTag("effect-card");
        card.setBackground(a.buttonBackground(false));
        card.setFocusable(true);card.setClickable(true);card.setSelected(current!=null);
        card.setForeground(null);
        card.setOnClickListener(v->{
            if(!showing||generation!=resultGeneration||!projectId.equals(a.project.id)||inserting!=intentValid(target())||replacing!=(replaceId!=null))return;
            int id=selectedMode[0];
            apply(entry,targetId,id,preset!=null&&preset.id==id?preset:null,true);
        });
        boolean canApply=clip!=null&&!a.uiLocked&&!a.selectionLocked()&&(replacing||clip.effects().size()<EditProject.EffectLayer.MAX_EFFECTS);
        card.setEnabled(canApply);
        if(!canApply)card.setTooltipText(clip==null?"Select one visual layer":a.uiLocked||a.selectionLocked()?"Unlock the layer to edit":"Remove an effect to free a slot");
        card.addView(picture,new LinearLayout.LayoutParams(-1,a.dp(64)));
        action.setTag("effect-name");action.setGravity(Gravity.CENTER);action.setPadding(a.dp(2),a.dp(6),a.dp(2),a.dp(4));
        action.setMinHeight(a.dp(32));
        action.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);preview.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout caption=a.row();
        caption.setGravity(Gravity.CENTER_VERTICAL);
        caption.addView(action,new LinearLayout.LayoutParams(0,-2,1));
        card.addView(caption,new LinearLayout.LayoutParams(-1,-2));
        Runnable label=()->{
            int selected=selectedMode[0];
            boolean applied=current!=null&&current.type==selected;
            String title=entry.name;
            if(preset!=null&&preset.id==selected)title+=" · "+preset.label;
            if(selected==11&&match==11&&!query.trim().equalsIgnoreCase("Ice Grade")&&!query.trim().equalsIgnoreCase(entry.name))title+=" · Tone Copy & LUT";
            if(selected==20&&match==20&&!query.trim().equalsIgnoreCase("Levels")&&!query.trim().equalsIgnoreCase(entry.name))title+=" · RGB curves";
            action.setText(title);
            action.setTextColor(!canApply?BlackIceTheme.MUTED:current!=null?BlackIceTheme.ACCENT:BlackIceTheme.TEXT);
            card.setContentDescription(title+(clip==null?". Select one visual layer to apply.":replacing?". Replace effect.":
                ". Apply effect."));
            if(android.os.Build.VERSION.SDK_INT>=30)card.setStateDescription(!canApply?"Unavailable":applied?"Applied":"Available");
        };label.run();
        if(modes.size()>1){
            Spinner chooser=new Spinner(a,Spinner.MODE_DROPDOWN){
                @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info){
                    super.onInitializeAccessibilityNodeInfo(info);
                    if(getSelectedItem()!=null)info.setText(getSelectedItem().toString());
                }
            };String[] names=new String[modes.size()];int selectedIndex=0;
            for(int i=0;i<modes.size();i++){names[i]=modes.get(i).label;if(modes.get(i).id==initial)selectedIndex=i;}
            ArrayAdapter<String> adapter=new ArrayAdapter<String>(a,android.R.layout.simple_spinner_item,names){
                @Override public View getView(int position,View convert,ViewGroup parent){
                    TextView arrow=a.label("⌄",16,BlackIceTheme.ACCENT,true);
                    arrow.setGravity(Gravity.CENTER);
                    arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                    return arrow;
                }
                @Override public View getDropDownView(int position,View convert,ViewGroup parent){
                    TextView text=a.label(getItem(position),11,BlackIceTheme.TEXT,false);text.setGravity(Gravity.CENTER);
                    text.setPadding(a.dp(8),a.dp(4),a.dp(8),a.dp(4));text.setMinHeight(a.dp(48));text.setBackgroundColor(BlackIceTheme.PRIMARY);return text;
                }
            };
            chooser.setAdapter(adapter);chooser.setSelection(selectedIndex);chooser.setContentDescription("Preview mode for "+entry.name);
            chooser.setTag("effect-preview-mode");chooser.setPadding(0,0,0,0);chooser.setTooltipText("Preview mode: "+names[selectedIndex]);
            chooser.setDropDownWidth(Math.min(a.dp(240),a.dp(a.getResources().getConfiguration().screenWidthDp-24)));
            chooser.setPopupBackgroundDrawable(new android.graphics.drawable.ColorDrawable(BlackIceTheme.PRIMARY));
            chooser.setBackground(com.blackice.bc1.menu.MenuPalette.interaction(a));
            chooser.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
                public void onItemSelected(AdapterView<?> parent,View view,int position,long id){
                    int next=modes.get(position).id;
                    if(next!=selectedMode[0]){
                        selectedMode[0]=next;previewModes.put(entry.defaultId(),next);preview.setEffect(next);label.run();
                    }
                    chooser.setTooltipText("Preview mode: "+names[position]);
                    if(android.os.Build.VERSION.SDK_INT>=30)chooser.setStateDescription(names[position]);
                }
                public void onNothingSelected(AdapterView<?> parent){}
            });
            caption.addView(chooser,new LinearLayout.LayoutParams(a.dp(48),a.dp(48)));
        }
        return card;
    }
    private EffectInstance applied(EditProject.EffectLayer layer,EffectGroups.Entry entry){
        EffectInstance selected=layer.effect(a.transformPanel.menus.selectedEffectId);
        if(selected!=null&&entry.has(selected.type))return selected;
        for(EffectInstance e:layer.effects())if(entry.has(e.type))return e;
        return null;
    }
    private void apply(EffectGroups.Entry entry,String expectedLayer,int id,EffectGroups.Preset preset,boolean fromCard){
        EditProject.EffectLayer layer=target();
        if(layer==null||!layer.id.equals(expectedLayer)||!a.layerEditable()||!entry.has(id))return;
        String replace=intentValid(layer)?replaceId:null;
        a.transformPanel.menus.revealEffect();
        EffectInstance existing=fromCard?null:layer.effectType(id);
        if(existing==null&&replace==null&&layer.effects().size()>=EditProject.EffectLayer.MAX_EFFECTS){
            a.tell("Three effects per layer. Use Replace to change one.");return;
        }
        capture();
        String projectId=a.project.id;
        clearIntent();
        // Release the phone's thumbnail worker before changing the document.
        // refreshProject already rebuilds the inspector and schedules a live frame.
        if(a.mobile!=null&&showing)close();
        if(existing!=null){
            a.transformPanel.menus.selectedEffectId=existing.id;
        }else{
            a.edit((replace==null?"Effect added":"Effect replaced")+" · "+EffectGroups.title(id),()->{
                EditProject.EffectLayer selected=target();
                if(selected==null||!selected.id.equals(expectedLayer)||!a.project.id.equals(projectId))
                    throw new IllegalArgumentException("The selected layer changed.");
                String identity=replace;
                if(identity==null)identity=selected.appendCatalogEffect(id);
                else if(selected.effect(identity).type!=id)selected.replaceEffect(identity,id);
                if(preset!=null)MenuHost.setPreset(selected,identity,preset,a.panels.motionTime(),a.panels.tolerance());
                a.transformPanel.menus.selectedEffectId=identity;
            });
        }
        if(!"Effects".equals(a.panels.title()))a.panels.category("Effects");
        else if(existing!=null)a.renderInspector();
        if(showing&&replace!=null)renderResults();
    }
    /** Native vector category art, decorative only. */
    final class Illustration extends View {
        final int kind;final Paint p=new Paint(3);Illustration(int c){super(a);kind=c;setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);}
        protected void onDraw(Canvas c){c.save();float fit=Math.min(getWidth()/100f,getHeight()/64f);c.translate((getWidth()-100*fit)/2f,(getHeight()-64*fit)/2f);c.scale(fit,fit);p.setStyle(Paint.Style.FILL);p.setShader(new RadialGradient(50,28,58,new int[]{0xFF103B60,0xFF040E1B},null,Shader.TileMode.CLAMP));c.drawRoundRect(0,0,100,64,5,5,p);p.setShader(null);
            switch(kind){
                case 0:{ // Prism and separated light rays.
                    int[] spectrum={0xFFFF4971,0xFFFFA34C,0xFFFFFF70,0xFF47ED99,0xFF31CFFF,0xFF8C70FF};
                    for(int i=5;i>=0;i--){p.setColor(spectrum[i]);p.setStrokeWidth(2.2f);c.drawLine(52,34,101,34+i*3.4f,p);}p.setColor(0xFFEDFBFF);p.setStrokeWidth(2.4f);c.drawLine(0,42,45,31,p);
                    Path prism=polygon(33,50,51,9,72,52);p.setShader(new LinearGradient(32,12,72,52,new int[]{0xAA9AEAFF,0x33105CB6,0xCC67CEFF},null,Shader.TileMode.CLAMP));c.drawPath(prism,p);p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setColor(0xFFB7ECFF);p.setStrokeWidth(1.2f);c.drawPath(prism,p);c.drawLine(51,9,50,47,p);c.drawLine(33,50,50,47,p);c.drawLine(50,47,72,52,p);break;}
                case 1:{p.setShader(new RadialGradient(45,25,31,new int[]{0xFF5CDFFF,0xFF128BFA,0x88134BED,0x00134BED},new float[]{0,.5f,.8f,1},Shader.TileMode.CLAMP));c.drawCircle(50,32,31,p);p.setShader(null);break;}
                case 2:{Path triangle=polygon(30,49,51,12,73,49);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(3);p.setColor(0xFF00DFFF);c.drawPath(triangle,p);c.save();c.translate(4,2);p.setColor(0xCCCD38FF);c.drawPath(triangle,p);c.restore();p.setStrokeWidth(1);for(int i=0;i<9;i++){p.setColor(i%2==0?0xAA12CFFF:0xAAE845F4);float y=15+i*4;c.drawLine(9+(i%3)*8,y,83-(i%2)*13,y,p);}break;}
                case 3:{p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(.7f);p.setColor(0xFF27A4DF);c.save();c.rotate(-20,50,32);c.drawOval(10,20,90,44,p);c.restore();p.setStyle(Paint.Style.FILL);p.setColor(0xFF2DDCFF);c.drawPath(polygon(50,12,68,22,50,32,32,22),p);p.setShader(new LinearGradient(32,22,50,52,0xFF2295FF,0xFF123B92,Shader.TileMode.CLAMP));c.drawPath(polygon(32,22,50,32,50,52,32,42),p);p.setShader(new LinearGradient(50,32,68,42,0xFF0C67D8,0xFF35D8FF,Shader.TileMode.CLAMP));c.drawPath(polygon(50,32,68,22,68,42,50,52),p);p.setShader(null);p.setColor(0xFFC8F5FF);c.drawCircle(17,39,2,p);c.drawCircle(84,22,2,p);break;}
                case 4:{for(int row=0;row<3;row++)for(int col=0;col<6;col++){float x=col*20-10+(row%2)*10,y=row*22;p.setColor(new int[]{0xFF153B65,0xFF13609A,0xFF168AC9,0xFF23C6F6}[(row*3+col)%4]);c.drawPath(polygon(x,y+22,x+10,y,x+20,y+22),p);}break;}
                default:{Path mask=new Path();mask.addCircle(50,32,29,Path.Direction.CW);c.save();c.clipPath(mask);p.setShader(new LinearGradient(0,3,0,62,0xFF86C9F9,0xFF173A62,Shader.TileMode.CLAMP));c.drawRect(0,0,100,64,p);p.setShader(null);p.setColor(0xFF15416A);c.drawPath(polygon(10,63,43,15,82,64),p);p.setColor(0xFFE0F4FF);c.drawPath(polygon(28,38,43,15,57,35,47,31,43,24,39,34),p);p.setColor(0xFF07162A);c.drawPath(polygon(0,64,28,43,40,54,63,33,100,64),p);c.restore();p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1);p.setColor(0xFF53C9F5);c.drawCircle(50,32,29,p);}
            }
            p.setStyle(Paint.Style.FILL);p.setShader(null);c.restore();
        }
        Path polygon(float... points){Path path=new Path();path.moveTo(points[0],points[1]);for(int i=2;i<points.length;i+=2)path.lineTo(points[i],points[i+1]);path.close();return path;}

    }
}
