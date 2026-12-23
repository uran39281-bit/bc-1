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

    @Test public void switchingBetweenOtherModesDetachesSavedRgbSplitKeys() throws Exception {
        EditProject project=video(0,1);
        EditProject.Clip clip=project.clips.get(0);
        String id=clip.addEffect(46);
        EffectInstance split=clip.effect(id);
        split.parameterMotion().put(0,new Motion.Key(900,0f));
        split.parameterMotion().put(0,new Motion.Key(2800,.5f));
        clip.switchMode(id,44);
        EffectInstance oldView=clip.effect(id);
        clip.switchMode(id,45);

        // A delayed edit on the previous view must not alter the saved RGB Split mode.
        oldView.editParameter(46,0,1850,0,.9f);
        assertEquals(.9f,oldView.modeParamsAt(46,1850)[0],0f);
        assertEquals(.25f,clip.effect(id).modeParamsAt(46,1850)[0],1e-6);
        project=ProjectStore.decode(ProjectStore.encode(project));
        project.clips.get(0).switchMode(id,46);
        for(boolean preview:new boolean[]{true,false}){
            RenderPlan plan=new RenderPlan(project,preview);
            for(int frame=0;frame<120;frame++){
                int ms=frame*1000/30;
                double angle=.5*Math.max(0,Math.min(1,(ms-900)/1900d));
                assertEquals(angle,plan.layersAt(ms).get(0).params[0],1e-6);
            }
        }
    }

    @Test public void echoAndTrailsCurvesSurviveSplitPersistenceAndBothRenderRoutes() throws Exception {
        EditProject project=video(1000,2);
        EditProject.Clip clip=project.clips.get(0);
        String id=clip.addEffect(84);
        EffectInstance echo=clip.effect(id);
        echo.parameterMotion().put(0,new Motion.Key(1000,.2f));
        echo.parameterMotion().put(0,new Motion.Key(4000,.8f));
        clip.switchMode(id,85);
        clip.effect(id).parameterMotion().put(0,new Motion.Key(1000,.1f));
        clip.effect(id).parameterMotion().put(0,new Motion.Key(4000,.9f));
        clip.switchMode(id,84);

        project.split(0,750);
        project=ProjectStore.decode(ProjectStore.encode(project));
        assertEquals(2,project.clips.size());
        assertNotEquals(project.clips.get(0).effectType(84).id,project.clips.get(1).effectType(84).id);
        for(EditProject.Clip part:project.clips) {
            assertEquals(.5f,part.effectType(84).resolvedAt(2500)[0],1e-6);
            assertEquals(.5f,part.effectType(84).modeParamsAt(85,2500)[0],1e-6);
        }
        for(boolean preview:new boolean[]{true,false}) {
            RenderPlan plan=new RenderPlan(project,preview);
            for(int timeline:new int[]{0,500,750,1000,1499}) {
                RenderPlan.LayerDraw draw=plan.layersAt(timeline).get(0);
                assertEquals(84,draw.effect);
                assertEquals(.2f+.6f*timeline/1500f,draw.params[0],1e-6);
            }
        }
        String identityBeforeEdit=new PreviewIdentity(project).whole();
        project.clips.get(1).effectType(84).parameterMotion().put(0,new Motion.Key(2500,.95f));
        assertEquals(.5f,project.clips.get(0).effectType(84).resolvedAt(2500)[0],1e-6);
        assertNotEquals(identityBeforeEdit,new PreviewIdentity(project).whole());
        project.clips.get(1).resetEffect(project.clips.get(1).effectType(84).id);
        assertFalse(project.clips.get(1).effectType(84).parameterMotion().animated());
        assertTrue(project.clips.get(0).effectType(84).parameterMotion().animated());
    }

    @Test public void allMotionLabModesRetainIndependentCurvesAfterReload() throws Exception {
        EditProject project = video(1000, 2);
        EditProject.Clip clip = project.clips.get(0);
        String slot = clip.addEffect(86);
        for (int id = 86; id <= 95; id++) {
            clip.switchMode(slot, id);
            EffectParameterMotion tracks = clip.effect(slot).parameterMotion();
            for (int control = 0; control < 4; control++) {
                float start = ((id - 86) * 4 + control) / 100f;
                tracks.put(control, new Motion.Key(1000, start));
                tracks.put(control, new Motion.Key(3000, start + .5f));
            }
        }
        project = ProjectStore.decode(ProjectStore.encode(project));
        clip = project.clips.get(0);
        for (int id = 95; id >= 86; id--) {
            clip.switchMode(slot, id);
            assertEquals(1, clip.effects().size());
            for (boolean preview : new boolean[]{true, false}) {
                RenderPlan.LayerDraw draw = new RenderPlan(project, preview).layersAt(500).get(0);
                assertEquals(id, draw.effect);
                assertEquals(2000, draw.sourceTimeMs);
                for (int control = 0; control < 4; control++)
                    assertEquals(((id - 86) * 4 + control) / 100f + .25f, draw.params[control], 1e-6);
            }
        }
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

    private static void linkedCurves(EffectInstance effect) {
        curve(effect);
        for(Motion.Key key:effect.parameterMotion().keys(0))effect.motion.put(Motion.INTENSITY,key);
    }

    @Test public void strengthAndControlsStayAlignedAcrossTrimsModesAndAnimationPaste() throws Exception {
        EditProject.Clip source=video(1000,2).clips.get(0);
        String id=source.addEffect(13);
        linkedCurves(source.effect(id));
        source.switchMode(id,14);
        linkedCurves(source.effect(id));
        linkedCurves(source.effect(source.addEffect(66)));
        int both=Attributes.EFFECTS|Attributes.ANIMATION;
        Attributes preset=Attributes.decode(Attributes.of(source,both).encode());
        for(int mask:new int[]{Attributes.EFFECTS,both}){
            EditProject.Overlay overlay=new EditProject.Overlay();
            assertEquals(mask,preset.applyTo(overlay,mask));
            checkStrengthAndControls(overlay,0,1);
            EditProject target=video(200,.5f);
            assertEquals(mask,preset.applyTo(target.clips.get(0),mask));
            checkStrengthAndControls(ProjectStore.decode(ProjectStore.encode(target)).clips.get(0),200,.5f);
        }
        assertEquals(0,source.effectType(66).motion.curves.get(Motion.INTENSITY).get(0).timeMs);
    }

    private static void checkStrengthAndControls(EditProject.EffectLayer layer,long in,float speed) {
        EffectInstance primary=layer.effectType(14),secondary=layer.effectType(66);
        for(int t=0;t<=1500;t+=100){
            long at=in+Math.round(t*speed);
            double u=(1000+2*t)/4000d;
            for(EffectInstance effect:new EffectInstance[]{primary,secondary}){
                assertEquals(u*u,effect.resolvedAt(at)[0],1e-6);
                assertEquals(u*u,effect.strength(at),1e-6);
            }
            assertEquals(u*u,primary.modeStrength(13,at),1e-6);
            assertEquals(u*u,primary.modeParamsAt(13,at)[0],1e-6);
        }
    }

    @Test public void fastStrengthPasteRoundsOnceEvenWhenApplyingAnimationAlone() {
        EditProject.Clip source=video(1000,4).clips.get(0);
        source.addEffect(66);
        source.motion.put(Motion.INTENSITY,new Motion.Key(1000,.1f));
        source.motion.put(Motion.INTENSITY,new Motion.Key(1001,.7f));
        for(int mask:new int[]{Attributes.EFFECTS,Attributes.ANIMATION,Attributes.EFFECTS|Attributes.ANIMATION}){
            EditProject.Clip target=video(1500,4).clips.get(0);
            target.addEffect(66);
            Attributes.decode(Attributes.of(source,mask).encode()).applyTo(target,mask);
            assertEquals(.1f,target.effectType(66).strength(1500),0);
            assertEquals(.7f,target.effectType(66).strength(1501),0);
        }
    }

    @Test public void oldPresetsUseRelativeStrengthAndSourceTimedNamedControls() throws Exception {
        EditProject.Clip source=video(0,1).clips.get(0);
        EffectInstance effect=source.effect(source.addEffect(66));
        effect.motion.put(Motion.INTENSITY,new Motion.Key(500,.4f));
        effect.parameterMotion().put(0,new Motion.Key(2000,.6f));
        org.json.JSONObject old=new org.json.JSONObject(Attributes.of(source,Attributes.EFFECTS).encode());
        old.remove("curveRate");
        old.getJSONObject("effects").put("parameterInMs",1000).put("parameterSpeed",2);
        EditProject.Clip dest=video(100,.5f).clips.get(0);
        Attributes.decode(old.toString()).applyTo(dest,Attributes.EFFECTS);
        assertEquals(350,dest.motion.curves.get(Motion.INTENSITY).get(0).timeMs);
        assertEquals(350,dest.effectType(66).parameterMotion().keys(0).get(0).timeMs);
    }

    @Test public void fractionalRateSnapshotPreservesAdjacentStrengthAndParameterKeys() {
        EditProject.Clip source=video(2000,1.4f).clips.get(0);
        EffectInstance light=source.effect(source.addEffect(66));
        for(Motion.Key key:new Motion.Key[]{new Motion.Key(3000,.1f),new Motion.Key(3001,.8f)}){
            light.parameterMotion().put(0,key);
            light.motion.put(Motion.INTENSITY,key);
        }
        int both=Attributes.EFFECTS|Attributes.ANIMATION;
        Attributes preset=Attributes.of(source,both);
        for(Attributes copy:new Attributes[]{preset,Attributes.decode(preset.encode())}){
            EditProject.Clip dest=video(3000,.7f).clips.get(0);
            copy.applyTo(dest,both);
            EffectInstance pasted=dest.effectType(66);
            assertEquals(2,pasted.parameterMotion().keys(0).size());
            assertEquals(2,pasted.motion.curves.get(Motion.INTENSITY).size());
            assertEquals(.1f,pasted.strength(3500),0);
            assertEquals(.8f,pasted.strength(3501),0);
            assertEquals(.1f,pasted.resolvedAt(3500)[0],0);
            assertEquals(.8f,pasted.resolvedAt(3501)[0],0);
        }
    }

    @Test public void decimalPresetRateUsesClipPrecisionForNegativeHalfMilliseconds() throws Exception {
        EditProject.Clip source=video(2000,1.2f).clips.get(0);
        EffectInstance light=source.effect(source.addEffect(66));
        light.motion.put(Motion.INTENSITY,new Motion.Key(999,.2f));
        light.parameterMotion().put(0,new Motion.Key(999,.2f));
        org.json.JSONObject saved=new org.json.JSONObject(Attributes.of(source,Attributes.EFFECTS).encode());
        // An external JSON round trip may use the shortest decimal for the original float.
        saved.put("curveRate",1.2d);
        EditProject.Clip dest=video(3000,.6f).clips.get(0);
        Attributes.decode(saved.toString()).applyTo(dest,Attributes.EFFECTS);
        assertEquals(2500,dest.motion.curves.get(Motion.INTENSITY).get(0).timeMs);
        assertEquals(2500,dest.effectType(66).parameterMotion().keys(0).get(0).timeMs);
    }
}
