package com.blackice.bc1;

import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.EffectInstance;
import com.blackice.bc1.editor.MixerShader;
import org.junit.Test;
import static org.junit.Assert.*;

public class ColorControlsTest {
    @Test public void oldIntensityStartsBalancedAndWhitePresetsPreserveItsGrade() throws Exception {
        EditProject.Clip clip = new EditProject.Clip();
        String id = clip.addEffect(68);
        EffectInstance e = clip.effect(id);
        assertTrue(ColorControls.essentials(e));
        assertEquals(.5f, ColorControls.value(e,0), 0f);
        assertEquals(.5f, ColorControls.resetValue(e,0), 0f);
        assertEquals(.65f, ColorControls.resetValue(e,3), 0f);
        ColorControls.set(e,2,.29);
        ColorControls.set(e,3,.71);
        ColorControls.set(e,0,.30);
        clip.updateEffect(e);
        EditProject.Clip restored = new EditProject.Clip();
        restored.readEffects(clip.effectsJson(),false);
        e = restored.effect(id);
        assertTrue(MixerShader.active(e));
        String[] names = {"Temperature", "Tint", "Saturation", "Vibrance"};
        float[] values = {.3f, .5f, .29f, .71f};
        for (int i = 0; i < 4; i++) {
            assertEquals(names[i], ColorControls.paramDef(e,i).name);
            assertEquals(values[i], ColorControls.value(e,i), 1e-6f);
        }
    }

    @Test public void essentialsKeepsNewControlsNeutralUntilIndividuallyEdited() {
        EffectInstance e = new EffectInstance(67);
        assertFalse(MixerShader.active(e));
        assertEquals(.5f, ColorControls.value(e,2), 0f);
        ColorControls.set(e,3,.99);
        assertTrue(MixerShader.active(e));
        assertEquals(.5f, ColorControls.value(e,2), 0f);
        assertEquals(.99f, ColorControls.value(e,3), 1e-6f);
        assertEquals(.7f, ColorControls.value(e,0), 0f);
        assertFalse(ColorControls.essentials(new EffectInstance(21)));
    }
}
