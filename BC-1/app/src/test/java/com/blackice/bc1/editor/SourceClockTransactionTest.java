package com.blackice.bc1.editor;

import org.junit.Test;
import static org.junit.Assert.*;

public class SourceClockTransactionTest {
    private static EditProject.Clip clip() {
        EditProject.Clip c=new EditProject.Clip();
        c.uri="file:///forward.mp4";c.name="Forward";c.sourceDurationMs=9000;c.inMs=2000;c.outMs=6000;
        c.motion.put(Motion.X,new Motion.Key(2500,.2f));
        return c;
    }
    private static void rejected(Runnable action) {
        try { action.run();fail("An unrepresentable source timestamp must be rejected"); }
        catch(IllegalArgumentException expected) { }
    }
    private static long first(Motion motion,int property) {return motion.curves.get(property).get(0).timeMs;}
    private static long key(EffectInstance e,int control) {return e.parameterMotion().keys(control).get(0).timeMs;}
    private static EffectInstance saved(EffectInstance e) {return e.savedModes().iterator().next();}

    @Test public void reverseRejectsLateSavedModeOverflowWithoutChangingAnySlotOrMotion() {
        EditProject.Clip c=clip();
        String primary=c.addEffect(66);c.effect(primary).parameterMotion().put(0,new Motion.Key(3000,.3f));
        String extra=c.addEffect(13);c.effect(extra).parameterMotion().put(0,new Motion.Key(Long.MIN_VALUE+10,.8f));
        c.switchMode(extra,14);c.effect(extra).parameterMotion().put(0,new Motion.Key(2800,.2f));
        rejected(()->ReverseOps.reverse(c,"file:///reverse.mp4",4000));
        assertFalse(c.reversed);assertEquals("file:///forward.mp4",c.uri);assertEquals(2000,c.inMs);
        assertEquals(2500,first(c.motion,Motion.X));
        assertEquals(3000,key(c.effect(primary),0));assertEquals(2800,key(c.effect(extra),0));
        assertEquals(Long.MIN_VALUE+10,key(saved(c.effect(extra)),0));
    }

    @Test public void restoreRejectsStrengthOverflowWithoutChangingSourceOrAnyKeys() {
        EditProject.Clip c=clip();
        String primary=c.addEffect(13);c.effect(primary).parameterMotion().put(0,new Motion.Key(2500,.4f));
        ReverseOps.reverse(c,"file:///reverse.mp4",4000);
        c.motion.put(Motion.INTENSITY,new Motion.Key(Long.MAX_VALUE,.75f));
        long before=first(c.motion,Motion.X);
        rejected(()->ReverseOps.restore(c));
        assertTrue(c.reversed);assertEquals("file:///reverse.mp4",c.uri);assertEquals(0,c.inMs);
        assertEquals(before,first(c.motion,Motion.X));assertEquals(Long.MAX_VALUE,first(c.motion,Motion.INTENSITY));
        assertEquals(500,key(c.effect(primary),0));
    }

    @Test public void overlayTrimRejectsOverflowWithoutChangingFillTransformOrEarlierSlots() {
        EditProject.Overlay o=new EditProject.Overlay();
        o.motion.put(Motion.X,new Motion.Key(3000,.3f));o.fill=new FillStyle(0xFF123456);
        o.fill.angle.toggle(3000);
        String e=o.addEffect(13);o.effect(e).parameterMotion().put(0,new Motion.Key(3000,.6f));
        String late=o.addEffect(66);o.effect(late).parameterMotion().put(0,new Motion.Key(Long.MIN_VALUE+100,.4f));
        rejected(()->o.trimKeys(1000));
        assertEquals(3000,first(o.motion,Motion.X));assertTrue(o.fill.angle.keys.containsKey(3000L));
        assertEquals(3000,key(o.effect(e),0));assertEquals(Long.MIN_VALUE+100,key(o.effect(late),0));
    }

    @Test public void attributePasteRejectsInvalidNamedClockBeforePublishingTransformOrStack() {
        EditProject.Clip source=clip();source.inMs=0;source.x=.75f;source.opacity=.2f;
        String id=source.addEffect(13);source.effect(id).parameterMotion().put(0,new Motion.Key(Long.MAX_VALUE,.8f));
        Attributes copied=Attributes.of(source,Attributes.TRANSFORM|Attributes.EFFECTS);
        EditProject.Clip dest=clip();dest.x=.1f;dest.opacity=.9f;
        String old=dest.addEffect(66);dest.effect(old).parameterMotion().put(0,new Motion.Key(2600,.2f));
        rejected(()->copied.applyTo(dest,Attributes.TRANSFORM|Attributes.EFFECTS));
        assertEquals(.1f,dest.x,0);assertEquals(.9f,dest.opacity,0);
        assertEquals(1,dest.effects().size());assertEquals(old,dest.effects().get(0).id);
        assertEquals(2600,key(dest.effect(old),0));assertEquals(2500,first(dest.motion,Motion.X));
    }

    @Test public void animationPasteRejectsInvalidClockBeforeChangingTransform() {
        EditProject.Clip source=clip();source.inMs=0;source.x=.8f;
        source.motion.put(Motion.OPACITY,new Motion.Key(Long.MAX_VALUE,.7f));
        Attributes copied=Attributes.of(source,Attributes.TRANSFORM|Attributes.ANIMATION);
        EditProject.Clip dest=clip();dest.x=.2f;
        rejected(()->copied.applyTo(dest,Attributes.TRANSFORM|Attributes.ANIMATION));
        assertEquals(.2f,dest.x,0);assertEquals(2500,first(dest.motion,Motion.X));
        assertTrue(dest.motion.curves.get(Motion.OPACITY).isEmpty());
    }

    @Test public void directSlotRemapRejectsSavedModeFailureBeforeChangingActiveMode() {
        EffectInstance low=new EffectInstance(13);
        low.parameterMotion().put(0,new Motion.Key(Long.MAX_VALUE,.4f));
        EffectInstance active=low.switched(14);
        active.parameterMotion().put(0,new Motion.Key(1000,.5f));
        rejected(()->active.remapParameters(0,100,1));
        assertEquals(1000,key(active,0));assertEquals(Long.MAX_VALUE,key(saved(active),0));
    }

    @Test public void successfulEffectsOnlyPasteKeepsTransformAndUsesNewSlotIdentity() {
        EditProject.Clip source=clip();
        String id=source.addEffect(13);
        source.effect(id).parameterMotion().put(0,new Motion.Key(1500,.2f));
        source.effect(id).motion.put(Motion.INTENSITY,new Motion.Key(3000,.75f));
        source.switchMode(id,14);
        source.effect(id).parameterMotion().put(0,new Motion.Key(4000,.5f));
        source.effect(id).motion.put(Motion.INTENSITY,new Motion.Key(4200,.6f));
        Attributes copied=Attributes.of(source,Attributes.EFFECTS);
        EditProject.Clip dest=clip();dest.inMs=1000;dest.speed=.5f;
        assertEquals(Attributes.EFFECTS,copied.applyTo(dest,Attributes.EFFECTS));
        EffectInstance chosen=dest.effects().get(0);
        assertFalse(id.equals(chosen.id));assertEquals(2500,first(dest.motion,Motion.X));
        assertEquals(2000,key(chosen,0));assertEquals(2100,first(chosen.motion,Motion.INTENSITY));
        assertEquals(750,key(saved(chosen),0));assertEquals(1500,first(saved(chosen).motion,Motion.INTENSITY));
        assertEquals(4000,key(source.effect(id),0));assertEquals(1500,key(saved(source.effect(id)),0));
    }

    @Test public void overlayPasteRejectsOverflowBeforePublishingTransformOrStack() {
        EditProject.Clip source=clip();source.inMs=0;source.speed=.25f;source.x=.75f;
        String id=source.addEffect(13);
        source.effect(id).parameterMotion().put(0,new Motion.Key(Long.MAX_VALUE/2,.8f));
        Attributes copied=Attributes.of(source,Attributes.TRANSFORM|Attributes.EFFECTS);
        EditProject.Overlay dest=new EditProject.Overlay();dest.x=.1f;
        String old=dest.addEffect(66);dest.effect(old).parameterMotion().put(0,new Motion.Key(300,.2f));
        rejected(()->copied.applyTo(dest,Attributes.TRANSFORM|Attributes.EFFECTS));
        assertEquals(.1f,dest.x,0);assertEquals(1,dest.effects().size());
        assertEquals(old,dest.effects().get(0).id);assertEquals(300,key(dest.effect(old),0));
    }

    @Test public void ordinaryOverlayTrimPreservesSignedEndpointsAndFill() {
        EditProject.Overlay o=new EditProject.Overlay();o.fill=new FillStyle(0xFF123456);
        o.motion.put(Motion.X,new Motion.Key(200,.2f));o.fill.angle.toggle(200);
        String id=o.addEffect(13);
        o.effect(id).parameterMotion().put(0,new Motion.Key(300,.3f));
        o.effect(id).motion.put(Motion.INTENSITY,new Motion.Key(350,.5f));
        o.switchMode(id,14);
        o.effect(id).parameterMotion().put(0,new Motion.Key(700,.7f));
        o.effect(id).motion.put(Motion.INTENSITY,new Motion.Key(800,.8f));
        o.trimKeys(500);
        assertEquals(-300,first(o.motion,Motion.X));assertTrue(o.fill.angle.keys.containsKey(-300L));
        assertEquals(200,key(o.effect(id),0));assertEquals(300,first(o.motion,Motion.INTENSITY));
        assertEquals(-200,key(saved(o.effect(id)),0));assertEquals(-150,first(saved(o.effect(id)).motion,Motion.INTENSITY));
    }
}
