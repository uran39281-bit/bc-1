package com.blackice.bc1;

import android.view.KeyEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Physical 104-key ANSI layout. International/media inputs are also available in the extra bank. */
final class InputKeyLayout {
    private InputKeyLayout() {}
    static final class Key {
        final int code;final String title;final float x,y,width,height;
        Key(int code,String title,float x,float y,float width,float height){this.code=code;this.title=title;this.x=x;this.y=y;this.width=width;this.height=height;}
    }
    static List<Key> standard(){
        List<Key> keys=new ArrayList<>();
        add(keys,KeyEvent.KEYCODE_ESCAPE,"Esc",0,0,1,1);
        for(int i=0;i<12;i++)add(keys,KeyEvent.KEYCODE_F1+i,"F"+(i+1),2+i+(i/4)*.25f,0,1,1);
        add(keys,KeyEvent.KEYCODE_SYSRQ,"PrtSc",15.5f,0,1,1);add(keys,KeyEvent.KEYCODE_SCROLL_LOCK,"Scroll",16.5f,0,1,1);add(keys,KeyEvent.KEYCODE_BREAK,"Pause",17.5f,0,1,1);
        add(keys,KeyEvent.KEYCODE_GRAVE,"`",0,1.25f,1,1);
        for(int i=1;i<=10;i++)add(keys,i==10?KeyEvent.KEYCODE_0:KeyEvent.KEYCODE_1+i-1,String.valueOf(i%10),i,1.25f,1,1);
        add(keys,KeyEvent.KEYCODE_MINUS,"−",11,1.25f,1,1);add(keys,KeyEvent.KEYCODE_EQUALS,"=",12,1.25f,1,1);add(keys,KeyEvent.KEYCODE_DEL,"Backspace",13,1.25f,2,1);
        add(keys,KeyEvent.KEYCODE_TAB,"Tab",0,2.25f,1.5f,1);letters(keys,"QWERTYUIOP",1.5f,2.25f);
        add(keys,KeyEvent.KEYCODE_LEFT_BRACKET,"[",11.5f,2.25f,1,1);add(keys,KeyEvent.KEYCODE_RIGHT_BRACKET,"]",12.5f,2.25f,1,1);add(keys,KeyEvent.KEYCODE_BACKSLASH,"\\",13.5f,2.25f,1.5f,1);
        add(keys,KeyEvent.KEYCODE_CAPS_LOCK,"Caps Lock",0,3.25f,1.75f,1);letters(keys,"ASDFGHJKL",1.75f,3.25f);
        add(keys,KeyEvent.KEYCODE_SEMICOLON,";",10.75f,3.25f,1,1);add(keys,KeyEvent.KEYCODE_APOSTROPHE,"'",11.75f,3.25f,1,1);add(keys,KeyEvent.KEYCODE_ENTER,"Enter",12.75f,3.25f,2.25f,1);
        add(keys,KeyEvent.KEYCODE_SHIFT_LEFT,"Shift",0,4.25f,2.25f,1);letters(keys,"ZXCVBNM",2.25f,4.25f);
        add(keys,KeyEvent.KEYCODE_COMMA,",",9.25f,4.25f,1,1);add(keys,KeyEvent.KEYCODE_PERIOD,".",10.25f,4.25f,1,1);add(keys,KeyEvent.KEYCODE_SLASH,"/",11.25f,4.25f,1,1);add(keys,KeyEvent.KEYCODE_SHIFT_RIGHT,"Shift",12.25f,4.25f,2.75f,1);
        int[] lower={KeyEvent.KEYCODE_CTRL_LEFT,KeyEvent.KEYCODE_META_LEFT,KeyEvent.KEYCODE_ALT_LEFT,KeyEvent.KEYCODE_SPACE,KeyEvent.KEYCODE_ALT_RIGHT,KeyEvent.KEYCODE_META_RIGHT,KeyEvent.KEYCODE_MENU,KeyEvent.KEYCODE_CTRL_RIGHT};
        String[] labels={"Ctrl","Meta","Alt","Space","Alt","Meta","Menu","Ctrl"};float x=0;
        for(int i=0;i<lower.length;i++){float width=i==3?6.25f:1.25f;add(keys,lower[i],labels[i],x,5.25f,width,1);x+=width;}
        int[] nav={KeyEvent.KEYCODE_INSERT,KeyEvent.KEYCODE_MOVE_HOME,KeyEvent.KEYCODE_PAGE_UP,KeyEvent.KEYCODE_FORWARD_DEL,KeyEvent.KEYCODE_MOVE_END,KeyEvent.KEYCODE_PAGE_DOWN};
        String[] navigation={"Ins","Home","PgUp","Del","End","PgDn"};for(int i=0;i<nav.length;i++)add(keys,nav[i],navigation[i],15.5f+i%3,1.25f+i/3,1,1);
        add(keys,KeyEvent.KEYCODE_DPAD_UP,"↑",16.5f,4.25f,1,1);add(keys,KeyEvent.KEYCODE_DPAD_LEFT,"←",15.5f,5.25f,1,1);add(keys,KeyEvent.KEYCODE_DPAD_DOWN,"↓",16.5f,5.25f,1,1);add(keys,KeyEvent.KEYCODE_DPAD_RIGHT,"→",17.5f,5.25f,1,1);
        add(keys,KeyEvent.KEYCODE_NUM_LOCK,"Num",19,1.25f,1,1);add(keys,KeyEvent.KEYCODE_NUMPAD_DIVIDE,"/",20,1.25f,1,1);add(keys,KeyEvent.KEYCODE_NUMPAD_MULTIPLY,"×",21,1.25f,1,1);add(keys,KeyEvent.KEYCODE_NUMPAD_SUBTRACT,"−",22,1.25f,1,1);
        for(int row=0;row<3;row++)for(int col=0;col<3;col++){int number=7-row*3+col;add(keys,KeyEvent.KEYCODE_NUMPAD_0+number,String.valueOf(number),19+col,2.25f+row,1,1);}
        add(keys,KeyEvent.KEYCODE_NUMPAD_ADD,"+",22,2.25f,1,2);add(keys,KeyEvent.KEYCODE_NUMPAD_ENTER,"Enter",22,4.25f,1,2);add(keys,KeyEvent.KEYCODE_NUMPAD_0,"0",19,5.25f,2,1);add(keys,KeyEvent.KEYCODE_NUMPAD_DOT,".",21,5.25f,1,1);
        return Collections.unmodifiableList(keys);
    }
    private static void letters(List<Key> into,String letters,float x,float y){for(int i=0;i<letters.length();i++)add(into,KeyEvent.KEYCODE_A+letters.charAt(i)-'A',letters.substring(i,i+1),x+i,y,1,1);}
    private static void add(List<Key> into,int code,String title,float x,float y,float width,float height){into.add(new Key(code,title,x,y,width,height));}
    static int modifier(int key){switch(key){case KeyEvent.KEYCODE_CTRL_LEFT:case KeyEvent.KEYCODE_CTRL_RIGHT:return InputBindings.CTRL;case KeyEvent.KEYCODE_SHIFT_LEFT:case KeyEvent.KEYCODE_SHIFT_RIGHT:return InputBindings.SHIFT;case KeyEvent.KEYCODE_ALT_LEFT:case KeyEvent.KEYCODE_ALT_RIGHT:return InputBindings.ALT;default:return 0;}}
    static final int[] EXTRA={KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,KeyEvent.KEYCODE_MEDIA_STOP,KeyEvent.KEYCODE_MEDIA_PREVIOUS,KeyEvent.KEYCODE_MEDIA_NEXT,KeyEvent.KEYCODE_MEDIA_REWIND,KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,KeyEvent.KEYCODE_VOLUME_MUTE,KeyEvent.KEYCODE_VOLUME_DOWN,KeyEvent.KEYCODE_VOLUME_UP,KeyEvent.KEYCODE_LANGUAGE_SWITCH,KeyEvent.KEYCODE_YEN,KeyEvent.KEYCODE_RO,KeyEvent.KEYCODE_HENKAN,KeyEvent.KEYCODE_MUHENKAN,KeyEvent.KEYCODE_KATAKANA_HIRAGANA,KeyEvent.KEYCODE_EISU,KeyEvent.KEYCODE_NUMPAD_EQUALS,KeyEvent.KEYCODE_NUMPAD_COMMA,KeyEvent.KEYCODE_NUMPAD_LEFT_PAREN,KeyEvent.KEYCODE_NUMPAD_RIGHT_PAREN};
}
