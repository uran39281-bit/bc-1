package com.blackice.bc1;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.view.KeyEvent;
import android.view.View;
import android.widget.*;
import java.util.*;

/** One persistent registry drives the visual map, conflict handling and live input dispatch. */
final class Shortcuts {
    static final int CTRL=KeyEvent.META_CTRL_ON,SHIFT=KeyEvent.META_SHIFT_ON,ALT=KeyEvent.META_ALT_ON;
    enum Command {
        PLAY("Play / Pause",KeyEvent.KEYCODE_SPACE,0),SAVE("Save project",KeyEvent.KEYCODE_S,CTRL),UNDO("Undo",KeyEvent.KEYCODE_Z,CTRL),REDO("Redo",KeyEvent.KEYCODE_Z,CTRL|SHIFT),IMPORT("Import media",KeyEvent.KEYCODE_I,CTRL),DUPLICATE("Duplicate selection",KeyEvent.KEYCODE_D,CTRL),SPLIT("Split selection",KeyEvent.KEYCODE_B,CTRL),DELETE("Delete timeline selection",KeyEvent.KEYCODE_FORWARD_DEL,0),PREVIOUS("Previous frame",KeyEvent.KEYCODE_DPAD_LEFT,0),NEXT("Next frame",KeyEvent.KEYCODE_DPAD_RIGHT,0),BACK_TEN("Back ten frames",KeyEvent.KEYCODE_DPAD_LEFT,SHIFT),FORWARD_TEN("Forward ten frames",KeyEvent.KEYCODE_DPAD_RIGHT,SHIFT),START("Timeline start",KeyEvent.KEYCODE_MOVE_HOME,0),END("Timeline end",KeyEvent.KEYCODE_MOVE_END,0),MARKER("Add timeline marker",KeyEvent.KEYCODE_M,0),ESCAPE("Cancel / Dismiss",KeyEvent.KEYCODE_ESCAPE,0),COPY("Copy attributes",KeyEvent.KEYCODE_C,CTRL),PASTE("Paste attributes",KeyEvent.KEYCODE_V,CTRL),ZOOM_IN("Zoom timeline in",KeyEvent.KEYCODE_EQUALS,CTRL),ZOOM_OUT("Zoom timeline out",KeyEvent.KEYCODE_MINUS,CTRL),PREVIOUS_MARKER("Previous timeline marker",KeyEvent.KEYCODE_COMMA,0),NEXT_MARKER("Next timeline marker",KeyEvent.KEYCODE_PERIOD,0),MOVE_LAYER_UP("Move Layer Up",KeyEvent.KEYCODE_PAGE_UP,CTRL),MOVE_LAYER_DOWN("Move Layer Down",KeyEvent.KEYCODE_PAGE_DOWN,CTRL);
        final String title;final int key,mod;Command(String title,int key,int mod){this.title=title;this.key=key;this.mod=mod;}
    }
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("keyboard-shortcuts",0);}
    static String defaultBinding(Command c){String s=InputBindings.key(c.key,c.mod);if(c==Command.REDO)s+=","+InputBindings.key(KeyEvent.KEYCODE_Y,CTRL);if(c==Command.DELETE)s+=","+InputBindings.key(KeyEvent.KEYCODE_DEL,0);return s;}
    static String binding(Context context,Command c){return bindings(context).get(c.name());}
    static Map<String,String> bindings(Context context){
        Map<String,?> stored=prefs(context).getAll();Map<String,String> customized=new LinkedHashMap<>();
        for(Command command:Command.values()){Object value=stored.get(command.name());if(value instanceof String)customized.put(command.name(),(String)value);}
        return InputBindings.withDefaults(defaults(),customized);
    }
    static Map<String,String> defaults(){Map<String,String> map=new LinkedHashMap<>();for(Command c:Command.values())map.put(c.name(),defaultBinding(c));return map;}
    static void save(Context context,Map<String,String> values){SharedPreferences.Editor editor=prefs(context).edit();for(Map.Entry<String,String> entry:values.entrySet())editor.putString(entry.getKey(),entry.getValue());editor.apply();}
    static String mouseLabel(int code){switch(code){case InputBindings.PRIMARY:return "Left mouse button";case InputBindings.SECONDARY:return "Right mouse button";case InputBindings.MIDDLE:return "Middle mouse button";case InputBindings.WHEEL_UP:return "Wheel up";case InputBindings.WHEEL_DOWN:return "Wheel down";case InputBindings.BACK:return "Mouse back button";case InputBindings.FORWARD:return "Mouse forward button";default:return "Mouse input";}}
    static String label(String bindings){
        ArrayList<String> parts=new ArrayList<>();for(String token:InputBindings.tokens(bindings)){
            int code=InputBindings.code(token),mod=InputBindings.modifiers(token);
            String name=InputBindings.isMouse(token)?mouseLabel(code):keyLabel(code);
            parts.add(((mod&CTRL)!=0?"Ctrl+":"")+((mod&SHIFT)!=0?"Shift+":"")+((mod&ALT)!=0?"Alt+":"")+((mod&KeyEvent.META_META_ON)!=0?"Meta+":"")+name);
        }
        return parts.isEmpty()?"Unassigned":String.join(" / ",parts);
    }
    static String keyLabel(int code){switch(code){case KeyEvent.KEYCODE_DEL:return "Backspace";case KeyEvent.KEYCODE_FORWARD_DEL:return "Delete";case KeyEvent.KEYCODE_MOVE_HOME:return "Home";case KeyEvent.KEYCODE_MOVE_END:return "End";case KeyEvent.KEYCODE_DPAD_LEFT:return "Left";case KeyEvent.KEYCODE_DPAD_RIGHT:return "Right";case KeyEvent.KEYCODE_DPAD_UP:return "Up";case KeyEvent.KEYCODE_DPAD_DOWN:return "Down";default:return KeyEvent.keyCodeToString(code).replace("KEYCODE_","").replace('_',' ');}}
    static int modifiers(KeyEvent e){return modifiers(e.getMetaState());}
    static int modifiers(int meta){return KeyEvent.normalizeMetaState(meta)&(CTRL|SHIFT|ALT|KeyEvent.META_META_ON);}
    static Map<String,Command> owners(Context context){Map<String,String> bindings=bindings(context);Map<String,Command> owners=new LinkedHashMap<>();for(Command c:Command.values())for(String token:InputBindings.tokens(bindings.get(c.name())))if(!owners.containsKey(token))owners.put(token,c);return owners;}
    static Command resolve(Context context,String token){Map<String,String> bindings=bindings(context);for(Command c:Command.values())if(InputBindings.contains(bindings.get(c.name()),token))return c;return null;}
    static Command resolve(Context context,KeyEvent e){return resolve(context,InputBindings.key(e.getKeyCode(),modifiers(e)));}
    static boolean reserved(int key,int mod){
        if(KeyEvent.isModifierKey(key)||(mod&KeyEvent.META_META_ON)!=0)return true;
        if(key==KeyEvent.KEYCODE_HOME||key==KeyEvent.KEYCODE_BACK||key==KeyEvent.KEYCODE_POWER||key==KeyEvent.KEYCODE_APP_SWITCH||key==KeyEvent.KEYCODE_SLEEP||key==KeyEvent.KEYCODE_WAKEUP)return true;
        if((mod&ALT)!=0&&(key==KeyEvent.KEYCODE_TAB||key==KeyEvent.KEYCODE_ESCAPE||key==KeyEvent.KEYCODE_F4))return true;
        return (mod&CTRL)!=0&&(key==KeyEvent.KEYCODE_SPACE||key==KeyEvent.KEYCODE_ESCAPE);
    }
    static boolean editingField(View focus){return focus instanceof EditText||focus instanceof NumberRuler||focus instanceof SeekBar||focus instanceof Spinner||focus instanceof CompoundButton||focus instanceof com.blackice.bc1.menu.RulerView||focus instanceof com.blackice.bc1.menu.CurveEditorView||focus instanceof com.blackice.bc1.menu.RotationDialView||focus instanceof com.blackice.bc1.menu.PositionTrackpadView;}
    private static boolean nativeNavigation(View focus,KeyEvent event){
        if(focus==null||!focus.isClickable()||modifiers(event)!=0)return false;
        int key=event.getKeyCode();return key==KeyEvent.KEYCODE_SPACE||key==KeyEvent.KEYCODE_ENTER||key==KeyEvent.KEYCODE_NUMPAD_ENTER||key==KeyEvent.KEYCODE_DPAD_CENTER||key==KeyEvent.KEYCODE_TAB||key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN||key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT;
    }
    static boolean dispatch(EditorActivity a,KeyEvent e){
        if(e.getAction()!=KeyEvent.ACTION_DOWN||a.loading||editingField(a.getCurrentFocus())||nativeNavigation(a.getCurrentFocus(),e))return false;
        Command command=resolve(a,e);if(command==null)return false;
        if(e.getRepeatCount()>0&&command!=Command.PREVIOUS&&command!=Command.NEXT&&command!=Command.BACK_TEN&&command!=Command.FORWARD_TEN)return true;
        return execute(a,command);
    }
    static boolean execute(EditorActivity a,Command command){
        if(a.loading||command==null)return false;
        switch(command){
            case PLAY:a.togglePlay();break;case SAVE:a.saveNow();break;case UNDO:a.undo(false);break;case REDO:a.undo(true);break;
            case IMPORT:a.openMediaBrowser();break;case DUPLICATE:a.duplicateSelected();break;case SPLIT:a.splitSelected();break;
            case DELETE:View focus=a.getCurrentFocus();if(focus==null||a.timeline!=null&&a.timeline.hasFocus()||a.previewControls!=null&&a.previewControls.hasFocus())a.deleteSelection();break;
            case PREVIOUS:case NEXT:case BACK_TEN:case FORWARD_TEN:
                int count=command==Command.BACK_TEN||command==Command.FORWARD_TEN?10:1;int direction=command==Command.PREVIOUS||command==Command.BACK_TEN?-1:1;a.pausePlayback();long frame=Math.round(a.project.playheadMs*a.project.frameRate/1000.0);a.seek(Math.round((frame+direction*count)*1000.0/a.project.frameRate));break;
            case START:a.pausePlayback();a.seek(0);break;case END:a.pausePlayback();a.seek(a.project.durationMs());break;case MARKER:a.toggleMarker();break;
            case PREVIOUS_MARKER:a.pausePlayback();a.jumpMarker(false);break;case NEXT_MARKER:a.pausePlayback();a.jumpMarker(true);break;case COPY:a.copyAttributes();break;case PASTE:a.pasteAttributes();break;case ZOOM_IN:a.zoomTimeline(1.5f,Float.NaN);break;case ZOOM_OUT:a.zoomTimeline(1/1.5f,Float.NaN);break;
            case MOVE_LAYER_UP:case MOVE_LAYER_DOWN:if(a.multiCount()<=1){if(a.overlay()!=null)a.moveRow(new int[]{1,a.selectedOverlay},command==Command.MOVE_LAYER_UP);else if(a.clip()!=null)a.moveRow(new int[]{0,a.clip().track},command==Command.MOVE_LAYER_UP);}break;
            case ESCAPE:if(a.effectCatalog.showing)a.effectCatalog.back();else if(a.mediaImportWindow.showing())a.mediaImportWindow.close();else{a.cancelLiveAdjust();if(a.panels.showing())a.panels.back();else if(a.mobile==null||!a.mobile.dismiss())a.deselect();}break;
        }return true;
    }
    static String category(Command c){switch(c){case SAVE:case IMPORT:return "Project";case UNDO:case REDO:case DUPLICATE:case SPLIT:case DELETE:case COPY:case PASTE:case MOVE_LAYER_UP:case MOVE_LAYER_DOWN:return "Editing";case ZOOM_IN:case ZOOM_OUT:case MARKER:case PREVIOUS_MARKER:case NEXT_MARKER:return "Timeline";case ESCAPE:return "Navigation";default:return "Playback";}}
    static String context(Command c){switch(c){case DELETE:return "Timeline or preview focused; selected unlocked layer";case DUPLICATE:case SPLIT:case COPY:case PASTE:case MOVE_LAYER_UP:case MOVE_LAYER_DOWN:return "Editor; selected layer";case ESCAPE:return "Editor; gesture or panel";default:return "Editor; outside text entry";}}
    static void show(Activity a){new InputMappingDialog(a).show();}
    static void edit(Activity a,Command command,Runnable refresh){new TraceDialogBuilder(a).setTitle(command.title).setItems(new String[]{"Record another shortcut","Remove mappings","Restore this default"},(d,i)->{
        if(i==1){prefs(a).edit().putString(command.name(),"").apply();refresh.run();return;}
        if(i==2){assign(a,command,defaultBinding(command),refresh);return;}
        record(a,token->assignControl(a,command,token,refresh),refresh);
    }).setNegativeButton("Cancel",(d,w)->refresh.run()).show();}
    interface Recorded {void input(String token);}
    static void record(Activity a,Recorded selected,Runnable cancel){
        AlertDialog record=new TraceDialogBuilder(a).setTitle("Press a shortcut").setMessage("Press a key with optional Ctrl, Shift or Alt. System shortcuts stay reserved. To map mouse buttons or the wheel, select them in the mouse diagram.").setNegativeButton("Cancel",(x,y)->cancel.run()).create();
        record.setOnCancelListener(d->cancel.run());
        record.setOnKeyListener((dialog,key,event)->{
            if(event.getAction()!=KeyEvent.ACTION_DOWN||KeyEvent.isModifierKey(key))return false;
            if(key==KeyEvent.KEYCODE_BACK)return false;
            int mod=modifiers(event);if(reserved(key,mod)){Toast.makeText(a,"This input is reserved by Android or DeX",Toast.LENGTH_SHORT).show();return true;}
            record.dismiss();selected.input(InputBindings.key(key,mod));return true;
        });record.show();
    }
    /** Legacy replace operation retained for command reset and earlier project versions. */
    static void assign(Activity a,Command target,String value,Runnable refresh){assign(a,target,value,false,refresh);}
    /** The visual map changes one selected input while preserving the command's other bindings. */
    static void assignControl(Activity a,Command target,String value,Runnable refresh){assign(a,target,value,true,refresh);}
    private static void assign(Activity a,Command target,String value,boolean append,Runnable refresh){
        Map<String,String> existing=bindings(a);List<String> conflicts=InputBindings.conflicts(existing,target.name(),value);
        Runnable save=()->{save(a,InputBindings.reassign(bindings(a),target.name(),value,append));refresh.run();};
        if(conflicts.isEmpty())save.run();else{
            List<String> titles=new ArrayList<>();for(String conflict:conflicts)titles.add(Command.valueOf(conflict).title);
            new TraceDialogBuilder(a).setTitle("Shortcut conflict").setMessage("Reassign "+label(value)+" from "+String.join(", ",titles)+"?").setNegativeButton("Cancel",(d,w)->refresh.run()).setPositiveButton("Reassign",(d,w)->save.run()).show();
        }
    }
    static void removeInput(Context context,String token){Map<String,String> values=bindings(context);for(Map.Entry<String,String> entry:values.entrySet())entry.setValue(InputBindings.remove(entry.getValue(),token));save(context,values);}
    static void resetInput(Context context,String token){save(context,InputBindings.resetInput(bindings(context),defaults(),token));}
}
