package com.blackice.bc1.editor;

import org.junit.Test;
import static org.junit.Assert.*;

public final class VideoEffectPreviewTest {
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
    @Test public void prepareActiveMirrorAndColorBandsAcrossSlotsOnly() {
        for (int type : new int[]{35,70,71,72,73,74,75,76,77}) {
            EditProject p = new EditProject();
            EditProject.Clip c = new EditProject.Clip();
            c.uri = "file:///test.mp4";
            c.sourceDurationMs = c.outMs = 4000;
            p.clips.add(c);
            assertFalse(PreviewProxy.needsEffectPrerender(p));
            if (type % 2 == 0) c.addEffect(25);
            EffectInstance effect = c.effect(c.addEffect(type));
            assertTrue(PreviewProxy.needsEffectPrerender(p));
            assertTrue(PreviewProxy.required(p));
            effect.enabled = false;
            c.updateEffect(effect);
            assertFalse(PreviewProxy.needsEffectPrerender(p));
            effect.enabled = true;
            effect.mix = 0;
            c.updateEffect(effect);
            assertFalse(PreviewProxy.needsEffectPrerender(p));
        }
    }
}
