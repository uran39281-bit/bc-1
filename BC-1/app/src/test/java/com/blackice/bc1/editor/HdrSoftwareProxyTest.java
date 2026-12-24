package com.blackice.bc1.editor;

import org.junit.Test;
import static org.junit.Assert.*;

public final class HdrSoftwareProxyTest {
    @Test public void unsupportedDecoderToneMapUsesProxyOnlyOnAffectedEmulators() {
        assertTrue(HdrRoutePolicy.softwareSdrProxyUsable(36, "ranchu"));
        assertTrue(HdrRoutePolicy.softwareSdrProxyUsable(35, "goldfish_x86_64"));
        assertFalse(HdrRoutePolicy.softwareSdrProxyUsable(23, "ranchu"));
        assertFalse(HdrRoutePolicy.softwareSdrProxyUsable(36, "qcom"));
    }

    @Test public void trimmedDerivativePreservesTransformStrengthAndNamedControlEvaluation() {
        EditProject original=new EditProject();
        EditProject.Clip clip=new EditProject.Clip();
        clip.uri="content://original/hdr";clip.track=1;clip.sourceDurationMs=8000;
        clip.inMs=2000;clip.outMs=6500;clip.startMs=300;clip.speed=1.5f;
        clip.motion.put(Motion.OPACITY,new Motion.Key(1000,.15f));
        clip.motion.put(Motion.OPACITY,new Motion.Key(5000,.85f));
        clip.addEffect(13);clip.addEffect(46);
        EffectInstance first=clip.effects().get(0),second=clip.effects().get(1);
        first.motion.put(Motion.INTENSITY,new Motion.Key(1500,.1f));
        first.motion.put(Motion.INTENSITY,new Motion.Key(6000,.9f));
        first.parameterMotion().put(0,new Motion.Key(1000,.2f));
        first.parameterMotion().put(0,new Motion.Key(5000,.8f));
        second.parameterMotion().put(0,new Motion.Key(2500,.1f));
        second.parameterMotion().put(0,new Motion.Key(6500,.9f));
        original.clips.add(clip);
        EditProject render=HdrSoftwareProxy.renderWithProxy(original,"file:///prepared.mp4");
        EditProject.Clip out=render.clips.get(0);
        assertEquals(0,out.inMs);assertEquals(4500,out.outMs);
        assertEquals(clip.durationMs(),out.durationMs());
        assertEquals(clip.startMs,out.startMs);assertEquals(clip.id,out.id);
        assertEquals("file:///prepared.mp4",out.uri);
        for(long t:new long[]{2000,2500,3500,5000,6500}){
            long local=t-clip.inMs;
            assertEquals(clip.motion.value(Motion.OPACITY,t,1),out.motion.value(Motion.OPACITY,local,1),1e-6f);
            assertEquals(first.strength(t),out.effects().get(0).strength(local),1e-6f);
            assertEquals(first.resolvedAt(t)[0],out.effects().get(0).resolvedAt(local)[0],1e-6f);
            assertEquals(second.resolvedAt(t)[0],out.effects().get(1).resolvedAt(local)[0],1e-6f);
        }
        assertEquals(first.id,out.effects().get(0).id);
        assertEquals(first.parameterMotion().keys(0).get(0).id,out.effects().get(0).parameterMotion().keys(0).get(0).id);
        assertEquals(2000,clip.inMs);assertEquals("content://original/hdr",clip.uri);
        assertEquals(1000,first.parameterMotion().keys(0).get(0).timeMs);
        assertEquals(-1000,out.effects().get(0).parameterMotion().keys(0).get(0).timeMs);
    }

    @Test public void recoverySelectsTheDetachedVerifiedRenderNotOriginalHdr() throws Exception {
        EditProject original=new EditProject();
        EditProject.Clip clip=new EditProject.Clip();clip.uri="content://original/hdr";
        clip.sourceDurationMs=5000;clip.inMs=1000;clip.outMs=4000;
        original.clips.add(clip);
        EditProject ready=HdrSoftwareProxy.renderWithProxy(original,"file:///verified.mp4");
        EditProject selected=HdrPreviewRecovery.select(original,p->p==original,p->ready,p->p==ready);
        assertSame(ready,selected);
        assertEquals(1000,original.clips.get(0).inMs);
        assertEquals(0,selected.clips.get(0).inMs);
        assertEquals(3000,selected.clips.get(0).outMs);
    }
}
