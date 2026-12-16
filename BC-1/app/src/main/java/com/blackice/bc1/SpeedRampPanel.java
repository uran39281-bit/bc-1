package com.blackice.bc1;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;
import android.widget.TextView;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.SpeedRamp;
import com.blackice.bc1.menu.RulerView;
import java.util.Locale;

/** Both playback layouts use this dialog. Ruler gestures change only the draft until Apply. */
final class SpeedRampPanel {
    private static final String[] SHAPES={"Linear","Ease in","Ease out","Ease in and out"};
    private final EditorActivity a;
    private final BlackIceDialog shell;
    private final EditProject.Clip source;
    private final TextView startLabel,endLabel,shape,summary,apply;
    private final View graph;
    private float start,end;
    private int curve=SpeedRamp.Curve.EASE_IN_OUT.ordinal();
    private SpeedRamp.Plan plan;

    static void show(EditorActivity a) {
        if(!a.layerEditable()) return;
        if(a.multiCount()>1 || a.clip()==null) { a.tell("Select one clip."); return; }
        new SpeedRampPanel(a,a.clip()).shell.show();
    }

    private SpeedRampPanel(EditorActivity a,EditProject.Clip source) {
        this.a=a; this.source=source;
        start=source.speed; end=start<=2?start*2:start/2;
        shell=new BlackIceDialog(a,"Speed ramp","Speed","Build a ramp with editable clip segments.");
        graph=new View(a) {
            final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas canvas) {
                if(plan==null) return;
                float width=getWidth()/(float)plan.size();
                float scale=(getHeight()-a.dp(4))/Math.max(start,end);
                paint.setColor(EditorActivity.CYAN);
                for(int i=0;i<plan.size();i++) {
                    canvas.drawRect(i*width,getHeight()-scale*plan.speed(i),(i+1)*width-a.dp(2),getHeight(),paint);
                }
            }
        };
        shell.content.addView(graph,-1,a.dp(64));
        summary=a.note(""); shell.content.addView(summary);
        shape=BlackIceDialog.action(a,"Curve",false,this::pickCurve);
        shell.content.addView(shape);
        startLabel=addRuler(true); endLabel=addRuler(false);
        shell.content.addView(a.note(source.track==0
            ?"Later clips on Main follow the new duration. Undo restores the original clip in one step."
            :"Other clips stay in place. Undo restores the original clip in one step."));
        shell.footer("Cancel",false,shell.dialog::dismiss);
        apply=shell.footer("Apply ramp",true,this::commit);
        refresh();
    }

    private TextView addRuler(boolean first) {
        TextView label=BlackIceDialog.text(a,"",14,true);
        shell.content.addView(label);
        RulerView ruler=new RulerView(a,first?"Starting speed":"Ending speed",.25,4,.05,new RulerView.Binding() {
            private float before;
            public double value() { return first?start:end; }
            public void begin() { before=(float)value(); }
            public void preview(double value) { change(Math.round(value*100)/100f); }
            public void commit() {}
            public void cancel() { change(before); }
            private void change(float v) { if(first) start=v; else end=v; refresh(); }
        });
        shell.content.addView(ruler,-1,-2);
        return label;
    }

    private void pickCurve() {
        BlackIceDialog.choices(a,"Ramp curve",SHAPES,curve,i->{curve=i; refresh();});
    }

    private void refresh() {
        startLabel.setText(String.format(Locale.US,"Start   %.2f×",start));
        endLabel.setText(String.format(Locale.US,"End   %.2f×",end));
        shape.setText("Curve   ·   "+SHAPES[curve]); shape.setContentDescription(shape.getText());
        try {
            plan=SpeedRamp.plan(a.project,a.selected,start,end,SpeedRamp.Curve.values()[curve]);
            summary.setText(String.format(Locale.US,"%d segments   ·   %.2f s → %.2f s",
                plan.size(),source.durationMs()/1000d,plan.durationMs/1000d));
        } catch(IllegalArgumentException e) {
            plan=null; summary.setText(e.getMessage());
        }
        EditorActivity.dim(apply,plan!=null);
        graph.invalidate();
    }

    private void commit() {
        if(plan==null || !a.layerEditable()) return;
        if(a.clip()!=source || a.multiCount()>1) { shell.dialog.dismiss(); a.tell("Select the clip again."); return; }
        a.edit("Speed ramp applied",()->SpeedRamp.apply(a.project,a.selected,start,end,SpeedRamp.Curve.values()[curve]));
        shell.dialog.dismiss();
    }
}
