package com.blackice.bc1.editor;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class PickerShaderTest {
    @Test public void fourIndependentKeysSurviveModeChangeAndReload() throws Exception {
        EditProject.Overlay layer = new EditProject.Overlay();
        String id = layer.addEffect(69);
        EffectInstance key = layer.effect(id);
        assertFalse("Legacy hue-only mode remains untouched until sampling", PickerShader.active(key));
        JSONArray samples = new JSONArray();
        samples.put(PickerShader.sample(0xffff0000).put("range",.1));
        samples.put(PickerShader.sample(0xff00ff00).put("feather",.2));
        samples.put(PickerShader.sample(0xff0000ff).put("spill",.3));
        samples.put(PickerShader.sample(0xff404040));
        key.settings.put("picker",true).put("samples",samples)
                .put("action",PickerShader.REPLACE).put("destination",0xff9c3a11);
        layer.updateEffect(key);
        layer.switchMode(id,41);
        assertFalse(PickerShader.active(layer.effect(id)));
        EditProject.Overlay restored = new EditProject.Overlay();
        restored.readEffects(new JSONArray(layer.effectsJson().toString()),false);
        restored.switchMode(id,69);
        EffectInstance copy = restored.effect(id);
        assertTrue(PickerShader.active(copy));
        assertEquals(PickerShader.REPLACE,PickerShader.mode(copy.settings));
        assertEquals(0xff9c3a11,copy.settings.getInt("destination"));
        float[] colors = new float[16], bounds = new float[16];
        PickerShader.pack(copy.settings,colors,bounds);
        assertEquals(1f,colors[0],.0001f);
        assertEquals(1f,colors[5],.0001f);
        assertEquals(1f,colors[10],.0001f);
        assertEquals(64/255f,colors[12],.0001f);
        assertEquals(.1f,colors[3],.0001f);
        assertEquals(.2f,bounds[4],.0001f);
        assertEquals(.3f,bounds[10],.0001f);
        assertEquals("Neutral colors default to a narrow brightness range",0f,bounds[13],0f);
        assertTrue(bounds[1]>0);
    }

    @Test public void maskPreviewIsDetachedAndCannotBePersistedByAnImport() throws Exception {
        EffectInstance e = new EffectInstance(69);
        e.settings.put("picker",true).put("samples",new JSONArray().put(PickerShader.sample(0xff6677aa)));
        EffectInstance temp = e.copy(false);
        temp.settings.put("_maskReadback",true);
        temp.settings.getJSONArray("samples").getJSONObject(0).put("color",0xffffffff);
        assertFalse(e.settings.has("_maskReadback"));
        assertEquals(0xff6677aa,e.settings.getJSONArray("samples").getJSONObject(0).getInt("color"));
        PickerShader.validate(temp.settings);
        assertFalse(temp.settings.has("_maskReadback"));
    }

    @Test public void badImportedSamplesAreRejected() throws Exception {
        JSONArray samples = new JSONArray();
        JSONObject j = new JSONObject().put("picker",true).put("samples",samples);
        try{PickerShader.validate(j);fail("Missing sample accepted");}catch(JSONException expected){}
        samples.put(PickerShader.sample(0x00997711).put("feather",-.1));
        try{PickerShader.validate(j);fail("Negative feather accepted");}catch(JSONException expected){}
        samples.getJSONObject(0).put("feather",.5);
        PickerShader.validate(j);
        for(int i=0;i<4;i++)samples.put(PickerShader.sample(0xff000000));
        try{PickerShader.validate(j);fail("Five keys accepted");}catch(JSONException expected){}
    }
}
