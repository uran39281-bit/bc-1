package com.blackice.bc1;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.EffectInstance;
import com.blackice.bc1.editor.PickerShader;
import com.blackice.bc1.engine.bc.LayerCapture;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Locale;
import java.util.function.IntConsumer;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** One eyedropper for keying, replacement, artwork, gradients, borders and color tools. */
final class UniversalColorPicker {
    private static final String PALETTE="black-ice-sample", SWATCH="last-color";
    private static final int MAX_EDGE=1600;
    private UniversalColorPicker() { }

    static String hex(int color) { return String.format(Locale.ROOT,"#%06X",color & 0xffffff); }

    /** A file chooser or slow frame decode cannot silently apply to a new selection. */
    static final class Pending {
        final EditorActivity a;
        final EditProject project;
        final EditProject.EffectLayer layer;
        final long revision;
        final IntConsumer accept;
        Pending(EditorActivity a,IntConsumer accept) {
            this.a=a; this.accept=accept; project=a.project; revision=a.editRevision;
            layer=a.clip()!=null?a.clip():a.overlay();
        }
        boolean valid() {
            if(a.isFinishing()||a.isDestroyed())return false;
            if(project!=a.project||layer!=(a.clip()!=null?a.clip():a.overlay())||revision!=a.editRevision) {
                a.tell("The edit changed. Pick the color again.");
                return false;
            }
            return a.layerEditable();
        }
        void finish(int color) {
            if(!valid())return;
            save(a,color);
            accept.accept(color|0xff000000);
        }
        void inspect(Bitmap image,boolean mask) {
            if(!valid()) {if(image!=null)image.recycle();return;}
            if(image==null){a.tell("No frame available. Move the playhead onto visible footage or open a photo.");return;}
            if(!mask){SamplingGlass.open(a,image,this::finish);return;}
            BlackIceDialog d=new BlackIceDialog(a,"Selection mask","Color","White matches the samples. Black is outside the selection.");
            ImageView view=new ImageView(a);
            view.setImageBitmap(image);
            view.setAdjustViewBounds(true);
            view.setMaxHeight(a.dp(Math.max(100,a.getResources().getConfiguration().screenHeightDp-240)));
            view.setContentDescription("Color selection mask at the playhead");
            view.setBackgroundColor(Color.BLACK);
            d.content.addView(view,new LinearLayout.LayoutParams(-1,-2));
            d.footer("Done",true,d.dialog::dismiss);
            d.show();
        }
        void load(Source source,boolean mask) {
            a.tell(mask?"Rendering selection mask…":"Opening sample…");
            a.io.execute(()->{
                try{
                    Bitmap bitmap=source.read();
                    a.main.post(()->inspect(bitmap,mask));
                }catch(Exception|OutOfMemoryError failure){
                    String reason=failure instanceof LayerCapture.Unavailable?failure.getMessage():
                            "Cannot read this image. Try a different frame or photo.";
                    a.main.post(()->{if(valid())a.tell(reason);});
                }
            });
        }
        void input(String effect,boolean mask) {
            if(!valid()||layer==null)return;
            a.pausePlayback();
            EditProject copy=project.copy();
            load(()->LayerCapture.effectInput(a,copy,layer.id,effect,mask,540),mask);
        }
    }

    private interface Source {Bitmap read() throws Exception;}

    static void result(EditorActivity a,int resultCode,Intent data) {
        Pending pending=a.pickerRequest;
        a.pickerRequest=null;
        if(resultCode!=Activity.RESULT_OK||data==null||data.getData()==null)return;
        if(pending==null){a.tell("Open the color picker again to resume sampling.");return;}
        Uri photo=data.getData();
        if(!"content".equals(photo.getScheme())){a.tell("Choose a photo from Files.");return;}
        if(pending.valid())pending.load(()->decode(a,photo),false);
    }

    private static Bitmap decode(EditorActivity a,Uri uri)throws IOException {
        // Do not store the original, a permission or its URI. Only the chosen RGB enters the edit.
        if(Build.VERSION.SDK_INT>=28){
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(a.getContentResolver(),uri),(decoder,info,source)->{
                int w=info.getSize().getWidth(), h=info.getSize().getHeight();
                float scale=Math.min(1f,MAX_EDGE/(float)Math.max(w,h));
                decoder.setTargetSize(Math.max(1,Math.round(w*scale)),Math.max(1,Math.round(h*scale)));
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                decoder.setTargetColorSpace(android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB));
            });
        }
        BitmapFactory.Options o=new BitmapFactory.Options();
        o.inJustDecodeBounds=true;
        try(InputStream in=a.getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(in,null,o);}
        if(o.outWidth<=0||o.outHeight<=0)throw new IOException("Invalid picture size");
        o.inJustDecodeBounds=false;
        o.inSampleSize=1;
        while(Math.max(o.outWidth,o.outHeight)/o.inSampleSize>MAX_EDGE)o.inSampleSize*=2;
        Bitmap b;
        try(InputStream in=a.getContentResolver().openInputStream(uri)){b=BitmapFactory.decodeStream(in,null,o);}
        if(b==null)throw new IOException("Unreadable picture");
        Matrix m=new Matrix();
        try(InputStream in=a.getContentResolver().openInputStream(uri)){
            if(in!=null){
                int orientation=new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION,1);
                switch(orientation) {
                    case 2:m.setScale(-1,1);break;
                    case 3:m.setRotate(180);break;
                    case 4:m.setScale(1,-1);break;
                    case 5:m.setRotate(90);m.postScale(-1,1);break;
                    case 6:m.setRotate(90);break;
                    case 7:m.setRotate(270);m.postScale(-1,1);break;
                    case 8:m.setRotate(270);break;
                    default:break;
                }
            }
        }catch(IOException unsupportedMetadata){return b;}
        if(m.isIdentity())return b;
        Bitmap oriented=Bitmap.createBitmap(b,0,0,b.getWidth(),b.getHeight(),m,true);
        if(oriented!=b)b.recycle();
        return oriented;
    }

    private static void save(EditorActivity a,int rgb) {
        a.getSharedPreferences(PALETTE,Activity.MODE_PRIVATE).edit().putInt(SWATCH,rgb|0xff000000).apply();
    }

    static void choose(EditorActivity a,int initialColor,IntConsumer accept) {
        choose(a,initialColor,null,accept);
    }

    private static void choose(EditorActivity a,int initialColor,String effectId,IntConsumer accept) {
        if(!a.layerEditable())return;
        a.pausePlayback();
        Pending request=new Pending(a,accept);
        BlackIceDialog d=new BlackIceDialog(a,"Color Selector","Color",null);
        if(effectId!=null)action(a,d,"Layer before this effect",()->request.input(effectId,false));
        action(a,d,"Current preview",()->SampleFrame.capture(a,MAX_EDGE,image->request.inspect(image,false)));
        ArrayList<EditProject.Clip> photos=new ArrayList<>();
        for(EditProject.Clip c:a.project.library)if(c.image&&c.uri!=null)photos.add(c);
        if(!photos.isEmpty())action(a,d,"Project Media",()->{
            String[] names=new String[photos.size()];
            for(int i=0;i<names.length;i++)names[i]=photos.get(i).name;
            BlackIceDialog.choices(a,"Sample from Project Media",names,-1,i->{
                Uri uri=Uri.parse(photos.get(i).uri);
                request.load(()->decode(a,uri),false);
            });
        });
        action(a,d,"Open photo",()->{
            a.pickerRequest=request;
            try{
                a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),6373);
            }catch(android.content.ActivityNotFoundException failure){
                a.pickerRequest=null;
                a.tell("No file picker available. Choose an image from Project Media.");
            }
        });
        SharedPreferences saved=a.getSharedPreferences(PALETTE,Activity.MODE_PRIVATE);
        if(saved.contains(SWATCH)){
            int color=saved.getInt(SWATCH,Color.WHITE);
            d.content.addView(colorAction(a,"Last sample",color,()->{d.dialog.dismiss();request.finish(color);}));
        }
        EditText field=BlackIceDialog.field(a,"Hex color",hex(initialColor));
        field.setHint("#RRGGBB");
        field.setSelectAllOnFocus(true);
        d.content.addView(field);
        d.footer("Use HEX",true,()->{
            String value=field.getText().toString().trim();
            if(!value.matches("#?[A-Fa-f0-9]{6}")){field.setError("Enter six digits such as #47CA9F.");return;}
            d.dialog.dismiss();
            request.finish(Color.parseColor(value.startsWith("#")?value:"#"+value));
        });
        d.show();
    }

    private static void action(EditorActivity a,BlackIceDialog d,String label,Runnable run) {
        d.content.addView(a.button(label,v->{d.dialog.dismiss();run.run();}),new LinearLayout.LayoutParams(-1,-2));
    }

    private static LinearLayout colorAction(EditorActivity a,String title,int rgb,Runnable tap){
        LinearLayout line=a.row();
        View chip=new View(a);
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(rgb);bg.setStroke(a.dp(1),EditorActivity.MUTED);bg.setCornerRadius(a.dp(8));
        chip.setBackground(bg);chip.setOnClickListener(v->tap.run());
        chip.setContentDescription(title+" swatch "+hex(rgb));
        LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(a.dp(48),a.dp(48));
        size.rightMargin=a.dp(6);
        line.addView(chip,size);
        line.addView(a.button(title+"  "+hex(rgb),v->tap.run()),new LinearLayout.LayoutParams(0,-2,1));
        return line;
    }

    static boolean build(EditorActivity a,LinearLayout into,EffectInstance e) {
        if(e==null||e.type!=69)return false;
        return new Controls(a,into,e).show();
    }

    private interface Change { void write(JSONObject settings)throws JSONException; }

    private static final class Controls {
        final EditorActivity a;
        final LinearLayout into;
        final EffectInstance effect;
        final JSONObject settings;
        final int index;
        final JSONArray colors;

        Controls(EditorActivity a,LinearLayout into,EffectInstance e) {
            this.a=a;this.into=into;this.effect=e;
            settings=e.settings;
            colors=settings.optJSONArray("samples");
            index=Math.max(0,Math.min(colors==null?0:colors.length()-1,settings.optInt("selectedSample")));
        }

        EditProject.EffectLayer layer() {
            EditProject.EffectLayer c=a.effectCatalog.target();
            EffectInstance e=c==null?null:c.effect(effect.id);
            return e!=null&&e.type==69?c:null;
        }

        void update(Change change) {
            EditProject.EffectLayer c=layer();
            if(c==null)return;
            EffectInstance value=c.effect(effect.id);
            try {change.write(value.settings);}
            catch(JSONException failure){throw new IllegalArgumentException("Cannot save color selection.",failure);}
            c.updateEffect(value);
        }
        void apply(String message,Change change){
            if(layer()!=null&&a.layerEditable())a.edit(message,()->update(change));
        }

        void button(String title,Runnable tap) {
            into.addView(a.button(title,v->tap.run()),new LinearLayout.LayoutParams(-1,-2));
        }

        void toggle(String title,String key,boolean defaultOn) {
            boolean on=settings.optBoolean(key,defaultOn);
            TextView b=a.button(title+(on?" · On":" · Off"),v->apply(title+" updated",s->s.put(key,!on)));
            BlackIceTheme.styleControl(b,on);
            into.addView(b,new LinearLayout.LayoutParams(-1,-2));
        }

        void sample(int at,int start){
            choose(a,start,effect.id,rgb->apply("Sample updated",s->{
                JSONArray list=s.optJSONArray("samples");
                if(list==null)list=new JSONArray();
                if(at<0||at>=PickerShader.MAX)return;
                if(at<list.length())list.getJSONObject(at).put("color",rgb);
                else list.put(PickerShader.sample(rgb));
                s.put("samples",list).put("picker",true).put("selectedSample",at);
            }));
        }

        boolean show(){
            if(!PickerShader.active(effect)){
                int start=Color.HSVToColor(new float[]{360*effect.resolvedAt(a.panels.motionTime())[0],1,1});
                button("Color Selector",()->sample(0,start));
                if(colors!=null&&colors.length()>0)button("Restore sampled colors",()->apply("Samples restored",s->s.put("picker",true)));
                return false;
            }

            int action=PickerShader.mode(settings);
            String[] actions={"Remove","Keep only","Replace"};
            button("Action · "+actions[action],()->BlackIceDialog.choices(a,"Apply selection",actions,action,
                    i->apply("Color action updated",s->s.put("action",i))));
            JSONObject selected=colors.optJSONObject(index);
            if(selected==null){button("Reset samples",()->apply("Picker reset",s->{s.remove("samples");s.remove("picker");}));return true;}
            int rgb=selected.optInt("color",Color.GREEN);
            if(colors.length()>1){
                LinearLayout tabs=a.row();
                for(int i=0;i<Math.min(colors.length(),PickerShader.MAX);i++) {
                    int slot=i;
                    TextView tab=a.compactButton(String.valueOf(i+1),"Select sample "+(i+1),v->{
                        if(slot!=index)apply("Sample selected",s->s.put("selectedSample",slot));
                    });
                    BlackIceTheme.styleControl(tab,i==index);
                    tabs.addView(tab,new LinearLayout.LayoutParams(0,a.dp(48),1));
                }
                into.addView(tabs);
            }
            into.addView(colorAction(a,"Color Selector",rgb,()->sample(index,rgb)));
            if(colors.length()<PickerShader.MAX)button("+ Add sample",()->sample(colors.length(),rgb));
            if(colors.length()>1)button("Remove sample "+(index+1),()->apply("Sample removed",s->{
                JSONArray list=s.getJSONArray("samples");
                list.remove(index);
                s.put("selectedSample",Math.min(index,list.length()-1));
            }));
            if(action==PickerShader.REPLACE){
                int target=settings.optInt("destination",PickerShader.DEFAULT_DESTINATION);
                into.addView(colorAction(a,"Replace with",target,()->choose(a,target,
                        color->apply("Replacement updated",s->s.put("destination",color)))));
                toggle("Preserve shading","shading",true);
            }
            button("Preview mask",()->new Pending(a,color->{}).input(effect.id,true));
            button("Use as color",()->{
                save(a,rgb);
                a.tell("Saved "+hex(rgb)+". Choose Last sample in a color picker to reuse it.");
            });
            toggle("Brightness only","brightnessOnly",false);
            ruler("Tolerance",selected,"range",PickerShader.RANGE);
            ruler("Edge softness",selected,"feather",PickerShader.FEATHER);
            if(!settings.optBoolean("brightnessOnly")){
                ruler("Brightness range",selected,"light",0);
                if(action==PickerShader.REMOVE)ruler("Spill removal",selected,"spill",PickerShader.SPILL);
            }
            button("Switch to hue presets",()->apply("Hue presets restored",s->s.put("picker",false)));
            return true;
        }

        void ruler(String name,JSONObject selected,String field,float initial){
            double[] current={100*PickerShader.unit(selected,field,initial)};
            LinearLayout card=new LinearLayout(a);card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(a.dp(8),a.dp(8),a.dp(8),a.dp(8));
            card.setBackground(com.blackice.bc1.menu.MenuPalette.surface(a,false));
            card.setTag("picker-parameter-card-"+field);
            TextView label=a.label(name,14,EditorActivity.TEXT,true);
            TextView value=a.button(display(current[0]),v->a.numberDialog(name+" (%)",
                    String.format(Locale.ROOT,"%.1f",current[0]),text->{
                        double percent=Double.parseDouble(text);
                        if(!Double.isFinite(percent)||percent<0||percent>100)throw new IllegalArgumentException("Use 0 to 100.");
                        apply(name+" updated",s->s.getJSONArray("samples").getJSONObject(index).put(field,percent/100));
                    }));
            value.setContentDescription("Enter exact "+name+" percentage");
            value.setTooltipText(value.getContentDescription());
            TextView unit=a.label("%",12,EditorActivity.MUTED,false);unit.setPadding(a.dp(3),0,a.dp(3),0);
            TextView reset=a.button("Reset",v->apply(name+" reset",s->s.getJSONArray("samples").getJSONObject(index).put(field,initial)));
            reset.setContentDescription(name+" reset");reset.setTooltipText(reset.getContentDescription());
            // Sample thresholds are JSON settings, not animated parameters. Do not attach a fake diamond.
            card.addView(new com.blackice.bc1.menu.AdaptiveValueRow(a,null,label,value,unit,reset,
                    com.blackice.bc1.menu.InspectorStyle.controlDp(a,a.wideLayout)),new LinearLayout.LayoutParams(-1,-2));
            com.blackice.bc1.menu.RulerView.Binding binding=new com.blackice.bc1.menu.RulerView.Binding(){
                boolean active;
                @Override public double value(){return current[0];}
                @Override public void begin(){
                    if(layer()==null||a.liveBefore!=null||!a.layerEditable())return;
                    a.pausePlayback();a.beginLiveAdjust();active=a.liveBefore!=null;
                }
                @Override public void preview(double n){
                    if(!active||layer()==null)return;
                    current[0]=n;value.setText(display(n));
                    a.liveAdjust(()->update(s->s.getJSONArray("samples").getJSONObject(index).put(field,n/100)));
                }
                @Override public void commit(){
                    if(!active)return;
                    active=false;
                    if(layer()==null)a.cancelLiveAdjust();else a.endLiveAdjust(name+" updated",()->{});
                }
                @Override public void cancel(){if(active){active=false;a.cancelLiveAdjust();}}
            };
            View ruler=new com.blackice.bc1.menu.RulerView(a,name+" percent",0,100,1,binding);
            LinearLayout.LayoutParams rulerLp=new LinearLayout.LayoutParams(-1,a.dp(64));rulerLp.topMargin=a.dp(6);
            card.addView(ruler,rulerLp);
            boolean enabled=!a.uiLocked&&!a.selectionLocked();
            value.setEnabled(enabled);reset.setEnabled(enabled);ruler.setEnabled(enabled);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=a.dp(12);into.addView(card,lp);
        }
        String display(double value) {return String.format(Locale.ROOT,"%.1f",value);}
    }
}
