package com.blackice.bc1;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Keyboard and mouse regions are real focusable controls, including every navigation/numpad key. */
final class InputMappingDialog {
    private static final int UNIT=52;
    final Activity a;
    final AlertDialog dialog;
    final LinearLayout root,content,bank;
    final TextView selectedLabel,assignButton,resetButton;
    private final Map<View,String> inputs=new LinkedHashMap<>();
    private final Map<View,Integer> modifiers=new LinkedHashMap<>();
    private final List<TextView> tabs=new ArrayList<>();
    private int activeModifiers,tab;
    private String selected=InputBindings.key(KeyEvent.KEYCODE_SPACE,0);
    private String commandSearch="";
    private final View.OnLayoutChangeListener hostBounds=(v,l,t,r,b,ol,ot,or,ob)->{if(r-l!=or-ol||b-t!=ob-ot)fitWindow();};

    InputMappingDialog(Activity activity){
        a=activity;root=column();root.setPadding(dp(12),dp(8),dp(12),dp(12));root.setBackgroundColor(BlackIceTheme.BACKGROUND);
        dialog=new TraceDialogBuilder(a).setView(root).create();
        LinearLayout header=row();TextView title=text("Keyboard & Mouse Mapping",18,true);title.setTextColor(BlackIceTheme.ACCENT);header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        TextView close=action("×",()->dialog.dismiss());close.setTextSize(24);close.setContentDescription("Close Keyboard & Mouse Mapping");header.addView(close,new LinearLayout.LayoutParams(dp(48),dp(48)));root.addView(header);
        selectedLabel=text("",13,false);selectedLabel.setMinHeight(dp(56));selectedLabel.setGravity(Gravity.CENTER_VERTICAL);selectedLabel.setPadding(dp(4),dp(6),dp(4),dp(6));selectedLabel.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);root.addView(selectedLabel,new LinearLayout.LayoutParams(-1,-2));
        ScrollView scroll=new ScrollView(a);scroll.setFillViewport(true);scroll.setContentDescription("Input mapping settings");content=column();scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout tabRow=row();String[] names={"Keyboard","Mouse","Commands"};for(int i=0;i<names.length;i++){final int index=i;TextView item=action(names[i],()->{tab=index;renderBank();});tabs.add(item);tabRow.addView(item,new LinearLayout.LayoutParams(0,-2,1));}content.addView(tabRow);
        TextView modifierTitle=text("Combination",12,false);modifierTitle.setTextColor(BlackIceTheme.MUTED);modifierTitle.setPadding(dp(4),dp(8),0,dp(4));content.addView(modifierTitle);
        LinearLayout modifierRow=row();for(int bit:new int[]{Shortcuts.CTRL,Shortcuts.SHIFT,Shortcuts.ALT}){String name=bit==Shortcuts.CTRL?"Ctrl":bit==Shortcuts.SHIFT?"Shift":"Alt";TextView item=action(name,()->toggleModifier(bit));item.setContentDescription("Toggle "+name+" modifier");modifiers.put(item,bit);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(48),1);p.setMargins(dp(2),0,dp(2),dp(4));modifierRow.addView(item,p);}content.addView(modifierRow);
        bank=column();content.addView(bank,new LinearLayout.LayoutParams(-1,-2));
        TextView legend=text("Green border: assigned   ·   Green fill: selected\nKeyboard layout scrolls sideways on smaller screens.",12,false);legend.setTextColor(BlackIceTheme.MUTED);legend.setPadding(dp(4),dp(12),dp(4),dp(8));content.addView(legend);
        content.addView(action("Record a keyboard input",()->Shortcuts.record(a,token->{selected=token;activeModifiers=InputBindings.modifiers(token);tab=0;renderBank();},this::refresh)));
        content.addView(action("Restore all default mappings",()->new TraceDialogBuilder(a).setTitle("Restore all default mappings?").setMessage("Custom keyboard and mouse assignments will be removed.").setNegativeButton("Cancel",null).setPositiveButton("Restore",(d,w)->{Shortcuts.prefs(a).edit().clear().apply();refresh();}).show()));
        TextView help=text("Ctrl, Shift and Alt can be combined. Android and DeX keep their reserved shortcuts. International and media keys are below the keyboard; use Record for other keys delivered by your device.\n\nUnassigned mouse inputs keep normal editing. Custom mouse commands run over the preview and timeline; text fields and menus keep their usual input.",12,false);help.setTextColor(BlackIceTheme.MUTED);help.setPadding(dp(4),dp(12),dp(4),dp(12));content.addView(help);
        LinearLayout footer=row();footer.setPadding(0,dp(8),0,0);assignButton=action("Assign command",this::chooseCommand);resetButton=action("Reset input",()->{Shortcuts.resetInput(a,selected);refresh();});
        LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,-2,1);left.rightMargin=dp(4);footer.addView(assignButton,left);LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,-2,1);right.leftMargin=dp(4);footer.addView(resetButton,right);root.addView(footer);
        dialog.setOnShowListener(d->{Window window=dialog.getWindow();if(window!=null){window.setBackgroundDrawable(new ColorDrawable(BlackIceTheme.BACKGROUND));fitWindow();window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);}a.getWindow().getDecorView().addOnLayoutChangeListener(hostBounds);});
        dialog.setOnDismissListener(d->a.getWindow().getDecorView().removeOnLayoutChangeListener(hostBounds));
        renderBank();
    }
    void show(){dialog.show();}
    private void fitWindow(){Window window=dialog.getWindow();if(window==null)return;View host=a.getWindow().getDecorView();int width=host.getWidth()>0?host.getWidth():a.getResources().getDisplayMetrics().widthPixels,height=host.getHeight()>0?host.getHeight():a.getResources().getDisplayMetrics().heightPixels;window.setLayout(Math.min(dp(1240),Math.max(1,width-dp(24))),Math.min(dp(780),Math.max(1,height-dp(48))));}
    private int dp(float value){return Math.round(value*a.getResources().getDisplayMetrics().density);}
    private LinearLayout column(){LinearLayout view=new LinearLayout(a);view.setOrientation(LinearLayout.VERTICAL);return view;}
    private LinearLayout row(){LinearLayout view=new LinearLayout(a);view.setOrientation(LinearLayout.HORIZONTAL);view.setGravity(Gravity.CENTER_VERTICAL);return view;}
    private TextView text(String value,int sp,boolean bold){TextView view=new TextView(a);view.setText(value);view.setTextColor(BlackIceTheme.TEXT);view.setTextSize(sp);if(bold)view.setTypeface(null,Typeface.BOLD);return view;}
    private TextView action(String label,Runnable action){TextView view=text(label,13,true);view.setGravity(Gravity.CENTER);view.setMinHeight(dp(48));view.setPadding(dp(8),dp(6),dp(8),dp(6));view.setFocusable(true);view.setClickable(true);view.setContentDescription(label);view.setBackground(surface(false,false));view.setForeground(new RippleDrawable(ColorStateList.valueOf(0x2448E59F),null,null));view.setOnClickListener(v->action.run());view.setOnFocusChangeListener((v,focus)->{if(!inputs.containsKey(v)&&!modifiers.containsKey(v)&&!tabs.contains(v))v.setBackground(surface(false,focus));});return view;}
    private GradientDrawable surface(boolean selected,boolean assigned){GradientDrawable background=new GradientDrawable();background.setColor(selected?BlackIceTheme.ACCENT:BlackIceTheme.ELEVATED);background.setCornerRadius(dp(6));background.setStroke(dp(selected?2:1),assigned||selected?BlackIceTheme.ACCENT:BlackIceTheme.BORDER);return background;}

    private void toggleModifier(int modifier){activeModifiers^=modifier;selected=InputBindings.isMouse(selected)?InputBindings.mouse(InputBindings.code(selected),activeModifiers):InputBindings.key(InputBindings.code(selected),activeModifiers);refresh();}
    private void select(String token){selected=InputBindings.isMouse(token)?InputBindings.mouse(InputBindings.code(token),activeModifiers):InputBindings.key(InputBindings.code(token),activeModifiers);refresh();}
    private void renderBank(){
        bank.removeAllViews();inputs.clear();
        for(Map.Entry<View,Integer> entry:new ArrayList<>(modifiers.entrySet()))if(entry.getKey().getParent()!=null&&entry.getKey().getParent() instanceof FrameLayout)modifiers.remove(entry.getKey());
        if(tab==0)keyboard();else if(tab==1)mouse();else commands();
        refresh();
    }
    private void keyboard(){
        HorizontalScrollView scroll=new HorizontalScrollView(a);scroll.setHorizontalScrollBarEnabled(true);scroll.setContentDescription("Full keyboard: letters, function keys, navigation and numeric keypad");
        FrameLayout board=new FrameLayout(a);board.setPadding(0,0,0,0);board.setMinimumWidth(dp(23*UNIT));
        for(InputKeyLayout.Key key:InputKeyLayout.standard()){
            int modifier=InputKeyLayout.modifier(key.code);String token=InputBindings.key(key.code,0);
            TextView cap=action(key.title,()->{if(modifier!=0)toggleModifier(modifier);else select(token);});
            cap.setTextSize(key.width<1.5f?11:12);cap.setPadding(dp(2),dp(2),dp(2),dp(2));cap.setMinHeight(dp(48));cap.setMinWidth(dp(48));
            FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(dp(key.width*UNIT-4),dp(key.height*UNIT-4));p.leftMargin=dp(key.x*UNIT);p.topMargin=dp(key.y*UNIT);board.addView(cap,p);
            if(modifier!=0){modifiers.put(cap,modifier);cap.setContentDescription("Toggle "+key.title+" modifier");}else inputs.put(cap,token);
        }
        scroll.addView(board,new ViewGroup.LayoutParams(dp(23*UNIT),dp(6.25f*UNIT)));bank.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
        TextView heading=text("International & media keys",13,true);heading.setTextColor(BlackIceTheme.ACCENT);heading.setPadding(dp(4),dp(12),0,dp(8));bank.addView(heading);
        int columns=a.getResources().getConfiguration().screenWidthDp>=700?4:2;LinearLayout row=null;
        for(int i=0;i<InputKeyLayout.EXTRA.length;i++){
            if(i%columns==0){row=row();bank.addView(row,new LinearLayout.LayoutParams(-1,-2));}
            int key=InputKeyLayout.EXTRA[i];String token=InputBindings.key(key,0);TextView cap=action(Shortcuts.keyLabel(key),()->select(token));cap.setTextSize(11);inputs.put(cap,token);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.setMargins(dp(2),dp(2),dp(2),dp(2));row.addView(cap,p);
        }
    }
    private void mouse(){
        HorizontalScrollView scroll=new HorizontalScrollView(a);scroll.setContentDescription("Interactive mouse diagram");FrameLayout diagram=new FrameLayout(a);
        View body=new View(a);GradientDrawable shape=new GradientDrawable();shape.setColor(BlackIceTheme.PRIMARY);shape.setStroke(dp(2),BlackIceTheme.BORDER);shape.setCornerRadii(new float[]{dp(76),dp(76),dp(76),dp(76),dp(54),dp(54),dp(54),dp(54)});body.setBackground(shape);FrameLayout.LayoutParams bp=new FrameLayout.LayoutParams(dp(216),dp(264));bp.leftMargin=dp(88);bp.topMargin=dp(8);diagram.addView(body,bp);
        mouseCap(diagram,InputBindings.PRIMARY,"Left",96,24,64,112);mouseCap(diagram,InputBindings.SECONDARY,"Right",232,24,64,112);
        mouseCap(diagram,InputBindings.WHEEL_UP,"↑",168,24,56,48);mouseCap(diagram,InputBindings.MIDDLE,"Middle",164,80,64,56);mouseCap(diagram,InputBindings.WHEEL_DOWN,"↓",168,144,56,48);
        mouseCap(diagram,InputBindings.BACK,"Back",8,64,72,48);mouseCap(diagram,InputBindings.FORWARD,"Forward",8,120,72,48);
        TextView label=text("MOUSE",14,true);label.setGravity(Gravity.CENTER);label.setTextColor(BlackIceTheme.MUTED);FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(176),dp(48));lp.leftMargin=dp(108);lp.topMargin=dp(208);diagram.addView(label,lp);
        scroll.addView(diagram,new ViewGroup.LayoutParams(dp(320),dp(288)));bank.addView(scroll,new LinearLayout.LayoutParams(-1,-2));
        TextView note=text("Select a button or wheel direction to see and change its command. Back and Forward work when your mouse driver exposes them to Android.",13,false);note.setTextColor(BlackIceTheme.MUTED);note.setPadding(dp(4),dp(8),dp(4),dp(8));bank.addView(note);
    }
    private void mouseCap(FrameLayout into,int code,String label,int x,int y,int width,int height){String token=InputBindings.mouse(code,0);TextView view=action(label,()->select(token));view.setPadding(dp(4),dp(6),dp(4),dp(6));inputs.put(view,token);FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(dp(width),dp(height));p.leftMargin=dp(x);p.topMargin=dp(y);into.addView(view,p);}
    private void commands(){
        EditText search=new EditText(a);search.setTextSize(14);search.setSingleLine(true);search.setHint("Search commands or mappings");search.setContentDescription("Search commands or mappings");search.setTextColor(BlackIceTheme.TEXT);search.setHintTextColor(BlackIceTheme.MUTED);search.setText(commandSearch);search.setMinHeight(dp(48));bank.addView(search);
        LinearLayout rows=column();bank.addView(rows);Runnable render=()->{
            rows.removeAllViews();String query=commandSearch.toLowerCase(Locale.ROOT).trim();
            Map<String,String> bindings=Shortcuts.bindings(a);
            for(Shortcuts.Command command:Shortcuts.Command.values()){
                String caption=command.title+"\n"+Shortcuts.label(bindings.get(command.name()))+" · "+Shortcuts.category(command);if(!caption.toLowerCase(Locale.ROOT).contains(query))continue;
                TextView item=action(caption,()->Shortcuts.edit(a,command,this::renderBank));item.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);item.setPadding(dp(10),dp(8),dp(10),dp(8));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(4);rows.addView(item,p);
            }
            if(rows.getChildCount()==0)rows.addView(text("No matching commands",13,false));
        };
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){commandSearch=s.toString();render.run();}public void afterTextChanged(Editable value){}});render.run();
    }
    private boolean reserved(){return !InputBindings.isMouse(selected)&&Shortcuts.reserved(InputBindings.code(selected),activeModifiers);}
    void refresh(){
        Map<String,Shortcuts.Command> owners=Shortcuts.owners(a);Shortcuts.Command selectedCommand=owners.get(selected);boolean reserved=reserved();
        selectedLabel.setText(a.getString(R.string.input_mapping_selection,Shortcuts.label(selected),reserved?"Reserved by Android / DeX":selectedCommand==null?InputBindings.isMouse(selected)?"Unassigned · normal pointer behavior":"Unassigned":selectedCommand.title));
        assignButton.setEnabled(!reserved);resetButton.setEnabled(!reserved);assignButton.setAlpha(reserved?.45f:1);resetButton.setAlpha(reserved?.45f:1);
        for(int i=0;i<tabs.size();i++){TextView item=tabs.get(i);item.setSelected(tab==i);item.setTextColor(BlackIceTheme.ACCENT);item.setBackground(BlackIceTheme.tab(a.getResources().getDisplayMetrics().density,tab==i));}
        for(Map.Entry<View,Integer> entry:modifiers.entrySet()){TextView item=(TextView)entry.getKey();boolean on=(activeModifiers&entry.getValue())!=0;item.setSelected(on);item.setBackground(surface(on,on));item.setTextColor(on?BlackIceTheme.ON_ACCENT:BlackIceTheme.TEXT);}
        for(Map.Entry<View,String> entry:inputs.entrySet()){
            TextView item=(TextView)entry.getKey();String base=entry.getValue();String token=InputBindings.isMouse(base)?InputBindings.mouse(InputBindings.code(base),activeModifiers):InputBindings.key(InputBindings.code(base),activeModifiers);
            Shortcuts.Command owner=owners.get(token);boolean chosen=token.equals(selected),system=!InputBindings.isMouse(token)&&Shortcuts.reserved(InputBindings.code(token),activeModifiers);
            item.setSelected(chosen);item.setBackground(surface(chosen,owner!=null));item.setTextColor(chosen?BlackIceTheme.ON_ACCENT:system?BlackIceTheme.DISABLED:owner!=null?BlackIceTheme.ACCENT:BlackIceTheme.TEXT);
            String description=Shortcuts.label(token)+": "+(system?"system reserved":owner==null?"unassigned":owner.title)+(chosen?", selected":"");item.setContentDescription(description);item.setTooltipText(description);
        }
    }
    private void chooseCommand(){
        if(reserved())return;
        Shortcuts.Command[] commands=Shortcuts.Command.values();String[] names=new String[commands.length+1];names[0]=InputBindings.isMouse(selected)?"Unassigned · normal pointer behavior":"Unassigned";for(int i=0;i<commands.length;i++)names[i+1]=commands[i].title;
        final String input=selected;
        new TraceDialogBuilder(a).setTitle("Assign "+Shortcuts.label(input)).setItems(names,(d,index)->{if(index==0){Shortcuts.removeInput(a,input);refresh();}else Shortcuts.assignControl(a,commands[index-1],input,this::refresh);}).setNegativeButton("Cancel",null).show();
    }
}
