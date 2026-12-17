package com.blackice.bc1;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.UriPermission;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.*;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import com.blackice.bc1.editor.*;
import java.util.*;

/** A staged import draft shared by the gallery and the Android document picker. */
final class MediaImportWindow {
    static final int REQUEST=707;
    final EditorActivity a;
    final DeviceMedia gallery;
    final ImportSelection selection=new ImportSelection(EditProject.LIBRARY_LIMIT);
    final Set<String> ownedGrants=new LinkedHashSet<>();
    final Map<String,MediaCard> cards=new LinkedHashMap<>();
    PopupWindow window;
    LinearLayout content,body,grid,albums,filters,browser,selectedFiles,header,footer;
    ScrollView scroll;
    EditText search;
    CheckBox append;
    boolean appendToTimeline;
    TextView status,selectedCount,done,clear,deviceFiles,clearSearch;
    String query="",album="All albums",loadError,selectionMessage,draftProject="";
    int filter,scrollY;
    boolean loading,restoreOpen,pickerPending,submitting;
    List<DeviceMedia.Item> items;
    volatile int generation;
    String accessState="";
    private View decor;
    private ViewTreeObserver.OnGlobalLayoutListener boundsListener;
    private final Rect popupBounds=new Rect();
    private Boolean shownBusy;
    private int requestedWidth,requestedHeight,queryGeneration;
    private String sizeProfile;

    MediaImportWindow(EditorActivity activity){a=activity;gallery=new DeviceMedia(activity);}
    boolean showing(){return window!=null&&window.isShowing();}

    void resume(){
        String now=gallery.access(false)+":"+gallery.access(true);
        if(!now.equals(accessState)){accessState=now;refresh();}
    }

    void save(Bundle state){
        state.putBoolean("browse-open",showing()||restoreOpen||pickerPending);
        state.putString("browse-query",query);state.putString("browse-album",album);
        state.putInt("browse-filter",filter);state.putInt("browse-scroll",scroll==null?scrollY:scroll.getScrollY());
        state.putBoolean("browse-picker-pending",pickerPending);
        state.putString("browse-project",draftProject);state.putBoolean("browse-append",appendToTimeline);
        ArrayList<Bundle> selected=new ArrayList<>();
        for(ImportSelection.Item item:selection.items()){
            Bundle entry=new Bundle();entry.putString("uri",item.uri);entry.putString("name",item.name);entry.putString("kind",item.kind);selected.add(entry);
        }
        state.putParcelableArrayList("browse-selection",selected);
        state.putStringArrayList("browse-owned-grants",new ArrayList<>(ownedGrants));
    }

    void restore(Bundle state){
        if(state==null)return;
        restoreOpen=state.getBoolean("browse-open");query=state.getString("browse-query","");
        album=state.getString("browse-album","All albums");filter=Math.max(0,Math.min(3,state.getInt("browse-filter")));
        scrollY=state.getInt("browse-scroll");
        pickerPending=state.getBoolean("browse-picker-pending");draftProject=state.getString("browse-project","");appendToTimeline=state.getBoolean("browse-append");
        ArrayList<Bundle> selected=state.getParcelableArrayList("browse-selection");
        if(selected!=null)for(Bundle entry:selected)selection.add(entry.getString("uri"),entry.getString("name"),entry.getString("kind"));
        ArrayList<String> grants=state.getStringArrayList("browse-owned-grants");if(grants!=null)ownedGrants.addAll(grants);
    }

    /** Closing retains the draft. Clear explicitly discards the selected files. */
    void close(){restoreOpen=false;dismissWindow();}
    void destroy(boolean configurationChanging){
        restoreOpen=false;dismissWindow();if(!configurationChanging)clearSelection();
    }
    private void dismissWindow(){
        if(scroll!=null)scrollY=scroll.getScrollY();removeBoundsListener();
        if(window!=null){window.setOnDismissListener(null);window.dismiss();}
        window=null;generation++;
    }
    /** Preserve the draft while the editor replaces its anchor hierarchy. */
    void prepareForLayout(){restoreOpen=restoreOpen||showing()||pickerPending;dismissWindow();}
    void reposition(){
        if(restoreOpen&&!a.loading&&!pickerPending)a.getWindow().getDecorView().post(()->{if(restoreOpen)show();});
    }

    void show(){
        if(a.isFinishing()||a.isDestroyed()||showing()||pickerPending)return;
        if(!draftProject.isEmpty()&&!draftProject.equals(a.project.id))clearSelection();
        draftProject=a.project.id;restoreOpen=true;shownBusy=null;
        content=new TraceInputLayout(a);content.setTag("import-media-window");
        content.setPadding(a.dp(12),a.dp(8),a.dp(12),a.dp(8));content.setBackground(a.panelBackground());
        content.setContentDescription("Import Media window");
        header=a.row();header.setTag("import-media-header");header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title=a.label("Import Media",18,EditorActivity.CYAN,true);title.setPadding(0,a.dp(8),a.dp(8),a.dp(8));
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        sizeProfile="import."+(a.wideLayout?"desktop":a.getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_PORTRAIT?"portrait":"landscape");
        android.content.SharedPreferences prefs=a.getSharedPreferences(DynamicWorkspace.PREFS,0);
        requestedWidth=prefs.getInt(sizeProfile+".width",0);
        requestedHeight=prefs.getInt(sizeProfile+".height",0);
        LinearLayout.LayoutParams resizeLp=new LinearLayout.LayoutParams(a.dp(48),a.dp(48));
        resizeLp.rightMargin=a.dp(8);header.addView(resizeHandle(),resizeLp);
        TextView close=a.compactButton("×","Close Import Media",v->close());close.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,24);close.setMinHeight(a.dp(48));
        header.addView(close,new LinearLayout.LayoutParams(a.dp(48),-2));content.addView(header,new LinearLayout.LayoutParams(-1,-2));

        // The two fixed bars keep confirmation and dismissal accessible. Every other control can
        // scroll in a short phone, keyboard-reduced viewport, or resized desktop window.
        scroll=new ScrollView(a);scroll.setFillViewport(false);scroll.setContentDescription("Import Media contents");
        body=a.column();scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
        content.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        deviceFiles=sourceButton("Open Device Files","import-device-files",v->openDeviceFiles());
        deviceFiles.setText("Files");deviceFiles.setTooltipText("Open Device Files");
        deviceFiles.setCompoundDrawables(a.icon("Folder",EditorActivity.TEXT),null,null,null);
        deviceFiles.setCompoundDrawablePadding(a.dp(4));
        append=new CheckBox(a);append.setText("Append to timeline in selection order");
        append.setTextSize(13);append.setTextColor(EditorActivity.TEXT);append.setMinHeight(a.dp(48));
        append.setChecked(appendToTimeline);append.setContentDescription("Append to timeline in selection order");
        append.setOnCheckedChangeListener((view,on)->{appendToTimeline=on;updateStatus();});
        selectedFiles=a.column();selectedFiles.setContentDescription("Selected media for import");
        body.addView(selectedFiles,new LinearLayout.LayoutParams(-1,-2));
        browser=a.column();body.addView(browser,new LinearLayout.LayoutParams(-1,-2));
        search=new EditText(a);search.setSingleLine(true);search.setTextSize(14);search.setBackground(a.buttonBackground(false));
        search.setPadding(a.dp(8),0,a.dp(8),0);search.setTextColor(EditorActivity.TEXT);search.setHintTextColor(EditorActivity.MUTED);
        search.setHint("Search device media…");search.setContentDescription("Search device media");search.setText(query);
        // An editable search field and icon buttons have different text baselines.
        // Align their touch bounds instead. Baseline offsets can push Files past
        // the parent clip, even after scrolling it fully onto the screen.
        LinearLayout searchRow=a.row();searchRow.setBaselineAligned(false);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        searchRow.addView(search,new LinearLayout.LayoutParams(0,a.dp(48),1));
        clearSearch=a.compactButton("×","Clear search",v->search.setText(""));
        clearSearch.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,22);
        clearSearch.setVisibility(query.isEmpty()?View.GONE:View.VISIBLE);
        LinearLayout.LayoutParams clearLp=new LinearLayout.LayoutParams(a.dp(48),a.dp(48));clearLp.leftMargin=a.dp(8);
        searchRow.addView(clearSearch,clearLp);
        LinearLayout.LayoutParams filesLp=new LinearLayout.LayoutParams(-2,-2);filesLp.leftMargin=a.dp(8);
        searchRow.addView(deviceFiles,filesLp);browser.addView(searchRow,spaced(-1,-2,8));
        filters=a.row();browser.addView(filters,new LinearLayout.LayoutParams(-1,-2));
        String[] names={"All","Video","Audio","Image"};
        for(int i=0;i<names.length;i++){
            final int index=i;TextView tab=a.button(names[i],v->{if(busy())return;filter=index;album="All albums";render();showBrowserStart();});
            tab.setTextSize(12);tab.setMinHeight(a.dp(48));tab.setPadding(a.dp(3),a.dp(6),a.dp(3),a.dp(6));
            tab.setContentDescription("Browse filter: "+names[i]);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);if(i>0)lp.leftMargin=a.dp(4);filters.addView(tab,lp);
        }
        HorizontalScrollView folders=new HorizontalScrollView(a);folders.setHorizontalScrollBarEnabled(false);
        albums=a.row();folders.addView(albums);browser.addView(folders,spaced(-1,-2,8));
        grid=a.column();grid.setContentDescription("Device media results");browser.addView(grid,new LinearLayout.LayoutParams(-1,-2));
        status=a.note("");status.setTag("import-media-status");status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);body.addView(status,spaced(-1,-2,4));

        footer=a.row();footer.setTag("import-media-footer");footer.setGravity(Gravity.CENTER_VERTICAL);footer.setPadding(0,a.dp(8),0,0);
        selectedCount=a.label("",13,EditorActivity.TEXT,true);selectedCount.setTag("import-selected-count");
        selectedCount.setPadding(0,0,a.dp(6),0);footer.addView(selectedCount,new LinearLayout.LayoutParams(0,-2,1));
        clear=a.button("Clear",v->{if(!busy()){clearSelection();refreshSelectionViews();}});
        clear.setTextSize(13);clear.setMinWidth(a.dp(56));clear.setMinHeight(a.dp(48));clear.setContentDescription("Clear selected media");
        footer.addView(clear,new LinearLayout.LayoutParams(-2,-2));
        done=a.button("Import",v->confirm());done.setTextSize(14);done.setMinWidth(a.dp(72));done.setMinHeight(a.dp(48));
        BlackIceTheme.styleControl(done,true);
        done.setContentDescription("Import selected media");done.setTag("import-done");
        LinearLayout.LayoutParams doneLp=new LinearLayout.LayoutParams(-2,-2);doneLp.leftMargin=a.dp(6);footer.addView(done,doneLp);
        content.addView(footer,new LinearLayout.LayoutParams(-1,-2));

        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){query=s.toString();clearSearch.setVisibility(query.isEmpty()?View.GONE:View.VISIBLE);renderGrid();showBrowserStart();}
            public void afterTextChanged(Editable e){}
        });
        decor=a.getWindow().getDecorView();Rect bounds=windowBounds();popupBounds.set(bounds);
        window=new PopupWindow(content,bounds.width(),bounds.height(),true);window.setBackgroundDrawable(a.panelBackground());
        window.setElevation(a.dp(18));window.setOutsideTouchable(true);window.setInputMethodMode(PopupWindow.INPUT_METHOD_NEEDED);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        window.setOnDismissListener(()->{if(scroll!=null)scrollY=scroll.getScrollY();restoreOpen=pickerPending;removeBoundsListener();generation++;});
        window.showAtLocation(decor,Gravity.TOP|Gravity.LEFT,bounds.left,bounds.top);
        boundsListener=this::updateWindowBounds;decor.getViewTreeObserver().addOnGlobalLayoutListener(boundsListener);
        content.setFocusableInTouchMode(true);content.requestFocus();render();if(items==null)load();
        ScrollView current=scroll;int savedScroll=scrollY;
        current.post(()->{if(scroll==current&&showing())current.scrollTo(0,savedScroll);});
        UiGuardian.schedule(content,"Import Media");
    }

    private TextView sourceButton(String label,String tag,View.OnClickListener action){
        TextView button=a.button(label,action);button.setTextSize(14);button.setMinHeight(a.dp(48));
        button.setPadding(a.dp(8),a.dp(10),a.dp(8),a.dp(10));button.setContentDescription(label);button.setTag(tag);return button;
    }
    private LinearLayout.LayoutParams spaced(int width,int height,int bottomDp){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(width,height);lp.bottomMargin=a.dp(bottomDp);return lp;
    }
    /** The lower left corner stays fixed as the top-right handle moves. Keep the saved
     * request independent of keyboard, rotation and temporary window bounds. */
    private Rect windowBounds(){
        View anchor=a.getWindow().getDecorView();Rect frame=new Rect();anchor.getWindowVisibleDisplayFrame(frame);
        int[] origin=new int[2];anchor.getLocationOnScreen(origin);
        int left=frame.left-origin[0],bottom=frame.bottom-origin[1];
        int available=Math.max(1,frame.width()),height=Math.max(1,frame.height());
        int gap=Math.min(a.dp(12),Math.min(available,height)/12);
        int x=left+gap;
        if(a.wideLayout&&a.mediaBrowser!=null&&a.mediaBrowser.isShown()){
            int[] location=new int[2];a.mediaBrowser.getLocationOnScreen(location);
            int beside=location[0]-origin[0]+a.mediaBrowser.getWidth()+gap;
            if(beside>x&&left+available-beside-gap>=a.dp(320))x=beside;
        }
        int maxW=Math.max(1,left+available-x-gap),maxH=Math.max(1,height-gap*2);
        int defaultH=a.wideLayout?a.dp(720):Math.min(a.dp(720),Math.round(height*.9f));
        int width=requestedWidth<=0?(a.wideLayout?a.dp(520):maxW):a.dp(requestedWidth);
        int popupHeight=requestedHeight<=0?defaultH:a.dp(requestedHeight);
        width=Math.min(maxW,Math.max(a.dp(320),width));
        popupHeight=Math.min(maxH,Math.max(a.dp(280),popupHeight));
        int y=bottom-gap-popupHeight;
        return new Rect(x,y,x+width,y+popupHeight);
    }
    private int toDp(int px){return Math.round(px/a.getResources().getDisplayMetrics().density);}
    private void saveSize(){
        a.getSharedPreferences(DynamicWorkspace.PREFS,0).edit()
            .putInt(sizeProfile+".width",requestedWidth).putInt(sizeProfile+".height",requestedHeight).apply();
    }
    private void resizeTo(int width,int height){
        requestedWidth=Math.max(1,toDp(width));requestedHeight=Math.max(1,toDp(height));
        updateWindowBounds();
        // Save only the size that was reachable, even after dragging far off-screen.
        requestedWidth=toDp(popupBounds.width());requestedHeight=toDp(popupBounds.height());
    }
    private View resizeHandle(){
        TextView handle=a.compactButton("⤢","Resize Import Media",v->{
            if(requestedWidth==0&&requestedHeight==0)resizeTo(a.dp(4096),a.dp(4096));
            else{requestedWidth=0;requestedHeight=0;updateWindowBounds();}
            saveSize();
        });
        handle.setTag("import-resize");handle.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,22);
        handle.setTooltipText("Drag or use arrow keys to resize. Tap to expand or reset.");
        handle.setPointerIcon(PointerIcon.getSystemIcon(a,PointerIcon.TYPE_TOP_RIGHT_DIAGONAL_DOUBLE_ARROW));
        handle.setFocusable(true);
        handle.setOnKeyListener((v,key,event)->{
            int dx=key==KeyEvent.KEYCODE_DPAD_RIGHT?1:key==KeyEvent.KEYCODE_DPAD_LEFT?-1:0;
            int dy=key==KeyEvent.KEYCODE_DPAD_UP?1:key==KeyEvent.KEYCODE_DPAD_DOWN?-1:0;
            if(dx==0&&dy==0)return false;
            if(event.getAction()==KeyEvent.ACTION_DOWN){
                int step=a.dp(event.isShiftPressed()?4:16);
                resizeTo(popupBounds.width()+dx*step,popupBounds.height()+dy*step);saveSize();
            }
            return true;
        });
        handle.setOnTouchListener(new View.OnTouchListener(){
            int initialW,initialH,oldW,oldH;float startX,startY;boolean moved;
            final int slop=ViewConfiguration.get(a).getScaledTouchSlop();
            public boolean onTouch(View view,MotionEvent event){
                switch(event.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:
                        startX=event.getRawX();startY=event.getRawY();moved=false;
                        initialW=popupBounds.width();initialH=popupBounds.height();
                        oldW=requestedWidth;oldH=requestedHeight;
                        view.setPressed(true);view.getParent().requestDisallowInterceptTouchEvent(true);return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx=event.getRawX()-startX,dy=startY-event.getRawY();
                        moved|=Math.abs(dx)>slop||Math.abs(dy)>slop;
                        if(moved)resizeTo(initialW+Math.round(dx),initialH+Math.round(dy));
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        view.setPressed(false);view.getParent().requestDisallowInterceptTouchEvent(false);
                        if(event.getActionMasked()==MotionEvent.ACTION_CANCEL){
                            requestedWidth=oldW;requestedHeight=oldH;updateWindowBounds();
                        }else if(moved)saveSize();else view.performClick();
                        return true;
                    default:return true;
                }
            }
        });
        return handle;
    }
    private void updateWindowBounds(){
        if(!showing())return;Rect bounds=windowBounds();
        if(!bounds.equals(popupBounds)){popupBounds.set(bounds);window.update(bounds.left,bounds.top,bounds.width(),bounds.height());UiGuardian.schedule(content,"Import Media resize");}
    }
    private void removeBoundsListener(){
        if(decor!=null&&boundsListener!=null&&decor.getViewTreeObserver().isAlive())decor.getViewTreeObserver().removeOnGlobalLayoutListener(boundsListener);
        boundsListener=null;decor=null;
    }

    private void showBrowserStart(){
        ScrollView current=scroll;
        current.post(()->{if(showing()&&scroll==current){scrollY=browser.getTop();current.scrollTo(0,scrollY);}});
    }
    void openDeviceFiles(){
        if(busy()||!a.editable())return;
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE)
            .putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"video/*","image/*","audio/*"}).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        pickerPending=true;restoreOpen=true;updateStatus();
        try{a.startActivityForResult(intent,REQUEST);}
        catch(ActivityNotFoundException error){pickerPending=false;selectionMessage="No device file picker is installed. Select a file in the gallery.";updateStatus();}
    }

    /** Consumes cancellation and success before the editor's immediate-import routes. */
    boolean onActivityResult(int request,int result,Intent data){
        if(request!=REQUEST)return false;pickerPending=false;restoreOpen=true;
        if(result==Activity.RESULT_OK&&data!=null){
            selectionMessage=null;LinkedHashSet<Uri> uris=new LinkedHashSet<>();
            if(data.getClipData()!=null)for(int i=0;i<data.getClipData().getItemCount();i++){Uri uri=data.getClipData().getItemAt(i).getUri();if(uri!=null)uris.add(uri.normalizeScheme());}
            if(data.getData()!=null)uris.add(data.getData().normalizeScheme());
            Set<String> existing=new HashSet<>();
            for(UriPermission permission:a.getContentResolver().getPersistedUriPermissions())if(permission.isReadPermission())existing.add(permission.getUri().normalizeScheme().toString());
            int flags=data.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION;
            for(Uri uri:uris){
                String key=uri.toString();
                if(!selection.contains(key)&&selection.size()>=EditProject.LIBRARY_LIMIT){selectionMessage="Select up to "+EditProject.LIBRARY_LIMIT+" files in one import.";continue;}
                retainReadGrant(uri,flags,existing);selection.add(key,uri.getLastPathSegment(),"File");loadMetadata(uri);
            }
            if(uris.isEmpty())selectionMessage="No files were returned. Your previous selection is unchanged.";
        }else selectionMessage=selection.size()==0?"No files selected.":"Selection kept. Choose more files or tap Import.";
        if(!showing()&&!a.loading)show();refreshSelectionViews();return true;
    }
    private void retainReadGrant(Uri uri,int flags,Set<String> existing){
        String key=uri.toString();if(flags==0||existing.contains(key))return;
        try{a.getContentResolver().takePersistableUriPermission(uri,flags);ownedGrants.add(key);existing.add(key);}
        catch(SecurityException ignored){/* Task-only providers remain usable until the confirmed private copy is made. */}
    }
    private void loadMetadata(Uri uri){
        String key=uri.toString();a.io.execute(()->{
            String name=uri.getLastPathSegment(),kind="File";
            try{
                String mime=a.getContentResolver().getType(uri);
                if(mime!=null)kind=mime.startsWith("image/")?"Image":mime.startsWith("video/")?"Video":mime.startsWith("audio/")?"Audio":"File";
                try(Cursor cursor=a.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(cursor!=null&&cursor.moveToFirst())name=cursor.getString(0);}
            }catch(RuntimeException ignored){/* Confirmed import reports an unreadable source. */}
            String displayName=name,displayKind=kind;a.main.post(()->{if(a.isDestroyed())return;selection.metadata(key,displayName,displayKind);refreshSelectionViews();});
        });
    }

    private boolean busy(){return submitting||a.importing||pickerPending;}
    void confirm(){
        if(busy()||selection.size()==0||!a.editable())return;List<Uri> uris=new ArrayList<>();
        for(String uri:selection.uris())uris.add(Uri.parse(uri));
        submitting=true;selectionMessage=null;updateStatus();a.importUris(uris,EditorActivity.IMPORT,this::onImportCompleted);
    }
    void onImportResumed(){submitting=true;updateStatus();}
    void onImportCompleted(MediaImportResult result){
        submitting=false;
        for(Uri uri:result.imported){String key=uri.normalizeScheme().toString();selection.remove(key);releaseGrant(key);}
        selectionMessage=result.errors.isEmpty()?null:result.errors.get(0)+" Unimported files remain selected.";
        if(selectionMessage!=null&&showing())status.post(()->{
            if(showing())status.requestRectangleOnScreen(new Rect(0,0,status.getWidth(),status.getHeight()),true);
        });
        if(result.errors.isEmpty()&&selection.size()==0){appendToTimeline=false;close();}
        else refreshSelectionViews();
    }
    private void releaseGrant(String uri){
        if(!ownedGrants.remove(uri))return;
        try{a.getContentResolver().releasePersistableUriPermission(Uri.parse(uri),Intent.FLAG_GRANT_READ_URI_PERMISSION);}
        catch(SecurityException ignored){/* The provider may already have revoked access. */}
    }
    private void clearSelection(){appendToTimeline=false;if(append!=null)append.setChecked(false);for(String uri:new ArrayList<>(ownedGrants))releaseGrant(uri);selection.clear();selectionMessage=null;}
    private void toggle(DeviceMedia.Item item){
        if(busy())return;String key=item.uri.normalizeScheme().toString();
        if(selection.remove(key))releaseGrant(key);
        else if(!selection.add(key,item.name,item.audio?"Audio":item.video?"Video":"Image"))selectionMessage="Select up to "+EditProject.LIBRARY_LIMIT+" files in one import.";
        else selectionMessage=null;
        refreshSelectionViews();
    }

    private void refreshSelectionViews(){
        if(!showing()||selectedFiles==null)return;
        int oldY=scroll.getScrollY(),oldHeight=selectedFiles.getHeight();
        boolean anchored=oldY>=browser.getTop()&&browser.getTop()>0;
        selectedFiles.removeAllViews();
        if(selection.size()>0){
            selectedFiles.addView(append,spaced(-1,-2,4));
            selectedFiles.addView(a.label("Selected files",13,EditorActivity.CYAN,true));
            for(ImportSelection.Item item:selection.items()){
                LinearLayout row=a.row();row.setGravity(Gravity.CENTER_VERTICAL);
                TextView name=a.label("✓  "+item.name,12,EditorActivity.TEXT,false);name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.END);
                name.setContentDescription(item.name+", "+item.kind+", selected");name.setPadding(a.dp(4),a.dp(6),a.dp(6),a.dp(6));
                row.addView(name,new LinearLayout.LayoutParams(0,-2,1));
                TextView remove=a.compactButton("×","Remove "+item.name+" from import selection",v->{
                    if(busy())return;selection.remove(item.uri);releaseGrant(item.uri);refreshSelectionViews();
                });
                remove.setTextSize(22);remove.setEnabled(!busy());row.addView(remove,new LinearLayout.LayoutParams(a.dp(48),-2));
                selectedFiles.addView(row,new LinearLayout.LayoutParams(-1,-2));
            }
        }
        for(Map.Entry<String,MediaCard> entry:cards.entrySet())entry.getValue().setChecked(selection.contains(entry.getKey()));
        if(anchored){ScrollView current=scroll;selectedFiles.post(()->{if(showing()&&scroll==current)current.scrollTo(0,Math.max(0,oldY+selectedFiles.getHeight()-oldHeight));});}
        shownBusy=null;updateStatus();
    }

    void refresh(){items=null;queryGeneration++;loading=false;if(showing()){render();load();}}
    void load(){
        if(loading)return;final int request=++queryGeneration;loading=true;loadError=null;renderGrid();
        a.io.execute(()->{
            List<DeviceMedia.Item> found=new ArrayList<>();String error=null;
            try{if(!gallery.access(false).equals("none"))found.addAll(gallery.query(false,300));if(!gallery.access(true).equals("none"))found.addAll(gallery.query(true,300));}
            catch(RuntimeException problem){error="Device media could not be loaded. Open Device Files to choose a file.";}
            String problem=error;a.main.post(()->{if(a.isDestroyed()||request!=queryGeneration)return;loading=false;items=found;loadError=problem;if(showing())render();});
        });
    }
    boolean matches(DeviceMedia.Item item){
        return(filter==0||filter==1&&item.video||filter==2&&item.audio||filter==3&&!item.video&&!item.audio)
            &&item.name.toLowerCase(Locale.ROOT).contains(query.trim().toLowerCase(Locale.ROOT));
    }
    void render(){
        if(!showing())return;
        for(int i=0;i<filters.getChildCount();i++)BlackIceTheme.styleControl((TextView)filters.getChildAt(i),filter==i);
        albums.removeAllViews();List<DeviceMedia.Item> matching=new ArrayList<>();
        if(items!=null)for(DeviceMedia.Item item:items)if(matches(item))matching.add(item);
        List<String> names=DeviceMedia.albums(matching);names.add(0,"All albums");if(items!=null&&!names.contains(album))album="All albums";
        for(String folder:names){
            TextView chip=a.button(folder,v->{if(busy())return;album=folder;render();showBrowserStart();});BlackIceTheme.styleControl(chip,folder.equals(album));
            chip.setTextSize(12);chip.setMinHeight(a.dp(48));chip.setContentDescription("Browse album: "+folder);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.topMargin=a.dp(6);lp.rightMargin=a.dp(6);albums.addView(chip,lp);
        }
        renderGrid();refreshSelectionViews();
    }
    void renderGrid(){
        if(grid==null)return;int token=++generation;grid.removeAllViews();cards.clear();
        if(loading){grid.addView(a.note("Loading device media…"));updateStatus();return;}
        boolean requestVisual=filter!=2&&gallery.access(false).equals("none");
        boolean requestAudio=(filter==0||filter==2)&&gallery.access(true).equals("none");
        if(requestVisual||requestAudio){
            grid.addView(a.note("Use Files without gallery access, or allow access to browse thumbnails here."));
            if(requestVisual)grid.addView(a.button("Allow photos and videos",v->a.requestPermissions(DeviceMedia.visualPermissions(),EditorActivity.MEDIA_ACCESS)),spaced(-1,-2,6));
            if(requestAudio)grid.addView(a.button("Allow audio",v->a.requestPermissions(DeviceMedia.audioPermissions(),EditorActivity.MEDIA_ACCESS)),spaced(-1,-2,6));
        }
        if(filter!=2&&gallery.access(false).equals("partial"))grid.addView(a.button("Change selected photos and videos",
            v->a.requestPermissions(DeviceMedia.visualPermissions(),EditorActivity.MEDIA_ACCESS)),spaced(-1,-2,6));
        List<DeviceMedia.Item> shown=new ArrayList<>();
        if(items!=null)for(DeviceMedia.Item item:items)if(matches(item)&&(album.equals("All albums")||album.equals(item.album)))shown.add(item);
        if(shown.isEmpty()&&!requestVisual&&!requestAudio)grid.addView(a.note(query.isBlank()?"No device media to show. Use Files to choose local or cloud files.":"No matching files. Clear the search to see all media."));
        MediaImportGrid tiles=new MediaImportGrid(a,filter==2);tiles.setTag("import-media-grid");
        for(int i=0;i<Math.min(shown.size(),90);i++){
            DeviceMedia.Item item=shown.get(i);MediaCard card=new MediaCard(item,token,filter==2);
            cards.put(item.uri.normalizeScheme().toString(),card);tiles.addView(card);
        }
        grid.addView(tiles,new LinearLayout.LayoutParams(-1,-2));
        if(shown.size()>90)grid.addView(a.note("Showing the first 90 matches. Narrow the search or choose an album."));
        grid.addView(a.button("Manage media access",v->a.openAppSettings()),spaced(-1,-2,6));
        updateStatus();UiGuardian.schedule(content,"Import Media gallery");
    }

    final class MediaCard extends LinearLayout implements Checkable {
        private final TextView check;
        private final FrameLayout picture;
        private boolean checked;
        MediaCard(DeviceMedia.Item item,int token,boolean audioRow){
            super(a);setTag("import-media-card");setOrientation(audioRow?HORIZONTAL:VERTICAL);setGravity(Gravity.CENTER_VERTICAL);
            setPadding(a.dp(6),a.dp(6),a.dp(6),a.dp(6));setMinimumHeight(a.dp(60));setFocusable(true);setClickable(true);
            setContentDescription("Select "+item.name+" for import");
            picture=new FrameLayout(a);ImageView image=new ImageView(a);image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            picture.addView(image,new FrameLayout.LayoutParams(-1,-1));
            if(item.audio)image.setImageDrawable(a.icon("Audio",EditorActivity.MUTED));
            else{
                Bitmap cached=gallery.cached(item.uri);
                if(cached!=null)image.setImageBitmap(cached);
                else{image.setImageDrawable(a.icon("Media",EditorActivity.MUTED));a.io.execute(()->{
                    if(generation!=token)return;Bitmap thumb=gallery.thumbnail(item,256);
                    if(thumb!=null)a.main.post(()->{if(showing()&&generation==token)image.setImageBitmap(thumb);});
                });}
            }
            check=a.label("",16,EditorActivity.CYAN,true);check.setGravity(Gravity.CENTER);check.setBackground(a.buttonBackground(false));
            check.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            android.graphics.Paint.FontMetricsInt metrics=check.getPaint().getFontMetricsInt();
            int badgeSize=Math.max(a.dp(28),metrics.bottom-metrics.top+a.dp(4));
            picture.addView(check,new FrameLayout.LayoutParams(badgeSize,badgeSize,Gravity.TOP|Gravity.END));
            if(item.video){
                TextView badge=a.label("▶ "+EditorActivity.clock(item.durationMs),9,EditorActivity.TEXT,true);badge.setBackgroundColor(0xAA08131F);
                badge.setPadding(a.dp(4),a.dp(2),a.dp(4),a.dp(2));picture.addView(badge,new FrameLayout.LayoutParams(-2,-2,Gravity.BOTTOM|Gravity.START));
            }
            addView(picture,new LinearLayout.LayoutParams(audioRow?a.dp(48):-1,audioRow?a.dp(48):a.dp(80)));
            TextView name=a.label(item.name,12,EditorActivity.TEXT,false);name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.END);
            name.setGravity(audioRow?Gravity.CENTER_VERTICAL:Gravity.CENTER);name.setPadding(audioRow?a.dp(8):0,a.dp(6),0,a.dp(2));
            addView(name,audioRow?new LinearLayout.LayoutParams(0,-2,1):new LinearLayout.LayoutParams(-1,-2));
            setChecked(selection.contains(item.uri.normalizeScheme().toString()));setEnabled(!busy());
            setOnClickListener(v->MediaImportWindow.this.toggle(item));
        }
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            if(getOrientation()==VERTICAL){
                int width=Math.max(1,MeasureSpec.getSize(widthSpec)-getPaddingLeft()-getPaddingRight());
                picture.getLayoutParams().height=Math.max(a.dp(56),Math.min(a.dp(120),Math.round(width*9f/16f)));
            }
            super.onMeasure(widthSpec,heightSpec);
        }
        @Override public void setChecked(boolean value){
            checked=value;setSelected(value);setBackground(a.buttonBackground(value));check.setText(value?"✓":"");
            if(android.os.Build.VERSION.SDK_INT>=30)setStateDescription(value?"Selected":"Not selected");
        }
        @Override public boolean isChecked(){return checked;}
        @Override public void toggle(){setChecked(!checked);}
        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){
            super.onInitializeAccessibilityNodeInfo(info);info.setClassName(CheckBox.class.getName());info.setCheckable(true);info.setChecked(checked);
        }
    }

    private static void enableActions(View view,boolean enabled){
        if(view.isClickable())view.setEnabled(enabled);
        if(view instanceof ViewGroup)for(int i=0;i<((ViewGroup)view).getChildCount();i++)enableActions(((ViewGroup)view).getChildAt(i),enabled);
    }
    void updateStatus(){
        if(!showing()||status==null)return;boolean blocked=busy();String count=selection.size()+" selected";
        if(!count.contentEquals(selectedCount.getText()))selectedCount.setText(count);
        String countDescription="Selected media count: "+count;
        if(!countDescription.contentEquals(selectedCount.getContentDescription()==null?"":selectedCount.getContentDescription()))selectedCount.setContentDescription(countDescription);
        done.setEnabled(selection.size()>0&&!blocked);done.setAlpha(done.isEnabled()?1f:.5f);clear.setEnabled(selection.size()>0&&!blocked);
        deviceFiles.setEnabled(!blocked);append.setEnabled(!blocked);
        String label=selection.size()==0?"Import":"Import "+selection.size();
        if(!label.contentEquals(done.getText()))done.setText(label);
        if(shownBusy==null||shownBusy!=blocked){
            shownBusy=blocked;for(MediaCard card:cards.values())card.setEnabled(!blocked);
            enableActions(selectedFiles,!blocked);enableActions(filters,!blocked);enableActions(albums,!blocked);
        }
        String text=submitting||a.importing?"Importing selected media…":selectionMessage!=null?selectionMessage:loadError!=null?loadError:
            selection.size()==0?"No files selected.":selection.size()+(selection.size()==1?" file ready":" files ready")+ (appendToTimeline?" to add to Project Media and the timeline.":" to add to Project Media.");
        if(!text.contentEquals(status.getText()))status.setText(text);
        String statusDescription="Media import status: "+text;
        if(!statusDescription.contentEquals(status.getContentDescription()==null?"":status.getContentDescription()))status.setContentDescription(statusDescription);
    }
}
