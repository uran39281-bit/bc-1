package com.blackice.bc1.core;

import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.EffectInstance;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class EffectGroupsTest {
    @Test public void motionLabSearchIsNavigationAndDoesNotAddEffectIds(){
        String[] labels=com.blackice.bc1.editor.Keyframes.MOTION_LAB;
        for(String label:labels)assertTrue(label,EffectCatalogBrowser.matchesMotionLab(label,labels));
        for(String query:new String[]{"motion lab"," Motion Labs ","motion","roll-in","ZOOM PULSE","pan"})
            assertTrue(query,EffectCatalogBrowser.matchesMotionLab(query,labels));
        for(String query:new String[]{"","a","opacity","motion tile","grain","blur"})
            assertFalse(query,EffectCatalogBrowser.matchesMotionLab(query,labels));
        assertEquals(32,EffectGroups.all().size());
        assertTrue(EffectCatalogBrowser.entries(-1,"Motion Lab").isEmpty());
    }

    @Test public void newColorLooksAreSearchableWithFourAnimatableControls() {
        for (int id=88; id<=91; id++) {
            EffectGroups.Entry entry=EffectGroups.entry(id);
            assertEquals(0,entry.category);
            assertEquals(id,entry.defaultId());
            assertEquals(Collections.singletonList(entry),EffectGroups.entries(0,EffectCatalog.name(id)));
            assertEquals(id,entry.modeForSearch(EffectCatalog.name(id)));
            assertEquals(4,EffectCatalog.paramCount(id));
            assertEquals(1f,EffectCatalog.defaultStrength(id),0f);
        }
        assertEquals(11,EffectGroups.entry(11).modeForSearch("Tone Copy"));
        assertEquals(58,EffectGroups.entry(58).modeForSearch("Selective Color"));
    }

    @Test public void darkMaskAppendsToExistingMaskCard() {
        EffectGroups.Entry mask = EffectGroups.entry(82);
        assertSame(mask, EffectGroups.entry(83));
        assertSame(mask, EffectGroups.entry(87));
        assertEquals(82, mask.defaultId());
        assertEquals(Arrays.asList("Shape", "Gradient", "Dark Mask"), labels(mask.choices(82)));
        assertEquals(Collections.singletonList(mask), EffectGroups.entries(-1, "Dark Mask"));
        assertEquals(87, mask.modeForSearch("Dark Mask"));
        assertEquals("Dim", EffectCatalog.params(87)[0].name);
        assertEquals(1, EffectCatalog.paramCount(87));
        assertArrayEquals(new float[]{.5f, 0f, 0f, 0f}, EffectCatalog.resolve(87, null), 0f);
        assertEquals(1f, EffectCatalog.defaultStrength(87), 0f);
    }

    @Test public void blackAndWhiteLevelsAppendsWithoutReplacingLegacyModes() {
        EffectGroups.Entry bw = EffectGroups.entry(4);
        assertSame(bw, EffectGroups.entry(61));
        assertSame(bw, EffectGroups.entry(86));
        assertEquals(4, bw.defaultId());
        assertEquals(Arrays.asList("Standard", "Channel Mixer", "B&W Levels"), labels(bw.choices(4)));
        assertEquals(Collections.singletonList(bw), EffectGroups.entries(-1, "B&W Levels"));
        assertEquals(86, bw.modeForSearch("B&W Levels"));
        assertEquals("B&W Levels", EffectCatalog.name(86));
        assertEquals(3, EffectCatalog.paramCount(86));
        assertArrayEquals(new float[]{0f, 1f, .5f, 0f}, EffectCatalog.resolve(86, null), 0f);
        assertEquals("Black point", EffectCatalog.params(86)[0].name);
        assertEquals("White point", EffectCatalog.params(86)[1].name);
        assertEquals("Midtones", EffectCatalog.params(86)[2].name);
    }

    @Test public void partTwoCardsAndLegacyOpacityCoverEveryEffectOnce() {
        assertEquals(32, EffectGroups.all().size());
        int[] perCategory = new int[EffectGroups.CATEGORIES.length];
        Set<Integer> ids = new HashSet<>(); Set<String> names = new HashSet<>();
        for (EffectGroups.Entry e : EffectGroups.all()) {
            perCategory[e.category]++;
            assertTrue("Unique entry name " + e.name, names.add(e.name));
            assertFalse(e.name + " offers a mode for new clips", e.allModes().get(0).legacy);
            for (EffectGroups.Mode m : e.allModes()) assertTrue("Effect " + m.id + " is listed once", ids.add(m.id));
        }
        assertArrayEquals(new int[]{14, 0, 6, 2, 7, 3}, perCategory);
        assertTrue("Opacity has moved to layer controls", ids.add(5));
        assertEquals(91, ids.size());
        assertTrue(EffectGroups.entry(5).mode(5).legacy);
        assertTrue(EffectGroups.opensLayerOpacity("Opacity"));
        assertTrue(EffectGroups.opensLayerOpacity(" transparency "));
        assertFalse(EffectGroups.opensLayerOpacity("a"));
        assertTrue(EffectGroups.entries(-1, "Opacity").isEmpty());
        for (int id = 1; id < EffectCatalog.count(); id++) assertNotNull(EffectCatalog.name(id) + " has an entry", EffectGroups.entry(id));
        assertNull(EffectGroups.entry(0));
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
        assertEquals(Arrays.asList("Chroma Key"), names(EffectGroups.entries(-1, "green screen")));
        assertEquals(Arrays.asList("Chroma Key"), names(EffectGroups.entries(-1, "Chroma Key (Blue)")));
        assertEquals(Arrays.asList("Detail"), names(EffectGroups.entries(-1, "unsharp")));
        assertTrue(names(EffectGroups.entries(-1, "warm")).contains("Color Essentials"));
        assertTrue(EffectGroups.entries(4, "blur").isEmpty());
        assertEquals(Arrays.asList("Color Balance"), names(EffectGroups.entries(-1, "color wheels")));
        assertTrue(names(EffectGroups.entries(-1, "hsl")).contains("Color Mixer"));
        assertEquals(32, EffectGroups.entries(-1, "  ").size());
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

    @Test public void catalogNavigationRetainsEveryDefinitionAndRoutesRealTransitionsSeparately(){
        assertEquals(Arrays.asList("Color & Tone","Transitions","Distortion & Glitch","Blur & Focus",
            "Atmosphere & Overlays","Motion & Keyframe"),Arrays.asList(EffectGroups.CATEGORIES));
        assertEquals(3,EffectGroups.entry(13).category);
        assertEquals(4,EffectGroups.entry(42).category);
        assertEquals(5,EffectGroups.entry(37).category);
        assertEquals(2,EffectGroups.entry(46).category);
        assertEquals(69,EffectGroups.entries(-1,"Universal Color Picker").get(0).defaultId());
        assertTrue(EffectGroups.entries(1,"").isEmpty());
    }
}
