package com.blackice.bc1.core;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;

public class RestrictedEffectCatalogTest {
    @Test public void showsOnlyTheSevenRequestedImplementedCards() {
        final Set<String> expected=new HashSet<>(Arrays.asList("RGB Split","Motion Tile","Echo & Trails",
                "Fine Grain","Coarse Grain","Chroma Key","Shape & Gradient Mask"));
        Set<String> names=new HashSet<>();
        Set<Integer> ids=new HashSet<>();
        for(EffectGroups.Entry e:EffectGroups.all()){
            names.add(e.name);
            for(EffectGroups.Mode m:e.choices(e.defaultId()))ids.add(m.id);
        }
        assertEquals(7,names.size());
        assertTrue(expected.equals(names));
        assertTrue(new HashSet<>(Arrays.asList(42,46,69,81,82,83,84,85)).equals(ids));
        for(String query:new String[]{"Gaussian Blur","Invert","Sepia","VHS","Digital","Warm","Opacity"})
            assertEquals(0,EffectGroups.entries(-1,query).size());
    }
    @Test public void namedGrainCardsItsOwnPresetWithStableId() {
        int count=0;
        for(String name:new String[]{"Fine Grain","Coarse Grain"}){
            List<EffectGroups.Entry> matches=EffectGroups.entries(-1,name);
            assertEquals(1,matches.size());
            EffectGroups.Entry entry=matches.get(0);
            assertEquals(name,entry.name);
            assertEquals(42,entry.defaultId());
            List<EffectGroups.Preset> controls=entry.presets(42);
            assertEquals(1,controls.size());
            assertEquals(name,controls.get(0).label);
            assertEquals(count++==0?.45f:.95f,controls.get(0).params()[0],.00001f);
            assertEquals(.5f,controls.get(0).params()[1],.00001f);
        }
        assertEquals(2,EffectGroups.entry(42).presets(42).size());
        assertEquals(86,EffectCatalog.count());
    }
}
