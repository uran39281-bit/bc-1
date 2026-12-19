package com.blackice.bc1.editor;

import com.blackice.bc1.core.RenderPlan;
import org.junit.Test;
import static org.junit.Assert.*;

public class ParameterTimingTest {
    private static EditProject video(long in,float speed) {
        EditProject p=new EditProject();
        EditProject.Clip c=new EditProject.Clip();
        c.name="Test"; c.uri="file:///clip.mp4"; c.inMs=in;
        c.sourceDurationMs=c.outMs=in+8000; c.speed=speed;
        p.clips.add(c);
        return p;
    }
    private static void curve(EffectInstance fx) {
        Motion.Key start=new Motion.Key(0,0);
        Keyframes.ease(start,1);
        fx.parameterMotion().put(0,start);
        fx.parameterMotion().put(0,new Motion.Key(4000,1));
    }

    @Test public void pasteRetainsHiddenEndpointsInPrimarySavedAndSecondaryModes() throws Exception {
        EditProject.Clip c=video(1000,2).clips.get(0);
        String id=c.addEffect(13);
        curve(c.effect(id));
        c.switchMode(id,14);
        c.effect(id).parameterMotion().put(0,new Motion.Key(300,.17f));
        curve(c.effect(c.addEffect(66)));
        EditProject target=video(2000,.5f);
        Attributes preset=Attributes.decode(Attributes.of(c,Attributes.EFFECTS).encode());
        preset.applyTo(target.clips.get(0),Attributes.EFFECTS);
        EditProject.Clip pasted=ProjectStore.decode(ProjectStore.encode(target)).clips.get(0);
        assertNotEquals(id,pasted.effectType(14).id);
        for(int elapsed=0;elapsed<=1600;elapsed+=40){
            long source=1000+2*elapsed,dest=2000+elapsed/2;
            assertEquals(.17f,pasted.effectType(14).resolvedAt(dest)[0],0);
            assertEquals(c.effect(id).modeParamsAt(13,source)[0],pasted.effectType(14).modeParamsAt(13,dest)[0],1e-6);
            assertEquals(c.effectType(66).resolvedAt(source)[0],pasted.effectType(66).resolvedAt(dest)[0],1e-6);
        }
        assertEquals(0,c.effectType(66).parameterMotion().keys(0).get(0).timeMs);
        assertEquals(1750,pasted.effectType(66).parameterMotion().keys(0).get(0).timeMs);
        pasted.effectType(66).parameterMotion().remove(0,1750);
        assertEquals(2,c.effectType(66).parameterMotion().keys(0).size());
    }

    @Test public void clipToOverlayTrimAndBackUsesLocalClockAndKeepsEasing() throws Exception {
        EditProject.Clip c=video(1000,2).clips.get(0);
        curve(c.effect(c.addEffect(13)));
        EditProject.Overlay o=new EditProject.Overlay();
        Attributes.of(c,Attributes.EFFECTS).applyTo(o,Attributes.EFFECTS);
        assertEquals(.0625f,o.effectType(13).resolvedAt(0)[0],1e-6);
        o.trimKeys(500);
        assertEquals(.25f,o.effectType(13).resolvedAt(0)[0],1e-6);
        EditProject.Clip target=video(200,.5f).clips.get(0);
        Attributes.decode(Attributes.of(o,Attributes.EFFECTS).encode()).applyTo(target,Attributes.EFFECTS);
        assertEquals(-300,target.effectType(13).parameterMotion().keys(0).get(0).timeMs);
        assertEquals(.25f,target.effectType(13).resolvedAt(200)[0],1e-6);
        assertEquals(.5625f,target.effectType(13).resolvedAt(450)[0],1e-6);
    }

    @Test public void fastPresetRoundsOnceAndPreservesAdjacentKeys() {
        EditProject.Clip c=video(1000,4).clips.get(0);
        EffectInstance fx=c.effect(c.addEffect(13));
        fx.parameterMotion().put(0,new Motion.Key(1000,.1f));
        fx.parameterMotion().put(0,new Motion.Key(1001,.7f));
        EditProject.Clip target=video(1500,4).clips.get(0);
        Attributes.of(c,Attributes.EFFECTS).applyTo(target,Attributes.EFFECTS);
        assertEquals(.1f,target.effectType(13).resolvedAt(1500)[0],0);
        assertEquals(.7f,target.effectType(13).resolvedAt(1501)[0],0);
    }

    @Test public void inlinePreviewAndExportTrackSpeedSplitResetAndReload() throws Exception {
        EditProject p=video(1000,2);
        EditProject.Clip c=p.clips.get(0);
        String id=c.addEffect(66);
        curve(c.effect(id));
        c.fx=new float[]{.35f,.24f,.5f,.5f};
        p.split(0,500);
        p=ProjectStore.decode(ProjectStore.encode(p));
        for(boolean preview:new boolean[]{true,false}){
            RenderPlan plan=new RenderPlan(p,preview);
            for(int ms:new int[]{0,499,500,1000,1500}){
                RenderPlan.LayerDraw draw=plan.layersAt(ms).get(0);
                double t=(1000+2*ms)/4000d;
                assertEquals(t*t,draw.params[0],1e-6);
                assertEquals(.24f,draw.params[1],0);
            }
        }
        p.clips.get(0).resetEffect(id);
        assertFalse(p.clips.get(0).effect(id).parameterMotion().animated());
        assertEquals(.25f,p.clips.get(1).effectType(66).resolvedAt(2000)[0],1e-6);
    }

    @Test public void previewIdentityIncludesSavedModeCurvesOnlyInAffectedSections() throws Exception {
        EditProject p=video(0,.25f);
        EditProject.Overlay layer=new EditProject.Overlay();
        layer.startMs=10500; layer.endMs=13000; p.overlays.add(layer);
        String id=layer.addEffect(13);
        PreviewIdentity before=new PreviewIdentity(p);
        curve(layer.effect(id));
        PreviewIdentity animated=new PreviewIdentity(p);
        assertNotEquals(before.whole(),animated.whole());
        assertNotEquals(before.part(1),animated.part(1));
        assertEquals(before.part(0),animated.part(0));
        layer.switchMode(id,14);
        PreviewIdentity saved=new PreviewIdentity(p);
        assertEquals(saved.whole(),new PreviewIdentity(ProjectStore.snapshot(p)).whole());
        layer.switchMode(id,13);
        layer.effect(id).parameterMotion().put(0,new Motion.Key(2000,.9f));
        layer.switchMode(id,14);
        assertNotEquals(saved.whole(),new PreviewIdentity(p).whole());
    }

    @Test public void resetDetachesPreservedSiblingParameterCurves() {
        EffectInstance active=new EffectInstance(13).switched(14);
        EffectInstance sibling=active.savedModes().iterator().next();
        sibling.parameterMotion().put(0,new Motion.Key(1000,.2f));
        sibling.parameterMotion().put(0,new Motion.Key(3000,.8f));

        EffectInstance reset=active.reset();
        assertEquals(.5f,reset.modeParamsAt(13,2000)[0],1e-6);
        sibling.parameterMotion().put(0,new Motion.Key(2000,1f));

        assertEquals("Reset state must not share a mutable saved-mode curve",
                .5f,reset.modeParamsAt(13,2000)[0],1e-6);
        assertEquals(1f,active.modeParamsAt(13,2000)[0],1e-6);
    }
}
