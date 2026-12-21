package com.blackice.bc1;

import android.view.KeyEvent;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public final class InputBindingsTest {
    @Test public void oldKeyboardEntriesAndNewMouseEntriesShareOneSafeFormat(){
        assertEquals("62:0,54:4096,m4:4099",InputBindings.clean("62:0,54:4096,62:0,m4:4099,bad,,m3:0,42:999999"));
        assertTrue(InputBindings.contains("62:0,m32:2","m32:2"));
        assertFalse(InputBindings.contains("62:0",""));
        assertEquals("",InputBindings.clean(null));
    }
    @Test public void reassignKeepsOtherAliasesAndRejectsFalseEmptyConflicts(){
        Map<String,String> before=new LinkedHashMap<>();before.put("REDO","54:4097,53:4096,m2:0");before.put("PLAY","62:0");before.put("EMPTY","");
        assertEquals(Arrays.asList("REDO"),InputBindings.conflicts(before,"PLAY","53:4096"));
        Map<String,String> after=InputBindings.reassign(before,"PLAY","53:4096",true);
        assertEquals("54:4097,m2:0",after.get("REDO"));assertEquals("62:0,53:4096",after.get("PLAY"));
        assertEquals("54:4097,53:4096,m2:0",before.get("REDO"));
        assertTrue(InputBindings.conflicts(before,"PLAY","").isEmpty());
    }
    @Test public void perInputResetRestoresJustItsDefaultAndKeepsOtherCustomizations(){
        Map<String,String> defaults=new LinkedHashMap<>();defaults.put("PLAY","62:0");defaults.put("UNDO","54:4096");
        Map<String,String> customized=new LinkedHashMap<>();customized.put("PLAY","m4:0,40:4098");customized.put("UNDO","54:4096,62:0,m32:1");
        Map<String,String> reset=InputBindings.resetInput(customized,defaults,"62:0");
        assertEquals("m4:0,40:4098,62:0",reset.get("PLAY"));assertEquals("54:4096,m32:1",reset.get("UNDO"));
        assertEquals("40:4098,62:0",InputBindings.resetInput(reset,defaults,"m4:0").get("PLAY"));
    }
    @Test public void legacyPageKeyCustomizationsKeepOwnershipWhenLayerDefaultsAreIntroduced(){
        String up=InputBindings.key(KeyEvent.KEYCODE_PAGE_UP,InputBindings.CTRL),down=InputBindings.key(KeyEvent.KEYCODE_PAGE_DOWN,InputBindings.CTRL);
        Map<String,String> defaults=new LinkedHashMap<>();defaults.put("PLAY","62:0");defaults.put("SAVE","47:4096");defaults.put("UNDO","54:4096");defaults.put("MOVE_LAYER_UP",up);defaults.put("MOVE_LAYER_DOWN",down);
        Map<String,String> legacy=new LinkedHashMap<>();legacy.put("PLAY",up+",m4:0");legacy.put("SAVE",down);
        Map<String,String> upgraded=InputBindings.withDefaults(defaults,legacy);
        assertEquals(up+",m4:0",upgraded.get("PLAY"));assertEquals(down,upgraded.get("SAVE"));
        assertEquals("A new default must not display a duplicate assignment", "",upgraded.get("MOVE_LAYER_UP"));assertEquals("",upgraded.get("MOVE_LAYER_DOWN"));
        assertEquals("Unrelated defaults stay available","54:4096",upgraded.get("UNDO"));
        assertFalse("Reading migrated defaults does not modify saved preferences",legacy.containsKey("MOVE_LAYER_UP"));
        Map<String,String> reset=InputBindings.resetInput(upgraded,defaults,up);
        assertEquals("An explicit per-input reset restores the declared default",up,reset.get("MOVE_LAYER_UP"));assertEquals("m4:0",reset.get("PLAY"));assertEquals(down,reset.get("SAVE"));
        assertEquals(up,InputBindings.withDefaults(defaults,Collections.emptyMap()).get("MOVE_LAYER_UP"));
    }
    @Test public void keyboardHasAll104UniquePhysicalKeysIncludingNumericAndNavigationBanks(){
        List<InputKeyLayout.Key> keys=InputKeyLayout.standard();Set<Integer> codes=new HashSet<>();for(InputKeyLayout.Key key:keys){assertTrue("Duplicate key "+key.title,codes.add(key.code));assertTrue(key.width>=1);assertTrue(key.height>=1);}
        assertEquals(104,keys.size());
        for(int code:new int[]{KeyEvent.KEYCODE_F12,KeyEvent.KEYCODE_MOVE_HOME,KeyEvent.KEYCODE_MOVE_END,KeyEvent.KEYCODE_FORWARD_DEL,KeyEvent.KEYCODE_INSERT,KeyEvent.KEYCODE_SYSRQ,KeyEvent.KEYCODE_SCROLL_LOCK,KeyEvent.KEYCODE_BREAK,KeyEvent.KEYCODE_NUMPAD_0,KeyEvent.KEYCODE_NUMPAD_9,KeyEvent.KEYCODE_NUMPAD_ENTER,KeyEvent.KEYCODE_CTRL_RIGHT,KeyEvent.KEYCODE_ALT_RIGHT})assertTrue("Missing physical key "+code,codes.contains(code));
    }
}
