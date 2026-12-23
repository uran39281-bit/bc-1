package com.blackice.bc1.core;

import com.blackice.bc1.editor.EditProject;
import org.junit.Test;
import static org.junit.Assert.*;

public class ExportSpanTest {
    @Test public void wholeByDefaultAndExactThirtySecondRange() {
        ExportSpan whole = ExportSpan.of(150_000, -1, -1);
        assertFalse(whole.selected);
        assertEquals(150_000, whole.durationMs());
        ExportSpan range = ExportSpan.of(150_000, 72_000, 102_000);
        assertTrue(range.selected);
        assertEquals(1800, FrameClock.frameCount(range.durationMs(), 60));
        assertEquals(72_000, range.sourceMs(0, 60));
        assertEquals(101_984, range.sourceMs(1799, 60));
        assertEquals(1799, FrameClock.frameAt(range.sourceMs(1799, 60) - range.startMs, 60));
        assertFalse(ExportSpan.valid(150_000, 72_000, 72_099));
        assertFalse(ExportSpan.valid(150_000, 72_000, 151_000));
        try { ExportSpan.of(150_000, 72_000, -1); fail(); } catch (IllegalArgumentException expected) {}
    }

    @Test public void selectedRangeKeepsTransitionAndOverlayTiming() {
        EditProject p = RenderPlanTest.mainLane();
        EditProject.Overlay caption = new EditProject.Overlay();
        caption.startMs = 1500;
        caption.endMs = 2050;
        p.overlays.add(caption);
        ExportSpan span = ExportSpan.of(p.durationMs(), 1750, 2750);
        RenderPlan plan = new RenderPlan(p, false);
        long firstMs = span.sourceMs(0, 30);
        assertEquals(30, OutputSpec.export(p).range(span).frameCount());
        assertEquals(2, plan.layersAt(firstMs).size());
        assertEquals(.5f, plan.layersAt(firstMs).get(0).progress, .001f);
        assertEquals(1, plan.overlaysAt(firstMs).size());
        assertTrue(plan.overlaysAt(span.sourceMs(9, 30)).isEmpty());
        assertEquals(5500, p.durationMs());
        assertEquals(1500, caption.startMs);
    }

    @Test public void audioStartsInsideExistingClipFadeAndEndsAtOut() throws Exception {
        EditProject p = AudioEngineTest.project();
        p.music = null;
        ExportSpan span = ExportSpan.of(p.durationMs(), 500, 900);
        AudioPlan audio = AudioPlan.of(p, false).range(span);
        try (AudioMixer mixer = new AudioMixer(audio, s -> new AudioMixer.Opened(
                AudioEngineTest.constant(1f, 48000 * 2), 48000, null), 48000)) {
            mixer.seek(span.startMs);
            float[] samples = new float[2*24_000];
            assertEquals(19200, mixer.render(samples, 24_000));
            assertEquals(.25f, samples[0], .001f);
            assertEquals(.45f, samples[2*19199], .001f);
            assertTrue(mixer.done());
        }
    }

    @Test public void allowForStagingAndOverlappingPasses() {
        ExportPlanner.Plan plan = ExportPlanner.fixed(1080, 60, VideoCodec.H264, false);
        long single = ExportPlanner.stagingBytes(plan, 30_000, 1);
        long two = ExportPlanner.stagingBytes(plan, 30_000, 2);
        long three = ExportPlanner.stagingBytes(plan, 30_000, 3);
        assertEquals(2*plan.estimatedBytes(30_000) + 64L*1024*1024, single);
        assertTrue(two > single);
        assertTrue(three > two);
        assertEquals(three, ExportPlanner.stagingBytes(plan, 30_000, 4));
    }
}
