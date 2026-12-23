package com.blackice.bc1.core;

import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.EffectInstance;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class EffectGroupsTest {
    @Test public void partTwoCardsAndLegacyOpacityCoverEveryEffectOnce() {
        assertEquals(29, EffectGroups.all().size());
        int[] perCategory = new int[EffectGroups.CATEGORIES.length];
        Set<Integer> ids = new HashSet<>(); Set<String> names = new HashSet<>();
        for (EffectGroups.Entry e : EffectGroups.all()) {
            perCategory[e.category]++;
            assertTrue("Unique entry name " + e.name, names.add(e.name));
            assertFalse(e.name + " offers a mode for new clips", e.allModes().get(0).legacy);
            for (EffectGroups.Mode m : e.allModes()) assertTrue("Effect " + m.id + " is listed once", ids.add(m.id));
        }
        assertArrayEquals(new int[]{11, 5, 8, 3, 2}, perCategory);
        assertTrue("Opacity has moved to layer controls", ids.add(5));
        assertEquals(96, ids.size());
        assertTrue(EffectGroups.entry(5).mode(5).legacy);
        assertTrue(EffectGroups.opensLayerOpacity("Opacity"));
        assertTrue(EffectGroups.opensLayerOpacity(" transparency "));
        assertFalse(EffectGroups.opensLayerOpacity("a"));
        assertTrue(EffectGroups.entries(-1, "Opacity").isEmpty());
        for (int id = 1; id < EffectCatalog.count(); id++) assertNotNull(EffectCatalog.name(id) + " has an entry", EffectGroups.entry(id));
        assertNull(EffectGroups.entry(0));
    }

    @Test public void motionLabOffersAllModesAndSearchSelectsTheRequestedOne() {
        EffectGroups.Entry card = EffectGroups.entry(86);
        assertEquals("Motion Lab", card.name);
        assertEquals(2, card.category);
        assertEquals(86, card.defaultId());
        assertEquals(86, card.modeForSearch("Motion Lab"));
        List<EffectGroups.Mode> choices = card.choices(86);
        assertEquals(11, choices.size());
        for (int id = 86; id <= 96; id++) {
            String name = EffectCatalog.name(id);
            assertSame(card, EffectGroups.entry(id));
            assertEquals(id, choices.get(id - 86).id);
            assertEquals(name, choices.get(id - 86).label);
            String query = " " + name.toLowerCase(Locale.ROOT) + " ";
            assertEquals(Collections.singletonList(card), EffectGroups.entries(2, query));
            assertEquals(id, card.modeForSearch(query));
            assertEquals("Motion Lab · " + name, EffectGroups.title(id));
        }
    }

    @Test public void dollyZoomAliasesAndPresetsStaySeparateFromDollySweep() {
        EffectGroups.Entry card = EffectGroups.entry(96);
        for (String query : new String[]{"Vertigo", "Vertigo Zoom", "Dolly", "Zolly", "dolly zoom"}) {
            assertEquals(Collections.singletonList(card), EffectGroups.entries(-1, query));
            assertEquals(query, 96, card.modeForSearch(query));
            assertNull(card.presetForSearch(query));
        }
        assertEquals(93, card.modeForSearch("Dolly Sweep"));
        assertTrue(card.presets(93).isEmpty());
        String[] presets = {"Dolly Portrait", "Small Subject", "Manual Dolly", "Background Only"};
        assertEquals(Arrays.asList(presets), presetLabels(card.presets(96)));
        for (String label : presets) {
            assertEquals(Collections.singletonList(card), EffectGroups.entries(-1, label));
            assertEquals(label, 96, card.modeForSearch(label));
            assertEquals(label, 96, card.presetForSearch(label).id);
        }
        assertArrayEquals(EffectCatalog.resolve(96, null), card.presetForSearch("Dolly Portrait").params(), 0f);
        assertArrayEquals(new float[]{.30f, .22f, .5f, .5f}, card.presetForSearch("Small Subject").params(), 0f);
        assertArrayEquals(new float[]{.64f, 0f, .5f, .5f}, card.presetForSearch("Manual Dolly").params(), 0f);
        assertArrayEquals(new float[]{0f, .26f, .5f, .5f}, card.presetForSearch("Background Only").params(), 0f);
    }

    @Test public void combinedEntriesStartNewClipsOnTheCombinedEffect() {
        assertEquals(66, EffectGroups.entry(9).defaultId());   // Exposure -> Light
        assertEquals(67, EffectGroups.entry(22).defaultId());  // Warm -> White Balance
        assertEquals(67, EffectGroups.entry(53).defaultId());  // Vibrance -> Color Essentials
        assertEquals(69, EffectGroups.entry(3).defaultId());   // Green key -> Chroma Key
        assertEquals(7, EffectGroups.entry(16).defaultId());   // Unsharp Mask -> Detail (Sharpen)
        assertEquals(1, EffectGroups.entry(13).defaultId());   // Blur starts on Gaussian
        assertEquals(70, EffectGroups.entry(75).defaultId());  // HSL starts on Reds
        assertEquals(78, EffectGroups.entry(78).defaultId());  // Color Balance begins on wheels
        for (int id : new int[]{66, 67, 68, 69, 70, 77, 78, 80}) {
            assertEquals(1f, EffectCatalog.defaultStrength(id), 0);
            assertEquals(1f, new EffectInstance(id).intensity, 0);
        }
        assertEquals(.6f, new EffectInstance(13).intensity, 0);
    }

    @Test public void legacyModesShowOnlyOnClipsThatUseThem() {
        EffectGroups.Entry light = EffectGroups.entry(66);
        assertEquals(1, light.choices(66).size());
        assertEquals(Arrays.asList("Adjust", "Exposure"), labels(light.choices(9)));
        assertEquals("Light", EffectGroups.title(66));
        assertEquals("Light · Exposure", EffectGroups.title(9));
        assertEquals("Blur · Motion", EffectGroups.title(13));
        assertEquals("Lens Warp · Swirl", EffectGroups.title(29));
        assertEquals("Detail · Unsharp Mask", EffectGroups.title(16));
        assertEquals(Arrays.asList("Sharpen", "Clarity"), labels(EffectGroups.entry(7).choices(7)));
        assertEquals("Color Mixer · Greens", EffectGroups.title(73));
        assertEquals("Color Balance · Shadows", EffectGroups.title(78));
        assertEquals(Arrays.asList("Shadows", "Midtones", "Highlights", "Split Tone"), labels(EffectGroups.entry(57).choices(57)));
    }

    @Test public void groupedModesRemainSearchableAndKeepTheirIds(){
        assertEquals(Arrays.asList("Glitch & CRT"), names(EffectGroups.entries(-1,"RGB Split")));
        assertEquals(Arrays.asList("Digital","VHS","RGB Split","Scanlines"),labels(EffectGroups.entry(45).choices(45)));
        assertEquals(Arrays.asList("Posterize","Threshold"),labels(EffectGroups.entry(38).choices(38)));
        assertSame(EffectGroups.entry(38),EffectGroups.entry(24));
        assertEquals(45,EffectGroups.entry(44).modeForSearch(" vHs "));
        assertEquals(38,EffectGroups.entry(24).modeForSearch("Threshold"));
        assertEquals(0,EffectGroups.entry(66).modeForSearch("Exposure"));
        assertEquals("Glitch & CRT · VHS",EffectGroups.title(45));
        assertEquals("Posterize · Threshold",EffectGroups.title(38));
    }

    @Test public void presetsFitTheirModesControls() {
        assertEquals(Arrays.asList("Warm", "Cool", "Neutral"), presetLabels(EffectGroups.entry(67).presets(67)));
        assertTrue("Presets belong to the combined mode only", EffectGroups.entry(51).presets(51).isEmpty());
        for (EffectGroups.Entry e : EffectGroups.all()) for (EffectGroups.Mode m : e.allModes()) for (EffectGroups.Preset p : e.presets(m.id)) {
            float[] v = p.params();
            assertEquals(e.name + " " + p.label, EffectCatalog.paramCount(p.id), v.length);
            for (float x : v) assertTrue(x >= 0 && x <= 1);
        }
        float[] green = EffectGroups.entry(69).presets(69).get(0).params();
        assertEquals("Green preset is the key's default hue", EffectCatalog.params(69)[0].def, green[0], 1e-6);
    }

    @Test public void searchFindsEntriesByOldNamesModesAndWords() {
        assertEquals(Arrays.asList("Light"), names(EffectGroups.entries(-1, "exposure")));
        assertEquals(Arrays.asList("Universal Color Picker"), names(EffectGroups.entries(-1, "green screen")));
        assertEquals(Arrays.asList("Universal Color Picker"), names(EffectGroups.entries(-1, "Chroma Key (Blue)")));
        assertEquals(Arrays.asList("Detail"), names(EffectGroups.entries(-1, "unsharp")));
        assertTrue(names(EffectGroups.entries(-1, "warm")).contains("Color Essentials"));
        assertTrue(EffectGroups.entries(4, "blur").isEmpty());
        assertEquals(Arrays.asList("Color Balance"), names(EffectGroups.entries(-1, "color wheels")));
        assertTrue(names(EffectGroups.entries(-1, "hsl")).contains("Color Mixer"));
        assertEquals(29, EffectGroups.entries(-1, "  ").size());
        assertEquals(Arrays.asList("Motion Tile"), names(EffectGroups.entries(-1, "seamless")));
        assertEquals(Arrays.asList("Shape & Gradient Mask"), names(EffectGroups.entries(-1, "feather")));
        assertEquals(82, EffectGroups.entry(82).modeForSearch("Circle"));
        assertEquals(83, EffectGroups.entry(83).modeForSearch("Soft Gradient"));
        assertEquals(Arrays.asList("Echo & Trails"), names(EffectGroups.entries(-1, "afterimage")));
        assertEquals(84, EffectGroups.entry(84).modeForSearch("Soft Echo"));
        assertEquals(85, EffectGroups.entry(85).modeForSearch("Long Trails"));
    }

    @Test public void sixMergesKeepEachModeAndTheIntendedSearchResult() {
        for(int[] pair:new int[][]{{67,68},{58,74},{30,29},{8,47},{44,43},{41,69}})
            assertSame(EffectGroups.entry(pair[0]),EffectGroups.entry(pair[1]));
        EffectGroups.Entry essentials=EffectGroups.entry(67), picker=EffectGroups.entry(69);
        assertEquals(.3f,essentials.presetForSearch(" CooL ").params()[0],0f);
        assertEquals(67,essentials.modeForSearch(" CooL "));
        assertEquals(68,essentials.modeForSearch("Vibrance"));
        assertEquals(69,picker.modeForSearch("blue screen"));
        assertEquals(2f/3,picker.presetForSearch("Chroma Key (Blue)").params()[0],1e-6);
        assertEquals(1f/3,picker.presetForSearch("green screen").params()[0],1e-6);
        assertNull(picker.presetForSearch("bl"));
        assertEquals(11,EffectGroups.entry(11).modeForSearch("Tone Copy"));
        assertEquals(11,EffectGroups.entry(11).modeForSearch(".cube"));
        assertEquals(20,EffectGroups.entry(17).modeForSearch("RGB curves"));
        assertEquals(43,EffectGroups.entry(45).modeForSearch("Scanlines"));
    }

    @Test public void switchingModesRetainsControlsWithoutLeakingThemIntoTheNextMode() {
        EditProject.Clip c = new EditProject.Clip(); c.uri = "file:///a.mp4"; c.name = "a"; c.sourceDurationMs = 4000; c.outMs = 4000;
        String id = c.addEffect(13); EffectInstance e = c.effect(id); e.params = new float[]{.25f, .9f}; e.intensity = .8f; c.updateEffect(e);
        c.switchMode(id,15);
        EffectInstance after = c.effect(id);
        assertEquals(15, after.type); assertEquals(.6f, after.intensity, 0);
        assertArrayEquals("Zoom blur starts from its own defaults", new float[]{.5f, .5f, 0f, 0f}, after.resolved(), 0);
        c.switchMode(id,13);
        assertEquals(.8f,c.effect(id).intensity,0);
        assertArrayEquals(new float[]{.25f,.9f,0,0},c.effect(id).resolved(),0);
        c.validateEffects();
    }

    private static List<String> labels(List<EffectGroups.Mode> modes) { List<String> out = new ArrayList<>(); for (EffectGroups.Mode m : modes) out.add(m.label); return out; }
    private static List<String> presetLabels(List<EffectGroups.Preset> presets) { List<String> out = new ArrayList<>(); for (EffectGroups.Preset p : presets) out.add(p.label); return out; }
    private static List<String> names(List<EffectGroups.Entry> entries) { List<String> out = new ArrayList<>(); for (EffectGroups.Entry e : entries) out.add(e.name); return out; }
}
