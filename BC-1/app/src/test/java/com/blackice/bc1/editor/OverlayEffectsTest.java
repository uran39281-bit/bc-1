package com.blackice.bc1.editor;

import com.blackice.bc1.core.ExportEngine;
import com.blackice.bc1.core.RenderPlan;
import org.junit.Test;
import static org.junit.Assert.*;

public class OverlayEffectsTest {
    @Test public void visualLayerStacksRoundTripAndDuplicateIndependently()throws Exception {
        EditProject p=new EditProject();
        EditProject.Overlay image=new EditProject.Overlay();image.imageUri="file:///poster.png";
        p.overlays.add(new EditProject.Overlay());p.overlays.add(ShapeCatalog.create(1,0));p.overlays.add(image);
        for(EditProject.Overlay layer:p.overlays){
            layer.addEffect(25);layer.addEffect(13);layer.addEffect(45);
            for(EffectInstance e:layer.effects())e.motion.put(Motion.INTENSITY,new Motion.Key(700,.35f));
            layer.effectType(13).parameterMotion().put(0,new Motion.Key(700,.65f));
            layer.effectType(13).enabled=false;
        }
        EditProject saved=ProjectStore.decode(ProjectStore.encode(p));
        for(int i=0;i<p.overlays.size();i++){
            EditProject.Overlay source=p.overlays.get(i),reloaded=saved.overlays.get(i);
            assertEquals(3,reloaded.effects().size());assertFalse(reloaded.effectType(13).enabled);
            EditProject.Overlay duplicate=reloaded.copy();
            for(EffectInstance fx:source.effects()){
                assertEquals(fx.id,reloaded.effectType(fx.type).id);
                assertEquals(fx.id,ProjectStore.snapshot(saved).overlays.get(i).effectType(fx.type).id);
                assertNotEquals(fx.id,duplicate.effectType(fx.type).id);
                assertEquals(.35f,duplicate.effectType(fx.type).strength(700),.00001);
            }
            duplicate.trimKeys(400);
            for(EffectInstance fx:duplicate.effects())assertNotNull(Keyframes.keyAt(fx.motion,Motion.INTENSITY,300,0));
            assertEquals(300,duplicate.effectType(13).parameterMotion().keys(0).get(0).timeMs);
            assertEquals(.65f,duplicate.effectType(13).resolvedAt(300)[0],0);
            duplicate.removeEffect(duplicate.effectType(25).id);
            assertEquals(13,duplicate.effect);assertFalse(duplicate.effectType(13).enabled);
            assertNotNull(Keyframes.keyAt(duplicate.motion,Motion.INTENSITY,300,0));
            assertNotNull(Keyframes.keyAt(source.motion,Motion.INTENSITY,700,0));
            assertEquals(3,reloaded.effects().size());
        }
    }

    @Test public void adjustmentRespectsOrderTimeAndVisibilityAndSelectsIceLite()throws Exception {
        EditProject p=new EditProject();
        p.overlays.add(ShapeCatalog.create(1,0));
        EditProject.Overlay adjustment=EditProject.Overlay.adjustment(400,1200);
        p.overlays.add(adjustment);p.overlays.add(new EditProject.Overlay());
        assertFalse(RenderPlan.usesOverlayEffects(p));
        adjustment.addEffect(25);adjustment.opacity=.45f;
        p=ProjectStore.decode(ProjectStore.encode(p));adjustment=p.overlays.get(1);
        assertTrue(adjustment.adjustment);assertEquals("Adjustment layer",adjustment.label());
        assertEquals(.45f,adjustment.opacity,.00001);
        assertTrue(RenderPlan.usesOverlayEffects(p));
        assertEquals(ExportEngine.BC_CORE,ExportEngine.route(ExportEngine.MEDIA3,0,false,false,RenderPlan.usesOverlayEffects(p)).engine);
        for(boolean preview:new boolean[]{true,false}){
            RenderPlan plan=new RenderPlan(p,preview);
            assertEquals(2,plan.overlaysAt(399).size());assertEquals(adjustment,plan.overlaysAt(400).get(1));
            assertEquals(2,plan.overlaysAt(1200).size());
            adjustment.hidden=true;assertEquals(2,plan.overlaysAt(700).size());adjustment.hidden=false;
        }
    }

    @Test public void copiedEffectsUseLayerRelativeTimingAndSkipAudio() {
        EditProject.Overlay shape=ShapeCatalog.create(1,0);shape.addEffect(25);shape.addEffect(13);
        for(EffectInstance fx:shape.effects())fx.motion.put(Motion.INTENSITY,new Motion.Key(500,.3f));
        Attributes copy=Attributes.of(shape,Attributes.EFFECTS);
        EditProject.Clip clip=new EditProject.Clip();clip.inMs=1200;clip.speed=2;
        assertEquals(Attributes.EFFECTS,copy.applyTo(clip,Attributes.EFFECTS));
        assertEquals(2,clip.effects().size());
        for(EffectInstance fx:clip.effects())assertNotNull(Keyframes.keyAt(fx.motion,Motion.INTENSITY,2200,0));
        EditProject.Overlay text=new EditProject.Overlay();
        Attributes.of(clip,Attributes.EFFECTS).applyTo(text,Attributes.EFFECTS);
        assertEquals(2,text.effects().size());
        for(EffectInstance fx:text.effects())assertNotNull(Keyframes.keyAt(fx.motion,Motion.INTENSITY,500,0));
        EditProject.Clip audio=new EditProject.Clip();audio.track=EditProject.AUDIO_FIRST;
        assertEquals(0,copy.applyTo(audio,Attributes.EFFECTS));
        try{audio.addEffect(25);fail("Audio tracks should use audio tools.");}catch(IllegalArgumentException expected){}
    }
}
