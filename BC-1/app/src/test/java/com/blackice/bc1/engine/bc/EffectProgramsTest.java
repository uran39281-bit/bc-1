package com.blackice.bc1.engine.bc;

import com.blackice.bc1.editor.EffectInstance;
import com.blackice.bc1.editor.GradeLut;
import com.blackice.bc1.editor.PickerShader;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public final class EffectProgramsTest {
    @Test public void sharedPreviewAndExportResolverEvaluatesNamedControlsAtSourceTime() {
        EffectInstance blur = new EffectInstance(13);
        blur.params = new float[]{.1f,.25f};
        blur.parameterMotion().put(0,new com.blackice.bc1.editor.Motion.Key(1000,.2f));
        blur.parameterMotion().put(0,new com.blackice.bc1.editor.Motion.Key(3000,.8f));
        assertArrayEquals(new float[]{.2f,.25f,0,0},EffectPrograms.resolvedParams(blur,500),0f);
        assertArrayEquals(new float[]{.5f,.25f,0,0},EffectPrograms.resolvedParams(blur,2000),1e-6f);
        assertArrayEquals(new float[]{.8f,.25f,0,0},EffectPrograms.resolvedParams(blur,3500),0f);

        EffectInstance tile = new EffectInstance(81);
        tile.parameterMotion().put(0,new com.blackice.bc1.editor.Motion.Key(1000,.2f));
        tile.parameterMotion().put(0,new com.blackice.bc1.editor.Motion.Key(3000,.8f));
        assertArrayEquals(new float[]{.5f,.65f,.55f,0f},EffectPrograms.resolvedParams(tile,2000),1e-6f);

        EffectInstance mask = new EffectInstance(82);
        mask.parameterMotion().put(1,new com.blackice.bc1.editor.Motion.Key(1000,.25f));
        mask.parameterMotion().put(1,new com.blackice.bc1.editor.Motion.Key(3000,.75f));
        assertArrayEquals(new float[]{0f,.5f,.5f,.5f},EffectPrograms.resolvedParams(mask,2000),1e-6f);
    }

    @Test public void bypassSkipsWorkAndSuppressesSinglePassEvenAtFullStrength() {
        EffectInstance contrast = new EffectInstance(17);
        contrast.intensity = 0;
        List<EffectInstance> stack = List.of(contrast);
        assertTrue(EffectPrograms.visible(contrast));
        assertFalse(EffectPrograms.separate(stack));
        contrast.mix = .25f;
        assertTrue(EffectPrograms.separate(stack));
        assertTrue(EffectPrograms.anyVisible(stack));
        contrast.mix = 0;
        contrast.intensity = 1f;
        assertTrue(EffectPrograms.separate(stack));
        assertFalse(EffectPrograms.anyVisible(stack));
        contrast.mix = 1f;
        contrast.enabled = false;
        assertTrue(EffectPrograms.separate(stack));
        assertFalse(EffectPrograms.anyVisible(stack));
        assertTrue(EffectPrograms.anyVisible(List.of(contrast,new EffectInstance(25))));
    }

    @Test public void channelTableResolvesAdjacentLevelsAndRetainsIndependentChannelEdits() {
        GradeLut.Curves curves = new GradeLut.Curves();
        curves.black = 180;
        curves.white = 181;
        curves.move(1,0,0,255);
        curves.move(1,1,255,0);
        byte[] bytes = EffectPrograms.channelTable(curves);
        assertEquals(1024,bytes.length);
        for(int i=0;i<256;i++) {
            int value = i < 181 ? 0 : 255;
            assertEquals(255-value,bytes[4*i]&255);
            assertEquals(value,bytes[4*i+1]&255);
            assertEquals(value,bytes[4*i+2]&255);
            assertEquals(255,bytes[4*i+3]&255);
        }
    }

    @Test public void enhancedProgramsDoNotReplaceTheOriginalAlgorithmsOnLegacyEdits() throws Exception {
        for(int id=1;id< com.blackice.bc1.core.EffectCatalog.count();id++) {
            EffectInstance old = new EffectInstance(id);
            old.settings = new JSONObject();
            assertEquals("legacy mode "+id,id,EffectPrograms.variant(old));
            assertFalse(EffectPrograms.separate(List.of(old)));
        }
        EffectInstance grade = new EffectInstance(20);
        grade.settings = GradeLut.settings(grade,"curves",new GradeLut.Curves().json());
        assertTrue(EffectPrograms.separate(List.of(grade)));
        EffectInstance picker = new EffectInstance(69);
        picker.settings.put("picker",true)
                .put("samples",new JSONArray().put(PickerShader.sample(0xff00ff00)));
        assertTrue(EffectPrograms.separate(List.of(picker)));
        EffectInstance mixer = new EffectInstance(70);
        mixer.setModeParams(75,new float[]{.5f,.2f,.7f});
        assertTrue(EffectPrograms.separate(List.of(mixer)));
        assertNotEquals(EffectPrograms.variant(grade),EffectPrograms.variant(picker));
        assertNotEquals(EffectPrograms.variant(picker),EffectPrograms.variant(mixer));
        EffectInstance mirror = new EffectInstance(35);
        mirror.settings.put("mirrorFade",true);
        assertTrue(EffectPrograms.separate(List.of(mirror)));
        for(int mode=44;mode<=46;mode++){
            EffectInstance glitch = new EffectInstance(mode);
            glitch.settings.put("scanlines",true);
            assertTrue(EffectPrograms.separate(List.of(glitch)));
            glitch.settings.put("scanlines",false);
            assertFalse(EffectPrograms.separate(List.of(glitch)));
        }
    }
}
