package com.blackice.bc1;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.text.InputFilter;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import com.blackice.bc1.editor.*;
import java.util.*;

/** The isolated demo's native motion workbench. Every command edits the real project model. */
final class MotionDemoPanel {
    private final EditorActivity a;
    private int property=Motion.X,easing=3;
    private int section=0,speed=1;
    private boolean advanced=false;
    private final Map<String,TextDraft> drafts=new HashMap<>();
    private static final class TextDraft {
        final String original,words;
        TextDraft(String original,String words){this.original=original;this.words=words;}
    }
    private EditText clock,value;
    private TextView keyStatus;
    private String renderedLayer;
    private LinearLayout renderedInto;
    private static final int[] PROPERTIES={Motion.X,Motion.Y,Motion.SCALE,Motion.ROTATION,Motion.OPACITY,Motion.DRAW_PROGRESS};
    private static final String[] LABELS={"X position (px)","Y position (px)","Width (%)","Rotation (degrees)","Opacity (%)","Draw progress (%)"};
    MotionDemoPanel(EditorActivity activity){a=activity;}
    static boolean enabled(Context context){return context.getPackageName().equals("com.blackice.bc1.motiondemo.simple");}
    static int initialSelection(EditProject project){
        for(int i=0;i<project.overlays.size();i++)if("Headline".equals(project.overlays.get(i).name))return i;
        for(int i=0;i<project.overlays.size();i++){EditProject.Overlay o=project.overlays.get(i);if(o.shape==0&&o.imageUri==null&&!o.adjustment&&!o.hidden&&project.playheadMs>=o.startMs&&project.playheadMs<o.endMs)return i;}
        return project.overlays.isEmpty()?-1:project.overlays.size()-1;
    }
    void open(){
        if(!enabled(a))return;
        section=0;advanced=false;
        a.tab=1;a.panels.reset();a.multiClips.clear();a.multiOverlays.clear();
        if(a.clip()!=null){a.selected=-1;a.selectedOverlay=initialSelection(a.project);}
        a.workspace.revealInspector();if(a.mobile!=null)a.mobile.dismissed=false;a.renderInspector();
    }
    void render(LinearLayout into){
        EditProject.Overlay o=a.overlay();
        String layer=o==null?null:o.id;
        if(!Objects.equals(renderedLayer,layer)){section=0;advanced=false;}
        renderedInto=into;renderedLayer=layer;clock=null;value=null;keyStatus=null;
        LinearLayout header=a.row();header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(a.label("MOTION LAB · DEMO",14,EditorActivity.CYAN,true),new LinearLayout.LayoutParams(0,a.dp(48),1));
        header.addView(button("Help",this::tutorial),new LinearLayout.LayoutParams(-2,a.dp(48)));into.addView(header);
        LinearLayout selection=a.row();
        TextView selected=button(o==null?"Choose a layer":"Layer: "+o.label(),this::chooseLayer);
        selected.setSingleLine(true);selected.setEllipsize(android.text.TextUtils.TruncateAt.END);
        selection.addView(selected,new LinearLayout.LayoutParams(0,a.dp(48),1));
        selection.addView(button("+ Add",this::addMenu),new LinearLayout.LayoutParams(a.dp(74),a.dp(48)));into.addView(selection);
        if(o==null){into.addView(a.note("Choose something in the preview, or tap + Add."));footer(into);return;}
        if(o.adjustment){into.addView(a.note("Adjustment layer selected."));add(into,button("Edit effects",()->a.panels.category("Effects")));footer(into);return;}
        if(o.locked){into.addView(a.note("This layer is locked."));add(into,button("Unlock layer",()->a.toggleTrackFlag(null,o,"lock")));footer(into);return;}
        tabs(into);
        if(section==0)renderEdit(into,o);
        else if(section==1)renderAnimate(into,o);
        else renderMore(into,o);
        footer(into);
        if(section==2&&advanced)renderAdvanced(into,o);
        refresh();
    }
    private void tabs(LinearLayout into){
        LinearLayout row=a.row();String[] labels={"Edit","Animate","More"};
        for(int i=0;i<labels.length;i++){
            final int next=i;TextView tab=button(labels[i],()->changeSection(next));
            BlackIceTheme.styleTab(tab,section==i);tab.setBackground(a.navBackground(section==i));
            tab.setSelected(section==i);row.addView(tab,new LinearLayout.LayoutParams(0,a.dp(48),1));
        }
        add(into,row);
    }
    private void changeSection(int next){
        section=next;advanced=false;a.renderInspector();scrollToTop();
    }
    private void scrollToTop(){
        if(a.inspector!=null&&a.inspector.getParent() instanceof ScrollView){
            ScrollView scroller=(ScrollView)a.inspector.getParent();scroller.post(()->scroller.scrollTo(0,0));
        }
    }
    private void renderEdit(LinearLayout into,EditProject.Overlay o){
        if(o.shape==0&&o.imageUri==null&&o.visualizerClipId==null){
            TextDraft draft=drafts.get(o.id);
            if(draft!=null&&!Objects.equals(draft.original,o.text)){drafts.remove(o.id);draft=null;}
            into.addView(a.label("Your text",12,EditorActivity.TEXT,true));
            EditText text=input(draft==null?o.text:draft.words,"Motion layer text",false);
            text.setMinLines(1);text.setMaxLines(3);text.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            text.setFilters(new InputFilter[]{new InputFilter.LengthFilter(200)});
            final String original=o.text,id=o.id;
            text.addTextChangedListener(new TextWatcher(){
                public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                public void onTextChanged(CharSequence s,int start,int before,int count){
                    String words=s.toString();if(Objects.equals(words,original))drafts.remove(id);else drafts.put(id,new TextDraft(original,words));
                }
                public void afterTextChanged(Editable value){}
            });
            into.addView(text,new LinearLayout.LayoutParams(-1,-2));
            pair(into,"Apply text",()->{
                if(!a.layerEditable())return;String words=text.getText().toString();
                if(words.trim().isEmpty()){text.setError("Type the words to show");return;}
                drafts.remove(o.id);a.edit("Text updated",()->o.text=words);
            },"Color",()->color(o));
        }else{
            add(into,button(o.imageUri!=null?"Replace image":"Color",()->{
                if(o.imageUri!=null){if(a.layerEditable())a.pick(EditorActivity.REPLACE,"image/*");}else color(o);
            }));
        }
        if(o.shape==MotionPath.SHAPE)pair(into,"Edit route points",()->MotionRouteDialog.open(a,o),"Move & resize",()->a.panels.category("Move & Transform"));
        else add(into,button("Move & resize",()->a.panels.category("Move & Transform")));
        into.addView(a.note("Drag the object in the preview to move it. Use the corner handles to resize."));
    }
    private void renderAnimate(LinearLayout into,EditProject.Overlay o){
        into.addView(a.note("Choose a speed, then tap an animation."));
        LinearLayout speeds=a.row();String[] names={"Fast","Normal","Slow"};
        for(int i=0;i<names.length;i++){
            final int chosen=i;TextView b=button(names[i],()->{speed=chosen;a.renderInspector();});
            b.setContentDescription("Animation speed "+names[i]);b.setSelected(speed==i);
            BlackIceTheme.styleTab(b,speed==i);b.setBackground(a.navBackground(speed==i));
            speeds.addView(b,new LinearLayout.LayoutParams(0,a.dp(48),1));
        }
        into.addView(speeds);
        pair(into,"Fade in",()->preset(o,MotionDemoPresets.FADE_IN),"Slide up",()->preset(o,MotionDemoPresets.SLIDE_UP));
        if(o.shape==MotionPath.SHAPE)pair(into,"Pop in",()->preset(o,MotionDemoPresets.POP_IN),"Draw route",()->preset(o,MotionDemoPresets.DRAW_ROUTE));
        else add(into,button("Pop in",()->preset(o,MotionDemoPresets.POP_IN)));
        add(into,button("Preview animation",()->preview(o)));
        into.addView(a.note("Each animation stays editable. Undo restores the previous motion."));
    }
    private void renderMore(LinearLayout into,EditProject.Overlay o){
        pair(into,"Layer timing",()->a.panels.category("Duration"),o.shape==0&&o.imageUri==null?"Font & style":"Appearance",()->a.panels.category(o.shape>0?"Shape & Style":o.imageUri!=null?"Blending & Opacity":"Text & Style"));
        if(o.shape==MotionPath.SHAPE)add(into,button("Route style",()->routeStyle(o)));
        pair(into,"Duplicate",a::duplicateSelected,"Delete layer",a::deleteSelection);
        pair(into,o.hidden?"Show layer":"Hide layer",()->a.toggleTrackFlag(null,o,"hide"),"Rename layer",a::renameSelection);
        pair(into,"Backward",()->LayerOrderController.moveSelection(a,false),"Forward",()->LayerOrderController.moveSelection(a,true));
        add(into,button(advanced?"Hide keyframes":"Advanced keyframes",()->{advanced=!advanced;a.renderInspector();}));
    }
    private void footer(LinearLayout into){
        pair(into,"Undo",()->a.undo(false),"Redo",()->a.undo(true));
        pair(into,"Save project",a::saveNow,"Export",()->ExportWorkspace.show(a));
    }
    private void addMenu(){
        new TraceDialogBuilder(a).setTitle("Add a layer").setItems(new String[]{"Text","Shape","Image","Route"},(d,i)->{
            if(i==0)addText();else if(i==1)addShape();else if(i==2){if(a.editable())a.pick(EditorActivity.OVERLAY,"image/*");}else MotionRouteDialog.open(a,null);
        }).setNegativeButton("Cancel",null).show();
    }
    private void preset(EditProject.Overlay o,int kind){
        if(!a.layerEditable())return;
        long[] times=kind==MotionDemoPresets.DRAW_ROUTE?new long[]{1500,3000,6000}:new long[]{400,800,1600};
        long duration=times[speed];
        a.edit("Animation applied",()->MotionDemoPresets.apply(o,kind,duration));
        // Show the destination pose so the object remains visible while editing.
        a.seek(o.startMs+Math.min(duration,Math.max(0,o.endMs-o.startMs-1)));
    }
    private void preview(EditProject.Overlay o){
        a.seek(o.startMs);if(a.previewPending)a.previewAutoplay=true;else a.togglePlay();
    }
    private void renderAdvanced(LinearLayout into,EditProject.Overlay o){
        into.addView(a.label("ANIMATE A PROPERTY",13,EditorActivity.CYAN,true));
        into.addView(a.note("Choose a time and value. Save key adds or updates a key. Use Move & transform for linked width and height."));
        LinearLayout timer=a.row();timer.setGravity(Gravity.CENTER_VERTICAL);
        timer.addView(a.label("Time (s)",12,EditorActivity.TEXT,true),new LinearLayout.LayoutParams(0,-2,1));
        clock=input(seconds(a.project.playheadMs),"Motion playhead seconds",true);
        timer.addView(clock,new LinearLayout.LayoutParams(a.dp(90),a.dp(48)));timer.addView(button("Seek",this::seekTyped),new LinearLayout.LayoutParams(-2,a.dp(48)));into.addView(timer);
        pair(into,"Beginning",()->a.seek(0),"Play / pause",a::togglePlay);
        int count=o.shape==MotionPath.SHAPE?6:5,chosen=0;
        for(int i=0;i<count;i++)if(PROPERTIES[i]==property)chosen=i;
        if(property==Motion.DRAW_PROGRESS&&count==5)property=Motion.X;
        Spinner properties=new Spinner(a);properties.setContentDescription("Motion property");
        properties.setAdapter(adapter(Arrays.copyOf(LABELS,count)));properties.setSelection(chosen);
        into.addView(properties,new LinearLayout.LayoutParams(-1,a.dp(48)));
        properties.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onNothingSelected(AdapterView<?> p){}public void onItemSelected(AdapterView<?> p,View v,int pos,long id){if(property!=PROPERTIES[pos]){property=PROPERTIES[pos];a.renderInspector();}}});
        value=input(format(shown(o,property)),"Motion property value",true);into.addView(value,new LinearLayout.LayoutParams(-1,a.dp(48)));
        pair(into,"Apply value",()->applyValue(false),"Save key",()->applyValue(true));
        keyStatus=a.note("");keyStatus.setContentDescription("Motion keyframe status");into.addView(keyStatus);
        pair(into,"Two-key motion",()->twoKeys(o),"Keys & easing",()->keys(o));
        add(into,button("Clear property keys",()->clear(o)));
    }
    void refresh(){
        if(clock==null||renderedInto!=a.inspector||a.tab!=1||a.panels.showing())return;
        EditProject.Overlay o=a.overlay();if(o==null||!Objects.equals(renderedLayer,o.id))return;
        if(!clock.hasFocus())clock.setText(seconds(a.project.playheadMs));
        if(value!=null&&!value.hasFocus())value.setText(format(shown(o,property)));
        if(keyStatus!=null){int count=o.motion.curves.get(property).size();String status=count==0?"Static value · save a key to begin":count+" keyframe"+(count==1?"":"s")+(Keyframes.keyAt(o.motion,property,local(o),a.panels.tolerance())!=null?" · key at this time":" · between keys");if(a.project.playheadMs<o.startMs||a.project.playheadMs>=o.endMs)status+=" · outside this layer's time";keyStatus.setText(status);}
    }
    private void seekTyped(){try{long time=parseTime(clock.getText().toString());if(time>a.project.durationMs())throw new IllegalArgumentException("Time must be inside the project.");clock.clearFocus();a.seek(time);}catch(Exception e){a.tell(e.getMessage());}}
    private void applyValue(boolean key){
        EditProject.Overlay o=a.overlay();if(o==null||!a.layerEditable())return;
        try{float entered=Float.parseFloat(value.getText().toString().trim()),stored=stored(property,entered);if(!Motion.allowed(property,stored))throw new IllegalArgumentException("Value is outside the supported range.");if(a.project.playheadMs<o.startMs||a.project.playheadMs>o.endMs)throw new IllegalArgumentException("Seek inside this layer before changing motion.");
            long t=local(o);int p=property;value.clearFocus();a.edit(key?"Motion key saved":"Motion value updated",()->{if(key){Motion.Key existing=Keyframes.keyAt(o.motion,p,t,a.panels.tolerance());Motion.Key k=existing==null?new Motion.Key(t,stored):existing.copy();k.value=stored;if(existing==null)Keyframes.ease(k,easing);o.motion.put(p,k);}else if(Keyframes.set(o.motion,p,t,stored,a.panels.tolerance()))setBase(o,p,stored);});
        }catch(Exception error){a.tell(error.getMessage()==null?"Enter a number.":error.getMessage());}
    }
    private void chooseLayer(){
        List<Integer> indices=new ArrayList<>();List<String> names=new ArrayList<>();
        for(int i=a.project.overlays.size()-1;i>=0;i--){EditProject.Overlay o=a.project.overlays.get(i);indices.add(i);names.add(o.label()+(o.hidden?" · hidden":"")+(o.locked?" · locked":""));}
        if(names.isEmpty()){a.tell("Add text, a shape, image, or route to start.");return;}
        new TraceDialogBuilder(a).setTitle("Choose an editable layer").setItems(names.toArray(new String[0]),(d,index)->{a.selected=-1;a.selectedOverlay=indices.get(index);a.multiClips.clear();a.multiOverlays.clear();a.panels.reset();EditProject.Overlay o=a.overlay();if(a.project.playheadMs<o.startMs||a.project.playheadMs>=o.endMs){long visible=Math.min(800,Math.max(0,o.endMs-o.startMs-1));List<Motion.Key> opacity=o.motion.curves.get(Motion.OPACITY);if(!opacity.isEmpty()&&opacity.get(opacity.size()-1).value>0)visible=Math.min(opacity.get(opacity.size()-1).timeMs,Math.max(0,o.endMs-o.startMs-1));a.seek(o.startMs+visible);}a.renderInspector();a.renderLive();}).setNegativeButton("Close",null).show();
    }
    private void addText(){
        if(!canAdd())return;LinearLayout form=a.form();EditText text=input("YOUR TITLE","New motion text",false);text.setFilters(new InputFilter[]{new InputFilter.LengthFilter(200)});form.addView(text);
        a.dialog("Add editable text",form,()->{String words=text.getText().toString();if(words.trim().isEmpty())throw new IllegalArgumentException("Enter text.");EditProject.Overlay o=new EditProject.Overlay();o.name="Title";o.text=words;o.x=o.y=0;o.scale=1.1f;o.color=0xFFF3F0E7;add(o);},null);
    }
    private void addShape(){
        if(!canAdd())return;int[] ids={1,2,14,4,25,15};String[] names={"Square / background","Circle / marker","Rectangle / card","Line","Arrow","Star"};
        new TraceDialogBuilder(a).setTitle("Add editable shape").setItems(names,(d,i)->{EditProject.Overlay o=ShapeCatalog.create(ids[i],0);o.name=EditProject.SHAPES[ids[i]];o.x=o.y=0;o.scale=.65f;o.color=0xFFB5EF76;add(o);}).setNegativeButton("Cancel",null).show();
    }
    private boolean canAdd(){if(!a.editable())return false;if(a.project.regularOverlayCount()>=20){a.tell("This demo supports 20 graphic layers. Delete one to add another.");return false;}return true;}
    private void add(EditProject.Overlay o){
        if(!canAdd())return;long length=Math.max(6000,a.project.durationMs()),start=a.project.playheadMs;if(length-start<EditProject.MIN_CLIP_MS)start=0;o.startMs=start;o.endMs=length;
        a.edit("Motion layer added",()->{a.project.overlays.add(o);a.selected=-1;a.selectedOverlay=a.project.overlays.size()-1;a.multiClips.clear();a.multiOverlays.clear();a.panels.reset();});
    }
    private void color(EditProject.Overlay o){
        if(!a.layerEditable())return;
        String[] names={"Cream","Lime","Blue","Amber","Dark teal","Black","Custom color…"};
        int[] colors={0xFFF3F0E7,0xFFB5EF76,0xFF80C8D1,0xFFE7A85E,0xFF102B30,0xFF000000};
        new TraceDialogBuilder(a).setTitle("Choose a color").setItems(names,(d,i)->{
            if(i==colors.length){customColor(o);return;}
            if(a.layerEditable())a.edit("Layer color updated",()->{o.color=colors[i];o.fill=null;});
        }).setNegativeButton("Cancel",null).show();
    }
    private void customColor(EditProject.Overlay o){
        if(!a.layerEditable())return;LinearLayout f=a.form();EditText hex=input(String.format(Locale.US,"#%06X",o.color&0xffffff),"Motion color hex",false);f.addView(a.note("Enter #RRGGBB. This sets a solid layer color."));f.addView(hex);
        LinearLayout palette=a.row();for(int color:new int[]{0xFFF3F0E7,0xFF102B30,0xFFB5EF76,0xFFE7A85E,0xFF80C8D1}){TextView swatch=button("●",()->hex.setText(String.format(Locale.US,"#%06X",color&0xffffff)));swatch.setTextColor(color);swatch.setContentDescription(String.format(Locale.US,"Color #%06X",color&0xffffff));palette.addView(swatch,new LinearLayout.LayoutParams(0,a.dp(48),1));}f.addView(palette);
        a.dialog("Layer color",f,()->{String s=hex.getText().toString().trim();if(!s.matches("#[0-9a-fA-F]{6}"))throw new IllegalArgumentException("Use six hex digits, for example #B5EF76.");int c=Color.parseColor(s);a.edit("Layer color updated",()->{o.color=c;o.fill=null;});},null);
    }
    private void routeStyle(EditProject.Overlay o){
        if(!a.layerEditable())return;LinearLayout f=a.form();EditText width=input(format(o.routeWidth*100),"Route width percent",true);f.addView(a.note("Stroke width as a percentage of the short canvas edge"));f.addView(width);
        CheckBox closed=check(f,"Close path",o.routeClosed),fill=check(f,"Fill closed path",o.routeFilled),arrow=check(f,"Arrow tip",o.routeArrow);
        a.dialog("Route style",f,()->{float w=Float.parseFloat(width.getText().toString())/100f;if(!Float.isFinite(w)||w<.0005f||w>.15f)throw new IllegalArgumentException("Use a stroke width from 0.05 to 15%.");if(fill.isChecked()&&!closed.isChecked())throw new IllegalArgumentException("Close the path to fill it.");a.edit("Route style updated",()->{o.routeWidth=w;o.routeClosed=closed.isChecked();o.routeFilled=fill.isChecked();o.routeArrow=arrow.isChecked();});},null);
    }
    private void twoKeys(EditProject.Overlay o){
        if(!a.layerEditable())return;int p=property;LinearLayout f=a.form();f.addView(a.note("Set two values for "+propertyLabel(p)+". Times are seconds after this layer starts. Existing keys for this property are replaced; Undo restores them."));
        EditText fromTime=labeled(f,"Start time (s)","0"),from=labeled(f,"Start value",format(shown(o,p))),toTime=labeled(f,"End time (s)",seconds(Math.min(4000,o.endMs-o.startMs))),to=labeled(f,"End value",format(shown(o,p)));
        Spinner ease=new Spinner(a);ease.setAdapter(adapter(Keyframes.EASINGS));ease.setSelection(easing);f.addView(ease);
        a.dialog("Two-key motion",f,()->{long t1=parseTime(fromTime.getText().toString()),t2=parseTime(toTime.getText().toString());float v1=stored(p,Float.parseFloat(from.getText().toString())),v2=stored(p,Float.parseFloat(to.getText().toString()));if(t2<=t1||t2>o.endMs-o.startMs)throw new IllegalArgumentException("End time must follow start and fit this layer.");if(!Motion.allowed(p,v1)||!Motion.allowed(p,v2))throw new IllegalArgumentException("Check the property values.");easing=ease.getSelectedItemPosition();a.edit("Two-key motion created",()->{o.motion.curves.get(p).clear();put(o,p,t1,v1,easing);put(o,p,t2,v2,easing);});a.seek(o.startMs+t1);},null);
    }
    private void keys(EditProject.Overlay o){
        int p=property;List<Motion.Key> list=o.motion.curves.get(p);if(list.isEmpty()){a.tell("Save a key first, or use Two-key motion.");return;}
        String[] options=new String[list.size()];for(int i=0;i<list.size();i++){Motion.Key k=list.get(i);options[i]=seconds(k.timeMs)+" s  →  "+format(displayed(p,k.value));}
        new TraceDialogBuilder(a).setTitle(propertyLabel(p)+" · layer time").setItems(options,(d,i)->{Motion.Key key=list.get(i);a.seek(o.startMs+key.timeMs);editKey(o,p,key);}).setNegativeButton("Close",null).show();
    }
    private void editKey(EditProject.Overlay o,int p,Motion.Key existing){
        if(!a.layerEditable())return;LinearLayout form=a.form();form.addView(a.note("Time is measured from this layer's start. Values use "+propertyLabel(p)+"."));
        EditText time=labeled(form,"Key time (s)",seconds(existing.timeMs)),number=labeled(form,propertyLabel(p),format(displayed(p,existing.value)));
        Spinner curve=new Spinner(a);curve.setAdapter(adapter(new String[]{"Keep current curve","Linear","Ease In","Ease Out","Ease In/Out"}));form.addView(curve);
        a.dialog("Edit motion key",form,()->{long t=parseTime(time.getText().toString());float n=stored(p,Float.parseFloat(number.getText().toString()));if(t>o.endMs-o.startMs||!Motion.allowed(p,n))throw new IllegalArgumentException("Keep the time inside this layer and check the value.");Motion.Key key=existing.copy();key.timeMs=t;key.value=n;if(curve.getSelectedItemPosition()>0)Keyframes.ease(key,curve.getSelectedItemPosition()-1);a.edit("Motion key updated",()->{o.motion.curves.get(p).remove(existing);o.motion.put(p,key);});a.seek(o.startMs+t);},()->{if(!a.layerEditable())return;a.edit("Motion key removed",()->{float now=o.motion.value(p,local(o),base(o,p));o.motion.curves.get(p).remove(existing);if(o.motion.curves.get(p).isEmpty())setBase(o,p,now);});});
    }
    private void clear(EditProject.Overlay o){if(!a.layerEditable())return;int p=property;long t=local(o);a.edit("Property animation cleared",()->setBase(o,p,Keyframes.disable(o.motion,p,t,base(o,p))));}
    private static void put(EditProject.Overlay o,int p,long t,float value,int ease){Motion.Key k=new Motion.Key(t,value);Keyframes.ease(k,ease);o.motion.put(p,k);}
    private long local(EditProject.Overlay o){return Math.max(0,Math.min(o.endMs-o.startMs,a.project.playheadMs-o.startMs));}
    private float shown(EditProject.Overlay o,int p){return displayed(p,o.motion.value(p,local(o),base(o,p)));}
    private float displayed(int p,float v){int[] size=a.project.canvasSize(900);switch(p){case Motion.X:return (v+1)*size[0]/2f;case Motion.Y:return (1-v)*size[1]/2f;case Motion.SCALE:case Motion.OPACITY:case Motion.DRAW_PROGRESS:return v*100;default:return v;}}
    private float stored(int p,float v){if(!Float.isFinite(v))throw new IllegalArgumentException("Enter a finite number.");int[] size=a.project.canvasSize(900);switch(p){case Motion.X:return 2*v/size[0]-1;case Motion.Y:return 1-2*v/size[1];case Motion.SCALE:case Motion.OPACITY:case Motion.DRAW_PROGRESS:return v/100;default:return v;}}
    private static float base(EditProject.Overlay o,int p){switch(p){case Motion.X:return o.x;case Motion.Y:return o.y;case Motion.SCALE:return o.scale;case Motion.ROTATION:return o.rotation;case Motion.OPACITY:return o.opacity;case Motion.DRAW_PROGRESS:return o.routeProgress;default:throw new IllegalArgumentException("Unsupported property");}}
    private static void setBase(EditProject.Overlay o,int p,float v){switch(p){case Motion.X:o.x=v;break;case Motion.Y:o.y=v;break;case Motion.SCALE:o.scale=v;break;case Motion.ROTATION:o.rotation=v;break;case Motion.OPACITY:o.opacity=v;break;case Motion.DRAW_PROGRESS:o.routeProgress=v;break;default:throw new IllegalArgumentException("Unsupported property");}}
    private static String propertyLabel(int p){for(int i=0;i<PROPERTIES.length;i++)if(PROPERTIES[i]==p)return LABELS[i];return "Motion";}
    private static String seconds(long ms){return String.format(Locale.US,"%.2f",ms/1000d);}
    private static String format(float v){return String.format(Locale.US,"%.2f",v);}
    private static long parseTime(String s){double v=Double.parseDouble(s.trim());if(!Double.isFinite(v)||v<0||v>86400)throw new IllegalArgumentException("Use 0 to 86400 seconds.");return Math.round(v*1000);}
    private ArrayAdapter<String> adapter(String[] items){ArrayAdapter<String> ad=new ArrayAdapter<>(a,android.R.layout.simple_spinner_item,items);ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);return ad;}
    private EditText input(String text,String description,boolean number){EditText e=new EditText(a);e.setTextColor(EditorActivity.TEXT);e.setHintTextColor(EditorActivity.MUTED);e.setTextSize(14);e.setText(text);e.setContentDescription(description);e.setSelectAllOnFocus(true);if(number){e.setSingleLine();e.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL|InputType.TYPE_NUMBER_FLAG_SIGNED);}return e;}
    private EditText labeled(LinearLayout f,String name,String initial){f.addView(a.label(name,12,EditorActivity.TEXT,true));EditText e=input(initial,name,true);f.addView(e);return e;}
    private CheckBox check(LinearLayout f,String name,boolean value){CheckBox c=new CheckBox(a);c.setText(name);c.setTextColor(EditorActivity.TEXT);c.setChecked(value);f.addView(c);return c;}
    private TextView button(String text,Runnable click){TextView b=a.button(text,v->click.run());b.setContentDescription(text);b.setTextSize(12);b.setMinHeight(a.dp(48));return b;}
    private void add(LinearLayout into,View v){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=a.dp(4);into.addView(v,p);}
    private void pair(LinearLayout into,String left,Runnable lc,String right,Runnable rc){LinearLayout row=a.row();TextView l=button(left,lc),r=button(right,rc);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(0,a.dp(3),a.dp(3),a.dp(3));row.addView(l,p);LinearLayout.LayoutParams q=new LinearLayout.LayoutParams(0,-2,1);q.setMargins(a.dp(3),a.dp(3),0,a.dp(3));row.addView(r,q);into.addView(row);}
    void tutorial(){
        new TraceDialogBuilder(a).setTitle("Make your first motion graphic")
            .setMessage("1. Choose a layer in the preview or with Layer.\n\n2. Edit: change its text, color, size, or route. Tap Apply text after typing.\n\n3. Animate: tap Fade in, Slide up, Pop in, or Draw route. Tap Preview animation to play it.\n\n4. Save project keeps it editable. Export makes a video.\n\n+ Add creates your own layers. More contains timing, layer tools, and advanced keyframes.")
            .setPositiveButton("Start editing",null).show();
    }
}
