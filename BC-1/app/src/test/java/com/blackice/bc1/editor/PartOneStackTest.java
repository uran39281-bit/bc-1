package com.blackice.bc1.editor;

import com.blackice.bc1.core.EffectCatalog;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class PartOneStackTest {
    private static EditProject fixture() {
        EditProject p=new EditProject();
        EditProject.Clip c=new EditProject.Clip();
        c.uri="content://image";c.name="Sky";c.image=true;c.outMs=c.sourceDurationMs=3000;
        p.clips.add(c);return p;
    }
    @Test public void allEightyLegacyIdsStillOpenWithTheSameStrengthAndControls()throws Exception{
        for(int type=1;type<=80;type++){
            EditProject p=fixture();EditProject.Clip c=p.clips.get(0);
            c.effect=type;c.intensity=.37f;c.fxEffect=type;c.fx=EffectCatalog.resolve(type,null);
            JSONObject data=new JSONObject(ProjectStore.encode(p)).put("schema",12);
            JSONObject slot=data.getJSONArray("clips").getJSONObject(0).getJSONArray("effects").getJSONObject(0);
            slot.remove("mix");slot.remove("settings");
            EffectInstance e=ProjectStore.decode(data.toString()).clips.get(0).effects().get(0);
            assertEquals(type,e.type);assertEquals(1,e.mix,0);assertEquals(.37f,e.strength(0),0);
            assertArrayEquals(c.fx,e.resolved(),0);assertFalse(e.hasOtherModes());assertEquals(0,e.settings.length());
        }
    }
    @Test public void differentBandsAndKeysSurviveSwitchingSavingPromotingAndUndo()throws Exception{
        EditProject p=fixture();EditProject.Clip c=p.clips.get(0);
        c.motion.put(Motion.X,new Motion.Key(50,.2f));
        String red=c.addEffect(70),blur=c.addEffect(1);
        EffectInstance e=c.effect(red);e.params=new float[]{.2f,.9f,.6f};e.mix=.4f;
        e.motion.put(Motion.INTENSITY,new Motion.Key(100,.23f));c.updateEffect(e);
        c.switchMode(red,75);e=c.effect(red);
        assertEquals(.5f,e.resolved()[1],0);
        assertEquals(.9f,e.modeParams(70)[1],0);assertEquals(.23f,e.modeStrength(70,100),0);
        e.motion.put(Motion.INTENSITY,new Motion.Key(200,.67f));e.params=new float[]{.3f,.8f,.2f};c.updateEffect(e);
        c.effect(blur).motion.put(Motion.INTENSITY,new Motion.Key(33,.72f));
        String undo=ProjectStore.encode(p);
        c.moveEffect(red,1);assertTrue(c.primary(blur));
        assertEquals(.2f,c.motion.value(Motion.X,50,0),0);assertEquals(.72f,c.effect(blur).strength(33),0);
        assertTrue(c.effect(red).motion.curves.get(Motion.X).isEmpty());
        c=ProjectStore.decode(ProjectStore.encode(p)).clips.get(0);
        c.removeEffect(blur);c.switchMode(red,70);
        assertEquals(.23f,c.effect(red).strength(100),0);assertEquals(.4f,c.effect(red).mix,0);
        assertEquals(.8f,c.effect(red).modeParams(75)[1],0);assertEquals(.67f,c.effect(red).modeStrength(75,200),0);
        assertEquals(undo,ProjectStore.encode(ProjectStore.decode(undo)));
    }
    @Test public void duplicateBypassAndReplacementDetachSettingsAndPreserveLayerTransforms()throws Exception{
        EditProject p=fixture();EditProject.Clip c=p.clips.get(0);
        String id=c.addEffect(69);
        EffectInstance e=c.effect(id);e.settings.put("swatch",new JSONArray().put(23));e.mix=0;e.enabled=false;c.updateEffect(e);
        c.motion.put(Motion.OPACITY,new Motion.Key(0,.45f));
        String dup=c.duplicateEffect(id);
        assertNotEquals(id,dup);assertFalse(c.effect(dup).enabled);assertEquals(0,c.effect(dup).mix,0);
        c.effect(dup).settings.getJSONArray("swatch").put(0,9);
        assertEquals(23,c.effect(id).settings.getJSONArray("swatch").getInt(0));
        c.moveEffect(dup,0);c.replaceEffect(dup,66);
        assertTrue(c.primary(dup));assertEquals(0,c.effect(dup).settings.length());
        assertEquals(.45f,c.motion.value(Motion.OPACITY,0,0),0);
        c.resetEffect(id);assertFalse(c.effect(id).enabled);assertEquals(1,c.effect(id).intensity,0);
        assertEquals(1,c.effect(id).mix,0);assertEquals(0,c.effect(id).settings.length());
    }
    @Test public void swappingAnOverlayKeepsModeMemoryAndResetsEssentialsTogether()throws Exception{
        EditProject p=fixture();EditProject.Overlay o=ShapeCatalog.create(1,0);p.overlays.add(o);
        String a=o.addEffect(67);EffectInstance e=o.effect(a);
        e.setModeParams(68,new float[]{.1f,.2f});o.updateEffect(e);
        String b=o.addEffect(29);o.switchMode(b,30);o.moveEffect(a,1);
        EditProject.Overlay loaded=ProjectStore.decode(ProjectStore.encode(p)).overlays.get(0);
        assertEquals(.1f,loaded.effect(a).modeParams(68)[0],0);
        assertTrue(loaded.effect(b).hasMode(29));loaded.resetEffect(a);
        assertNull(loaded.effect(a).modeParams(68));assertTrue(loaded.effect(b).hasMode(29));
    }
    @Test public void malformedModesAreRejectedBeforeAlteringTheLayer()throws Exception{
        EditProject.Clip c=fixture().clips.get(0);String id=c.addEffect(70);c.switchMode(id,75);
        JSONArray stack=c.effectsJson();String before=stack.toString();
        stack.getJSONObject(0).getJSONArray("modes").getJSONObject(0).put("type",34);
        try{c.readEffects(stack,false);fail();}catch(IllegalArgumentException expected){}
        assertEquals(before,c.effectsJson().toString());
        stack=c.effectsJson();stack.getJSONObject(0).put("mix",1.4);
        try{c.readEffects(stack,false);fail();}catch(IllegalArgumentException expected){}
        assertEquals(before,c.effectsJson().toString());
    }
    @Test public void inactiveAnimationRetimesAlongWithCurrentModeForStylePaste()throws Exception{
        EditProject.Clip one=fixture().clips.get(0),two=fixture().clips.get(0);
        one.inMs=400;two.inMs=800;
        String id=one.addEffect(78);one.motion.put(Motion.INTENSITY,new Motion.Key(500,.14f));
        one.switchMode(id,80);one.motion.put(Motion.INTENSITY,new Motion.Key(700,.6f));
        Attributes.of(one,Attributes.EFFECTS).applyTo(two,Attributes.EFFECTS);
        String target=two.effects().get(0).id;
        assertEquals(1100,two.motion.curves.get(Motion.INTENSITY).get(0).timeMs);
        two.switchMode(target,78);
        assertEquals(900,two.motion.curves.get(Motion.INTENSITY).get(0).timeMs);
    }
}
