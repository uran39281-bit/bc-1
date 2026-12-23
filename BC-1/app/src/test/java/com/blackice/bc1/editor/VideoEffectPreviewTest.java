package com.blackice.bc1.editor;

import org.junit.Test;
import static org.junit.Assert.*;

public final class VideoEffectPreviewTest {
    private static EditProject video() {
        EditProject p = new EditProject();
        EditProject.Clip c = new EditProject.Clip();
        c.uri = "file:///test.mp4";
        c.sourceDurationMs = c.outMs = 4000;
        p.clips.add(c);
        return p;
    }

    @Test public void prepareVisualMotionWithoutReclassifyingVolumeOrAudio() {
        for (int k = 0; k < Motion.COUNT; k++) {
            if (k == Motion.INTENSITY) continue;
            EditProject p = video();
            EditProject.Clip c = p.clips.get(0);
            c.motion.put(k, new Motion.Key(0, .3f));
            c.motion.put(k, new Motion.Key(3000, .9f));
            assertEquals(Motion.PROPERTIES[k], k != Motion.VOLUME, PreviewProxy.needsEffectPrerender(p));
            if (k != Motion.VOLUME) {
                assertTrue(PreviewProxy.required(p));
                assertTrue(PreviewProxy.preferIceLiteForSdrVisual(p));
            }
            c.audioOnly = true;
            assertFalse(PreviewProxy.needsEffectPrerender(p));
        }
    }

    @Test public void keyedStrengthOnlyRequiresPreparationOnActiveSlots() {
        for (boolean primary : new boolean[]{true, false}) {
            EditProject p = video();
            EditProject.Clip c = p.clips.get(0);
            if (!primary) c.addEffect(25);
            EffectInstance e = c.effect(c.addEffect(8));
            assertFalse(PreviewProxy.needsEffectPrerender(p));
            e.motion.put(Motion.INTENSITY, new Motion.Key(0, 0));
            e.motion.put(Motion.INTENSITY, new Motion.Key(3000, 1));
            assertTrue(PreviewProxy.needsEffectPrerender(p));
            e.enabled = false;
            c.updateEffect(e);
            assertFalse(PreviewProxy.needsEffectPrerender(p));
            e = c.effect(e.id);
            e.enabled = true;
            e.mix = 0;
            c.updateEffect(e);
            assertFalse(PreviewProxy.needsEffectPrerender(p));
        }
    }

    @Test public void singleStillUsesSdrExportCompositorEvenWithNoOpacityKeys() {
        EditProject p = new EditProject();
        EditProject.Clip c = new EditProject.Clip();
        c.uri = "file:///test.png";
        c.image = true;
        c.track = 1;
        c.sourceDurationMs = c.outMs = 4000;
        p.clips.add(c);
        assertFalse(PreviewProxy.hasClipOpacity(p));
        assertTrue(PreviewProxy.required(p));
        assertTrue(PreviewProxy.preferIceLiteForSdrVisual(p));
        c.addEffect(25);
        assertTrue(PreviewProxy.preferIceLiteForSdrVisual(p));
        c.image = false;
        assertFalse(PreviewProxy.preferIceLiteForSdrVisual(p));
        c.motion.put(Motion.OPACITY, new Motion.Key(0, 0f));
        assertTrue(PreviewProxy.preferIceLiteForSdrVisual(p));
        c.motion.curves.get(Motion.OPACITY).clear();
        c.image = true;
        c.audioOnly = true;
        assertFalse(PreviewProxy.preferIceLiteForSdrVisual(p));
        c.audioOnly = false;
        c.track = EditProject.AUDIO_FIRST;
        assertFalse(PreviewProxy.preferIceLiteForSdrVisual(p));
    }
    @Test public void prepareActiveTemporalMirrorAndColorBandsAcrossSlotsOnly() {
        for (int type : new int[]{28,32,33,35,37,42,44,45,62,70,71,72,73,74,75,76,77,81,
                86,87,88,89,90,91,92,93,94,95,96}) {
            EditProject p = new EditProject();
            EditProject.Clip c = new EditProject.Clip();
            c.uri = "file:///test.mp4";
            c.sourceDurationMs = c.outMs = 4000;
            p.clips.add(c);
            assertFalse(PreviewProxy.needsEffectPrerender(p));
            if (type % 2 == 0) c.addEffect(25);
            EffectInstance effect = c.effect(c.addEffect(type));
            assertTrue("Active effect " + type, PreviewProxy.needsEffectPrerender(p));
            assertTrue(PreviewProxy.required(p));
            assertTrue(PreviewProxy.preferIceLiteForSdrVisual(p));
            effect.enabled = false;
            c.updateEffect(effect);
            assertFalse(PreviewProxy.needsEffectPrerender(p));
            effect.enabled = true;
            effect.mix = 0;
            c.updateEffect(effect);
            assertFalse(PreviewProxy.needsEffectPrerender(p));
        }
    }
    @Test public void namedControlsRequirePreparedVideoOnlyForActiveSlots() {
        for (boolean primary : new boolean[]{true, false}) {
            EditProject p = video();
            EditProject.Clip c = p.clips.get(0);
            if (!primary) c.addEffect(25);
            EffectInstance e = c.effect(c.addEffect(66));
            assertFalse(PreviewProxy.needsEffectPrerender(p));
            e.parameterMotion().put(0, new Motion.Key(500, .15f));
            e.parameterMotion().put(0, new Motion.Key(2500, .85f));
            assertTrue(PreviewProxy.needsEffectPrerender(p));
            assertTrue(PreviewProxy.required(p));
            assertTrue(PreviewProxy.preferIceLiteForSdrVisual(p));
            e.enabled = false;
            c.updateEffect(e);
            assertFalse(PreviewProxy.needsEffectPrerender(p));
            e.enabled = true;
            e.mix = 0;
            c.updateEffect(e);
            assertFalse(PreviewProxy.needsEffectPrerender(p));
        }
    }
}
