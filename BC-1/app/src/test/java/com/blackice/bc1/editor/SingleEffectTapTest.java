package com.blackice.bc1.editor;

import org.junit.Test;
import static org.junit.Assert.*;

public class SingleEffectTapTest {
    @Test public void addingSameModeCreatesFreshEnabledSlotWithoutChangingTheFirst(){
        EditProject.Clip layer=new EditProject.Clip();layer.image=true;
        String id=layer.addEffect(42);
        EffectInstance first=layer.effect(id);
        first.enabled=false;first.mix=.15f;layer.updateEffect(first);
        String added=layer.appendCatalogEffect(42);
        assertEquals(2,layer.effects().size());
        assertFalse(layer.effect(id).enabled);assertEquals(.15f,layer.effect(id).mix,0);
        assertFalse(id.equals(added));assertTrue(layer.effect(added).enabled);
        assertEquals(1f,layer.effect(added).mix,0);
        assertEquals(42,layer.effect(added).type);
    }
    @Test public void fullStackNeverOverwritesAnotherLayerOrAnotherMode(){
        EditProject.Overlay layer=new EditProject.Overlay();layer.shape=1;
        for(int type:new int[]{1,13,1})layer.appendCatalogEffect(type);
        String first=layer.effects().get(0).id;
        try{layer.appendCatalogEffect(2);fail();}catch(IllegalArgumentException expected){}
        assertEquals(3,layer.effects().size());assertEquals(first,layer.effects().get(0).id);
        assertEquals(13,layer.effects().get(1).type);
        assertEquals(1,layer.effects().get(2).type);
    }
}
