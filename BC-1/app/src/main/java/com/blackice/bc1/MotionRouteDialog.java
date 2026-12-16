package com.blackice.bc1;

import android.app.AlertDialog;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import com.blackice.bc1.editor.*;
import java.util.*;

/** Native point editor. The draft is detached; Cancel never changes the project. */
final class MotionRouteDialog {
    private MotionRouteDialog(){}
    static void open(EditorActivity a,EditProject.Overlay existing){
        if(!a.editable()||existing!=null&&!a.layerEditable())return;
        if(existing==null&&a.project.regularOverlayCount()>=20){a.tell("Delete a graphic layer before adding another route.");return;}
        a.pausePlayback();
        LinearLayout content=a.form();
        TextView help=a.note("Tap to add a point. Drag a point to reshape. The green outline is your route; Save applies the changes.");content.addView(help);
        RoutePad pad=new RoutePad(a,existing);
        int height=Math.min(360,Math.max(170,a.getResources().getConfiguration().screenHeightDp/2));
        content.addView(pad,new LinearLayout.LayoutParams(-1,a.dp(height)));
        TextView count=a.note("");content.addView(count);pad.status=()->count.setText(pad.points.size()+" points · selected "+(pad.selected<0?"none":pad.selected+1));pad.status.run();
        LinearLayout buttons=a.row();
        TextView remove=a.button("Remove point",v->pad.remove()),reset=a.button("Clear draft",v->pad.clear());
        buttons.addView(remove,new LinearLayout.LayoutParams(0,a.dp(48),1));buttons.addView(reset,new LinearLayout.LayoutParams(0,a.dp(48),1));content.addView(buttons);
        CheckBox closed=new CheckBox(a),filled=new CheckBox(a),arrow=new CheckBox(a);
        closed.setText("Close path");filled.setText("Fill closed path");arrow.setText("Arrow tip");
        for(CheckBox box:new CheckBox[]{closed,filled,arrow}){box.setTextColor(EditorActivity.TEXT);content.addView(box);}
        closed.setChecked(pad.draft.routeClosed);filled.setChecked(pad.draft.routeFilled);arrow.setChecked(pad.draft.routeArrow);
        closed.setOnCheckedChangeListener((b,on)->{pad.draft.routeClosed=on;if(!on)filled.setChecked(false);pad.invalidate();});
        filled.setOnCheckedChangeListener((b,on)->{if(on)closed.setChecked(true);pad.draft.routeFilled=on;pad.invalidate();});
        arrow.setOnCheckedChangeListener((b,on)->{pad.draft.routeArrow=on;pad.invalidate();});
        ScrollView scroll=new ScrollView(a);scroll.addView(content);
        AlertDialog dialog=new TraceDialogBuilder(a).setTitle(existing==null?"Draw a motion route":"Edit route points").setView(scroll).setPositiveButton("Save route",null).setNegativeButton("Cancel",null).create();
        dialog.setOnShowListener(d->{dialog.getWindow().setLayout(Math.min(a.getResources().getDisplayMetrics().widthPixels-a.dp(24),a.dp(850)),-2);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            if(!a.editable()||existing!=null&&!a.layerEditable())return;
            try{float[] points=pad.array();MotionPath.validatePoints(points,closed.isChecked());if(closed.isChecked()&&points.length<6)throw new IllegalArgumentException("A closed path needs at least three points.");
                if(existing==null){if(a.project.regularOverlayCount()>=20)throw new IllegalArgumentException("This demo supports 20 graphic layers.");long end=Math.max(6000,a.project.durationMs()),start=a.project.playheadMs;if(end-start<EditProject.MIN_CLIP_MS)start=0;
                    EditProject.Overlay route=MotionPath.create(points,start,end);route.name="Route "+(a.project.overlays.size()+1);route.color=0xFFB5EF76;route.routeClosed=closed.isChecked();route.routeFilled=filled.isChecked();route.routeArrow=arrow.isChecked();
                    a.edit("Editable route added",()->{a.project.overlays.add(route);a.selected=-1;a.selectedOverlay=a.project.overlays.size()-1;a.multiClips.clear();a.multiOverlays.clear();a.tab=1;a.panels.reset();});
                }else{
                    if(a.overlay()!=existing)throw new IllegalArgumentException("Select the route again before editing it.");
                    a.edit("Route points updated",()->{existing.routePoints=points.clone();existing.routeClosed=closed.isChecked();existing.routeFilled=filled.isChecked();existing.routeArrow=arrow.isChecked();});
                }
                dialog.dismiss();
            }catch(Exception error){Toast.makeText(a,error.getMessage()==null?"Add at least two different points.":error.getMessage(),Toast.LENGTH_LONG).show();}
        });});
        dialog.setOnDismissListener(d->pad.release());dialog.show();
    }
    static final class RoutePad extends View {
        final EditorActivity a;final EditProject.Overlay draft;final List<float[]> points=new ArrayList<>();
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);final OverlayPainter painter;
        final int width,height;final RectF area=new RectF();final Matrix placement=new Matrix();
        Bitmap backdrop;int selected=-1;boolean dragging;Runnable status=()->{};
        final long local;final TransformMath.Transform world;
        RoutePad(EditorActivity activity,EditProject.Overlay original){
            super(activity);a=activity;setContentDescription("Route drawing canvas");setFocusable(true);
            int[] size=a.project.canvasSize(540);width=size[0];height=size[1];
            draft=original==null?MotionPath.create(new float[]{-.5f,0,.5f,0},0,6000):original.copy();
            if(original==null){draft.name="Route";draft.routeArrow=true;draft.color=0xFFB5EF76;}else for(int i=0;i<original.routePoints.length;i+=2)points.add(new float[]{original.routePoints[i],original.routePoints[i+1]});
            local=original==null?0:Math.max(0,Math.min(original.endMs-original.startMs,a.project.playheadMs-original.startMs));
            draft.routeProgress=1;draft.motion.curves.get(Motion.DRAW_PROGRESS).clear();draft.opacity=1;draft.motion.curves.get(Motion.OPACITY).clear();
            ParentTransforms parents=new ParentTransforms(a.project);world=original==null?TransformMath.of(draft,local):parents.effective(original,a.project.playheadMs).copy();
            painter=new OverlayPainter(a);
            backdrop=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(backdrop);c.drawColor(0xFF10252C);
            long now=a.project.playheadMs;boolean solo=false;for(EditProject.Overlay o:a.project.overlays)if(o.solo&&!o.hidden)solo=true;
            for(EditProject.Overlay o:a.project.overlays){if(o==original||o.hidden||solo&&!o.solo||now<o.startMs||now>=o.endMs)continue;try{painter.draw(c,width,height,o,now-o.startMs,parents.effective(o,now));}catch(Exception ignored){/* A missing media item does not prevent drawing a new path. */}}
        }
        float[] array(){float[] result=new float[points.size()*2];for(int i=0;i<points.size();i++){result[2*i]=points.get(i)[0];result[2*i+1]=points.get(i)[1];}return result;}
        void remove(){if(selected>=0&&selected<points.size())points.remove(selected);else if(!points.isEmpty())points.remove(points.size()-1);selected=Math.min(selected,points.size()-1);invalidate();status.run();}
        void clear(){points.clear();selected=-1;invalidate();status.run();}
        void release(){painter.release();if(backdrop!=null){backdrop.recycle();backdrop=null;}}
        private void geometry(){float margin=a.dp(8),w=Math.max(1,getWidth()-margin*2),h=Math.max(1,getHeight()-margin*2),s=Math.min(w/width,h/height);area.set((getWidth()-width*s)/2,(getHeight()-height*s)/2,(getWidth()+width*s)/2,(getHeight()+height*s)/2);placement.set(LayerGeometry.canvasMatrix(world,width,height));}
        @Override protected void onDraw(Canvas canvas){
            geometry();canvas.drawColor(EditorActivity.BG);paint.setColor(0xFF213D48);canvas.drawRect(area,paint);
            if(backdrop!=null)canvas.drawBitmap(backdrop,null,area,paint);
            canvas.save();canvas.clipRect(area);canvas.translate(area.left,area.top);canvas.scale(area.width()/width,area.height()/height);
            if(points.size()>=2){draft.routePoints=array();try{painter.draw(canvas,width,height,draft,local,world);}catch(Exception ignored){}}
            canvas.restore();paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(a.dp(1));paint.setColor(EditorActivity.CYAN);canvas.drawRect(area,paint);paint.setStyle(Paint.Style.FILL);
            for(int i=0;i<points.size();i++){float[] p=viewPoint(points.get(i));paint.setColor(i==selected?0xFFFFFFFF:EditorActivity.CYAN);canvas.drawCircle(p[0],p[1],a.dp(7),paint);paint.setColor(0xFF10252C);canvas.drawCircle(p[0],p[1],a.dp(3),paint);}
            if(points.isEmpty()){paint.setColor(Color.WHITE);paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize(a.dp(15));canvas.drawText("Tap to place the first point",getWidth()/2f,getHeight()/2f,paint);paint.setTextAlign(Paint.Align.LEFT);}
        }
        private float[] viewPoint(float[] point){float[] p={point[0]*width/2,-point[1]*height/2};placement.mapPoints(p);p[0]=area.left+p[0]*area.width()/width;p[1]=area.top+p[1]*area.height()/height;return p;}
        private float[] localPoint(float x,float y){float[] p={(x-area.left)*width/area.width(),(y-area.top)*height/area.height()};Matrix inverse=new Matrix();if(!placement.invert(inverse))return new float[]{0,0};inverse.mapPoints(p);return new float[]{Math.max(-1,Math.min(1,p[0]*2/width)),Math.max(-1,Math.min(1,-p[1]*2/height))};}
        @Override public boolean onTouchEvent(android.view.MotionEvent e){
            geometry();int action=e.getActionMasked();
            if(action==android.view.MotionEvent.ACTION_DOWN){if(!area.contains(e.getX(),e.getY()))return false;getParent().requestDisallowInterceptTouchEvent(true);selected=-1;float best=a.dp(22);
                for(int i=0;i<points.size();i++){float[] p=viewPoint(points.get(i));float distance=(float)Math.hypot(p[0]-e.getX(),p[1]-e.getY());if(distance<best){selected=i;best=distance;}}
                if(selected<0){if(points.size()>=512){a.tell("A route can have up to 512 points.");return true;}points.add(localPoint(e.getX(),e.getY()));selected=points.size()-1;}
                dragging=true;invalidate();status.run();return true;
            }
            if(action==android.view.MotionEvent.ACTION_MOVE&&dragging&&selected>=0){points.set(selected,localPoint(e.getX(),e.getY()));invalidate();return true;}
            if(action==android.view.MotionEvent.ACTION_UP||action==android.view.MotionEvent.ACTION_CANCEL){dragging=false;getParent().requestDisallowInterceptTouchEvent(false);performClick();return true;}
            return dragging;
        }
        @Override public boolean performClick(){super.performClick();return true;}
    }
}
