package com.blackice.bc1;

import android.graphics.*;
import android.os.Bundle;
import android.view.accessibility.*;
import android.view.*;
import android.widget.ScrollView;
import com.blackice.bc1.editor.*;
import java.util.*;

/** Layered timeline with a fixed center playhead; the timeline moves underneath it.
 * Gestures: drag a layer to move it in time, or up/down onto another row (the empty row creates a new
 * layer); drag a selected layer's edges to trim; tap or drag the ruler to scrub; drag empty space to
 * scroll; pinch to zoom; drag a row's ≡ handle to reorder layers. Media dragged from Project Media drops
 * onto the row and time under the finger. One continuous drag is one undo entry. */
final class TimelineView extends View {
    static final int RULER_DP=30,ROW_DP=42,BAR_DP=34;
    private final EditorActivity a;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF thumbBounds=new RectF();
    private final ScaleGestureDetector pinch;
    final TimelineMarquee marquee;
    /** Row kinds: 0 track (index = track number), 1 text/shape/image layer (index = overlay), 2 music. */
    static final class Row {
        final int kind,index;
        float top;
        List<Integer> textClips;
        Row(int k,int i){kind=k;index=i;}
        boolean containsOverlay(int i){return kind==1&&(index==i||textClips!=null&&textClips.contains(i));}
    }
    private List<Row> rows=new ArrayList<>();
    // Gesture state
    private float downX,downY,lastRawX,lastRawY,lastEventX,lastEventY;private int lastEventScroll;private long downTime;
    private boolean pinching,moved,vertical,suppressClick;
    private int operation,hitClip=-1,hitOverlay=-1,headerZone=-1,reorderFrom=-1,reorderTo=-1,pendingClip=-1,pendingOverlay=-1;
    private long pendingDelta,guide=-1,downPlayhead;private float downRawX;
    private EditProject.Landmark movingMarker;private long markerTime;private boolean markerDrop;
    private EditProject.Placement original;private EditProject.Overlay originalOverlay;
    private final Runnable autoScroll=new Runnable(){@Override public void run(){autoScrollStep();}};
    private final Runnable reorderScroll=new Runnable(){@Override public void run(){reorderScrollStep();}};
    private int autoDirection;
    private int reorderDirection;
    private boolean verticalBody;
    private EditProject dragDocument;
    private long dragRevision;
    private float beforeFit;
    private String fitProject;
    private long fitStart,fitEnd,fitAt;
    private int fitWidth;
    // Media dragged in from Project Media: target row and start, or -1 when nothing is hovering.
    private EditProject.Clip dropAsset;private ShapeCatalog.Drag dropShape;private int dropTrack=-1,dropShapeIndex=-1;private float dropShapeY;private long dropStart;
    static final int OP_TRIM_START=1,OP_TRIM_END=2,OP_MOVE=3,OP_OV_START=4,OP_OV_END=5,OP_OV_MOVE=6,OP_MULTI=7,OP_SCRUB=8;

    TimelineView(EditorActivity activity){
        super(activity);a=activity;marquee=new TimelineMarquee(a,this);accessibility=activity.getSystemService(AccessibilityManager.class);setFocusable(true);
        setContentDescription("Timeline: hold empty space and drag to select, or left-drag with a mouse. Drag a layer up or down to change rows, or drag its left handle to reorder the whole row. Text clips can share a row if their times do not overlap. Hold then drag a layer to move it in time, drag a selected layer's edges to trim, drag the timeline beneath the centered playhead to scrub, tap the ruler to seek, pinch to zoom. Drop media from Project Media onto a row.");
        pinch=new ScaleGestureDetector(activity,new ScaleGestureDetector.SimpleOnScaleGestureListener(){
            public boolean onScaleBegin(ScaleGestureDetector d){marquee.cancel();pinching=true;operation=0;reorderFrom=reorderTo=-1;pendingDelta=0;guide=-1;stopAutoScroll();return true;}
            public boolean onScale(ScaleGestureDetector d){a.zoomTimeline(d.getScaleFactor(),d.getFocusX()-a.timelineScroll.getScrollX());return true;}
        });
    }
    private int accessibleFocus=-1;
    private int hoveredRow=-1;
    private final AccessibilityManager accessibility;
    @Override // android.view.View
    public AccessibilityNodeProvider getAccessibilityNodeProvider() {
        return new AccessibilityNodeProvider() { // from class: com.blackice.bc1.TimelineView.3
            @Override // android.view.accessibility.AccessibilityNodeProvider
            public AccessibilityNodeInfo createAccessibilityNodeInfo(int id) {
                AccessibilityNodeInfo n = AccessibilityNodeInfo.obtain();
                if (id == -1) {
                    TimelineView.this.onInitializeAccessibilityNodeInfo(n);
                    for (int i = 0; i < TimelineView.this.rows().size(); i++) {
                        if (((Row) TimelineView.this.rows.get(i)).kind != 2) {
                            n.addChild(TimelineView.this, i);
                        }
                    }
                    return n;
                }
                List<Row> list = TimelineView.this.rows();
                if (id < 0 || id >= list.size()) {
                    return null;
                }
                Row r = list.get(id);
                if (r.kind == 2) {
                    return null;
                }
                n.setSource(TimelineView.this, id);
                n.setParent(TimelineView.this);
                n.setPackageName(TimelineView.this.a.getPackageName());
                n.setClassName("android.widget.Button");
                n.setEnabled(true);
                n.setFocusable(true);
                n.setClickable(true);
                n.setLongClickable(true);
                n.setAccessibilityFocused(id == TimelineView.this.accessibleFocus);
                boolean ov = r.kind == 1;
                boolean hidden = ov ? TimelineView.this.a.project.overlays.get(r.index).hidden : EditProject.audioTrack(r.index) ? TimelineView.this.a.project.tracks[r.index].muted : TimelineView.this.a.project.tracks[r.index].hidden;
                EditProject editProject = TimelineView.this.a.project;
                boolean locked = ov ? editProject.overlays.get(r.index).locked : editProject.tracks[r.index].locked;
                n.setContentDescription(TimelineView.this.a.rowName(new int[]{r.kind, r.index}) + ", " + (ov ? "overlay " : EditProject.audioTrack(r.index) ? "audio track " : "visual track ") + (r.index + 1) + ", " + (hidden ? "hidden or muted" : "enabled") + (locked ? ", locked" : "") + ". Tap to toggle visibility or mute. Long press for lock and layer options.");
                Rect bounds = new Rect(TimelineView.this.a.timelineScroll.getScrollX(), Math.round(r.top), TimelineView.this.a.timelineScroll.getScrollX() + (TimelineView.this.a.portraitPhone()?TimelineView.this.viewport():TimelineView.this.headerWidth()), Math.round(r.top) + TimelineView.this.rowHeight());
                n.setBoundsInParent(bounds);
                int[] location = new int[2];
                TimelineView.this.getLocationOnScreen(location);
                bounds.offset(location[0], location[1]);
                n.setBoundsInScreen(bounds);
                Rect visible = new Rect();
                n.setVisibleToUser(TimelineView.this.getGlobalVisibleRect(visible) && Rect.intersects(bounds, visible));
                n.addAction(16);
                n.addAction(32);
                int[] row = {r.kind, r.index};
                if (LayerOrderController.canMoveRow(a, row, true)) n.addAction(new AccessibilityNodeInfo.AccessibilityAction(R.id.layer_move_up, "Move Layer Up"));
                if (LayerOrderController.canMoveRow(a, row, false)) n.addAction(new AccessibilityNodeInfo.AccessibilityAction(R.id.layer_move_down, "Move Layer Down"));
                n.addAction(id == TimelineView.this.accessibleFocus ? 128 : 64);
                return n;
            }

            @Override // android.view.accessibility.AccessibilityNodeProvider
            public boolean performAction(int id, int action, Bundle args) {
                List<Row> list = TimelineView.this.rows();
                if (id < 0 || id >= list.size() || list.get(id).kind == 2) {
                    return false;
                }
                if (action == R.id.layer_move_up || action == R.id.layer_move_down) {
                    Row r = list.get(id); int[] row = {r.kind, r.index}; boolean up = action == R.id.layer_move_up;
                    if (!LayerOrderController.canMoveRow(a, row, up)) return false;
                    LayerOrderController.moveRow(a, row, up); return true;
                }
                if (action == 16 || action == 32) {
                    TimelineView.this.headerTap(list.get(id), 2, action == 32);
                    return true;
                }
                if (action == 64) {
                    if (!TimelineView.this.canExplore() || TimelineView.this.accessibleFocus == id) {
                        return false;
                    }
                    int previous = TimelineView.this.accessibleFocus;
                    TimelineView.this.accessibleFocus = id;
                    TimelineView.this.sendVirtualEvent(previous, 65536);
                    TimelineView.this.sendVirtualEvent(id, 32768);
                    TimelineView.this.invalidate();
                    return true;
                }
                if (action != 128 || TimelineView.this.accessibleFocus != id) {
                    return false;
                }
                TimelineView.this.accessibleFocus = -1;
                TimelineView.this.sendVirtualEvent(id, 65536);
                TimelineView.this.invalidate();
                return true;
            }
        };
    }

    /* JADX INFO: Access modifiers changed from: private */
    public boolean canExplore() {
        return this.accessibility != null && this.accessibility.isEnabled() && this.accessibility.isTouchExplorationEnabled() && isAttachedToWindow() && getParent() != null;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public boolean sendVirtualEvent(int id, int type) {
        AccessibilityNodeInfo node;
        if (id == -1 || this.accessibility == null || !this.accessibility.isEnabled() || !isAttachedToWindow() || getParent() == null || (node = getAccessibilityNodeProvider().createAccessibilityNodeInfo(id)) == null) {
            return false;
        }
        AccessibilityEvent event = AccessibilityEvent.obtain(type);
        event.setSource(this, id);
        event.setPackageName(this.a.getPackageName());
        event.setClassName(node.getClassName());
        event.setContentDescription(node.getContentDescription());
        event.setEnabled(node.isEnabled());
        node.recycle();
        return getParent().requestSendAccessibilityEvent(this, event);
    }

    private void updateHoveredRow(int id) {
        if (this.hoveredRow == id) {
            return;
        }
        int previous = this.hoveredRow;
        this.hoveredRow = id;
        sendVirtualEvent(id, 128);
        sendVirtualEvent(previous, 256);
    }

    @Override // android.view.View
    public boolean dispatchHoverEvent(MotionEvent e) {
        if (!canExplore()) {
            this.hoveredRow = -1;
            this.accessibleFocus = -1;
            return super.dispatchHoverEvent(e);
        }
        switch (e.getActionMasked()) {
            case 7:
            case 9:
                rows();
                Row touched = rowAt(e.getY());
                Row r = inHeader(e.getX()) || inReorderHandle(e.getX(), touched) ? touched : null;
                int id = (r == null || r.kind == 2) ? -1 : this.rows.indexOf(r);
                boolean wasHovering = this.hoveredRow != -1;
                updateHoveredRow(id);
                if (id != -1 || wasHovering) {
                    return true;
                }
                break;
            case 10:
                if (this.hoveredRow != -1) {
                    updateHoveredRow(-1);
                    return true;
                }
                break;
        }
        return super.dispatchHoverEvent(e);
    }

    @Override // android.view.View
    protected void onDetachedFromWindow() {
        this.hoveredRow = -1;
        this.accessibleFocus = -1;
        marquee.cancel();
        stopAutoScroll();
        super.onDetachedFromWindow();
    }

    // ---- Geometry ---------------------------------------------------------------------------------
    int viewport(){int w=a.timelineScroll==null?0:a.timelineScroll.getWidth();return w>0?w:getResources().getDisplayMetrics().widthPixels;}
    /** Time zero starts centered, with enough leading space to scrub back to the beginning. */
    float pad(){return viewport()/2f;}
    float timelineScale(){
        // Preserve subpixel-per-second zoom for long projects, including hit testing.
        float pixels=a.pixelsPerSecond*getResources().getDisplayMetrics().density;
        return Math.min(pixels,16_000_000f/Math.max(1f,a.timelineEnd()/1000f));
    }
    void resetFit(){beforeFit=0;fitProject=null;}
    void fitRange(long start,long end){
        if(beforeFit>0&&a.project.id.equals(fitProject)&&start==fitStart&&end==fitEnd
                &&fitWidth==viewport()&&fitAt==a.project.playheadMs){
            a.pixelsPerSecond=beforeFit;
            resetFit();
        }else{
            beforeFit=a.pixelsPerSecond;fitProject=a.project.id;fitWidth=viewport();
            fitAt=a.project.playheadMs;fitStart=start;fitEnd=end;
            float density=getResources().getDisplayMetrics().density;
            int handle=a.portraitPhone()?a.dp(44):headerWidth();
            float left=Math.max(a.dp(8),pad()-handle-a.dp(14))/density;
            float right=Math.max(a.dp(8),viewport()-pad()-a.dp(24))/density;
            a.pixelsPerSecond=TimelineEdits.fitScale(start,end,fitAt,left,right);
        }
        reveal(start);
    }
    float x(long ms){return pad()+ms/1000f*timelineScale();}
    long time(float x){return Math.round((x-pad())*1000d/timelineScale());}
    int headerWidth(){return a.portraitPhone()?0:a.dp(56);}
    int rowHeight(){return a.portraitPhone()?a.mobile.portrait.rowHeight:a.dp(ROW_DP);}
    int barHeight(){return a.portraitPhone()?Math.min(a.dp(34),rowHeight()-a.dp(8)):a.dp(BAR_DP);}
    List<Row> rows(){
        List<Row> list=new ArrayList<>();float y=a.dp(RULER_DP);
        // Only the timeline packs text. Each clip stays individually editable in Layers.
        Map<Integer,List<Integer>> shared=TextRows.layout(a.project);
        for(int[] r:a.layerRows()){
            List<Integer> members=r[0]==1?shared.get(r[1]):null;
            if(members!=null&&members.get(0)!=r[1])continue;
            // Header actions follow the selected text instead of silently editing a neighbor.
            int index=members!=null&&members.contains(a.selectedOverlay)?a.selectedOverlay:r[1];
            Row row=new Row(r[0],index);row.textClips=members;
            row.top=y;y+=rowHeight();list.add(row);
        }
        Row music=new Row(2,0);music.top=y;list.add(music);rows=list;return list;
    }
    float contentHeight(){return a.dp(RULER_DP)+rows().size()*rowHeight()+a.dp(8);}
    Row rowAt(float y){for(Row r:rows)if(y>=r.top&&y<r.top+rowHeight())return r;return null;}
    float rowTopOfTrack(int track){for(Row r:rows())if(r.kind==0&&r.index==track)return r.top;return -1;}
    float rowTopOfOverlay(int overlay){for(Row r:rows())if(r.containsOverlay(overlay))return r.top;return -1;}
    /** Room after the last clip so layers can be dragged, and media dropped, past the current end. */
    private float tail(){return Math.max(viewport()*.75f,a.dp(320));}
    @Override protected void onMeasure(int w,int h){setMeasuredDimension(Math.max(viewport()+1,Math.round(pad()+a.timelineEnd()/1000f*timelineScale()+tail())),Math.round(contentHeight()));}
    /** Every seek and playback tick leaves the playhead at the viewport center. */
    void syncScroll(){
        if(a.timelineScroll==null)return;
        a.timelineScroll.scrollTo(Math.max(0,Math.round(x(a.project.playheadMs)-pad())),0);
        invalidate();
    }
    /** Zoom keeps the time at the fixed playhead unchanged. */
    void zoomAround(float before,float anchor){
        requestLayout();syncScroll();a.timelineScroll.post(this::syncScroll);
    }
    /** Fit changes display scale only; retain the current time at the fixed playhead. */
    void reveal(long ms){requestLayout();syncScroll();a.timelineScroll.post(this::syncScroll);}


    // ---- Drawing ----------------------------------------------------------------------------------
    @Override protected void onDraw(Canvas canvas){
        List<Row> rows=marquee.active()&&currentDrag()?this.rows:rows();int height=getHeight();float left=a.timelineScroll.getScrollX(),right=left+viewport();
        float top=0,bottom=height;if(a.timelineScroll.getParent() instanceof ScrollView){ScrollView sv=(ScrollView)a.timelineScroll.getParent();top=sv.getScrollY();bottom=top+sv.getHeight();}
        canvas.drawColor(0xFF060D17);
        for(int i=0;i<rows.size();i++){Row r=rows.get(i);paint.setColor(i%2==0?0xFF08121E:0xFF060D17);canvas.drawRect(left,r.top,right,r.top+rowHeight(),paint);paint.setColor(0xFF0E1C2B);canvas.drawRect(left,r.top+rowHeight()-a.dp(1),right,r.top+rowHeight(),paint);}
        drawRuler(canvas,left,right,height);
        EditProject p=a.project;List<EditProject.Placement> placements=p.placements();float bar=barHeight(),inset=(rowHeight()-bar)/2f;
        for(EditProject.Placement pl:placements){float y=rowTopOfTrackCached(rows,pl.clip.track);if(y<0)continue;float l=x(pl.startMs),r=x(pl.endMs);if(r<left||l>right||y+bar<top||y>bottom)continue;drawClip(canvas,pl,l,r,y+inset,bar,left,right);}
        for(Row row:rows)if(row.kind==1&&row.top+inset+bar>=top&&row.top+inset<=bottom){String g=a.project.overlays.get(row.index).group;
            if(g!=null&&a.collapsedGroups.contains(g)){for(int i=0;i<a.project.overlays.size();i++)if(g.equals(a.project.overlays.get(i).group))drawOverlay(canvas,i,row.top+inset,bar,left,right);}
            else if(row.textClips!=null){for(int i:row.textClips)drawOverlay(canvas,i,row.top+inset,bar,left,right);}
            else drawOverlay(canvas,row.index,row.top+inset,bar,left,right);}
        Row musicRow=rows.get(rows.size()-1);
        if(p.music!=null){long end=p.music.loop?p.durationMs():Math.min(p.durationMs(),p.music.startMs+p.music.outMs-p.music.inMs);paint.setColor(0xFF15604A);canvas.drawRoundRect(x(p.music.startMs),musicRow.top+inset,x(end),musicRow.top+inset+bar,a.dp(6),a.dp(6),paint);paint.setColor(EditorActivity.TEXT);paint.setTextSize(a.dp(11));canvas.drawText("♫  "+p.music.name,Math.max(x(p.music.startMs),left+headerWidth())+a.dp(8),musicRow.top+inset+bar/2+a.dp(4),paint);}
        if(operation!=0&&operation!=OP_SCRUB&&moved)drawDragPreview(canvas,rows,bar,inset);
        if(dropAsset!=null&&dropTrack>=0)drawDropPreview(canvas,rows,bar,inset);
        if(dropShape!=null&&dropShapeIndex>=0)ghost(canvas,x(dropStart),dropShapeY+inset,x(dropStart+3000),bar,EditProject.SHAPES[dropShape.shape]+" · new layer");
        if(guide>=0){paint.setColor(0xAA9FEAFF);paint.setStrokeWidth(a.dp(1));for(float y=a.dp(RULER_DP);y<height;y+=a.dp(8))canvas.drawLine(x(guide),y,x(guide),y+a.dp(4),paint);}
        marquee.draw(canvas);
        if(!a.portraitPhone())drawHeaders(canvas,rows,left);
        else for(Row row:rows)if(row.kind!=2&&row.top+rowHeight()>top&&row.top<bottom
            &&portraitHandle(row))drawReorderHandle(canvas,row,left,a.dp(44));
        if(reorderFrom>=0&&moved&&reorderTo>=0&&reorderTo<rows.size()){
            Row target=rows.get(reorderTo);float line=target.top+(reorderTo>reorderFrom?rowHeight():0);
            if(verticalBody&&original!=null){
                float l=x(original.startMs),r=x(original.endMs);
                ghost(canvas,l,target.top+inset,r,bar,original.clip.name);
            }else if(verticalBody&&originalOverlay!=null){
                ghost(canvas,x(originalOverlay.startMs),target.top+inset,x(originalOverlay.endMs),bar,originalOverlay.label());
            }
            paint.setColor(com.blackice.bc1.menu.MenuPalette.GREEN);paint.setStrokeWidth(a.dp(2));canvas.drawLine(left,line,right,line,paint);
        }
        drawPlayhead(canvas,left,height);
    }
    private void drawPlayhead(Canvas canvas,float left,int height){
        float px=left+pad();
        paint.setColor(EditorActivity.CYAN);paint.setStrokeWidth(a.dp(2));canvas.drawLine(px,a.dp(12),px,height,paint);
        Path head=new Path();float w=a.dp(7);head.moveTo(px-w,a.dp(2));head.lineTo(px+w,a.dp(2));head.lineTo(px+w,a.dp(10));head.lineTo(px,a.dp(16));head.lineTo(px-w,a.dp(10));head.close();canvas.drawPath(head,paint);
        if(operation==OP_SCRUB){String label=EditorActivity.clock(a.project.playheadMs)+"  f"+frame(a.project.playheadMs);paint.setTextSize(a.dp(11));paint.setTypeface(Typeface.DEFAULT_BOLD);float tw=paint.measureText(label),lx=Math.max(left+headerWidth()+tw/2+a.dp(8),px);
            canvas.drawRoundRect(lx+a.dp(10),a.dp(2),lx+tw+a.dp(22),a.dp(19),a.dp(9),a.dp(9),paint);paint.setColor(0xFF04121C);canvas.drawText(label,lx+a.dp(16),a.dp(15),paint);paint.setTypeface(Typeface.DEFAULT);}
    }
    private float rowTopOfTrackCached(List<Row> rows,int track){for(Row r:rows)if(r.kind==0&&r.index==track)return r.top;return -1;}
    long frame(long ms){return Math.round(ms*a.project.frameRate/1000.0);}
    private void drawRuler(Canvas canvas,float left,float right,int height){
        EditProject p=a.project;paint.setColor(0xFF07101B);canvas.drawRect(left,0,right,a.dp(RULER_DP),paint);paint.setColor(0xFF16293A);canvas.drawRect(left,a.dp(RULER_DP)-a.dp(1),right,a.dp(RULER_DP),paint);
        if(p.loopInMs>=0){paint.setColor(0x5540BFFF);canvas.drawRect(x(p.loopInMs),a.dp(20),x(p.loopOutMs),a.dp(RULER_DP),paint);paint.setColor(0x1A40BFFF);canvas.drawRect(x(p.loopInMs),a.dp(RULER_DP),x(p.loopOutMs),height,paint);}
        double interval=TimelineEdits.rulerStep(timelineScale(),a.dp(64),p.frameRate)*1000;
        long first=(long)Math.max(0,Math.floor(time(left)/interval)),last=(long)Math.ceil(time(right)/interval);
        paint.setTextSize(a.dp(10));paint.setStrokeWidth(a.dp(1));
        for(long tick=first;tick<=last&&tick-first<400;tick++){long ms=Math.round(tick*interval);float xx=x(ms);
            paint.setColor(0xFF6F8AA3);canvas.drawLine(xx,a.dp(19),xx,a.dp(RULER_DP),paint);canvas.drawText(TimelineEdits.rulerLabel(ms,interval/1000,p.frameRate).replace(".0s","s"),xx+a.dp(3),a.dp(14),paint);
            paint.setColor(0x14FFFFFF);canvas.drawLine(xx,a.dp(RULER_DP),xx,height,paint);
            // Minor ticks at quarters.
            paint.setColor(0xFF2E465A);for(int q=1;q<4;q++){float mx=x(ms+Math.round(interval*q/4));canvas.drawLine(mx,a.dp(24),mx,a.dp(RULER_DP),paint);}}
        float perFrame=timelineScale()/p.frameRate;
        if(perFrame>=a.dp(5)){paint.setColor(0xFF345465);long f0=(long)Math.max(0,Math.floor(time(left)*p.frameRate/1000.0)),f1=(long)Math.ceil(time(right)*p.frameRate/1000.0);for(long f=f0;f<=f1&&f-f0<2000;f++){float xx=x(Math.round(f*1000.0/p.frameRate));canvas.drawLine(xx,a.dp(RULER_DP)-a.dp(4),xx,a.dp(RULER_DP),paint);}}
        for(EditProject.Landmark marker:p.landmarks){float xx=x(marker==movingMarker&&moved?markerTime:marker.timeMs);if(xx<left-a.dp(12)||xx>right+a.dp(12))continue;
            paint.setColor(EditProject.MARKER_COLORS[marker.slot]);canvas.drawRect(xx-a.dp(9),a.dp(2),xx+a.dp(9),a.dp(20),paint);
            if(marker.id.equals(a.selectedMarkerId)){paint.setColor(Color.WHITE);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(a.dp(2));canvas.drawRect(xx-a.dp(10),a.dp(1),xx+a.dp(10),a.dp(21),paint);paint.setStyle(Paint.Style.FILL);paint.setColor(EditProject.MARKER_COLORS[marker.slot]);}
            paint.setAlpha(100);canvas.drawLine(xx,a.dp(20),xx,height,paint);paint.setAlpha(255);paint.setColor(0xFF07111B);paint.setTextSize(a.dp(11));paint.setTextAlign(Paint.Align.CENTER);canvas.drawText(""+(marker.slot+1),xx,a.dp(15),paint);paint.setTextAlign(Paint.Align.LEFT);
        }
        if(markerDrop){paint.setColor(EditorActivity.CYAN);canvas.drawRect(x(markerTime)-a.dp(8),a.dp(2),x(markerTime)+a.dp(8),a.dp(24),paint);}
        paint.setColor(0xFFFFC145);for(long m:p.markers){float xx=x(m);if(xx<left-a.dp(8)||xx>right+a.dp(8))continue;Path tri=new Path();tri.moveTo(xx-a.dp(5),a.dp(18));tri.lineTo(xx+a.dp(5),a.dp(18));tri.lineTo(xx,a.dp(26));tri.close();canvas.drawPath(tri,paint);paint.setStrokeWidth(a.dp(1));canvas.drawLine(xx,a.dp(26),xx,height,paint);}
    }
    private boolean multiSelected(int clip){return a.multiClips.contains(clip);}
    /** Reference palette: video navy with thumbnails, pictures violet, audio green (layers 2+ blue). */
    private static int clipColor(EditProject.Clip c){return c.track>=EditProject.AUDIO_FIRST?(c.track==EditProject.AUDIO_FIRST?0xFF145A44:0xFF233A8C):c.image?0xFF4B3591:0xFF15304A;}
    private static int clipEdge(EditProject.Clip c){return c.track>=EditProject.AUDIO_FIRST?(c.track==EditProject.AUDIO_FIRST?0xFF2FB98A:0xFF5A78F0):c.image?0xFF9A7BFF:0xFF3C88C0;}
    private void drawClip(Canvas canvas,EditProject.Placement pl,float l,float r,float y,float bar,float left,float right){
        EditProject p=a.project;EditProject.Clip c=pl.clip;boolean selected=marquee.active()?marquee.includesClip(pl.index):pl.index==a.selected||multiSelected(pl.index),hidden=c.track<EditProject.AUDIO_FIRST?p.tracks[c.track].hidden:p.tracks[c.track].muted;
        float radius=a.dp(6);paint.setAlpha(255);paint.setColor(clipColor(c));canvas.drawRoundRect(l,y,r,y+bar,radius,radius,paint);
        if(c.track<EditProject.AUDIO_FIRST){Bitmap thumb=a.thumbnails.get(c,a.timelineThumbnailsReady);if(thumb!=null){canvas.save();canvas.clipRect(l+a.dp(1),y+a.dp(1),r-a.dp(1),y+bar-a.dp(1));float tw=bar*thumb.getWidth()/thumb.getHeight();float firstX=l+Math.max(0,(float)Math.floor((left-l)/tw))*tw;for(float tx=firstX;tx<Math.min(r,right);tx+=tw){thumbBounds.set(tx,y,tx+tw,y+bar);canvas.drawBitmap(thumb,null,thumbBounds,paint);}canvas.restore();}}
        float[] peaks=a.waveforms.get(c.uri);if(peaks!=null){paint.setColor(c.track>=EditProject.AUDIO_FIRST?(c.track==EditProject.AUDIO_FIRST?0xFF3EE0A4:0xFF8FA6FF):0xFF74D3C1);for(float xx=Math.max(l,left);xx<Math.min(r,right);xx+=a.dp(2)){long source=c.inMs+(long)((xx-l)/(r-l)*(c.outMs-c.inMs));int bin=(int)Math.min(peaks.length-1,source*peaks.length/Math.max(1,c.sourceDurationMs));float amp=peaks[Math.max(0,bin)]*bar*.38f;canvas.drawLine(xx,y+bar/2-amp,xx,y+bar/2+amp,paint);}}
        if(pl.outgoingMs>0){paint.setColor(0x9940BFFF);canvas.drawRect(x(pl.endMs-pl.outgoingMs),y,r,y+bar,paint);}
        // Name tag in a dark chip so it stays readable over thumbnails and waveforms.
        canvas.save();canvas.clipRect(l+a.dp(3),y,r-a.dp(3),y+bar);paint.setTextSize(a.dp(11));String label=(c.track>=EditProject.AUDIO_FIRST?"♫  ":c.image?"▣  ":"")+c.name;float tx=Math.max(l,left+headerWidth())+a.dp(8),tw=paint.measureText(label);
        if(c.track<EditProject.AUDIO_FIRST){paint.setColor(0xB3070F19);canvas.drawRoundRect(tx-a.dp(4),y+bar/2-a.dp(9),tx+tw+a.dp(4),y+bar/2+a.dp(9),a.dp(4),a.dp(4),paint);}
        paint.setColor(EditorActivity.TEXT);canvas.drawText(label,tx,y+bar/2+a.dp(4),paint);canvas.restore();
        if(selected)drawKeys(canvas,c.motion,null,l,r,y,bar,k->x(pl.startMs+Math.round((k-c.inMs)/(double)c.speed)),left,right);
        if(hidden){paint.setColor(0x99060D13);canvas.drawRoundRect(l,y,r,y+bar,radius,radius,paint);}
        if(p.tracks[c.track].locked){paint.setColor(0x33FFFFFF);paint.setStrokeWidth(a.dp(1));canvas.save();canvas.clipRect(l,y,r,y+bar);for(float xx=Math.max(l,left)-bar;xx<Math.min(r,right);xx+=a.dp(10))canvas.drawLine(xx,y+bar,xx+bar,y,paint);canvas.restore();}
        drawOutline(canvas,l,y,r,bar,radius,selected,clipEdge(c));
    }
    private void drawOutline(Canvas canvas,float l,float y,float r,float bar,float radius,boolean selected,int edge){
        float stroke=Math.max(1,a.dp(selected?2:1));
        float half=stroke/2f;
        // Snap both sides to the same pixel grid. Keep the 16 dp trim hit zones invisible.
        float left=Math.round(l)+half, right=Math.max(left+1f,Math.round(r)-half);
        float top=Math.round(y)+half, bottom=Math.round(y+bar)-half;
        paint.setColor(selected?EditorActivity.CYAN:edge);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(stroke);
        canvas.drawRoundRect(left,top,right,bottom,radius-half,radius-half,paint);
        paint.setStyle(Paint.Style.FILL);paint.setStrokeWidth(a.dp(1));
    }
    interface KeyX{float x(long keyTime);}
    /** Diamonds at keyframe times so the clip's timing stays visible while editing animation. */
    private void drawKeys(Canvas canvas,Motion m,FillStyle fill,float l,float r,float y,float bar,KeyX at,float left,float right){
        paint.setColor(0xFFFFFFFF);TreeSet<Long> times=new TreeSet<>();for(List<Motion.Key> keys:m.curves)for(Motion.Key k:keys)times.add(k.timeMs);if(fill!=null){times.addAll(fill.structures.keySet());for(FillStyle.Track track:fill.tracks())times.addAll(track.keys.keySet());}
        for(long t:times){float xx=at.x(t);if(xx<Math.max(l,left)||xx>Math.min(r,right))continue;Path d=new Path();float s=Math.min(a.dp(5),bar*.22f),cy=y+bar/2;d.moveTo(xx,cy-s);d.lineTo(xx+s,cy);d.lineTo(xx,cy+s);d.lineTo(xx-s,cy);d.close();canvas.drawPath(d,paint);}
    }
    private void drawOverlay(Canvas canvas,int index,float y,float bar,float left,float right){
        EditProject.Overlay o=a.project.overlays.get(index);boolean chosen=marquee.active()?marquee.includesOverlay(index):(index==a.selectedOverlay&&a.selected<0)||a.multiOverlays.contains(index);
        long delta=chosen&&operation>=OP_OV_START&&operation<=OP_OV_MOVE&&moved?pendingDelta:0;
        float l=x(o.startMs+(operation==OP_OV_START||operation==OP_OV_MOVE?delta:0)),r=x(o.endMs+(operation==OP_OV_END||operation==OP_OV_MOVE?delta:0));
        if(r<left||l>right)return;
        float radius=a.dp(6);int base=o.imageUri!=null?0xFF4B3591:o.shape>0?0xFF1F5A63:0xFF503079,edge=o.imageUri!=null?0xFF9A7BFF:o.shape>0?0xFF4FC3CF:0xFFB38CFF;
        paint.setColor(base);canvas.drawRoundRect(l,y,r,y+bar,radius,radius,paint);
        canvas.save();canvas.clipRect(l+a.dp(6),y,r-a.dp(6),y+bar);paint.setColor(EditorActivity.TEXT);paint.setTextSize(a.dp(11));canvas.drawText((o.adjustment?"FX  ":o.shape>0?"":o.imageUri!=null?"▣  ":"T  ")+o.label(),Math.max(l,left+headerWidth())+a.dp(9),y+bar/2+a.dp(4),paint);canvas.restore();
        if(chosen)drawKeys(canvas,o.motion,o.fill,l,r,y,bar,k->x(o.startMs+k),left,right);
        if(o.hidden){paint.setColor(0x99060D13);canvas.drawRoundRect(l,y,r,y+bar,radius,radius,paint);}
        if(o.locked){paint.setColor(0x33FFFFFF);paint.setStrokeWidth(a.dp(1));canvas.save();canvas.clipRect(l,y,r,y+bar);for(float xx=Math.max(l,left)-bar;xx<Math.min(r,right);xx+=a.dp(10))canvas.drawLine(xx,y+bar,xx+bar,y,paint);canvas.restore();}
        drawOutline(canvas,l,y,r,bar,radius,chosen,edge);
    }
    private void ghost(Canvas canvas,float l,float y,float r,float bar,String text){
        paint.setColor(0x5540BFFF);canvas.drawRoundRect(l,y,r,y+bar,a.dp(6),a.dp(6),paint);
        drawOutline(canvas,l,y,r,bar,a.dp(6),true,EditorActivity.CYAN);
        canvas.save();canvas.clipRect(l,y,r,y+bar);
        paint.setTextSize(a.dp(11));canvas.drawText(text,Math.max(a.timelineScroll.getScrollX()+headerWidth(),l)+a.dp(6),y+a.dp(15),paint);
        canvas.restore();
    }
    private void drawDragPreview(Canvas canvas,List<Row> rows,float bar,float inset){
        if(original!=null&&operation<=OP_MOVE){int track=operation==OP_MOVE?targetTrack():original.clip.track;float y=rowTopOfTrackCached(rows,track)+inset,l=x(original.startMs+(operation==OP_TRIM_START||operation==OP_MOVE?pendingDelta:0)),r=x(original.endMs+(operation==OP_TRIM_END||operation==OP_MOVE?pendingDelta:0));
            long length=original.clip.durationMs()+(operation==OP_TRIM_START?-pendingDelta:operation==OP_TRIM_END?pendingDelta:0);
            ghost(canvas,l,y,r,bar,operation==OP_MOVE?EditorActivity.seconds(original.startMs+pendingDelta)+" s":EditorActivity.seconds(length)+" s");}
        if(operation==OP_MULTI){
            paint.setColor(0x5540BFFF);
            List<EditProject.Placement> placed=a.project.placements();
            for(int i:a.multiClips){
                EditProject.Placement pl=placed.get(i);
                float y=rowTopOfTrackCached(rows,pl.clip.track)+inset;
                canvas.drawRect(x(pl.startMs+pendingDelta),y,x(pl.endMs+pendingDelta),y+bar,paint);
            }
            float[] tops=overlayTops(rows);
            for(int i:a.multiOverlays){
                EditProject.Overlay o=a.project.overlays.get(i);
                float y=tops[i]+inset;
                canvas.drawRect(x(o.startMs+pendingDelta),y,x(o.endMs+pendingDelta),y+bar,paint);
            }
        }
    }
    /** Resolve shared titles and collapsed group members in one pass per layout. */
    float[] overlayTops(List<Row> visible){
        float[] tops=new float[a.project.overlays.size()];
        Map<String,Float> collapsed=new HashMap<>();
        for(Row row:visible)if(row.kind==1){
            String group=a.project.overlays.get(row.index).group;
            if(group!=null&&a.collapsedGroups.contains(group))collapsed.put(group,row.top);
            else if(row.textClips!=null){for(int i:row.textClips)tops[i]=row.top;}
            else tops[row.index]=row.top;
        }
        if(!collapsed.isEmpty())for(int i=0;i<tops.length;i++){
            Float top=collapsed.get(a.project.overlays.get(i).group);
            if(top!=null)tops[i]=top;
        }
        return tops;
    }
    private void drawDropPreview(Canvas canvas,List<Row> rows,float bar,float inset){
        float y=rowTopOfTrackCached(rows,dropTrack);if(y<0)return;long length=dropAsset.durationMs();ghost(canvas,x(dropStart),y+inset,x(dropStart+length),bar,dropAsset.name+"  ·  "+EditorActivity.seconds(dropStart)+" s");
    }
    /** Pinned left column: ≡ reorder handle, color, name, visibility and lock per row. */
    private void drawHeaders(Canvas canvas,List<Row> rows,float left){
        int w=headerWidth();paint.setColor(BlackIceTheme.PRIMARY);canvas.drawRect(left,0,left+w,getHeight(),paint);
        paint.setColor(BlackIceTheme.BORDER);paint.setStrokeWidth(a.dp(1));canvas.drawLine(left+w,0,left+w,getHeight(),paint);
        paint.setColor(EditorActivity.CYAN);paint.setTextSize(a.dp(10));canvas.drawText(EditorActivity.clock(a.project.playheadMs),left+a.dp(2),a.dp(19),paint);
        for(Row r:rows){float mid=r.top+rowHeight()/2f;
            if(r.kind==2){drawIcon(canvas,"Audio",left+a.dp(16),mid-a.dp(12),EditorActivity.MUTED,24);continue;}
            boolean overlay=r.kind==1;EditProject.Overlay o=overlay?a.project.overlays.get(r.index):null;EditProject.Track t=overlay?null:a.project.tracks[r.index];
            boolean audio=!overlay&&EditProject.audioTrack(r.index),hidden=overlay?o.hidden:audio?t.muted:t.hidden,locked=overlay?o.locked:t.locked;
            drawReorderHandle(canvas,r,left,a.dp(26));
            drawIcon(canvas,audio?(hidden?"Mute":"Volume"):hidden?"Hidden":"Eye",left+a.dp(30),mid-a.dp(10),hidden?EditorActivity.MUTED:EditorActivity.TEXT,20);
            drawIcon(canvas,locked?"Lock":overlay?(o.adjustment?"Effects":o.shape>0?"Shapes":o.imageUri!=null?"Media":"Text"):audio?"Audio":"Media",left+a.dp(32),r.top+a.dp(1),locked?EditorActivity.CYAN:EditorActivity.MUTED,10);
        }
    }
    private void drawReorderHandle(Canvas canvas,Row row,float left,int width){
        boolean locked=row.kind==1?a.project.overlays.get(row.index).locked:a.project.tracks[row.index].locked
                ||(row.index==0&&singleMainClip()<0);
        paint.setColor(BlackIceTheme.PRIMARY);canvas.drawRect(left,row.top,left+width,row.top+rowHeight(),paint);
        paint.setColor(locked||a.uiLocked?EditorActivity.MUTED:com.blackice.bc1.menu.MenuPalette.GREEN);
        paint.setStrokeWidth(a.dp(1.5f));float center=left+width/2f,mid=row.top+rowHeight()/2f;
        for(int line=-1;line<=1;line++)canvas.drawLine(center-a.dp(6),mid+a.dp(line*4),center+a.dp(6),mid+a.dp(line*4),paint);
    }
    /** A lone main clip can be lifted by its handle without moving or
     * renumbering the main sequence, just as if the clip body was dragged. */
    private int singleMainClip(){
        int index=-1;
        for(int i=0;i<a.project.clips.size();i++)if(a.project.clips.get(i).track==0){
            if(index>=0)return -1;
            index=i;
        }
        return index;
    }
    private boolean portraitHandle(Row row){
        return row.kind==1||(row.index==0?singleMainClip()>=0:!a.trackEmpty(row.index));
    }
    private boolean inReorderHandle(float xx,Row row){
        return row!=null&&row.kind!=2&&(!a.portraitPhone()||portraitHandle(row))
                &&xx>=a.timelineScroll.getScrollX()&&xx<a.timelineScroll.getScrollX()+a.dp(a.portraitPhone()?44:26);
    }
    private void drawIcon(Canvas canvas,String name,float x,float y,int color,int size){V1Icon icon=new V1Icon(name,color);icon.setBounds(Math.round(x),Math.round(y),Math.round(x+a.dp(size)),Math.round(y+a.dp(size)));icon.draw(canvas);}

    // ---- Hit testing -------------------------------------------------------------------------------
    int hitClip(float xx,float yy){Row r=rowAt(yy);if(r==null||r.kind!=0)return -1;List<EditProject.Placement> ps=a.project.placements();for(int i=ps.size()-1;i>=0;i--){EditProject.Placement p=ps.get(i);if(p.clip.track==r.index&&xx>=x(p.startMs)-a.dp(6)&&xx<=x(p.endMs)+a.dp(6))return p.index;}return -1;}
    int hitOverlay(float xx,float yy){
        Row r=rowAt(yy);
        if(r==null||r.kind!=1)return -1;
        if(r.textClips==null){
            EditProject.Overlay o=a.project.overlays.get(r.index);
            if(o.group!=null&&a.collapsedGroups.contains(o.group)){
                for(int i=a.project.overlays.size()-1;i>=0;--i){
                    EditProject.Overlay child=a.project.overlays.get(i);
                    if(o.group.equals(child.group)&&xx>=x(child.startMs)-a.dp(6)&&xx<=x(child.endMs)+a.dp(6))return i;
                }
                return -1;
            }
            return xx>=x(o.startMs)-a.dp(6)&&xx<=x(o.endMs)+a.dp(6)?r.index:-1;
        }
        // Exact ownership of a shared boundary goes to the clip starting there.
        int nearest=-1;
        float distance=a.dp(6);
        for(int i:r.textClips){
            EditProject.Overlay o=a.project.overlays.get(i);
            float left=x(o.startMs),right=x(o.endMs);
            if(xx>=left&&xx<right)return i;
            float gap=Math.min(Math.abs(xx-left),Math.abs(xx-right));
            if(gap<=distance){nearest=i;distance=gap;}
        }
        return nearest;
    }
    private boolean inHeader(float xx){return xx<a.timelineScroll.getScrollX()+headerWidth();}
    /** The row a dragged clip would land on: a row of the same kind (visual / audio) under the finger. */
    int targetTrack(){
        if(original==null)return -1;int track=original.clip.track;Row r=rowAt(lastEventY);
        if(r!=null&&r.kind==0&&EditProject.audioTrack(r.index)==EditProject.audioTrack(track))return r.index;return track;
    }
    /** Row for media dropped at a point: the row under it when compatible, otherwise a sensible default. */
    int dropTrackFor(EditProject.Clip asset,float yy,long start){
        Row r=rowAt(yy);boolean audio=asset.audioOnly;long end=start+asset.durationMs();
        if(r!=null&&r.kind==0&&EditProject.audioTrack(r.index)==audio)return r.index;
        if(audio){for(int t=EditProject.AUDIO_FIRST;t<=EditProject.AUDIO_LAST;t++)if(LayerOps.free(a.project,t,start,end,-1))return t;return EditProject.AUDIO_FIRST;}
        // Above the video rows (text layers or the ruler): the first free layer; below them: the main sequence.
        if(r==null||r.kind==1){for(int t=1;t<=EditProject.LAST_LAYER;t++)if(LayerOps.free(a.project,t,start,end,-1))return t;}
        return 0;
    }

    // ---- Touch -------------------------------------------------------------------------------------
    @Override public boolean onTouchEvent(MotionEvent e){
        int action=e.getActionMasked();pinch.onTouchEvent(e);
        if(action==MotionEvent.ACTION_DOWN)return down(e);
        if(e.getPointerCount()>1){marquee.cancel();pinching=true;operation=0;reorderFrom=reorderTo=-1;pendingDelta=0;guide=-1;stopAutoScroll();invalidate();return true;}
        if(action==MotionEvent.ACTION_MOVE&&!pinching)return move(e);
        if(action==MotionEvent.ACTION_UP)return up(e);
        if(action==MotionEvent.ACTION_CANCEL)reset();
        return true;
    }
    private boolean down(MotionEvent e){
        marquee.cancel();
        rows();downX=e.getX();downY=e.getY();lastEventX=downX;lastEventY=downY;lastEventScroll=a.timelineScroll.getScrollX();lastRawX=e.getRawX();lastRawY=e.getRawY();downTime=e.getEventTime();
        downRawX=e.getRawX();downPlayhead=a.project.playheadMs;moved=false;pinching=false;vertical=false;suppressClick=false;operation=0;hitClip=-1;hitOverlay=-1;pendingDelta=0;guide=-1;original=null;originalOverlay=null;headerZone=-1;reorderFrom=-1;reorderTo=-1;pendingClip=-1;pendingOverlay=-1;
        verticalBody=false;dragDocument=a.project;dragRevision=a.editRevision;
        getParent().requestDisallowInterceptTouchEvent(true);a.pausePlayback();
        Row handle=rowAt(downY);
        if(downY>=a.dp(RULER_DP)&&inReorderHandle(downX,handle)){
            if(e.isButtonPressed(MotionEvent.BUTTON_SECONDARY)){suppressClick=true;headerTap(handle,2,true);return true;}
            int main=handle.kind==0&&handle.index==0?singleMainClip():-1;
            if(main>=0&&LayerOrderController.available(a)&&!LayerOps.locked(a.project,main)&&a.multiCount()<=1){
                original=a.project.placements().get(main);
                verticalBody=true;reorderFrom=rows.indexOf(handle);reorderTo=-1;
            }else if(LayerOrderController.canDrag(a,new int[]{handle.kind,handle.index})){
                reorderFrom=rows.indexOf(handle);reorderTo=reorderFrom;
            }else headerZone=3;
            return true;
        }
        if(downY>=a.dp(RULER_DP)&&inHeader(downX)){Row r=rowAt(downY);if(r!=null&&r.kind!=2){float local=downX-a.timelineScroll.getScrollX();int w=headerWidth();
            headerZone=2;}return true;}
        // The ruler moves the playhead: tap to jump, drag to scrub.
        if(downY<a.dp(RULER_DP)){if(!inHeader(downX)){for(EditProject.Landmark m:a.project.landmarks)if(Math.abs(x(m.timeMs)-downX)<=a.dp(12)){movingMarker=m;markerTime=m.timeMs;return true;}operation=OP_SCRUB;}return true;}
        hitClip=hitClip(downX,downY);hitOverlay=hitClip>=0?-1:hitOverlay(downX,downY);
        // Edge handles of the selected clip win even slightly outside its bar.
        if(a.multiCount()<=1&&a.clip()!=null&&!LayerOps.locked(a.project,a.selected)){EditProject.Placement chosen=a.project.placements().get(a.selected);float y=rowTopOfTrack(chosen.clip.track);
            if(y>=0&&downY>=y&&downY<=y+rowHeight()&&Math.min(Math.abs(downX-x(chosen.startMs)),Math.abs(downX-x(chosen.endMs)))<=a.dp(16))hitClip=a.selected;}
        if(hitClip<0&&hitOverlay<0&&a.multiCount()<=1&&a.overlay()!=null&&!a.overlay().locked
                &&handle!=null&&handle.containsOverlay(a.selectedOverlay)){
            EditProject.Overlay chosen=a.overlay();
            if(Math.min(Math.abs(downX-x(chosen.startMs)),Math.abs(downX-x(chosen.endMs)))<=a.dp(16))
                hitOverlay=a.selectedOverlay;
        }
        if(!LayerOrderController.available(a))return true;
        if(hitClip<0&&hitOverlay<0){
            EditProject.Music music=a.project.music;
            boolean onMusic=handle!=null&&handle.kind==2&&music!=null&&downX>=x(music.startMs)
                    &&downX<=x(music.loop?a.project.durationMs():Math.min(a.project.durationMs(),music.startMs+music.outMs-music.inMs));
            if(!onMusic)marquee.arm(e);
        }
        if(a.multiCount()>1&&(hitClip>=0&&a.multiClips.contains(hitClip)||hitOverlay>=0&&a.multiOverlays.contains(hitOverlay))){boolean anyLocked=false;for(int i:a.selectedClips())anyLocked|=LayerOps.locked(a.project,i);for(int i:a.selectedOverlays())anyLocked|=a.project.overlays.get(i).locked;if(!anyLocked)operation=OP_MULTI;return true;}
        if(hitClip>=0&&!LayerOps.locked(a.project,hitClip)){original=a.project.placements().get(hitClip);
            if(hitClip==a.selected){float dl=Math.abs(downX-x(original.startMs)),dr=Math.abs(downX-x(original.endMs));operation=Math.min(dl,dr)<=a.dp(16)?(dl<dr?OP_TRIM_START:OP_TRIM_END):OP_MOVE;}
            // An unselected layer can be dragged straight away; it becomes selected when the drag starts.
            else{operation=OP_MOVE;pendingClip=hitClip;}}
        else if(hitOverlay>=0&&!a.project.overlays.get(hitOverlay).locked){originalOverlay=a.project.overlays.get(hitOverlay);
            if(hitOverlay==a.selectedOverlay&&a.selected<0){float dl=Math.abs(downX-x(originalOverlay.startMs)),dr=Math.abs(downX-x(originalOverlay.endMs));operation=Math.min(dl,dr)<=a.dp(16)?(dl<dr?OP_OV_START:OP_OV_END):OP_OV_MOVE;}
            else{operation=OP_OV_MOVE;pendingOverlay=hitOverlay;}}
        if(e.isButtonPressed(MotionEvent.BUTTON_SECONDARY)){operation=0;if(hitClip>=0)a.selectClip(hitClip,false);else if(hitOverlay>=0)a.selectOverlay(hitOverlay);if(hitClip>=0||hitOverlay>=0)a.moreMenu();}
        return true;
    }
    private boolean move(MotionEvent e){
        if(marquee.active()){marquee.move(e);return true;}
        float dy=e.getRawY()-lastRawY;
        if(!moved){
            float xDistance=Math.abs(e.getRawX()-downRawX),yDistance=Math.abs(dy);
            if(Math.hypot(xDistance,yDistance)<=a.dp(6))return true;
            if(marquee.begin(downX,downY,e.getEventTime()-downTime,rows)){
                moved=true;
                marquee.move(e);
                return true;
            }
            // The first touch or DeX mouse event is often diagonal. A single
            // ambiguous sample must not turn a vertical lift into a scrub or
            // trim. Wait a few pixels for a clear axis, then decide once.
            boolean liftable=operation!=0&&operation!=OP_MULTI&&(original!=null||originalOverlay!=null);
            if(liftable&&e.getActionMasked()==MotionEvent.ACTION_MOVE
                    &&Math.max(xDistance,yDistance)<a.dp(14)
                    &&Math.max(xDistance,yDistance)<1.6f*Math.min(xDistance,yDistance))return true;
            moved=true;vertical=yDistance>xDistance;
            // Resolve direction before the long-press gate. Even a short clip whose edges
            // occupy its entire width can be lifted vertically, without trimming or snapping.
            if(vertical&&liftable){
                Row source=rowAt(downY);
                if(source!=null){
                    verticalBody=true;reorderFrom=rows.indexOf(source);reorderTo=-1;
                    operation=0;pendingClip=-1;pendingOverlay=-1;pendingDelta=0;guide=-1;
                }
            }
            // A horizontal swipe still scrubs. Hold before dragging horizontally to move in time.
            boolean mouse=(e.getSource()&android.view.InputDevice.SOURCE_MOUSE)==android.view.InputDevice.SOURCE_MOUSE;
            if(!mouse&&(operation==OP_MOVE||operation==OP_OV_MOVE||operation==OP_MULTI)&&e.getEventTime()-downTime<ViewConfiguration.getLongPressTimeout()){
                operation=vertical?0:OP_SCRUB;pendingClip=-1;pendingOverlay=-1;
            }
            if(pendingClip>=0){a.selectClip(pendingClip,false);pendingClip=-1;}if(pendingOverlay>=0){a.selectOverlay(pendingOverlay);pendingOverlay=-1;}}
        if(movingMarker!=null){markerTime=QuickInsertion.snapped(Math.max(0,time(e.getX())),a.project.frameRate);invalidate();return true;}
        if(operation==OP_SCRUB){scrub(e);lastRawX=e.getRawX();lastRawY=e.getRawY();return true;}
        if(reorderFrom>=0){lastRawX=e.getRawX();lastRawY=e.getRawY();updateReorderTarget(e.getY());updateReorderScroll();invalidate();return true;}
        if(headerZone>=0){((ScrollView)a.timelineScroll.getParent()).scrollBy(0,Math.round(-dy));lastRawX=e.getRawX();lastRawY=e.getRawY();return true;}
        if(operation!=0){lastEventX=e.getX();lastEventY=e.getY();lastEventScroll=a.timelineScroll.getScrollX();updateDrag();updateAutoScroll();return true;}
        // Empty space: drag to scroll the timeline (horizontal) or the layer list (vertical).
        if(vertical)((ScrollView)a.timelineScroll.getParent()).scrollBy(0,Math.round(-dy));
        else{operation=OP_SCRUB;scrub(e);}
        lastRawX=e.getRawX();lastRawY=e.getRawY();return true;
    }
    /** The finger's content x: the last event position plus any auto-scroll since that event. */
    private float contentX(){return lastEventX+(a.timelineScroll.getScrollX()-lastEventScroll);}
    private void updateDrag(){
        float xx=contentX();EditProject p=a.project;long tol=Math.round(a.dp(8)*1000/timelineScale());
        pendingDelta=time(xx)-time(downX);guide=-1;
        if(operation==OP_MULTI){long earliest=Long.MAX_VALUE;List<EditProject.Placement> placed=p.placements();for(int i:a.multiClips)earliest=Math.min(earliest,placed.get(i).startMs);for(int i:a.multiOverlays)earliest=Math.min(earliest,p.overlays.get(i).startMs);
            if(a.snapping){long snapped=TimelineEdits.snap(p,-1,earliest+pendingDelta,tol);if(snapped!=earliest+pendingDelta)guide=snapped;pendingDelta=snapped-earliest;}pendingDelta=Math.max(-earliest,pendingDelta);invalidate();return;}
        if(operation>=OP_OV_START){long anchor=operation==OP_OV_END?originalOverlay.endMs:originalOverlay.startMs;if(a.snapping){long snapped=TimelineEdits.snap(p,-1,anchor+pendingDelta,tol);if(snapped!=anchor+pendingDelta)guide=snapped;pendingDelta=snapped-anchor;}
            long before=pendingDelta;pendingDelta=Math.max(operation==OP_OV_END?originalOverlay.startMs+EditProject.MIN_CLIP_MS-originalOverlay.endMs:-originalOverlay.startMs,pendingDelta);if(operation==OP_OV_START)pendingDelta=Math.min(originalOverlay.endMs-originalOverlay.startMs-EditProject.MIN_CLIP_MS,pendingDelta);if(pendingDelta!=before)guide=-1;invalidate();return;}
        int self=original.index;long anchor=operation==OP_TRIM_END?original.endMs:original.startMs,desired=anchor+pendingDelta;
        if(a.snapping){long snapped=TimelineEdits.snap(p,self,desired,tol);if(snapped==desired&&operation==OP_MOVE){long end=original.endMs+pendingDelta,endSnap=TimelineEdits.snap(p,self,end,tol);if(endSnap!=end){snapped=desired+endSnap-end;guide=endSnap;}}else if(snapped!=desired)guide=snapped;pendingDelta=snapped-anchor;}
        long before=pendingDelta;EditProject.Clip c=original.clip;
        // Pictures extend freely; video and audio stop at their source unless speed is changed explicitly.
        if(operation==OP_TRIM_START){long min=c.image?-7_200_000_000L:Math.round(-c.inMs/c.speed);if(c.track>0)min=Math.max(min,-original.startMs);pendingDelta=Math.max(min,Math.min(c.durationMs()-EditProject.MIN_CLIP_MS,pendingDelta));}
        if(operation==OP_TRIM_END)pendingDelta=Math.max(EditProject.MIN_CLIP_MS-c.durationMs(),Math.min(c.image?7_200_000_000L-c.outMs:Math.round((c.sourceDurationMs-c.outMs)/c.speed),pendingDelta));
        if(operation==OP_MOVE)pendingDelta=Math.max(-original.startMs,pendingDelta);
        if(pendingDelta!=before)guide=-1;invalidate();
    }
    /** Dragging near a viewport edge keeps scrolling so long moves and trims are possible. */
    private void updateAutoScroll(){
        float local=lastEventX-lastEventScroll,edge=a.dp(36);
        int direction=local<edge+headerWidth()?-1:local>viewport()-edge?1:0;
        if(direction!=autoDirection){autoDirection=direction;removeCallbacks(autoScroll);if(direction!=0)postOnAnimation(autoScroll);}
    }
    private void autoScrollStep(){
        if(autoDirection==0||operation==0)return;int before=a.timelineScroll.getScrollX();a.seek(a.project.playheadMs+Math.round(autoDirection*a.dp(8)/timelineScale()*1000));
        if(a.timelineScroll.getScrollX()==before){autoDirection=0;return;}
        updateDrag();postOnAnimation(autoScroll);
    }
    private void scrub(MotionEvent e){a.seek(downPlayhead+Math.round((downRawX-e.getRawX())/timelineScale()*1000));}
    private void updateReorderTarget(float y){
        rows();Row target=rowAt(y);reorderTo=-1;
        if(reorderFrom<0||reorderFrom>=rows.size()||target==null||target.kind==2)return;
        Row source=rows.get(reorderFrom);
        if(target==source||!currentDrag())return;
        if(verticalBody&&original!=null){
            if(target.kind==0&&LayerOrder.clipMoveReason(a.project,original.index,target.index)==null)
                reorderTo=rows.indexOf(target);
        }else if(verticalBody&&originalOverlay!=null&&target.kind==1&&TextRows.canJoin(a.project,hitOverlay,target.index)){
            reorderTo=rows.indexOf(target);
        }else if(verticalBody&&source.textClips!=null){
            // Moving a single joined title must never drag its neighbors along.
            if(target.kind==0&&target.index>0&&!EditProject.audioTrack(target.index)
                    &&!a.project.tracks[target.index].locked&&a.trackEmpty(target.index))
                reorderTo=rows.indexOf(target);
        }else if(LayerOrderController.canReorder(a,new int[]{source.kind,source.index},new int[]{target.kind,target.index}))
            reorderTo=rows.indexOf(target);
    }
    boolean currentDrag(){
        return a.project==dragDocument&&a.editRevision==dragRevision&&LayerOrderController.available(a);
    }
    private void finishReorder(MotionEvent e,boolean longPress){
        if(moved)updateReorderTarget(e.getY());
        boolean dragged=moved,body=verticalBody,valid=currentDrag();
        Row source=reorderFrom<rows.size()?rows.get(reorderFrom):null;
        Row target=reorderTo>=0&&reorderTo<rows.size()?rows.get(reorderTo):null;
        Row under=rowAt(e.getY());
        EditProject.Placement clip=original;
        int draggedOverlay=body&&originalOverlay!=null?hitOverlay:-1;
        reset();
        if(!valid||source==null)return;
        if(!dragged){
            if(longPress)headerTap(source,2,true);
            else a.tell("Drag the ≡ handle up or down to reorder layers.");
            return;
        }
        if(target==null){
            if(under==source)return;
            if(draggedOverlay>=0&&originalOverlay.isText()&&originalOverlay.group==null){
                a.tell(source.textClips==null?"Drag onto another unlocked text row to share it without overlapping."
                        :"Choose a free time in another text row or drop on an empty video row to separate this title.");
                return;
            }
            String reason=body&&clip!=null&&under!=null&&under.kind==0
                    ?LayerOrder.clipMoveReason(a.project,clip.index,under.index):null;
            a.tell(reason!=null?reason:source.kind==1?"Drop on an unlocked text, shape or image layer.":"Drop on an unlocked compatible layer.");
            return;
        }
        // A closed phone drawer should stay closed even when the edit changes the selected index.
        boolean hidden=a.mobile!=null&&a.mobile.sheet!=null&&a.mobile.sheet.getVisibility()!=View.VISIBLE;
        if(body){
            // Delay selection until the drop. Opening a phone sheet mid-drag hides lower lanes.
            if(clip!=null&&a.clip()!=clip.clip)a.selectClip(clip.index,false);
            else if(draggedOverlay>=0&&a.selectedOverlay!=draggedOverlay)a.selectOverlay(draggedOverlay);
        }
        if(body&&clip!=null)LayerOrderController.moveClip(a,clip.index,target.index);
        else if(draggedOverlay>=0&&source.textClips!=null&&target.kind==0){
            a.edit("Text moved to its own row",()->{
                EditProject.Overlay text=a.project.overlays.get(draggedOverlay);
                if(text!=originalOverlay||text.locked||a.project.tracks[target.index].locked||!a.trackEmpty(target.index))
                    throw new IllegalStateException("Choose an empty unlocked row.");
                text.textRow=null;
            });
        }else if(draggedOverlay>=0&&target.kind==1&&TextRows.canJoin(a.project,draggedOverlay,target.index))
            LayerOrderController.joinText(a,draggedOverlay,target.index);
        else LayerOrderController.reorder(a,new int[]{source.kind,source.index},new int[]{target.kind,target.index});
        if(hidden&&a.mobile!=null)a.mobile.dismiss();
    }
    private void updateReorderScroll(){
        ScrollView scroll=(ScrollView)a.timelineScroll.getParent();int[] location=new int[2];scroll.getLocationOnScreen(location);
        float y=lastRawY-location[1];int available=scroll.getHeight();
        if(a.mobile!=null&&a.mobile.sheet!=null&&a.mobile.sheet.getVisibility()==View.VISIBLE){
            int[] sheet=new int[2];a.mobile.sheet.getLocationOnScreen(sheet);
            available=Math.max(1,Math.min(available,sheet[1]-location[1]));
        }
        int edge=Math.min(a.dp(32),available/3);
        int direction=y<edge?-1:y>available-edge?1:0;
        if(direction!=reorderDirection){reorderDirection=direction;removeCallbacks(reorderScroll);if(direction!=0)postOnAnimation(reorderScroll);}
    }
    private void reorderScrollStep(){
        if(reorderFrom<0||reorderDirection==0)return;
        ScrollView scroll=(ScrollView)a.timelineScroll.getParent();int before=scroll.getScrollY();scroll.scrollBy(0,reorderDirection*a.dp(5));
        if(scroll.getScrollY()==before){reorderDirection=0;return;}
        int[] location=new int[2];getLocationOnScreen(location);updateReorderTarget(lastRawY-location[1]);invalidate();postOnAnimation(reorderScroll);
    }
    private void stopAutoScroll(){autoDirection=0;reorderDirection=0;removeCallbacks(autoScroll);removeCallbacks(reorderScroll);}
    private boolean up(MotionEvent e){
        if(suppressClick||pinching){reset();return true;}
        // A coalesced hold-drag may deliver only DOWN and UP. Never turn it into a marker.
        if(!moved&&marquee.armed()&&Math.hypot(e.getRawX()-downRawX,e.getRawY()-lastRawY)>a.dp(6))move(e);
        if(marquee.active()){marquee.finish(e);reset();return true;}
        // A fast drag can end before Android dispatches another MOVE. Resolve
        // the last row on UP, but never promote a cancelled gesture to an edit.
        if(!moved&&(reorderFrom>=0||original!=null||originalOverlay!=null)
                &&Math.abs(e.getRawY()-lastRawY)>Math.max(a.dp(6),Math.abs(e.getRawX()-downRawX)))
            move(e);
        stopAutoScroll();boolean longPress=e.getEventTime()-downTime>=ViewConfiguration.getLongPressTimeout();
        if(movingMarker!=null){EditProject.Landmark marker=movingMarker;long target=markerTime;boolean changed=moved&&target!=marker.timeMs;reset();if(changed&&a.editable()){for(EditProject.Landmark other:a.project.landmarks)if(other!=marker&&QuickInsertion.frame(other.timeMs,a.project.frameRate)==QuickInsertion.frame(target,a.project.frameRate)){a.tell("A marker already occupies this frame.");return true;}a.edit("Marker moved",()->marker.timeMs=target);}else{a.selectedMarkerId=marker.id;if(longPress)LandmarkControls.edit(a,marker);else a.seek(marker.timeMs);}return true;}
        if(operation==OP_SCRUB){
            if(moved)scrub(e);
            else if(downY<a.dp(RULER_DP)){
                EditProject.Landmark hit=null;for(EditProject.Landmark m:a.project.landmarks)if(Math.abs(x(m.timeMs)-downX)<=a.dp(12)){hit=m;break;}
                if(hit!=null){a.pausePlayback();a.seek(hit.timeMs);if(longPress)LandmarkControls.edit(a,hit);}else a.seek(Math.max(0,time(downX)));
            }
            else if(downY>=a.dp(RULER_DP)){if(hitClip>=0)a.selectClip(hitClip,false);else if(hitOverlay>=0)a.selectOverlay(hitOverlay);}
            reset();performClick();return true;
        }
        if(reorderFrom>=0){finishReorder(e,longPress);return true;}
        if(headerZone>=0&&!moved){Row r=rowAt(downY);int zone=headerZone;reset();if(r!=null)headerTap(r,zone,longPress);return true;}
        if(!pinching&&operation!=0&&moved&&(pendingDelta!=0||operation==OP_MOVE&&targetTrack()!=original.clip.track))commit();
        else if(!pinching&&!moved){
            boolean multi=longPress||(e.getMetaState()&(KeyEvent.META_CTRL_ON|KeyEvent.META_SHIFT_ON))!=0;
            if(hitClip>=0){if(multi)a.toggleMulti(hitClip,-1);else a.selectClip(hitClip,false);}
            else if(hitOverlay>=0){if(multi)a.toggleMulti(-1,hitOverlay);else a.selectOverlay(hitOverlay);}
            else if(longPress)a.toggleMarkerAt(time(downX));
            else a.deselect();
            performClick();
        }
        reset();return true;
    }
    private void headerTap(Row r,int zone,boolean longPress){
        int[] row={r.kind,r.index};
        if(longPress){String name=a.rowName(row);new com.blackice.bc1.TraceDialogBuilder(a).setTitle(name).setItems(new String[]{"Toggle visibility / mute","Lock / unlock","Select layer","Rename layer","Layer management","Move Layer Up","Move Layer Down"},(d,i)->{if(i<2)a.rowFlag(row,i==0?"hide":"lock");else if(i==3)a.renameRow(row);else if(i==4){a.tab=3;if(a.mobile!=null)a.mobile.dismissed=false;a.renderInspector();}else if(i>=5)LayerOrderController.moveRow(a,row,i==5);else if(r.kind==1)a.selectOverlay(r.index);else for(int n=0;n<a.project.clips.size();n++)if(a.project.clips.get(n).track==r.index){a.selectClip(n,false);break;}}).show();return;}
        if(zone==3){
            a.tell(r.kind==0&&r.index==0?"Drag an individual clip onto an empty visual lane.":"Unlock adjacent layers to change their order.");
            return;
        }
        a.rowFlag(row,"hide");
    }
    private void commit(){
        int op=operation;long delta=pendingDelta;EditProject.Placement origin=original;EditProject.Overlay ov=originalOverlay;int track=op==OP_MOVE?targetTrack():-1;
        if(op==OP_MULTI){
            if(currentDrag()&&a.layerEditable()){
                List<Integer> clips=a.selectedClips(),overlays=a.selectedOverlays();
                a.edit("Layers moved",()->MarqueeMove.move(a.project,clips,overlays,delta));
            }
            return;
        }
        a.edit(op==OP_MOVE?(track!=origin.clip.track?"Moved to "+a.project.tracks[track].name:"Clip moved"):op==OP_OV_MOVE?"Layer moved":"Trim applied",()->{
            if(op>=OP_OV_START){if(op==OP_OV_START){ov.trimKeys(delta);}if(op==OP_OV_START||op==OP_OV_MOVE)ov.startMs+=delta;if(op==OP_OV_END||op==OP_OV_MOVE)ov.endMs+=delta;}
            else if(op<OP_MOVE)TimelineEdits.edge(a.project,a.selected,op==OP_TRIM_START,delta);
            else a.selected=TimelineEdits.place(a.project,origin.index,track,origin.startMs+delta);
        });
    }
    private void reset(){marquee.cancel();stopAutoScroll();verticalBody=false;dragDocument=null;movingMarker=null;operation=0;guide=-1;pendingDelta=0;pinching=false;headerZone=-1;reorderFrom=-1;reorderTo=-1;pendingClip=-1;pendingOverlay=-1;getParent().requestDisallowInterceptTouchEvent(false);invalidate();}
    @Override public boolean performClick(){super.performClick();return true;}

    // ---- Media dropped from Project Media ------------------------------------------------------------
    @Override public boolean onDragEvent(DragEvent e){
        Object payload=e.getLocalState();
        if(payload instanceof LandmarkControls.Drag){boolean valid=((LandmarkControls.Drag)payload).project.equals(a.project.id)&&!a.uiLocked;
          if(e.getAction()==DragEvent.ACTION_DRAG_STARTED)return valid;
          if(!valid)return false;
          if(e.getAction()==DragEvent.ACTION_DRAG_EXITED||e.getAction()==DragEvent.ACTION_DRAG_ENDED){markerDrop=false;invalidate();return true;}
          markerDrop=e.getY()>=0&&e.getY()<a.dp(RULER_DP)&&!inHeader(e.getX());markerTime=QuickInsertion.snapped(Math.max(0,time(e.getX())),a.project.frameRate);
          if(e.getAction()==DragEvent.ACTION_DROP){if(markerDrop)LandmarkControls.add(a,markerTime);markerDrop=false;}invalidate();return true;
        }
        boolean shape=payload instanceof ShapeCatalog.Drag;
        boolean valid=payload instanceof EditProject.Clip||shape&&((ShapeCatalog.Drag)payload).projectId.equals(a.project.id);
        if(e.getAction()==DragEvent.ACTION_DRAG_STARTED){if(shape)android.util.Log.i("ShapeDrag","timeline accepts start="+(valid&&!a.uiLocked));return valid&&!a.uiLocked;}
        if(e.getAction()==DragEvent.ACTION_DRAG_EXITED||e.getAction()==DragEvent.ACTION_DRAG_ENDED){if(shape&&e.getAction()==DragEvent.ACTION_DRAG_ENDED)android.util.Log.i("ShapeDrag","native drag result="+e.getResult());clearDrop();return true;}
        if(!valid||a.uiLocked)return false;
        switch(e.getAction()){
            case DragEvent.ACTION_DRAG_ENTERED:case DragEvent.ACTION_DRAG_LOCATION:case DragEvent.ACTION_DROP:{
                rows();long start=Math.max(0,time(e.getX()));
                if(a.snapping)start=TimelineEdits.snap(a.project,-1,start,Math.round(a.dp(8)*1000/timelineScale()));
                dropStart=start;
                if(shape){dropShape=(ShapeCatalog.Drag)payload;Row row=rowAt(e.getY());boolean audio=row!=null&&(row.kind==2||row.kind==0&&EditProject.audioTrack(row.index));
                    dropShapeIndex=audio?-1:row!=null&&row.kind==1?row.index+1:a.project.overlays.size();dropShapeY=row==null?a.dp(RULER_DP):row.top;
                }else{dropAsset=(EditProject.Clip)payload;dropTrack=dropTrackFor(dropAsset,e.getY(),start);}
                if(e.getAction()==DragEvent.ACTION_DROP){int track=dropTrack,index=dropShapeIndex;clearDrop();
                    if(shape){android.util.Log.i("ShapeDrag","timeline drop row="+index+" timeMs="+start);if(index>=0)a.addShapeAt(((ShapeCatalog.Drag)payload).shape,start,index);else{a.tell("Drop shapes on a visual row, above the audio tracks.");return false;}}
                    else if(track>=0)a.dropMedia((EditProject.Clip)payload,track,start);return true;
                }
                float local=e.getX()-a.timelineScroll.getScrollX();if(local>viewport()-a.dp(40))a.timelineScroll.scrollBy(a.dp(10),0);else if(local<headerWidth()+a.dp(20))a.timelineScroll.scrollBy(-a.dp(10),0);
                invalidate();return true;
            }
            default:return true;
        }
    }
    private void clearDrop(){dropAsset=null;dropShape=null;dropShapeIndex=-1;dropTrack=-1;invalidate();}
    @Override public boolean onGenericMotionEvent(MotionEvent event){
        if(event.getAction()==MotionEvent.ACTION_SCROLL){float wheel=event.getAxisValue(MotionEvent.AXIS_VSCROLL),horizontal=event.getAxisValue(MotionEvent.AXIS_HSCROLL);
            if((event.getMetaState()&KeyEvent.META_CTRL_ON)!=0){a.zoomTimeline(wheel>0?1.2f:1/1.2f,event.getX()-a.timelineScroll.getScrollX());return true;}
            boolean sideways=(event.getMetaState()&KeyEvent.META_SHIFT_ON)!=0||horizontal!=0||contentHeight()<=((View)a.timelineScroll.getParent()).getHeight();
            if(sideways){float amount=horizontal!=0?horizontal:wheel;a.pausePlayback();a.seek(a.project.playheadMs-Math.round(amount*a.dp(70)/timelineScale()*1000));}
            else((ScrollView)a.timelineScroll.getParent()).smoothScrollBy(0,Math.round(-wheel*rowHeight()));
            return true;}
        return super.onGenericMotionEvent(event);
    }
}
