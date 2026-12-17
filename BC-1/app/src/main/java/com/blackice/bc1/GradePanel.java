package com.blackice.bc1;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.EffectInstance;
import com.blackice.bc1.editor.GradeLut;
import com.blackice.bc1.editor.ProjectStore;
import com.blackice.bc1.engine.bc.LayerCapture;
import com.blackice.bc1.menu.MenuPalette;
import com.blackice.bc1.menu.RulerView;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import org.json.JSONException;
import org.json.JSONObject;

/** Tone Copy, .cube import and channel curves. A dialog edits a private draft until Apply. */
final class GradePanel {
    private static final int IMAGE = 6371, LUT = 6372;
    // Ticket contains no view or Activity references. An interrupted file pick can never edit a different layer.
    private static final WeakHashMap<EditorActivity,Ticket> tickets = new WeakHashMap<>();
    private static final class Ticket {
        final String project,layer,effect;
        final long revision;
        final int type;
        Ticket(EditorActivity a, String id) {
            EditProject.EffectLayer target=a.effectCatalog.target();
            project=a.project.id; layer=target.id; effect=id;
            revision=a.editRevision; type=target.effect(id).type;
        }
    }
    private final EditorActivity a;
    private final Ticket ticket;

    private GradePanel(EditorActivity activity,Ticket ticket){a=activity;this.ticket=ticket;}

    static void show(EditorActivity a,String id) {
        if(!a.layerEditable())return;
        EditProject.EffectLayer layer=a.effectCatalog.target();
        EffectInstance e=layer==null?null:layer.effect(id);
        if(e==null || (e.type!=11 && e.type!=20))return;
        a.pausePlayback();
        GradePanel panel=new GradePanel(a,new Ticket(a,id));
        if(e.type==20) panel.frame(panel::curves);
        else panel.looks();
    }

    private EffectInstance current() {
        if(a.isDestroyed() || a.isFinishing() || a.project==null)return null;
        EditProject.EffectLayer layer=a.effectCatalog.target();
        EffectInstance e=layer==null?null:layer.effect(ticket.effect);
        if(e==null || !ticket.project.equals(a.project.id) || !ticket.layer.equals(layer.id)
                || ticket.revision!=a.editRevision || ticket.type!=e.type){
            a.tell("The layer changed. Open the color controls again.");
            return null;
        }
        return e;
    }

    private boolean ready(){return current()!=null && a.layerEditable();}

    private void apply(String mode,JSONObject data,String title) {
        if(!ready())return;
        a.edit(title,()->{
            EditProject.EffectLayer target=a.effectCatalog.target();
            EffectInstance e=target.effect(ticket.effect);
            e.settings=GradeLut.settings(e,mode,data);
            GradeLut.validate(e);
            target.updateEffect(e);
        });
    }

    private void looks() {
        EffectInstance e=current();
        if(e==null)return;
        JSONObject saved=GradeLut.grade(e);
        String active=GradeLut.title(e);
        BlackIceDialog dialog=new BlackIceDialog(a,"Color Looks","Effects",
                "Current look · "+(active==null?"Ice Grade":active));
        dialog.content.addView(a.note("Tone Copy matches a reference photo to the selected layer at the playhead. Only the derived color settings are saved."));
        if(saved!=null && saved.has("tone")) {
            action(dialog,"Edit saved Tone Copy",()->frame(input->tone(input,GradeLut.Tone.read(saved.optJSONObject("tone")))));
        }
        action(dialog,"Tone Copy from Project Media",this::images);
        action(dialog,"Tone Copy from device",()->pick(IMAGE));
        dialog.rule(dialog.content);
        dialog.content.addView(a.note("Import a 1D or 3D .cube file. BLACK ICE saves a portable SDR copy up to 33³ with the project."));
        if(saved!=null && saved.has("cube")) {
            JSONObject cube=saved.optJSONObject("cube");
            action(dialog,"Use saved LUT · "+cube.optString("source")+" "+cube.optInt("sourceSize"),
                    ()->apply("cube",null,"Saved LUT selected"));
        }
        action(dialog,"Import .cube LUT",()->pick(LUT));
        if(active!=null) action(dialog,"Return to Ice Grade",()->apply("base",null,"Ice Grade selected"));
        dialog.footer("Close",false,dialog.dialog::dismiss);
        dialog.show();
    }

    private void action(BlackIceDialog dialog,String label,Runnable click) {
        TextView button=BlackIceDialog.action(a,label,false,()->{dialog.dialog.dismiss();if(ready())click.run();});
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.topMargin=a.dp(6);
        dialog.content.addView(button,p);
    }

    private void images(){
        LinkedHashMap<String,String> photos=new LinkedHashMap<>();
        for(EditProject.Clip c:a.project.library) if(c.image)photos.put(c.uri,c.name);
        for(EditProject.Clip c:a.project.clips) if(c.image)photos.put(c.uri,c.name);
        for(EditProject.Overlay o:a.project.overlays) if(o.imageUri!=null)photos.put(o.imageUri,o.label());
        if(photos.isEmpty()){a.tell("No photos in Project Media. Choose a device image.");pick(IMAGE);return;}
        ArrayList<String> uris=new ArrayList<>(photos.keySet());
        BlackIceDialog.choices(a,"Reference photo",photos.values().toArray(new String[0]),-1,
                index->{if(ready())image(Uri.parse(uris.get(index)));});
    }

    private void pick(int request) {
        tickets.put(a,ticket);
        try {
            a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType(request==IMAGE?"image/*":"*/*"),request);
        } catch(ActivityNotFoundException error) {
            tickets.remove(a);
            a.tell("No document picker is installed.");
        }
    }

    static boolean onActivityResult(EditorActivity a,int request,int result,Intent data) {
        if(request!=IMAGE && request!=LUT)return false;
        Ticket ticket=tickets.remove(a);
        if(result!=Activity.RESULT_OK || data==null || data.getData()==null)return true;
        if(ticket==null){a.tell("Reopen Color Looks to choose the file again.");return true;}
        GradePanel panel=new GradePanel(a,ticket);
        if(!panel.ready())return true;
        Uri uri=data.getData();
        if(request==IMAGE)panel.image(uri);
        else panel.background("Reading the LUT…",()->{
            try(InputStream stream=a.getContentResolver().openInputStream(uri)){
                return GradeLut.importCube(stream);
            }
        },cube->panel.apply("cube",cube,"LUT applied • Adjust Strength or add a keyframe"));
        return true;
    }

    private interface Work<T>{T run()throws Exception;}
    private <T> void background(String message,Work<T> operation,Consumer<T> finish) {
        if(!ready())return;
        a.tell(message);
        a.io.execute(()->{
            try{
                T result=operation.run();
                a.main.post(()->{
                    if(ready()){a.tell("Color tools ready");finish.accept(result);}
                    else if(result instanceof Bitmap)((Bitmap)result).recycle();
                });
            }catch(Exception | OutOfMemoryError error){
                a.main.post(()->{if(!a.isDestroyed())a.tell(error instanceof OutOfMemoryError ?
                        "Not enough memory to open this image." :
                        error.getMessage()==null ? "Could not open the selected file." : error.getMessage());});
            }
        });
    }

    /** Capture only the input to the current effect. Matching again never compounds the old grade. */
    private void frame(Consumer<Bitmap> done) {
        if(!ready())return;
        final EditProject copy;
        try{copy=ProjectStore.snapshot(a.project);}
        catch(RuntimeException error){a.tell("Could not read the current project.");return;}
        background("Sampling the input frame…",()->LayerCapture.effectInput(a,copy,ticket.layer,ticket.effect,false,180),done);
    }

    private void image(Uri uri) {
        background("Reading the reference photo…",()->decode(uri),bitmap->{
            BlackIceDialog dialog=new BlackIceDialog(a,"Reference area","Media","Drag a box to sample part of the photo.");
            GradeViews.Region area=new GradeViews.Region(a,bitmap);
            dialog.content.addView(area,new LinearLayout.LayoutParams(-1,a.dp(height(300))));
            TextView status=a.note("Full photo selected");
            area.changed=()->status.setText(area.describe());
            dialog.content.addView(status);
            dialog.footer("Full photo",false,area::reset);
            dialog.footer("Sample",true,()->{
                GradeLut.Stats reference;
                try{reference=area.stats();}
                catch(IllegalArgumentException invalid){status.setText(invalid.getMessage());return;}
                dialog.dialog.dismiss();
                frame(input->{
                    try{
                        GradeLut.Stats source=GradeViews.stats(input);
                        tone(input,new GradeLut.Tone(source,reference));
                    }catch(IllegalArgumentException invalid){a.tell(invalid.getMessage());}
                });
            });
            dialog.show();
        });
    }

    private Bitmap decode(Uri uri)throws IOException {
        if(Build.VERSION.SDK_INT>=28) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(a.getContentResolver(),uri),
                    (decoder,info,source)->{
                        int w=info.getSize().getWidth(), h=info.getSize().getHeight();
                        float scale=Math.min(1f,768f/Math.max(w,h));
                        decoder.setTargetSize(Math.max(1,Math.round(w*scale)),Math.max(1,Math.round(h*scale)));
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        decoder.setTargetColorSpace(android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB));
                    });
        }
        BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;
        try(InputStream in=a.getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(in,null,options);}
        options.inJustDecodeBounds=false;options.inSampleSize=1;
        while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>768)options.inSampleSize*=2;
        try(InputStream in=a.getContentResolver().openInputStream(uri)){
            Bitmap result=BitmapFactory.decodeStream(in,null,options);
            if(result==null)throw new IOException("Could not open this photo.");
            return result;
        }
    }

    private int height(int desired){
        int available=a.getResources().getConfiguration().screenHeightDp;
        return Math.max(120,Math.min(desired,available-222));
    }

    private GradeViews.Proof proof(BlackIceDialog dialog,Bitmap input,GradeLut.Mapping draft) {
        EffectInstance e=current();
        float mix=e.strength(a.panels.motionTime())*e.mix;
        GradeViews.Proof proof=new GradeViews.Proof(a,input,draft,mix);
        dialog.content.addView(proof.view,new LinearLayout.LayoutParams(-1,a.dp(height(158))));
        dialog.content.addView(proof.status);
        proof.update();
        return proof;
    }

    private void tone(Bitmap input,GradeLut.Tone tone) {
        BlackIceDialog dialog=new BlackIceDialog(a,"Tone Copy","Effects","Hold the image to compare. Animate Strength in Effects.");
        GradeViews.Proof proof=proof(dialog,input,tone);
        ruler(dialog,"Color",0,100,()->tone.color,v->tone.color=v,proof::update);
        ruler(dialog,"Light",0,100,()->tone.light,v->tone.light=v,proof::update);
        ruler(dialog,"Contrast",0,100,()->tone.contrast,v->tone.contrast=v,proof::update);
        toggle(dialog,"Protect skin tones",tone.skin,v->{tone.skin=v;proof.update();});
        toggle(dialog,"Preserve highlights",tone.highlights,v->{tone.highlights=v;proof.update();});
        dialog.footer("Cancel",false,dialog.dialog::dismiss);
        dialog.footer("Apply",true,()->{
            try{apply("tone",tone.json(),"Tone Copy applied");dialog.dialog.dismiss();}
            catch(JSONException error){a.tell("Cannot save this grade.");}
        });
        dialog.show();
    }

    private void toggle(BlackIceDialog dialog,String title,boolean checked,Consumer<Boolean> callback) {
        CheckBox box=new CheckBox(a);
        box.setText(title);box.setTextColor(MenuPalette.TEXT);box.setChecked(checked);
        box.setMinHeight(a.dp(48));box.setButtonTintList(android.content.res.ColorStateList.valueOf(MenuPalette.ACCENT));
        box.setOnCheckedChangeListener((v,value)->callback.accept(value));
        dialog.content.addView(box);
    }

    private void ruler(BlackIceDialog dialog,String label,int low,int high,IntSupplier get,IntConsumer set,Runnable changed) {
        TextView value=BlackIceDialog.text(a,label+" · "+get.getAsInt(),14,true);
        dialog.content.addView(value);
        dialog.content.addView(new RulerView(a,label,low,high,1,new RulerView.Binding(){
            int start;
            public double value(){return get.getAsInt();}
            public void begin(){start=get.getAsInt();}
            public void preview(double v){
                set.accept((int)Math.round(v));
                value.setText(label+" · "+get.getAsInt());
            }
            public void commit(){changed.run();}
            public void cancel(){preview(start);}
        }));
    }

    private void curves(Bitmap input) {
        EffectInstance e=current();
        if(e==null)return;
        JSONObject saved=GradeLut.grade(e);
        GradeLut.Curves curves=saved!=null && saved.has("curves")?
                GradeLut.Curves.read(saved.optJSONObject("curves")) : new GradeLut.Curves();
        BlackIceDialog dialog=new BlackIceDialog(a,"RGB curves","Effects","Tap to add a point. Drag to adjust it.");
        GradeViews.Proof proof=proof(dialog,input,curves);
        GradeViews.Graph graph=new GradeViews.Graph(a,curves,proof.histogram,proof::update);
        LinearLayout channels=a.row();
        dialog.content.addView(channels);
        String[] names={"RGB","R","G","B"};
        TextView[] buttons=new TextView[4];
        for(int i=0;i<4;i++){
            int index=i;
            buttons[i]=BlackIceDialog.action(a,names[i],false,()->{
                graph.select(index);
                for(int j=0;j<4;j++)BlackIceTheme.styleControl(buttons[j],index==j);
            });
            channels.addView(buttons[i],new LinearLayout.LayoutParams(0,-2,1));
        }
        BlackIceTheme.styleControl(buttons[0],true);
        dialog.content.addView(graph,new LinearLayout.LayoutParams(-1,a.dp(height(228))));
        dialog.content.addView(graph.position);
        LinearLayout tools=a.row();
        tools.addView(BlackIceDialog.action(a,"Delete point",false,graph::remove),new LinearLayout.LayoutParams(0,-2,1));
        tools.addView(BlackIceDialog.action(a,"Reset channel",false,graph::reset),new LinearLayout.LayoutParams(0,-2,1));
        dialog.content.addView(tools);
        ruler(dialog,"Black point",0,254,()->curves.black,v->curves.black=Math.min(v,curves.white-1),proof::update);
        ruler(dialog,"White point",1,255,()->curves.white,v->curves.white=Math.max(v,curves.black+1),proof::update);
        if(GradeLut.size(e)>0)action(dialog,"Return to Levels",()->apply("base",null,"Levels selected"));
        dialog.footer("Cancel",false,dialog.dialog::dismiss);
        dialog.footer("Apply",true,()->{
            try{apply("curves",curves.json(),"RGB curves applied");dialog.dialog.dismiss();}
            catch(JSONException error){a.tell("Cannot save these curves.");}
        });
        dialog.show();
    }
}
