package com.blackice.bc1.editor;

import org.json.JSONObject;
import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public class MixerShaderTest {
    private static float[] data(EffectInstance e, long timeMs) {
        float[] data = new float[40];
        Arrays.fill(data, Float.NaN);
        MixerShader.pack(e, timeMs, data);
        for (float v : data) assertTrue("Missing or invalid uniform", Float.isFinite(v));
        return data;
    }

    @Test public void legacyGradesUseTheirOriginalProgramUntilExtended() throws Exception {
        for (int t : new int[]{21, 57, 58, 67, 68, 70, 75, 77, 78, 79, 80}) {
            JSONObject legacy = new EffectInstance(t).json();
            legacy.remove("settings");
            EffectInstance grade = EffectInstance.read(legacy);
            assertFalse(MixerShader.active(grade));
            assertFalse(MixerShader.active(EffectInstance.read(grade.json())));
        }
        EffectInstance red = new EffectInstance(70);
        assertTrue(MixerShader.active(red));
        assertTrue(MixerShader.active(EffectInstance.read(red.json())));
    }

    @Test public void eachBandKeepsItsOwnSettingsAndStrengthAnimation() throws Exception {
        EditProject.Clip clip = new EditProject.Clip();
        String id = clip.addEffect(70);
        for (int t = 70; t <= 77; t++) {
            clip.switchMode(id, t);
            EffectInstance band = clip.effect(id);
            if (t != 70) assertArrayEquals(new float[]{.5f,.5f,.5f,0}, band.resolved(), 0f);
            band.params = new float[]{(t - 70) / 10f, .2f, .3f};
            band.motion.put(Motion.INTENSITY, new Motion.Key(0, 0f));
            band.motion.put(Motion.INTENSITY, new Motion.Key(2000, (t - 69) / 10f));
            clip.updateEffect(band);
        }
        clip.switchMode(id, 21);
        assertEquals(0f, clip.effect(id).intensity, 0f);
        EffectInstance global = clip.effect(id);
        global.intensity = .125f;
        clip.updateEffect(global);
        clip.switchMode(id, 58);
        EffectInstance select = clip.effect(id);
        assertArrayEquals(new float[]{0f,.5f,.5f,.5f}, select.resolved(), 0f);
        select.params = new float[]{.12f,.22f,.32f,.42f};
        select.intensity = .7f;
        clip.updateEffect(select);
        assertEquals(1, clip.effects().size());
        float[] expect = data(clip.effect(id), 1000);
        for (int i = 0; i < 8; i++) {
            assertArrayEquals(new float[]{i / 10f, .2f, .3f, (i+1) / 20f},
                    Arrays.copyOfRange(expect, i*4, i*4+4), 1e-6f);
        }
        assertArrayEquals(new float[]{.12f,.22f,.32f,.42f,.125f,.7f,1f,3f},
                Arrays.copyOfRange(expect, 32, 40), 0f);
        EditProject.Clip restored = new EditProject.Clip();
        restored.readEffects(clip.effectsJson(), false);
        for (int t : new int[]{21, 70, 77, 58}) {
            restored.switchMode(id,t);
            assertArrayEquals("Switching tabs leaves the result intact", expect,
                    data(restored.effect(id), 1000), 0f);
        }
    }

    @Test public void wheelChangesSurviveVisitingSplitToneAndDuplicating() throws Exception {
        EditProject.Overlay title = new EditProject.Overlay();
        String id = title.addEffect(78);
        for (int type = 78; type <= 80; type++) {
            title.switchMode(id, type);
            EffectInstance wheel = title.effect(id);
            if (type > 78) assertEquals("No tint until edited", 0f, wheel.resolved()[1], 0f);
            wheel.params = new float[]{.8f, (type-77)/4f, .25f};
            title.updateEffect(wheel);
        }
        title.switchMode(id, 57);
        EffectInstance split = title.effect(id);
        assertEquals(0f, split.intensity, 0f);
        split.intensity = .25f;
        title.updateEffect(split);
        title.switchMode(id, 79);
        float[] saved = data(EffectInstance.read(title.effect(id).json()), 0);
        assertArrayEquals(new float[]{.8f,.25f,.25f,1f, .8f,.5f,.25f,1f, .8f,.75f,.25f,1f,
                .6f,.08f,.5f,.25f}, Arrays.copyOf(saved, 16), 0f);
        assertEquals(2f, saved[39], 0f);
        String duplicate = title.duplicateEffect(id);
        title.switchMode(duplicate, 78);
        EffectInstance shadow = title.effect(duplicate);
        MixerShader.neutralizeNewMode(shadow);
        title.updateEffect(shadow);
        assertEquals(0f, data(title.effect(duplicate),0)[1],0f);
        assertArrayEquals(saved, data(title.effect(id),0),0f);
    }

    @Test public void resettingEssentialsAlsoResetsItsOtherPairOfControls() {
        for (int type : new int[]{67, 68}) {
            EditProject.Clip c = new EditProject.Clip();
            String id = c.addEffect(type);
            EffectInstance e = c.effect(id);
            e.setModeParams(type, new float[]{.2f,.4f});
            e.setModeParams(type == 67 ? 68 : 67, new float[]{.8f,.5f});
            c.updateEffect(e);
            assertTrue(MixerShader.active(c.effect(id)));
            c.resetEffect(id);
            assertFalse(MixerShader.active(c.effect(id)));
            assertArrayEquals(new EffectInstance(type).resolved(), c.effect(id).resolved(), 0f);
        }
    }

    @Test public void cleanBufferOnDifferentCardsAndTimePositions() {
        EffectInstance first = new EffectInstance(75);
        first.setModeParams(58, new float[]{.3f,.4f,.5f,.6f});
        EffectInstance second = new EffectInstance(67);
        second.setModeParams(68, new float[]{.35f,.25f});
        float[] reused = data(first, 100);
        assertEquals(1f, reused[38], 0f);
        MixerShader.pack(second, 150, reused);
        assertEquals(1f, reused[39], 0f);
        assertArrayEquals(new float[]{.7f,.5f,.35f,.25f}, Arrays.copyOf(reused,4),0f);
        for (int i = 4; i < 39; i++) assertEquals(0f, reused[i], 0f);
    }

    @Test public void combinedModesEvaluateEachNamedControlAtSourceTime() {
        EditProject.Clip clip=new EditProject.Clip();
        String id=clip.addEffect(70);
        EffectInstance red=clip.effect(id);
        red.params=new float[]{.5f,.2f,.5f};
        red.parameterMotion().put(1,new Motion.Key(0,.1f));
        red.parameterMotion().put(1,new Motion.Key(2000,.9f));
        clip.updateEffect(red);
        clip.switchMode(id,75);
        EffectInstance blue=clip.effect(id);
        blue.params=new float[]{.5f,.3f,.5f};
        blue.parameterMotion().put(1,new Motion.Key(0,.2f));
        blue.parameterMotion().put(1,new Motion.Key(2000,.6f));
        clip.updateEffect(blue);
        float[] start=data(clip.effect(id),0),middle=data(clip.effect(id),1000),end=data(clip.effect(id),2000);
        assertEquals(.1f,start[1],0f);
        assertEquals(.5f,middle[1],1e-6f);
        assertEquals(.9f,end[1],0f);
        assertEquals(.2f,start[5*4+1],0f);
        assertEquals(.4f,middle[5*4+1],1e-6f);
        assertEquals(.6f,end[5*4+1],0f);
    }
}
