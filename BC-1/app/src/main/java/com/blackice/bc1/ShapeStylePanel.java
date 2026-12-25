package com.blackice.bc1;

import android.graphics.*;
import android.view.*;
import android.widget.*;
import com.blackice.bc1.editor.*;
import com.blackice.bc1.menu.MenuPalette;
import java.util.List;
import java.util.Locale;

/** Quick shape changes keep the same overlay, effects, keyframes and undo history. */
final class ShapeStylePanel {
    private ShapeStylePanel() {}

    static void build(EditorActivity a, EditProject.Overlay o, List<Runnable> refresh) {
        LinearLayout shapes=a.column();
        shapes.setBackground(MenuPalette.surface(a,false));
        shapes.setPadding(a.dp(6),0,a.dp(6),a.dp(6));
        LinearLayout title=a.row();
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.addView(a.label(EditProject.SHAPES[o.shape],15,EditorActivity.TEXT,true),
                new LinearLayout.LayoutParams(0,-2,1));
        title.addView(a.button("All Shapes",v->{
            int[] ids=ShapeCatalog.ids();
            String[] names=new String[ids.length];
            for(int i=0;i<ids.length;i++)names[i]=EditProject.SHAPES[ids[i]];
            new TraceDialogBuilder(a).setTitle("Change shape").setItems(names,(d,index)->select(a,o,ids[index]))
                    .setNegativeButton("Cancel",null).show();
        }));
        TextView info=a.compactButton("ⓘ","About shape proportions",v->
                new TraceDialogBuilder(a).setTitle("Shape proportions")
                .setMessage("Shapes use a square area to keep their natural proportions. Link dimensions in Move & Transform to resize uniformly.")
                .setPositiveButton("OK",null).show());
        info.setTextSize(20);
        title.addView(info,new LinearLayout.LayoutParams(a.dp(48),a.dp(48)));
        shapes.addView(title);
        HorizontalScrollView strip=new HorizontalScrollView(a);
        strip.setFillViewport(true);
        LinearLayout quick=a.row();
        for(int id:ShapeCatalog.quickIds()){
            View icon=new View(a){
                final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
                @Override protected void onDraw(Canvas c){
                    float r=Math.min(getWidth(),getHeight())*.30f;
                    c.translate(getWidth()*.5f,getHeight()*.5f);
                    paint.setColor(isSelected()?BlackIceTheme.ICE:EditorActivity.TEXT);
                    c.drawPath(ShapePaths.create(id,r,1),paint);
                }
            };
            icon.setFocusable(true);
            icon.setContentDescription("Change shape to "+EditProject.SHAPES[id]);
            icon.setTooltipText(EditProject.SHAPES[id]);
            icon.setSelected(o.shape==id);
            icon.setBackground(MenuPalette.controlSurface(a,o.shape==id));
            icon.setForeground(MenuPalette.interaction(a));
            icon.setOnClickListener(v->select(a,o,id));
            quick.addView(icon,new LinearLayout.LayoutParams(a.dp(48),a.dp(52),1));
        }
        strip.addView(quick,new FrameLayout.LayoutParams(-1,-2));
        shapes.addView(strip);
        a.inspector.addView(shapes);
        LinearLayout links=a.row();
        links.setBaselineAligned(false);
        for(boolean border:new boolean[]{false,true}){
            String name=border?"Border & Shadow":"Color & Fill";
            LinearLayout card=a.column();
            card.setBackground(MenuPalette.surface(a,false));
            View.OnClickListener open=v->{if(a.overlay()==o)a.panels.category(name);};
            TextView text=a.button(name,open);
            text.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            text.setBackground(MenuPalette.interaction(a));
            card.addView(text,new LinearLayout.LayoutParams(-1,-2));
            LinearLayout summary=a.row();
            summary.setGravity(Gravity.CENTER_VERTICAL);
            summary.setPadding(a.dp(8),0,a.dp(4),a.dp(8));
            View sample=new View(a){
                final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
                @Override protected void onDraw(Canvas c){
                    long t=a.panels.motionTime();
                    paint.reset();paint.setAntiAlias(true);
                    if(border){
                        float w=LayerGeometry.borderWidth(o,t),s=LayerGeometry.shadow(o,t);
                        if(s>0){
                            paint.setColor(Color.argb(Math.round(180*s),0,0,0));
                            c.drawRect(getWidth()*.25f,getHeight()*.25f,getWidth(),getHeight(),paint);
                        }
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(a.dp(1)+w*getWidth()*.20f);
                        paint.setColor(w>0?o.borderColor:EditorActivity.MUTED);
                    }else if(o.fill!=null&&o.fill.gradient){
                        List<FillStyle.Stop> stops=o.fill.ordered(t);
                        int[] colors=new int[stops.size()];float[] pos=new float[stops.size()];
                        for(int i=0;i<stops.size();i++){
                            colors[i]=(int)stops.get(i).color.at(t);pos[i]=(float)stops.get(i).position.at(t);
                        }
                        double angle=Math.toRadians(o.fill.angle.at(t));
                        float x=getWidth()*.5f,y=getHeight()*.5f;
                        float dx=(float)Math.cos(angle)*x,dy=(float)Math.sin(angle)*y;
                        paint.setShader(new LinearGradient(x-dx,y-dy,x+dx,y+dy,colors,pos,Shader.TileMode.CLAMP));
                    }else paint.setColor(o.fill==null?o.color:(int)o.fill.solid.at(t));
                    float inset=border?a.dp(4):0;
                    c.drawRoundRect(inset,inset,getWidth()-inset,getHeight()-inset,a.dp(3),a.dp(3),paint);
                }
            };
            summary.addView(sample,new LinearLayout.LayoutParams(a.dp(26),a.dp(26)));
            TextView status=a.label("",11,EditorActivity.MUTED,false);
            status.setPadding(a.dp(4),0,0,0);
            summary.addView(status,new LinearLayout.LayoutParams(0,-2,1));
            summary.setOnClickListener(open);
            summary.setContentDescription("Open "+name+" preview");
            card.addView(summary);
            Runnable render=()->{
                if(a.overlay()!=o)return;
                long t=a.panels.motionTime();
                String detail;
                if(border){
                    float w=LayerGeometry.borderWidth(o,t),s=LayerGeometry.shadow(o,t);
                    detail=w<=0&&s<=0?"Both off":String.format(Locale.US,"%.1f%% / %.1f%%",100*w,100*s);
                }else if(o.fill!=null&&o.fill.gradient)detail="Gradient";
                else detail=FillColor.hex(o.fill==null?o.color:(int)o.fill.solid.at(t)).substring(0,7);
                if(!detail.contentEquals(status.getText()))status.setText(detail);
                sample.invalidate();
            };
            render.run();refresh.add(render);
            LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(0,-2,1);
            if(border)size.leftMargin=a.dp(6);
            links.addView(card,size);
        }
        LinearLayout.LayoutParams row=new LinearLayout.LayoutParams(-1,-2);
        row.topMargin=row.bottomMargin=a.dp(8);
        a.inspector.addView(links,row);
    }

    private static void select(EditorActivity a, EditProject.Overlay o, int id){
        if(a.overlay()==o&&o.shape!=id&&a.layerEditable())
            a.edit("Shape changed",()->{o.shape=id;o.text=EditProject.SHAPES[id];});
    }
}
