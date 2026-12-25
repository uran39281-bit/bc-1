package com.blackice.bc1;

import android.graphics.Typeface;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import com.blackice.bc1.editor.FillStyle;
import com.blackice.bc1.menu.*;
import java.util.Locale;
import java.util.function.DoubleSupplier;

/** Shape controls share Scale's adaptive row, keyframe target and numbered ruler. */
final class StylePercentCard {
    private StylePercentCard() {}

    static void add(FillPanel panel, LinearLayout into, String label, FillPanel.TrackSource source,
                    DoubleSupplier fallback, double resetValue) {
        EditorActivity a=panel.a;
        LinearLayout card=a.column();
        card.setBackground(MenuPalette.surface(a,false));
        card.setPadding(a.dp(8),a.dp(8),a.dp(8),a.dp(8));
        DoubleSupplier current=()->{
            if(!panel.visible())return 0;
            FillStyle.Track track=source.get();
            return track.assigned()?track.at(panel.time()):fallback.getAsDouble();
        };
        KeyframeButton key=new KeyframeButton(a,label+" keyframe",()->panel.commit(label+" keyframe",()->{
            FillStyle.Track track=source.get();
            if(!track.assigned())track.base=fallback.getAsDouble();
            track.toggle(panel.time());
            panel.activeEasing=label;
            a.easingControls.selectFill(panel.easingScope(label),track,panel.time());
        }));
        TextView name=a.label(label,14,EditorActivity.TEXT,true);
        TextView units=a.label("%",12,EditorActivity.MUTED,false);
        units.setPadding(a.dp(3),0,a.dp(3),0);
        EditText input=new EditText(a);
        input.setContentDescription(label+" exact value in percent");
        input.setTextSize(15);input.setTextColor(EditorActivity.TEXT);
        input.setTypeface(Typeface.DEFAULT_BOLD);
        input.setSingleLine(true);input.setSelectAllOnFocus(true);
        input.setGravity(Gravity.CENTER);
        input.setBackgroundTintList(null);
        input.setBackground(MenuPalette.surface(a,false));
        input.setPadding(a.dp(4),0,a.dp(4),0);
        input.setInputType(InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_FLAG_DECIMAL);
        input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        input.setOnEditorActionListener((v,action,event)->{
            if(action!=EditorInfo.IME_ACTION_DONE&&(event==null||event.getKeyCode()!=KeyEvent.KEYCODE_ENTER
                    ||event.getAction()!=KeyEvent.ACTION_DOWN))return false;
            try{
                double percent=Double.parseDouble(input.getText().toString().trim().replace(',','.'));
                if(!Double.isFinite(percent)||percent<0||percent>100)throw new NumberFormatException();
                input.clearFocus();
                if(Math.abs(percent-current.getAsDouble()*100)>.000001)
                    panel.commit(label+" updated",()->source.get().set(panel.time(),percent/100d));
                else panel.refresh();
            }catch(NumberFormatException invalid){input.setError("Enter a percentage from 0 to 100");}
            return true;
        });
        Button reset=new Button(a);
        reset.setText("Reset");reset.setAllCaps(false);reset.setTextSize(12);
        reset.setMinWidth(0);reset.setMinHeight(0);reset.setPadding(a.dp(3),0,a.dp(3),0);
        reset.setContentDescription("Reset "+label);
        BlackIceTheme.styleControl(reset,false);
        reset.setOnClickListener(v->{
            input.clearFocus();
            if(current.getAsDouble()!=resetValue)
                panel.commit(label+" reset",()->source.get().set(panel.time(),resetValue));
            else panel.refresh();
        });
        card.addView(new AdaptiveValueRow(a,key,name,input,units,reset,48));
        RulerView ruler=new RulerView(a,label+" percent",0,100,.5,new RulerView.Binding(){
            public double value(){return current.getAsDouble()*100;}
            public void begin(){input.clearFocus();panel.begin();}
            public void preview(double value){panel.live(()->source.get().set(panel.time(),value/100d));}
            public void commit(){panel.end(false);}
            public void cancel(){panel.end(true);}
        });
        card.addView(ruler,new LinearLayout.LayoutParams(-1,a.dp(64)));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=a.dp(8);
        into.addView(card,lp);
        panel.easing(into,label,source);
        panel.readers.add(()->{
            FillStyle.Track track=source.get();
            boolean editable=!a.uiLocked&&!a.selectionLocked();
            reset.setEnabled(editable);input.setEnabled(editable);key.setEnabled(editable);ruler.setEnabled(editable);
            key.state(!track.keys.isEmpty(),track.keys.containsKey(panel.time()));
            if(!input.hasFocus()){
                String text=String.format(Locale.US,"%.2f",current.getAsDouble()*100);
                if(!text.contentEquals(input.getText()))input.setText(text);
            }
            ruler.invalidate();
        });
    }
}
