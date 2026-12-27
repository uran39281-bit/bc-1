package com.blackice.bc1;

import android.app.AlertDialog;
import android.graphics.Color;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import com.blackice.bc1.editor.*;
import com.blackice.bc1.engine.EngineSettings;
import java.util.*;

/** Selection-based tool grids and focused adjustment panels. One panel is open at a time; Back returns
 * to the previous panel without touching selection, playhead or timeline scroll. */
final class ToolPanels {
    interface Setter{void set(float value);}
    private final EditorActivity a;
    private final ArrayDeque<Panel> stack=new ArrayDeque<>();
    private Panel current;
    private String owner="";
    private final List<Runnable> valueRefresh=new ArrayList<>();
    private final List<Runnable> phoneAvailability=new ArrayList<>();
    void syncPhoneControls(){for(Runnable update:phoneAvailability)update.run();}
    void refresh(){if(!showing())return;for(Runnable update:valueRefresh)update.run();a.transformPanel.menus.refresh();}
    private static final class Panel{final String title;final Runnable build;Panel(String t,Runnable b){title=t;build=b;}}
    ToolPanels(EditorActivity activity){a=activity;}

    private String selectionKey(){
        // Reordering and undo can change list indices while the same layer remains selected.
        EditProject.Clip clip=a.clip();EditProject.Overlay overlay=a.overlay();
        return (clip==null?"":clip.id)+":"+(overlay==null?"":overlay.id)+":"+a.tab;
    }
    /** Move & Transform, Blending & Opacity and Effects draw their own Back and title row. */
    static boolean drawsOwnHeader(String title){return "Move & Transform".equals(title)||"Blending & Opacity".equals(title)||"Effects".equals(title)||LayerToolsPanel.TITLE.equals(title);}
    /** Opens a focused panel; the previous one is kept for Back. */
    void open(String title,Runnable build){if(current!=null)stack.push(current);current=new Panel(title,build);owner=selectionKey();a.renderInspector();}
    void back(){
        if(textEntry()){
            if(a.hideEditorKeyboard())return;
            clearDraft();
        }
        current=stack.isEmpty()?null:stack.pop();a.renderInspector();
    }
    void reset(){clearDraft();stack.clear();current=null;}
    boolean showing(){return current!=null&&owner.equals(selectionKey());}
    String title(){return current==null?null:current.title;}

    /** Renders the open panel, or the contextual tool grid for the current selection. */
    void render(LinearLayout into) {
        valueRefresh.clear();phoneAvailability.clear();
        if(current!=null&&!owner.equals(selectionKey()))reset();
        if(current!=null){if(!drawsOwnHeader(current.title))header(into,current.title);current.build.run();return;}
        if(a.tab==2){effectsHome();return;}
        EditProject.Clip c=a.clip();EditProject.Overlay o=a.overlay();
        if(a.multiCount()>1){multiTools();return;}
        if(c==null&&o==null){browseHome();return;}
        if(o!=null&&o.adjustment){adjustmentPanel(into,o);return;}
        if(a.wideLayout){landscapeMediaSettings(into);return;}
        if(a.portraitPhone()){portraitSelection(into);return;}
        if(footage()){footagePanel(into);return;}
        String kind=kind(c,o);
        into.addView(a.note(kind+"  •  "+(c!=null?c.name:o.label())+(locked()?"  •  Layer locked":"")));
        renderCategories(c,o);
        playheadRow(c,o);
        for(String tool:tools(c,o))a.gridAction(tool,()->runTool(tool));
        a.flushGrid();
        into.addView(a.note(c!=null&&c.track==0?"Drag handles to ripple trim; drag the selected body to reorder the main sequence. Drag empty space to scrub.":"Drag handles to trim; drag the selected body to move. Drag empty space to scrub; pinch to zoom."));
    }
    /** Visual footage has one compact contextual home; its tools still use shared editor commands. */
    boolean footage(){EditProject.Clip c=a.clip();return a.tab==1&&a.multiCount()<=1&&(c!=null&&c.track<EditProject.AUDIO_FIRST||a.overlay()!=null&&(a.overlay().imageUri!=null||a.overlay().shape>0));}
    private final Map<String,Boolean> audioSources=new HashMap<>();
    private final Set<String> checkingAudio=new HashSet<>();
    private void checkAudio(EditProject.Clip c){if(c.image||audioSources.containsKey(c.uri)||!checkingAudio.add(c.uri))return;String uri=c.uri;a.io.execute(()->{boolean found=false;try{found=AudioWaveform.hasAudio(a,uri);}catch(Exception ignored){}final boolean result=found;a.main.post(()->{checkingAudio.remove(uri);audioSources.put(uri,result);if(!a.isDestroyed()&&a.clip()!=null&&uri.equals(a.clip().uri)&&footage()&&!showing())a.renderInspector();});});}
    private TextView tile(String icon,String label,String description,Runnable action,boolean enabled){TextView b=a.iconButton(label,v->action.run());b.setTextSize(11);b.setCompoundDrawables(null,a.icon(icon,enabled?EditorActivity.TEXT:EditorActivity.MUTED),null,null);b.setContentDescription(description);b.setTooltipText(description);EditorActivity.dim(b,enabled);return b;}
    private void footagePanel(LinearLayout into){
        EditProject.Clip c=a.clip();EditProject.Overlay o=a.overlay();boolean still=c==null||c.image,editable=!locked()&&!a.uiLocked;if(c!=null)checkAudio(c);
        LinearLayout title=a.row();title.setGravity(Gravity.CENTER_VERTICAL);TextView heading=a.label("Media Settings",18,EditorActivity.TEXT,true);title.addView(heading,new LinearLayout.LayoutParams(0,a.dp(48),1));
        title.addView(a.headerIcon("Duplicate","Duplicate",v->a.duplicateSelected()),new LinearLayout.LayoutParams(a.dp(48),a.dp(48)));title.addView(a.headerIcon("Delete","Delete",v->a.deleteSelection()),new LinearLayout.LayoutParams(a.dp(48),a.dp(48)));title.addView(a.headerIcon("More","More actions",v->a.moreMenu()),new LinearLayout.LayoutParams(a.dp(48),a.dp(48)));into.addView(title);
        TextView source=a.label((c!=null?c.name:o.label())+(locked()?" • Locked":""),11,EditorActivity.MUTED,false);source.setTooltipText(c!=null?c.name:o.label());source.setSingleLine(true);source.setEllipsize(android.text.TextUtils.TruncateAt.END);source.setContentDescription("Selected footage "+(c!=null?c.name:o.label()));into.addView(source);
        boolean inside=editable&&(c!=null?LayerOps.canSplitOrTrim(a.project,a.selected):a.project.playheadMs-o.startMs>=EditProject.MIN_CLIP_MS&&o.endMs-a.project.playheadMs>=EditProject.MIN_CLIP_MS),audio=editable&&c!=null&&!c.image&&Boolean.TRUE.equals(audioSources.get(c.uri));
        String[] labels={still?"Duration":"Speed","Trim Start","Split","Trim End",c!=null&&c.unmutedVolume>=0?"Unmute":"Mute"};String[] icons={still?"Time":"Speed","TrimStart","Split","TrimEnd","Mute"};
        int columns=a.getResources().getConfiguration().fontScale>1.25f?3:5;LinearLayout row=null;
        for(int i=0;i<5;i++){final int index=i;if(i%columns==0){row=a.row();into.addView(row);}boolean enabled=i==0?editable:i==4?audio:inside;String desc=i==0?labels[i]:i==4?(still?"Mute unavailable for pictures":audio?labels[i]:"Mute unavailable: source has no audio or is still being checked"):labels[i]+" at playhead";
            TextView b=tile(icons[i],labels[i],desc,()->{if(index==0)runTool(still?"Duration":"Speed");else if(index==4){if(audio&&a.layerEditable())a.edit(c.unmutedVolume>=0?"Clip unmuted":"Clip muted",()->ClipAudio.toggleMute(c));}else playheadEdit(index-1);},enabled);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,a.dp(68),1);lp.setMargins(a.dp(2),a.dp(6),a.dp(2),a.dp(6));row.addView(b,lp);}
        View divider=new View(a);divider.setBackgroundColor(BlackIceTheme.BORDER);into.addView(divider,new LinearLayout.LayoutParams(-1,a.dp(1)));
        mediaTiles(into,editable,true);
        // Secondary supported operations remain reachable without returning the removed category tiles.
        TextView extra=a.button("More footage tools",v->open("More footage tools",()->{for(String tool:tools(a.clip(),a.overlay()))a.gridAction(tool,()->runTool(tool));a.flushGrid();a.inspector.addView(a.button("Compare before / after",compareView->a.compare(!a.comparing)));}));extra.setContentDescription("Slip, Chroma Key, audio extraction and animation tools");into.addView(extra,new LinearLayout.LayoutParams(-1,a.dp(48)));
        if(c!=null&&c.track==0)into.addView(a.note("Main sequence: edge dragging uses ripple trim. Trim Start/End at playhead preserve other clip positions."));
    }
    /** Compact portrait-only home. Each short painted card has its own full-height touch wrapper. */
    private void portraitSelection(LinearLayout into){
        EditProject.Clip c=a.clip();EditProject.Overlay o=a.overlay();boolean editable=!locked()&&!a.uiLocked;
        boolean visual=c==null||c.track<EditProject.AUDIO_FIRST;
        boolean inside=editable&&(c!=null?LayerOps.canSplitOrTrim(a.project,a.selected):a.project.playheadMs-o.startMs>=EditProject.MIN_CLIP_MS&&o.endMs-a.project.playheadMs>=EditProject.MIN_CLIP_MS);
        String[] names={"Remove","Trim Start","Split","Trim End","Duplicate"},icons={"Delete","TrimStart","Split","TrimEnd","Duplicate"};
        HorizontalScrollView strip=new HorizontalScrollView(a);strip.setHorizontalScrollBarEnabled(false);strip.setFillViewport(true);LinearLayout quick=a.row();strip.addView(quick);into.addView(strip,new LinearLayout.LayoutParams(-1,PhoneActionView.touchHeight(a)));
        boolean large=a.getResources().getConfiguration().fontScale>1.15f;
        for(int i=0;i<names.length;i++){final int index=i;PhoneActionView b=new PhoneActionView(a,names[i],icons[i],true,40,()->{if(index==0)a.deleteSelection();else if(index==4)a.duplicateSelected();else playheadEdit(index-1);});b.setEnabled(i==0||i==4?editable:inside);if(i>0&&i<4)phoneAvailability.add(()->{EditProject.Overlay current=a.overlay();boolean valid=!locked()&&!a.uiLocked&&(a.clip()!=null?LayerOps.canSplitOrTrim(a.project,a.selected):current!=null&&a.project.playheadMs-current.startMs>=EditProject.MIN_CLIP_MS&&current.endMs-a.project.playheadMs>=EditProject.MIN_CLIP_MS);b.setEnabled(valid);});b.setContentDescription(names[i]+(i>0&&i<4?" at playhead":""));LinearLayout.LayoutParams lp=large?new LinearLayout.LayoutParams(Math.max(a.dp(86),(int)Math.ceil(b.text.getPaint().measureText(names[i]))+a.dp(12)),PhoneActionView.touchHeight(a)):new LinearLayout.LayoutParams(0,PhoneActionView.touchHeight(a),1);lp.setMargins(a.dp(2),0,a.dp(2),0);quick.addView(b,lp);}
        // Still duration remains available in Layer Tools and by trimming on the timeline.
        List<String> labels=new ArrayList<>(Arrays.asList(mediaActions(visual)));
        labels.remove("Duration");
        for(int row=0;row*2<labels.size();row++){
            LinearLayout line=a.row();
            LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,PhoneActionView.touchHeight(a));
            rp.topMargin=a.dp(row==0?6:0);into.addView(line,rp);
            for(int col=0;col<2;col++){
                int i=row*2+col;View cell;
                if(i>=labels.size())cell=new View(a);
                else{
                    String label=labels.get(i);
                    PhoneActionView b=new PhoneActionView(a,label,actionIcon(label),false,32,()->category(label));
                    b.setContentDescription("Media Settings: "+label);b.setEnabled(editable);cell=b;
                }
                LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(0,-1,1);
                cp.setMargins(a.dp(2),0,a.dp(2),0);line.addView(cell,cp);
            }
        }
    }

    /** Secondary tools stay reachable from the Layer Tools overflow. */
    void layerActions(){
        open("Layer actions",()->{
            for(String tool:tools(a.clip(),a.overlay()))a.gridAction(tool,()->runTool(tool));
            a.flushGrid();
            a.inspector.addView(a.button("Selected layer actions",v->a.moreMenu()));
            a.inspector.addView(a.button("Delete",v->a.deleteSelection()));
            a.inspector.addView(a.button("Undo",v->a.undo(false)));
            a.inspector.addView(a.button("Redo",v->a.undo(true)));
        });
    }

    private void landscapeMediaSettings(LinearLayout into){
        EditProject.Clip c=a.clip();EditProject.Overlay o=a.overlay();boolean visual=c==null||c.track<EditProject.AUDIO_FIRST;if(c!=null&&!c.image)checkAudio(c);
        LinearLayout title=a.row();title.addView(a.label("Media Settings",18,EditorActivity.TEXT,true),new LinearLayout.LayoutParams(0,a.dp(48),1));title.addView(a.headerIcon("More","Selected media actions",v->a.moreMenu()));into.addView(title);
        TextView filename=a.note(c!=null?c.name:o.label());filename.setSingleLine(true);filename.setEllipsize(android.text.TextUtils.TruncateAt.END);filename.setTooltipText(c!=null?c.name:o.label());filename.setContentDescription("Selected media "+(c!=null?c.name:o.label()));into.addView(filename);
        mediaTiles(into,!locked()&&!a.uiLocked,visual);
    }
    /** Phone and desktop share the actions, only the tile layout changes. */
    private String[] mediaActions(boolean visual){
        if(!visual)return new String[]{"Audio",LayerToolsPanel.TITLE};
        EditProject.Overlay overlay=a.overlay();
        if(overlay!=null&&!overlay.supportsEffects())return new String[]{"Move & Transform","Blending & Opacity","Duration",LayerToolsPanel.TITLE};
        String specific;
        if(overlay!=null&&overlay.shape>0)specific="Shape & Style";
        else if(overlay!=null&&overlay.imageUri==null&&overlay.visualizerClipId==null)specific="Text & Style";
        else if(overlay!=null||a.clip()!=null&&a.clip().image)specific="Duration";
        else specific="Audio";
        return new String[]{"Move & Transform","Blending & Opacity","Effects",specific,LayerToolsPanel.TITLE};
    }

    private static String actionIcon(String action){
        switch(action){
            case "Move & Transform":return "Transform";
            case "Shape & Style":return "Shapes";
            case "Text & Style":return "Text";
            case "Duration":return "Time";
            case "Audio":return "Volume";
            case LayerToolsPanel.TITLE:return "Layers";
            default:return action;
        }
    }

    private void mediaTiles(LinearLayout into,boolean editable,boolean visual){
        String[] names=mediaActions(visual);
        for(int row=0;row*2<names.length;row++){
            LinearLayout line=a.row();into.addView(line);
            for(int col=0;col<2;col++){
                int index=row*2+col;
                if(index>=names.length){
                    LinearLayout.LayoutParams filler=new LinearLayout.LayoutParams(0,1,1);
                    filler.setMargins(a.dp(3),a.dp(5),a.dp(3),a.dp(5));line.addView(new View(a),filler);break;
                }
                String name=names[index];
                MediaTile tile=new MediaTile(a,name,actionIcon(name));
                tile.setOnClickListener(v->category(name));tile.setContentDescription("Media Settings: "+name);
                tile.setTooltipText(name);EditorActivity.dim(tile,editable);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
                lp.setMargins(a.dp(3),a.dp(5),a.dp(3),a.dp(5));line.addView(tile,lp);
            }
        }
    }

    private void audioPanel(){AudioToolsPanel.build(a);}

    private void textStylePanel(){
        List<String> names=tools(a.clip(),a.overlay());
        if(!a.portraitPhone()){
            for(String tool:names)a.gridAction(tool,()->runTool(tool));
            a.flushGrid();
            return;
        }
        EditorToolGrid grid=new EditorToolGrid(a,a.inspector,3);
        for(String tool:names){
            if(tool.startsWith("Duration:")||tool.equals("Animation"))continue;
            grid.add(tool,tool.equals("Edit Text")?"Pencil":tool,v->runTool(tool));
        }
        grid.finish();
        for(String tool:names){
            boolean duration=tool.startsWith("Duration:");
            if(!duration&&!tool.equals("Animation"))continue;
            TextView row=a.button(tool,v->runTool(tool));
            row.setBackground(a.buttonBackground(false));
            row.setCompoundDrawables(a.icon(duration?"Duration":tool,EditorActivity.TEXT),null,null,null);
            row.setCompoundDrawablePadding(a.dp(8));
            a.inspector.addView(row);
        }
    }
    private boolean locked(){EditProject.Clip c=a.clip();EditProject.Overlay o=a.overlay();return c!=null?LayerOps.locked(a.project,a.selected):LayerOps.locked(o);}
    static String kind(EditProject.Clip c,EditProject.Overlay o){
        if(c!=null)return c.track>=EditProject.AUDIO_FIRST?"Audio":c.image?"Picture":"Video";
        return o.imageUri!=null?"Image layer":o.shape>0?"Shape":"Text";
    }
    private void header(LinearLayout into,String title){
        LinearLayout bar=a.row();bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView back=a.button("‹  Back",v->back());back.setContentDescription("Back to previous panel");if(!a.portraitPhone())bar.addView(back,new LinearLayout.LayoutParams(-2,a.dp(48)));
        TextView heading=a.label(title,13,EditorActivity.CYAN,true);heading.setPadding(a.dp(10),0,0,0);bar.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        into.addView(bar);
    }
    /** Pictures, videos, audio, text, shapes and image layers each get only their compatible tools. */
    static List<String> tools(EditProject.Clip c,EditProject.Overlay o){
        List<String> t=new ArrayList<>();
        if(c!=null&&c.track>=EditProject.AUDIO_FIRST){Collections.addAll(t,"Split","Trim","Slip","Volume","Noise reduction","Equalizer","Loudness normalization","Duplicate");return t;}
        if(c!=null&&c.image){Collections.addAll(t,"Duration: "+EditorActivity.seconds(c.durationMs())+" s","Transform","Opacity","Effects","Chroma Key","Animation","Duplicate");return t;}
        if(c!=null){Collections.addAll(t,"Split","Trim","Slip","Speed: "+trimZero(c.speed)+"×","Extract Audio","Transform","Opacity","Effects","Chroma Key","Volume","Noise reduction","Equalizer","Loudness normalization","Animation","Duplicate");return t;}
        if(o.adjustment){Collections.addAll(t,"Effects","Duration: "+EditorActivity.seconds(o.endMs-o.startMs)+" s","Duplicate");return t;}
        if(o.isText()){Collections.addAll(t,"Edit Text","Font","Size","Color","Alignment","Text Along Path","Transform","Opacity","Effects","Duration: "+EditorActivity.seconds(o.endMs-o.startMs)+" s","Animation");return t;}
        if(o.shape>0){Collections.addAll(t,"Color","Transform","Opacity","Effects","Duration: "+EditorActivity.seconds(o.endMs-o.startMs)+" s","Animation","Duplicate");return t;}
        Collections.addAll(t,"Transform","Opacity","Effects","Duration: "+EditorActivity.seconds(o.endMs-o.startMs)+" s","Animation","Duplicate");return t;
    }
    static String trimZero(float v){String s=String.format(Locale.US,"%.2f",v);return s.replaceAll("0+$","").replaceAll("\\.$","");}
    static List<String> categories(EditProject.Clip c,EditProject.Overlay o){
        List<String> list=new ArrayList<>();if(c!=null&&c.track>=EditProject.AUDIO_FIRST)return list;
        if(o!=null&&o.adjustment){list.add("Effects");return list;}
        list.add("Move & Transform");list.add("Blending & Opacity");if(c!=null||o!=null&&o.supportsEffects())list.add("Effects");
        return list;
    }
    private void renderCategories(EditProject.Clip c,EditProject.Overlay o){
        List<String> list=categories(c,o);if(list.isEmpty())return;
        HorizontalScrollView scroll=new HorizontalScrollView(a);scroll.setHorizontalScrollBarEnabled(false);scroll.setContentDescription("Tool categories");
        LinearLayout chips=a.row();for(String name:list){TextView chip=a.iconButton(name,v->category(name));chip.setTextSize(9);chips.addView(chip,new LinearLayout.LayoutParams(a.dp(name.length()>14?96:80),a.dp(60)));}
        scroll.addView(chips);a.inspector.addView(scroll);
    }
    private void playheadRow(EditProject.Clip c,EditProject.Overlay o){
        boolean valid=c!=null?LayerOps.canSplitOrTrim(a.project,a.selected):o!=null&&a.project.playheadMs-o.startMs>=EditProject.MIN_CLIP_MS&&o.endMs-a.project.playheadMs>=EditProject.MIN_CLIP_MS;
        LinearLayout row=a.row();String[] names={"Trim Start to Playhead","Split at Playhead","Trim End to Playhead"};
        for(int i=0;i<3;i++){final int index=i;TextView b=a.button(names[i],v->playheadEdit(index));b.setTextSize(10);b.setEnabled(valid);b.setAlpha(valid?1:.4f);
            b.setContentDescription(names[i]+(valid?"":" (move the playhead inside the selected layer)"));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,a.dp(52),1);lp.rightMargin=a.dp(3);row.addView(b,lp);}
        a.inspector.addView(row);
    }
    void playheadEdit(int which){
        EditProject.Clip c=a.clip();EditProject.Overlay o=a.overlay();
        if((c==null&&o==null)||!a.layerEditable())return;
        if(c!=null){if(which==1)a.edit("Clip split",()->a.project.split(a.selected,a.project.playheadMs));else a.edit(which==0?"Trimmed start to playhead":"Trimmed end to playhead",()->LayerOps.trimToPlayhead(a.project,a.selected,which==0));return;}
        long t=a.project.playheadMs;
        if(t-o.startMs<EditProject.MIN_CLIP_MS||o.endMs-t<EditProject.MIN_CLIP_MS){
            a.tell("Place the playhead at least 0.10 seconds inside the selected layer.");return;
        }
        if(which==0)a.edit("Trimmed start to playhead",()->{long offset=t-o.startMs;o.trimKeys(offset);o.startMs=t;});
        else if(which==2)a.edit("Trimmed end to playhead",()->o.endMs=t);
        else a.edit("Layer split",()->{if(!com.blackice.bc1.core.CaptionBuilder.GROUP.equals(o.group)&&a.project.regularOverlayCount()>=20)throw new IllegalArgumentException("Up to 20 text, shape and image layers.");EditProject.Overlay right=o.copy();long offset=t-o.startMs;right.startMs=t;right.trimKeys(offset);o.endMs=t;a.project.overlays.add(a.project.overlays.indexOf(o)+1,right);});
    }
    void runTool(String tool){
        if(tool.startsWith("Duration:"))tool="Duration";else if(tool.startsWith("Speed:"))tool="Speed";
        switch(tool){
            case "Split":a.splitSelected();return;
            case "Duplicate":a.duplicateSelected();return;
            case "Transform":category("Move & Transform");return;
            case "Effects":category("Effects");return;
            case "Opacity":category("Blending & Opacity");return;
            case "Noise reduction":AudioToolsPanel.noise(a);return;
            case "Equalizer":AudioToolsPanel.eq(a);return;
            case "Loudness normalization":AudioToolsPanel.normalize(a);return;
            case "Volume":open("Volume",()->{
                EditProject.Clip c=a.clip();
                if(c!=null)percent("Volume",c.volume,.7f,v->{c.volume=v;c.unmutedVolume=-1;},c.motion,Motion.VOLUME);
            });return;
            case "Duration":open("Duration",this::durationPanel);return;
            case "Trim":open("Trim",this::trimPanel);return;
            case "Slip":open("Slip",this::slipPanel);return;
            case "Speed":open("Speed",this::speedPanel);return;
            case "Fade In":open("Fade In",()->fadePanel(true));return;
            case "Fade Out":open("Fade Out",()->fadePanel(false));return;
            case "Extract Audio":open("Extract Audio",this::extractPanel);return;
            case "Chroma Key":
            case "Universal Color Picker":
                if(a.clip()!=null&&a.clip().chroma){
                    open("Chroma Key",this::chromaPanel);
                }else a.effectCatalog.openKeyer();
                return;
            case "Edit Text":open("Edit Text",this::textPanel);return;
            case "Text Along Path":open("Text Along Path",this::textPathPanel);return;
            case "Font":open("Font",this::fontPanel);return;
            case "Size":open("Size",()->{
                EditProject.Overlay o=a.overlay();
                if(o!=null)percent("Size",o.scale/2f,.35f,v->o.scale=Math.max(.1f,v*2),o.motion,Motion.SCALE,2,.05f);
            });return;
            case "Color":category("Color & Fill");return;
            case "Alignment":open("Alignment",this::alignmentPanel);return;
            case "Animation":open("Animation",this::animationPanel);return;
        }
    }
    /** Enter from global navigation without silently applying to an arbitrary layer. */
    void openEffectsTab(){
        reset();a.tab=2;
        if(a.mobile!=null)a.mobile.dismissed=false;
        category("Effects");
    }
    void category(String name){
        switch(name){
            case "Layer Tools":a.layerTools.open();return;
            case "Audio":open(name,this::audioPanel);return;
            case "Duration":open(name,this::durationPanel);return;
            case "Text & Style":open(name,this::textStylePanel);return;
            case "Move & Transform":open(name,()->a.transformPanel.build(a.inspector));return;
            case "Shape & Style":open(name,this::shapePanel);return;
            case "Color & Fill":open(name,this::colorPanel);return;
            case "Border & Shadow":open(name,this::borderPanel);return;
            case "Blending & Opacity":open(name,()->a.transformPanel.menus.mount(a.inspector,com.blackice.bc1.menu.MenuScreenFactory.Menu.BLENDING));return;
            case "Effects":{
                EditProject.EffectLayer layer=a.effectCatalog.target();
                if(layer==null){
                    if(a.clip()!=null&&a.multiCount()<=1){
                        a.effectCatalog.close();open("Audio",this::audioPanel);
                    }else{a.renderInspector();a.effectCatalog.open();}
                    return;
                }
                open(name,()->a.transformPanel.menus.mount(a.inspector,com.blackice.bc1.menu.MenuScreenFactory.Menu.EFFECTS));
                if(!layer.hasEffects()&&!a.effectCatalog.showing&&!locked()&&!a.uiLocked)a.effectCatalog.open();
                return;
            }
            case "Presets":open(name,this::presetsPanel);return;
        }
    }

    // ---- Shared value controls -------------------------------------------------------------------
    /** Match the double multiplication in layer rendering and split. Float
     * rounding can move a half-ms boundary onto the next key or saturate at int max. */
    long motionTime(){
        EditProject.Clip c=a.clip();EditProject.Overlay o=a.overlay();
        if(c!=null){EditProject.Placement p=a.project.placements().get(a.selected);return Math.max(c.inMs,Math.min(c.outMs,c.inMs+Math.round((a.project.playheadMs-p.startMs)*(double)c.speed)));}
        if(o!=null)return Math.max(0,Math.min(o.endMs-o.startMs,a.project.playheadMs-o.startMs));
        return 0;
    }
    /** Half a frame, so a key "at the playhead" survives frame-quantised seeking. */
    long tolerance(){EditProject.Clip c=a.clip();float speed=c==null?1:c.speed;return Math.max(1,Math.round(500f/a.project.frameRate*speed));}
    /** A labelled 0–1 value with slider, exact entry, Reset and an optional keyframe diamond. */
    void percent(String title,float initial,float defaultValue,Setter setter,Motion motion,int property){percent(title,initial,defaultValue,setter,motion,property,1,0);}
    void percent(String title,float initial,float defaultValue,Setter setter,Motion motion,int property,float motionFactor,float minimum){
        float shown=motion==null?initial:motion.value(property,motionTime(),initial*motionFactor)/motionFactor;
        valueRow(title,shown,0,1,defaultValue,100,"%",v->{float stored=Math.max(minimum,v)*motionFactor;
            if(motion==null||Keyframes.set(motion,property,motionTime(),stored,tolerance()))setter.set(Math.max(minimum,v));},motion,property,motionFactor);
    }
    /** Generic row: value in model units; display = value × displayFactor with a unit suffix. */
    void valueRow(String title,float value,float min,float max,float defaultValue,float displayFactor,String unit,Setter apply,Motion motion,int property,float motionFactor){
        LinearLayout row=a.row();row.setGravity(Gravity.CENTER_VERTICAL);
        if(motion!=null)row.addView(diamond(title,motion,property,value*motionFactor),new LinearLayout.LayoutParams(a.dp(48),a.dp(48)));
        TextView label=a.label(title,12,EditorActivity.TEXT,true);row.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        EditText exact=new EditText(a);exact.setText(format(value*displayFactor));exact.setTextColor(EditorActivity.TEXT);exact.setSingleLine(true);exact.setSelectAllOnFocus(true);
        exact.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL|InputType.TYPE_NUMBER_FLAG_SIGNED);exact.setContentDescription(title+" exact value"+(unit.isEmpty()?"":" in "+unit));exact.setGravity(Gravity.END);
        row.addView(exact,new LinearLayout.LayoutParams(a.dp(88),a.dp(48)));
        if(!unit.isEmpty())row.addView(a.label(unit,11,EditorActivity.MUTED,false));
        a.inspector.addView(row);
        final double[] current={value};
        String projectId=a.project.id,layerId=a.clip()!=null?a.clip().id:a.overlay()!=null?a.overlay().id:"";
        java.util.function.BooleanSupplier same=()->projectId.equals(a.project.id)&&layerId.equals(a.clip()!=null?a.clip().id:a.overlay()!=null?a.overlay().id:"");
        com.blackice.bc1.menu.RulerView ruler=new com.blackice.bc1.menu.RulerView(a,title+(unit.isEmpty()?"":" "+unit),min*displayFactor,max*displayFactor,Math.max((max-min)*displayFactor/200,.01),new com.blackice.bc1.menu.RulerView.Binding(){
            public double value(){return (motion==null?current[0]:motion.value(property,motionTime(),value*motionFactor)/motionFactor)*displayFactor;}
            public void begin(){if(same.getAsBoolean()){a.pausePlayback();a.beginLiveAdjust();}}
            public void preview(double n){if(same.getAsBoolean()){current[0]=n/displayFactor;exact.setText(format((float)n));a.liveAdjust(()->apply.set((float)current[0]));}}
            public void commit(){if(same.getAsBoolean())a.endLiveAdjust(title+" updated",()->{});else a.cancelLiveAdjust();}
            public void cancel(){current[0]=value;a.cancelLiveAdjust();}
        });a.inspector.addView(ruler,new LinearLayout.LayoutParams(-1,a.dp(64)));
        valueRefresh.add(()->{if(!exact.hasFocus())exact.setText(format((float)(rulerValue(motion,property,motionFactor,value,current)*displayFactor)));ruler.invalidate();});
        LinearLayout actions=a.row();
        actions.addView(a.button("Apply",v->{try{float typed=Float.parseFloat(exact.getText().toString().trim())/displayFactor;if(!Float.isFinite(typed)||typed<min-1e-6f||typed>max+1e-6f)throw new NumberFormatException();commit(title,typed,apply);}catch(NumberFormatException e){a.tell("Enter "+format(min*displayFactor)+" to "+format(max*displayFactor)+(unit.isEmpty()?"":" "+unit)+".");}}),new LinearLayout.LayoutParams(0,a.dp(48),1));
        actions.addView(a.button("Reset",v->commit(title,defaultValue,apply)),new LinearLayout.LayoutParams(0,a.dp(48),1));
        a.inspector.addView(actions);
        if(motion!=null&&!motion.curves.get(property).isEmpty()){
            keyNavigation(property);
            a.easingControls.build(a.inspector,property);
        }
    }
    private double rulerValue(Motion motion,int property,float factor,float value,double[] current){return motion==null?current[0]:motion.value(property,motionTime(),value*factor)/factor;}
    private void commit(String title,float value,Setter apply){if(!a.layerEditable()){a.renderInspector();return;}a.edit(title+" updated",()->apply.set(value));}
    static String format(float v){return String.format(Locale.US,Math.abs(v)>=100?"%.0f":"%.2f",v);}
    /** ◇ unanimated · cyan ◇ animated between keys · filled ◆ on a key at the playhead. */
    TextView diamond(String title,Motion motion,int property,float current){
        int state=Keyframes.state(motion,property,motionTime(),tolerance());
        com.blackice.bc1.menu.KeyframeButton d=new com.blackice.bc1.menu.KeyframeButton(a,title+" keyframe",()->{});d.state(state!=Keyframes.STATIC,state==Keyframes.ON_KEY);
        String[] words={"not animated • tap to animate","animated • tap to add a keyframe here","keyframe at playhead • tap to remove"};
        d.setContentDescription(title+" keyframe: "+words[state]);d.setTooltipText(d.getContentDescription());d.setFocusable(true);
        valueRefresh.add(()->{int currentState=Keyframes.state(motion,property,motionTime(),tolerance());d.state(currentState!=Keyframes.STATIC,currentState==Keyframes.ON_KEY);String description=title+" keyframe: "+words[currentState];if(!description.contentEquals(d.getContentDescription())){d.setContentDescription(description);d.setTooltipText(description);}});
        d.setOnClickListener(v->{if(!a.layerEditable())return;long t=motionTime(),tol=tolerance();int currentState=Keyframes.state(motion,property,t,tol);
            a.edit(currentState==Keyframes.ON_KEY?title+" keyframe removed":title+" keyframe added",()->{
                if(currentState==Keyframes.ON_KEY&&motion.curves.get(property).size()==1){a.setStatic(property,Keyframes.disable(motion,property,t,current));}
                else Keyframes.toggle(motion,property,t,motion.value(property,t,current),tol);a.easingControls.select(property,t);
            });});
        return d;
    }

    // ---- Panels ----------------------------------------------------------------------------------
    void durationPanel(){
        EditProject.Clip c=a.clip();EditProject.Overlay o=a.overlay();
        long start=c!=null?a.project.placements().get(a.selected).startMs:o.startMs,end=c!=null?a.project.placements().get(a.selected).endMs:o.endMs;
        a.inspector.addView(a.note(c!=null&&!c.image&&c.track<EditProject.AUDIO_FIRST||c!=null&&c.track>=EditProject.AUDIO_FIRST?"Video and audio are limited to the available source ("+EditorActivity.seconds(Math.round(c.sourceDurationMs/(double)c.speed))+" s at "+trimZero(c.speed)+"×).":"Pictures and overlays can extend to any project length."));
        timeField("Duration (seconds)",end-start,value->a.edit("Duration updated",()->{if(c!=null)TimelineEdits.duration(a.project,a.selected,value);else{if(value<EditProject.MIN_CLIP_MS)throw new IllegalArgumentException("Keep at least 0.10 seconds.");o.endMs=Math.addExact(o.startMs,value);}}));
        if(c==null||c.track>0)timeField("Start (seconds)",start,value->a.edit("Start updated",()->{if(c!=null)a.project.setPlacement(a.selected,c.track,value);else{long length=o.endMs-o.startMs;o.startMs=value;o.endMs=value+length;}}));
        else a.inspector.addView(a.note("Main-sequence clips start where the previous clip ends. Move this clip to a layer to set an exact start."));
        timeField("End (seconds)",end,value->a.edit("End updated",()->{if(c!=null)TimelineEdits.duration(a.project,a.selected,value-start);else{if(value-o.startMs<EditProject.MIN_CLIP_MS)throw new IllegalArgumentException("End must be at least 0.10 seconds after the start.");o.endMs=value;}}));
    }
    interface TimeAction{void apply(long ms);}
    void timeField(String title,long ms,TimeAction action){
        LinearLayout row=a.row();row.setGravity(Gravity.CENTER_VERTICAL);row.addView(a.label(title,12,EditorActivity.TEXT,true),new LinearLayout.LayoutParams(0,-2,1));
        EditText field=new EditText(a);field.setText(ms%10==0?EditorActivity.seconds(ms):Keyframes.seconds(ms));field.setTextColor(EditorActivity.TEXT);field.setSingleLine(true);field.setSelectAllOnFocus(true);
        field.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);field.setContentDescription(title);field.setGravity(Gravity.END);
        row.addView(field,new LinearLayout.LayoutParams(a.dp(96),a.dp(48)));
        row.addView(a.button("Set",v->{if(!a.layerEditable())return;try{action.apply(EditorActivity.parseMs(field.getText().toString().trim()));}catch(NumberFormatException e){a.tell("Enter a time in seconds, for example 3.50.");}catch(IllegalArgumentException e){a.tell(e.getMessage());}}),new LinearLayout.LayoutParams(-2,a.dp(48)));
        a.inspector.addView(row);
    }
    private void trimPanel(){
        EditProject.Clip c=a.clip();if(c==null)return;
        a.inspector.addView(a.note("Source length "+EditorActivity.seconds(c.sourceDurationMs)+" s • using "+EditorActivity.seconds(c.inMs)+"–"+EditorActivity.seconds(c.outMs)+" s. The imported file is never changed."));
        timeField("Source in (seconds)",c.inMs,value->a.edit("Trim applied",()->a.project.trim(a.selected,value,c.outMs)));
        timeField("Source out (seconds)",c.outMs,value->a.edit("Trim applied",()->a.project.trim(a.selected,c.inMs,value)));
        durationPanel();
    }
    private void slipPanel(){
        EditProject.Clip c=a.clip();if(c==null)return;
        if(c.image){a.inspector.addView(a.note("Still pictures have no source segment to slip."));return;}
        a.inspector.addView(a.note("Slip shows a different part of the source while the clip keeps its timeline position and duration.\nAvailable: 0.00–"+EditorActivity.seconds(c.sourceDurationMs-(c.outMs-c.inMs))+" s"));
        timeField("Source in (seconds)",c.inMs,value->a.edit("Source segment slipped",()->TimelineEdits.slip(a.project,a.selected,value)));
        LinearLayout row=a.row();String[] names={"−1 s","−1 frame","+1 frame","+1 s"};
        for(int i=0;i<4;i++){
            final int direction=i<2?-1:1;final boolean byFrame=i==1||i==2;
            TextView b=a.button(names[i],v->{
                if(!a.layerEditable()||a.clip()!=c)return;
                long sourceIn=byFrame?TimelineEdits.stepFrames(c.inMs,a.project.frameRate,direction,c.speed)
                    :c.inMs+Math.round(direction*1000d*c.speed);
                a.edit("Source segment slipped",()->TimelineEdits.slip(a.project,a.selected,sourceIn));
            });
            b.setTextSize(11);row.addView(b,new LinearLayout.LayoutParams(0,a.dp(48),1));
        }
        a.inspector.addView(row);
    }
    private void speedPanel(){speedControls();a.inspector.addView(a.note("Speed changes timing explicitly, so the clip may extend past its earlier length. Audio and video stay synchronized."));}
    /** The rate ruler and quick rates, shared by the Speed tool and Layer Tools → Speed. */
    void speedControls(){
        EditProject.Clip c=a.clip();if(c==null)return;
        valueRow("Speed",c.speed,.25f,4,1,1,"×",v->TimelineEdits.speed(a.project,a.selected,Math.round(v*100)/100f),null,0,1);
        LinearLayout row=a.row();for(float s:new float[]{.5f,1,1.5f,2}){TextView b=a.button(trimZero(s)+"×",v->commit("Speed",s,x->TimelineEdits.speed(a.project,a.selected,x)));row.addView(b,new LinearLayout.LayoutParams(0,a.dp(48),1));}
        a.inspector.addView(row);
        if(!c.image) a.inspector.addView(a.button("Speed ramp…",v->SpeedRampPanel.show(a)));
    }
    private void fadePanel(boolean in){
        EditProject.Clip c=a.clip();if(c==null)return;long max=c.durationMs();
        valueRow(in?"Fade in":"Fade out",(in?c.fadeInMs:c.fadeOutMs)/1000f,0,max/1000f,0,1,"s",v->{long ms=Math.round(v*1000);if(in)c.fadeInMs=ms;else c.fadeOutMs=ms;},null,0,1);
    }
    private void extractPanel(){
        EditProject.Clip c=a.clip();if(c==null)return;
        a.inspector.addView(a.note("Creates an independent audio clip on a free audio layer, aligned with this video. It can be trimmed, moved and faded separately."));
        CheckBox mute=new CheckBox(a);mute.setText("Mute the original video's audio");mute.setTextColor(EditorActivity.TEXT);mute.setChecked(true);mute.setMinHeight(a.dp(48));a.inspector.addView(mute);
        a.inspector.addView(a.button("Extract audio",v->a.extractAudio(mute.isChecked())));
    }
    /** A saved clip-level key remains editable without consuming an additional slot. */
    private void chromaPanel(){
        EditProject.Clip c=a.clip();if(c==null)return;
        a.inspector.addView(a.note("Saved clip key. Turn it off before switching to sampled colors if you only want one key."));
        a.inspector.addView(a.button("Open sampled colors",v->a.effectCatalog.openKeyer()));
        CheckBox on=new CheckBox(a);on.setText("Remove key color");on.setTextColor(EditorActivity.TEXT);on.setChecked(c.chroma);on.setMinHeight(a.dp(48));
        on.setOnCheckedChangeListener((v,checked)->{if(a.layerEditable())a.edit("Chroma key updated",()->c.chroma=checked);});a.inspector.addView(on);
        swatches("Key color",c.keyColor,new int[]{0xFF00FF00,0xFF00B140,0xFF0047BB,0xFF0000FF},value->c.keyColor=value);
        valueRow("Tolerance",c.keyTolerance,0,1,.25f,100,"%",v->c.keyTolerance=v,null,0,1);
        valueRow("Edge softness",c.keySoftness,.001f,1,.08f,100,"%",v->c.keySoftness=Math.max(.001f,v),null,0,1);
        valueRow("Spill removal",c.keySpill,0,1,.5f,100,"%",v->c.keySpill=v,null,0,1);
    }
    interface ColorSetter{void set(int color);}
    void swatches(String title,int current,int[] colors,ColorSetter setter){
        a.inspector.addView(a.note(title+"  •  "+String.format(Locale.US,"#%06X",current&0xFFFFFF)));
        LinearLayout row=a.row();
        for(int color:colors){View chip=new View(a);android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();bg.setColor(color);bg.setCornerRadius(a.dp(6));bg.setStroke(a.dp(color==current?3:1),color==current?EditorActivity.CYAN:0xFF294357);chip.setBackground(bg);
            chip.setContentDescription(title+" "+String.format(Locale.US,"#%06X",color&0xFFFFFF));chip.setFocusable(true);chip.setOnClickListener(v->{if(a.layerEditable())a.edit(title+" updated",()->setter.set(color));});
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,a.dp(44),1);lp.rightMargin=a.dp(4);row.addView(chip,lp);}
        a.inspector.addView(row);
        a.inspector.addView(a.button("Color Selector",v->UniversalColorPicker.choose(a,current,
                rgb->a.edit(title+" updated",()->setter.set(rgb)))),new LinearLayout.LayoutParams(-1,-2));
        LinearLayout hex=a.row();EditText field=new EditText(a);field.setText(String.format(Locale.US,"#%06X",current&0xFFFFFF));field.setTextColor(EditorActivity.TEXT);field.setSingleLine(true);field.setContentDescription(title+" hex value");
        hex.addView(field,new LinearLayout.LayoutParams(0,a.dp(48),1));
        hex.addView(a.button("Set",v->{if(!a.layerEditable())return;try{int color=Color.parseColor(field.getText().toString().trim());a.edit(title+" updated",()->setter.set(color|0xFF000000));}catch(IllegalArgumentException e){a.tell("Use a color such as #40BFFF.");}}),new LinearLayout.LayoutParams(-2,a.dp(48)));
        a.inspector.addView(hex);
    }
    private static final int[] PALETTE={0xFFFFFFFF,0xFF000000,0xFF40BFFF,0xFF9FEAFF,0xFFFF4D6D,0xFFFFC145,0xFF6BE675,0xFFB388FF};
    private void colorPanel(){
        EditProject.Clip c=a.clip();EditProject.Overlay o=a.overlay();
        if(o!=null&&o.imageUri==null){a.fillPanel.build(a.inspector);return;}
        if(o!=null){a.inspector.addView(a.note("Image layers keep their own colors. Use Border & Shadow or Blending & Opacity."));return;}
        if(c==null||!c.supportsEffects())return;
        // Keep shortcuts on the same stack as the main inspector. Directly changing
        // c.effect here used to clobber the first effect, its settings and its keys.
        a.inspector.addView(a.button("Color effects",v->category("Effects")));
        a.inspector.addView(a.button("Chroma Key",v->runTool("Chroma Key")));
    }
    private void borderPanel(){
        EditProject.Overlay o=a.overlay();if(o==null){a.inspector.addView(a.note("Borders and shadows apply to text, shape and image layers."));return;}
        a.fillPanel.buildBorder(a.inspector,PALETTE);
    }
    /** Styles keeps a shortcut to the catalog; applying and tuning an effect happen in the Effects menu. */
    private void addEffectsButton(){
        TextView add=a.button("Add Effects",v->a.effectCatalog.open());add.setTextColor(BlackIceTheme.controlTextColors());add.setContentDescription("Add Effects");a.inspector.addView(add,new LinearLayout.LayoutParams(-1,a.dp(48)));
    }

    private void adjustmentPanel(LinearLayout into,EditProject.Overlay layer){
        into.addView(a.note("Effects apply to every visible layer below this one during its timeline range."));
        if(!locked()&&!a.uiLocked){
            LinearLayout row=a.row();
            row.addView(a.button("Effects",v->category("Effects")),new LinearLayout.LayoutParams(0,a.dp(48),1));
            row.addView(a.button("Mix",v->open("Mix",()->{
                EditProject.Overlay item=a.overlay();
                if(item!=null)percent("Mix",item.opacity,1f,value->item.opacity=value,item.motion,Motion.OPACITY);
            })),new LinearLayout.LayoutParams(0,a.dp(48),1));
            row.addView(a.button("Duration",v->category("Duration")),new LinearLayout.LayoutParams(0,a.dp(48),1));
            into.addView(row);
            playheadRow(null,layer);
            a.layerTools.layerOrder(into);
        }
        into.addView(a.button("Layer actions",v->a.moreMenu()),new LinearLayout.LayoutParams(-1,a.dp(48)));
    }
    private void effectsHome(){
        if(a.effectCatalog.target()!=null){
            String label=a.effectCatalog.target().hasEffects()?"Edit Effects":"Add Effects";
            TextView effects=a.button(label,v->category("Effects"));
            effects.setEnabled(!locked()&&!a.uiLocked);
            a.inspector.addView(effects,new LinearLayout.LayoutParams(-1,a.dp(48)));
        }else if(a.clip()!=null&&a.multiCount()<=1){
            a.inspector.addView(a.button("Audio effects",v->open("Audio",this::audioPanel)));
        }else{
            a.inspector.addView(a.note("Select one layer in the timeline to apply effects."));
            a.inspector.addView(a.button("Browse effects",v->a.effectCatalog.open()),new LinearLayout.LayoutParams(-1,a.dp(48)));
        }
        a.inspector.addView(a.button("Add adjustment layer",v->a.addAdjustmentLayer()),new LinearLayout.LayoutParams(-1,a.dp(48)));
        a.inspector.addView(a.button("Styles",v->open("Styles",this::stylesPanel)));
        a.inspector.addView(a.button("Transitions",v->open("Transitions",this::transitionsPanel)));
        a.inspector.addView(a.button("Animation",v->open("Animation",()->{if(a.selectedMotion()==null)a.inspector.addView(a.note("Select a layer in the timeline to animate it."));else animationPanel();})));
    }
    private void stylesPanel(){
        if(a.clip()==null&&a.overlay()==null){a.inspector.addView(a.note("Select a layer to edit its style."));return;}
        if(a.overlay()!=null){a.inspector.addView(a.button("Color & Fill",v->category("Color & Fill")));a.inspector.addView(a.button("Border & Shadow",v->category("Border & Shadow")));}
        a.inspector.addView(a.button("Blending & Opacity",v->category("Blending & Opacity")));
        a.inspector.addView(a.button("Saved presets",v->category("Presets")));
        addEffectsButton();
    }
    boolean canTransition(){
        if(a.clip()==null||a.clip().track!=0||a.multiCount()>1)return false;
        for(int i=a.selected+1;i<a.project.clips.size();i++)if(a.project.clips.get(i).track==0)return true;
        return false;
    }
    boolean matchesTransition(String query){
        String q=query.trim().toLowerCase(Locale.ROOT);
        if(q.length()<3)return false;
        for(String name:EngineSettings.TRANSITIONS)if(name.toLowerCase(Locale.ROOT).contains(q))return true;
        return "transitions".contains(q);
    }
    void openTransitions(){open("Transitions",this::transitionsPanel);}
    private void transitionsPanel(){
        EditProject.Clip c=a.clip();
        if(c==null||c.track!=0){a.inspector.addView(a.note("Select a main-sequence clip to set its transition into the next clip."));return;}
        EditProject.Clip next=null;for(int i=a.selected+1;i<a.project.clips.size();i++)if(a.project.clips.get(i).track==0){next=a.project.clips.get(i);break;}
        if(next==null){a.inspector.addView(a.note("Add another main-sequence clip after this one to use a transition."));return;}
        a.inspector.addView(a.note("Transition into "+next.name+". Timing follows the existing main-sequence overlap rules."));
        a.inspector.addView(a.button((c.transition<0?"● ":"")+"None",v->{if(a.layerEditable())a.edit("Transition removed",()->c.transition=-1);}));
        for(int i=0;i<EngineSettings.TRANSITIONS.length;i++){final int type=i;a.inspector.addView(a.button((c.transition==i?"● ":"")+EngineSettings.TRANSITIONS[i],v->{if(a.layerEditable())a.edit("Transition updated",()->c.transition=type);}));}
        valueRow("Transition duration",c.transitionMs/1000f,.1f,3,.5f,1,"s",v->c.transitionMs=Math.round(v*1000),null,0,1);
    }
    private void shapePanel(){
        EditProject.Overlay o=a.overlay();if(o==null||o.shape<=0)return;
        ShapeStylePanel.build(a,o,valueRefresh);
        a.inspector.addView(a.button("Reset natural proportions",v->{if(a.layerEditable())a.edit("Shape proportions reset",()->{o.aspect=1;o.heightScale=-1;o.skewX=o.skewY=0;o.motion.curves.get(Motion.HEIGHT).clear();o.motion.curves.get(Motion.SKEW_X).clear();o.motion.curves.get(Motion.SKEW_Y).clear();});}));
    }
    // Drafts belong only to the paused preview. Undo, autosave and export see committed text.
    private String draftProject,draftLayer,draftValue;
    private final Runnable refreshDraft=this::renderDraft;
    boolean textEntry(){return showing()&&("Edit Text".equals(title())||"Text settings".equals(title()));}
    private void renderDraft(){
        if(!a.active||a.isDestroyed())return;
        if(draftValue!=null&&(a.player!=null||a.previewPending))a.releasePreview();
        a.renderLive();
    }
    private void clearDraft(){
        if(draftValue==null)return;
        draftLayer=draftProject=draftValue=null;
        a.main.removeCallbacks(refreshDraft);
        a.main.post(refreshDraft);
    }
    private boolean draftMatches(EditProject.Overlay layer){
        return draftValue!=null&&a.project.id.equals(draftProject)&&(layer==null?draftLayer==null:layer.id.equals(draftLayer));
    }
    void previewText(EditProject snapshot){
        if(draftValue==null||!textEntry())return;
        if("Text settings".equals(title())){
            if(!draftMatches(null)||draftValue.trim().isEmpty())return;
            EditProject.Overlay layer=EditorActivity.textLayer(draftValue,1f,a.addDrawer.insertTime());
            snapshot.overlays.add(layer);
            frameForDraft(snapshot,layer);
        }else if(draftMatches(a.overlay())){
            for(EditProject.Overlay layer:snapshot.overlays)if(layer.id.equals(draftLayer)){
                layer.text=draftValue;
                frameForDraft(snapshot,layer);
                return;
            }
        }
    }
    // A layer can be selected from the list while the playhead is outside its span.
    // Show an interior frame only in the preview copy, without seeking the timeline.
    private static void frameForDraft(EditProject snapshot,EditProject.Overlay layer){
        if(snapshot.playheadMs<layer.startMs||snapshot.playheadMs>=layer.endMs)
            snapshot.playheadMs=layer.startMs+(layer.endMs-layer.startMs)/2;
    }
    void bindTextDraft(EditText text,EditProject.Overlay o){
        text.setText(draftMatches(o)?draftValue:o==null?"":o.text);
        text.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        // A hardware TAB can make the IME request show again just after Back hid it.
        // When keyboard focus leaves a draft for an action, dismiss that pending IME
        // request too; waiting for keyboardVisible() misses the in-flight show.
        text.setOnFocusChangeListener((view,focused)->{
            if(focused)return;
            a.main.post(()->{
                if(a.isDestroyed()||!a.hasWindowFocus())return;
                View next=a.getCurrentFocus();
                // Preserve typing when focus moves to another editor or returns to this draft.
                if(next==null||next==text||next.onCheckIsTextEditor())return;
                if(android.os.Build.VERSION.SDK_INT>=30){
                    android.view.WindowInsetsController controller=a.getWindow().getInsetsController();
                    if(controller!=null){
                        controller.hide(android.view.WindowInsets.Type.ime());
                        return;
                    }
                }
                android.view.inputmethod.InputMethodManager ime=
                        a.getSystemService(android.view.inputmethod.InputMethodManager.class);
                if(ime!=null)ime.hideSoftInputFromWindow(next.getWindowToken(),0);
            });
        });
        text.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(android.text.Editable value){
                if(!textEntry()||!text.isAttachedToWindow())return;
                if(o==null?!"Text settings".equals(title()):o!=a.overlay()||!"Edit Text".equals(title()))return;
                draftProject=a.project.id;draftLayer=o==null?null:o.id;draftValue=value.toString();
                a.main.removeCallbacks(refreshDraft);a.main.postDelayed(refreshDraft,40);
            }
        });
    }
    private void textPanel(){
        EditProject.Overlay o=a.overlay();if(o==null||!o.isText())return;
        EditText text=new EditText(a);
        text.setTextColor(EditorActivity.TEXT);text.setMinLines(2);text.setMaxLines(4);
        text.setContentDescription("Layer text");
        bindTextDraft(text,o);
        a.inspector.addView(text);
        a.inspector.addView(a.button("Apply text",v->{
            if(!a.layerEditable()||o!=a.overlay())return;
            String value=text.getText().toString();
            if(value.isEmpty()||value.length()>200){text.setError("Use 1 to 200 characters.");return;}
            a.hideEditorKeyboard();clearDraft();a.edit("Text updated",()->o.text=value);
        }));
        a.inspector.addView(a.button("Text Along Path",v->runTool("Text Along Path")));
    }
    private void textPathPanel(){
        EditProject.Overlay o=a.overlay();if(o==null||!o.isText())return;
        if(o.textPath==null){
            a.inspector.addView(a.button("Enable curved text",v->{if(a.layerEditable())a.edit("Text path enabled",()->o.textPath=new TextPath(.65f,0,false));}));
            return;
        }
        valueRow("Bend",o.textPath.bend,-1,1,.65f,100,"%",v->o.textPath=o.textPath.bend(v),null,0,1);
        valueRow("Path offset",o.textPath.offset,-1,1,0,100,"%",v->o.textPath=o.textPath.offset(v),null,0,1);
        a.inspector.addView(a.button(o.textPath.reverse?"Direction: reverse":"Direction: forward",v->{if(a.layerEditable())a.edit("Text path direction",()->o.textPath=o.textPath.reversed());}));
        a.inspector.addView(a.button("Reset to straight text",v->{if(a.layerEditable())a.edit("Text path reset",()->o.textPath=null);}));
    }
    private void fontPanel(){
        EditProject.Overlay o=a.overlay();if(o==null)return;String[] fonts={"sans-serif-medium","serif","monospace"},names={"Sans serif","Serif","Monospace"};
        for(int i=0;i<fonts.length;i++){final String f=fonts[i];a.gridAction((f.equals(o.font)?"● ":"")+names[i],()->{if(a.layerEditable())a.edit("Font updated",()->o.font=f);});}
        a.flushGrid();
    }
    private void alignmentPanel(){
        EditProject.Overlay o=a.overlay();if(o==null)return;String[] names={"Left","Center","Right"};
        for(int i=0;i<3;i++){final int al=i;a.gridAction((o.alignment==i?"● ":"")+names[i],()->{if(a.layerEditable())a.edit("Alignment updated",()->o.alignment=al);});}
        a.flushGrid();
    }
    private void presetsPanel(){
        EditProject.Clip c=a.clip();EditProject.Overlay o=a.overlay();
        a.inspector.addView(a.note("Saved presets are available in every project."));
        a.inspector.addView(a.button("Save current effects as preset",v->a.savePreset(PresetStore.EFFECTS,Attributes.EFFECTS|Attributes.STYLE)));
        a.inspector.addView(a.button("Save animation as preset",v->a.savePreset(PresetStore.ANIMATION,Attributes.ANIMATION)));
        for(String kind:new String[]{PresetStore.EFFECTS,PresetStore.ANIMATION}) for(PresetStore.Preset preset:a.presets.list(kind)){
            LinearLayout row=a.row();
            row.addView(a.button((kind.equals(PresetStore.EFFECTS)?"Effects: ":"Animation: ")+preset.name,v->{if(!a.layerEditable())return;Attributes attributes=Attributes.decode(preset.payload);
                a.edit("Preset applied",()->{int applied=c!=null?attributes.applyTo(c,attributes.categories):attributes.applyTo(o,attributes.categories);if(applied==0)throw new IllegalArgumentException("This preset does not apply to the selected layer.");});}),new LinearLayout.LayoutParams(0,a.dp(52),1));
            row.addView(a.compactButton("✕","Delete preset "+preset.name,v->a.deletePreset(preset)),new LinearLayout.LayoutParams(a.dp(52),a.dp(52)));
            a.inspector.addView(row);
        }
    }
    private void browseHome(){
        android.widget.ImageView cube=new android.widget.ImageView(a);cube.setImageDrawable(new V1Icon("Cube",EditorActivity.CYAN));cube.setContentDescription("Nothing selected");
        LinearLayout.LayoutParams cubeLp=new LinearLayout.LayoutParams(a.dp(52),a.dp(52));cubeLp.gravity=android.view.Gravity.CENTER_HORIZONTAL;cubeLp.topMargin=a.dp(18);a.inspector.addView(cube,cubeLp);
        TextView title=a.label("Nothing selected",16,EditorActivity.TEXT,false);title.setGravity(android.view.Gravity.CENTER);title.setPadding(0,a.dp(10),0,a.dp(4));a.inspector.addView(title);
        TextView hint=a.label("Select a clip in the timeline\nor preview to edit it.",12,EditorActivity.MUTED,false);hint.setGravity(android.view.Gravity.CENTER);hint.setPadding(0,0,0,a.dp(18));a.inspector.addView(hint);
        a.menuRow("Add","Add media, audio, text or shape",v->{a.tab=0;a.renderInspector();});
        a.menuRow("Settings","Project settings",v->{a.tab=4;a.renderInspector();});
        a.menuRow("Layers","Layers & visibility",v->{a.tab=3;a.renderInspector();});
        a.menuRow("Loop",a.project.loopInMs>=0?"Clear loop range":"Loop range…",v->a.loopDialog());
        a.menuRow("Flag","Markers & beats",v->open("Markers & beats",this::markersPanel));
    }
    // ---- Animation ---------------------------------------------------------------------------------
    /** Timeline ms → this layer's key time, and back. */
    long toMotion(long timeline){
        EditProject.Clip c=a.clip();EditProject.Overlay o=a.overlay();
        if(c!=null){
            EditProject.Placement p=a.project.placements().get(a.selected);
            if(timeline>=p.startMs&&timeline<=p.endMs)
                return Math.min(c.outMs,c.inMs+Math.round((timeline-p.startMs)*(double)c.speed));
        }else if(o!=null&&timeline>=o.startMs&&timeline<=o.endMs){
            return timeline-o.startMs;
        }
        throw new IllegalArgumentException("Choose a time inside the selected layer.");
    }
    private void snapKeys(Motion m,long from,long tolerance){
        if(m!=a.selectedMotion()||!a.layerEditable())return;
        long start,end;
        if(a.clip()!=null){
            EditProject.Placement p=a.project.placements().get(a.selected);
            start=p.startMs;end=p.endMs;
        }else{
            start=a.overlay().startMs;end=a.overlay().endMs;
        }
        ArrayList<Long> times=new ArrayList<>(a.project.markers);
        for(EditProject.Landmark marker:a.project.landmarks)times.add(marker.timeMs);
        long best=-1;
        for(long time:times){
            if(time<start||time>end)continue;
            if(best<0||Math.abs(time-a.project.playheadMs)<Math.abs(best-a.project.playheadMs))best=time;
        }
        if(best<0){a.tell("Add a marker inside the selected layer first.");return;}
        long target=best;
        a.edit("Keyframes snapped to marker",()->{
            Keyframes.moveAll(m,from,toMotion(target),tolerance);
            // Refresh the inspector and preview at the destination only on success.
            a.project.playheadMs=target;
        });
    }
    long toTimeline(long motion){EditProject.Clip c=a.clip();EditProject.Overlay o=a.overlay();if(c!=null){EditProject.Placement p=a.project.placements().get(a.selected);return p.startMs+Math.round((motion-c.inMs)/(double)c.speed);}return o.startMs+motion;}
    private void keyNavigation(int... props){
        Motion m=a.selectedMotion();
        if(m==null)return;
        boolean keyed=false;
        for(int property:props)if(!m.curves.get(property).isEmpty()){keyed=true;break;}
        if(!keyed)return;
        com.blackice.bc1.menu.KeyNavigation nav=new com.blackice.bc1.menu.KeyNavigation(a,48,
                ()->a.jumpKeyframe(false,props),()->a.jumpKeyframe(true,props));
        Runnable update=()->{
            long at=motionTime();
            nav.available(Keyframes.adjacent(m,at,false,props)>=0,Keyframes.adjacent(m,at,true,props)>=0);
        };
        update.run();valueRefresh.add(update);a.inspector.addView(nav);
    }
    boolean canUseMotionLab(){
        EditProject.EffectLayer layer=a.effectCatalog.target();
        return layer!=null&&!(layer instanceof EditProject.Overlay&&((EditProject.Overlay)layer).adjustment);
    }
    private void motionLabButtons(){
        if(!canUseMotionLab())return;
        String projectId=a.project.id,layerId=a.effectCatalog.target().id;
        a.inspector.addView(a.note("Apply editable motion to this layer. The preset replaces keys on affected properties inside the trim and ends at the current pose."));
        a.inspector.addView(a.note("Dolly Zoom: select the background. Keep the subject on a separate, unlinked layer above it to hold its size."));
        for(String preset:Keyframes.MOTION_LAB)a.gridAction(preset,()->{
            if(!canUseMotionLab()||!projectId.equals(a.project.id)||!layerId.equals(a.effectCatalog.target().id)||!a.layerEditable())return;
            EditProject.Clip c=a.clip();EditProject.Overlay o=a.overlay();
            Motion motion=a.selectedMotion();
            long start=c!=null?c.inMs:0,end=c!=null?c.outMs:o.endMs-o.startMs;
            float[] pose=currentPose();
            a.edit(preset+" applied",()->Keyframes.preset(motion,preset,start,end,pose));
        });
        a.flushGrid();
    }
    float[] currentPose(){
        EditProject.Clip c=a.clip();EditProject.Overlay o=a.overlay();
        float linked=c!=null?(c.heightScale<0?c.aspect:-1):(o.heightScale<0?o.aspect:-1);
        return Keyframes.motionLabValues(a.selectedMotion(),motionTime(),currentValues(),linked);
    }
    private void animationPanel(){
        Motion m=a.selectedMotion();if(m==null)return;EditProject.Clip c=a.clip();EditProject.Overlay o=a.overlay();long t=motionTime(),tol=tolerance();
        a.inspector.addView(a.note("◇ grey: not animated (edits change the static value) • ◇ blue: animated between keyframes • ◆ keyframe at the playhead. Keyframes follow the layer's content when it is moved, trimmed, split or duplicated."));
        keyNavigation(Keyframes.all());
        List<String> here=new ArrayList<>();for(int p=0;p<Motion.COUNT;p++)if(Keyframes.keyAt(m,p,t,tol)!=null)here.add(Motion.PROPERTIES[p]);
        a.inspector.addView(a.label(here.isEmpty()?"No keyframe at the playhead":"Keyframes here: "+String.join(", ",here),12,EditorActivity.TEXT,true));
        if(!here.isEmpty()){
            timeField("Move keyframes to (timeline seconds)",a.project.playheadMs,value->{
                if(m!=a.selectedMotion())return;
                long destination=toMotion(value);
                a.edit("Keyframes moved",()->Keyframes.moveAll(m,t,destination,tol));
            });
            LinearLayout row=a.row();
            row.addView(a.button("Snap to nearest marker",v->snapKeys(m,t,tol)),new LinearLayout.LayoutParams(0,a.dp(48),1));
            row.addView(a.button("Delete keyframes here",v->{if(a.layerEditable())a.edit("Keyframes deleted",()->Keyframes.deleteAll(m,t,tol));}),new LinearLayout.LayoutParams(0,a.dp(48),1));
            a.inspector.addView(row);
        }
        LinearLayout clip=a.row();clip.addView(a.button("Copy keyframes",v->a.copyKeys()),new LinearLayout.LayoutParams(0,a.dp(48),1));clip.addView(a.button("Paste at playhead",v->a.pasteKeys()),new LinearLayout.LayoutParams(0,a.dp(48),1));a.inspector.addView(clip);
        a.inspector.addView(a.note("Properties"));
        float[] current=currentValues();
        int[] props=c!=null?new int[]{Motion.X,Motion.Y,Motion.SCALE,Motion.HEIGHT,Motion.ROTATION,Motion.OPACITY,Motion.SKEW_X,Motion.SKEW_Y,Motion.ANCHOR_X,Motion.ANCHOR_Y,Motion.INTENSITY}:new int[]{Motion.X,Motion.Y,Motion.SCALE,Motion.HEIGHT,Motion.ROTATION,Motion.OPACITY,Motion.SKEW_X,Motion.SKEW_Y,Motion.ANCHOR_X,Motion.ANCHOR_Y};
        for(int p:props){LinearLayout row=a.row();row.setGravity(Gravity.CENTER_VERTICAL);row.addView(diamond(Motion.PROPERTIES[p],m,p,current[p]),new LinearLayout.LayoutParams(a.dp(48),a.dp(48)));
            int state=Keyframes.state(m,p,t,tol);row.addView(a.label(Motion.PROPERTIES[p]+"  ·  "+(state==Keyframes.STATIC?"not animated":m.curves.get(p).size()+" keyframes"),12,state==Keyframes.STATIC?EditorActivity.MUTED:EditorActivity.TEXT,false),new LinearLayout.LayoutParams(0,-2,1));
            if(state!=Keyframes.STATIC)row.addView(a.button("Easing",v->open(Motion.PROPERTIES[p]+" easing",()->curvePanel(p))));
            a.inspector.addView(row);}
        a.inspector.addView(a.note("Animation presets (use the layer's current values as the end state)"));
        // Fast playback rounds the timeline duration to whole milliseconds.
        // Round-tripping through it can overwrite a key just beyond Out.
        long start=c!=null?c.inMs:0,end=c!=null?c.outMs:o.endMs-o.startMs;
        for(String preset:Keyframes.PRESETS)a.gridAction(preset,()->{
            if(m!=a.selectedMotion()||!a.layerEditable())return;
            float[] pose=currentPose();
            a.edit(preset+" applied",()->Keyframes.preset(m,preset,start,end,pose));
        });
        a.flushGrid();
        if(canUseMotionLab()){
            a.inspector.addView(a.label("Motion & Keyframe",14,EditorActivity.TEXT,true));
            motionLabButtons();
        }
        for(PresetStore.Preset saved:a.presets.list(PresetStore.ANIMATION))a.addAction("Saved: "+saved.name,()->{if(!a.layerEditable())return;Attributes attr=Attributes.decode(saved.payload);a.edit("Animation preset applied",()->{if(c!=null)attr.applyTo(c,Attributes.ANIMATION);else attr.applyTo(o,Attributes.ANIMATION);});});
        a.inspector.addView(a.button("Save this animation as a preset",v->a.savePreset(PresetStore.ANIMATION,Attributes.ANIMATION)));
    }
    float[] currentValues(){EditProject.Clip c=a.clip();EditProject.Overlay o=a.overlay();
        if(c!=null)return new float[]{c.x,c.y,c.scale,c.rotation,c.opacity,c.intensity,c.skewX,c.skewY,c.anchorX,c.anchorY,c.heightScale<0?c.scale*c.aspect:c.heightScale,c.volume};
        return new float[]{o.x,o.y,o.scale,o.rotation,o.opacity,0,o.skewX,o.skewY,o.anchorX,o.anchorY,o.heightScale<0?o.scale*o.aspect:o.heightScale,0};}
    private void curvePanel(int property){
        Motion motion=a.selectedMotion();
        if(motion==null||motion.curves.get(property).isEmpty()){
            a.inspector.addView(a.note("Add a keyframe in Animation to adjust easing."));
            return;
        }
        a.easingControls.build(a.inspector,property);
    }
    // ---- Markers ------------------------------------------------------------------------------------
    private void markersPanel(){
        a.inspector.addView(a.note("Up to five project landmarks. Beat-detection cues remain saved separately."));a.inspector.addView(a.button("Manage timeline markers",v->LandmarkControls.show(a)));
        LinearLayout navigation=a.row();navigation.addView(a.button("‹ Previous marker",v->a.jumpMarker(false)),new LinearLayout.LayoutParams(0,a.dp(48),1));navigation.addView(a.button("Next marker ›",v->a.jumpMarker(true)),new LinearLayout.LayoutParams(0,a.dp(48),1));a.inspector.addView(navigation);
        a.inspector.addView(a.button("Detect beats from audio…",v->a.detectBeats()));
        for(int i=0;i<a.project.markers.size();i++){final int index=i;timeField("Beat cue "+(i+1),a.project.markers.get(i),value->a.edit("Beat cue moved",()->{a.project.markers.remove(index);if(!a.project.markers.contains(value))a.project.markers.add(Math.max(0,value));Collections.sort(a.project.markers);}));}
        if(!a.project.markers.isEmpty())a.inspector.addView(a.button("Clear beat cues",v->{if(a.editable())new com.blackice.bc1.TraceDialogBuilder(a).setTitle("Clear beat cues?").setMessage("The five timeline landmark slots are preserved.").setNegativeButton("Cancel",null).setPositiveButton("Clear",(d,w)->a.edit("Beat cues cleared",()->a.project.markers.clear())).show();}));
    }

    private void multiTools(){
        a.inspector.addView(a.note(a.multiCount()+" layers selected. They move and transform together."));
        String[] names={"Align starts","Align ends","Match duration","Close gaps","Group","Ungroup","Duplicate","Delete"};
        for(String n:names)a.gridAction(n,()->a.multiAction(n));
        a.flushGrid();
    }
}
