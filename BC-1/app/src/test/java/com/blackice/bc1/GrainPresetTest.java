package com.blackice.bc1;

import com.blackice.bc1.core.EffectCatalog;
import com.blackice.bc1.core.EffectGroups;
import org.junit.Test;
import static org.junit.Assert.*;

public class GrainPresetTest {
    @Test public void bothVariantsSearchToTheSameExistingId() {
        EffectGroups.Entry grain = EffectGroups.entry(42);
        for (String label : new String[]{"Fine Grain", "Coarse Grain"}) {
            assertEquals(1, EffectGroups.entries(-1, label).size());
            assertEquals("Film Grain", EffectGroups.entries(-1, label).get(0).name);
            assertEquals(42, grain.modeForSearch(label));
            assertEquals(42, grain.presetForSearch(label).id);
        }
    }

    @Test public void variantsProvideDistinctSizeAtTheSameSpeed() {
        EffectGroups.Entry grain = EffectGroups.entry(42);
        assertEquals(2, grain.presets(42).size());
        float[] fine = grain.presetForSearch("Fine Grain").params();
        float[] coarse = grain.presetForSearch("Coarse Grain").params();
        assertEquals(2, fine.length);
        assertEquals(2, coarse.length);
        assertEquals(.45f, fine[0], 0f);
        assertEquals(.95f, coarse[0], 0f);
        assertEquals(.5f, fine[1], 0f);
        assertEquals(fine[1], coarse[1], 0f);
    }

    @Test public void presetValuesCannotBeMutatedThroughReturnedControls() {
        EffectGroups.Preset preset = EffectGroups.entry(42).presetForSearch(" fine grain ");
        assertTrue(preset != null);
        float[] controls = preset.params();
        controls[0] = 0;
        assertEquals(.45f, preset.params()[0], 0f);
    }

    @Test public void oldGrainAndCardIdentityAreUnchanged() {
        EffectGroups.Entry grain = EffectGroups.entry(42);
        assertEquals(28, EffectGroups.all().size());
        assertEquals(42, grain.defaultId());
        assertEquals("Film Grain", EffectCatalog.name(42));
        assertEquals(1, grain.choices(42).size());
        assertEquals("Grain size", EffectCatalog.params(42)[0].name);
        assertEquals(.5f, EffectCatalog.params(42)[0].def, 0f);
        assertEquals("Speed", EffectCatalog.params(42)[1].name);
        assertEquals(.5f, EffectCatalog.params(42)[1].def, 0f);
        assertTrue(grain.presetForSearch("Film Grain") == null);
        assertTrue(grain.presetForSearch("Grain") == null);
    }
}
