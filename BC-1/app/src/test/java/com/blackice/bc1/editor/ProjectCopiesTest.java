package com.blackice.bc1.editor;

import org.junit.Test;
import static org.junit.Assert.*;

public class ProjectCopiesTest {
    private static EditProject source() {
        EditProject project = new EditProject();
        project.name = "Original";
        project.playheadMs = 800;
        EditProject.Clip clip = new EditProject.Clip();
        clip.name = "Wide shot";
        clip.uri = "file:///wide.mp4";
        clip.width = 1920;
        clip.height = 1080;
        clip.outMs = clip.sourceDurationMs = 5000;
        clip.motion.put(Motion.SCALE, new Motion.Key(0, 2));
        clip.motion.put(Motion.SCALE, new Motion.Key(1000, 3));
        clip.motion.put(Motion.X, new Motion.Key(0, .1f));
        clip.motion.put(Motion.X, new Motion.Key(1000, -.4f));
        clip.addEffect(2);
        project.clips.add(clip);
        EditProject.Overlay title = new EditProject.Overlay();
        title.text = "Title";
        title.fill = new FillStyle(0xff123456);
        project.overlays.add(title);
        project.addLandmark(1000);
        return project;
    }

    @Test public void eachUseGetsAnIndependentProjectWithIntactReferences() throws Exception {
        EditProject source = source();
        String original = ProjectStore.encode(source);
        EditProject template = ProjectCopies.fresh(source, "Intro");
        EditProject first = ProjectCopies.fresh(ProjectStore.decode(ProjectStore.encode(template)), "Episode 1");
        EditProject second = ProjectCopies.fresh(template, "Episode 2");
        assertFalse(source.id.equals(template.id));
        assertFalse(template.id.equals(first.id));
        assertFalse(first.id.equals(second.id));
        assertEquals(0, first.playheadMs);
        assertEquals("file:///wide.mp4", first.clips.get(0).uri);
        assertEquals(1, first.clips.get(0).effects().size());
        first.clips.get(0).motion.curves.get(Motion.X).clear();
        first.overlays.get(0).text = "Changed";
        first.landmarks.clear();
        assertEquals("Title", second.overlays.get(0).text);
        assertEquals(1, template.landmarks.size());
        assertEquals(2, template.clips.get(0).motion.curves.get(Motion.X).size());
        assertEquals(original, ProjectStore.encode(source));
    }

    @Test public void shortsFitFillAndKeepRespectMotionAndTheOriginal() throws Exception {
        EditProject source = source();
        String original = ProjectStore.encode(source);
        for (ProjectCopies.Framing mode : ProjectCopies.Framing.values()) {
            EditProject copy = ProjectCopies.shorts(source, mode, (uri, image) -> {
                throw new AssertionError("Known dimensions do not need another read");
            });
            assertFalse(copy.id.equals(source.id));
            assertEquals("9:16", copy.ratioName());
            assertEquals(1080, copy.canvasSize(1080)[0]);
            assertEquals(1920, copy.canvasSize(1080)[1]);
            EditProject.Clip clip = copy.clips.get(0);
            TransformMath.Transform first = TransformMath.of(clip, 0);
            TransformMath.Transform next = TransformMath.of(clip, 1000);
            double factor = mode == ProjectCopies.Framing.FILL ? (16d / 9) / (9d / 16)
                    : mode == ProjectCopies.Framing.FIT ? 1 : 2;
            assertEquals(factor, first.scale, 1e-5);
            assertEquals(factor * 1.5, next.scale, 1e-5);
            assertEquals(mode == ProjectCopies.Framing.KEEP ? .1 : 0, first.x, 1e-5);
            assertEquals(-.5, next.x - first.x, 1e-5);
            assertEquals("Title", copy.overlays.get(0).text);
            assertEquals(original, ProjectStore.encode(source));
            assertEquals("9:16", ProjectStore.decode(ProjectStore.encode(copy)).ratioName());
        }
    }

    @Test public void missingMediaIsRecoverableAndCannotMutateTheOriginal() {
        EditProject source = source();
        source.clips.get(0).width = 0;
        source.clips.get(0).height = 0;
        try {
            ProjectCopies.shorts(source, ProjectCopies.Framing.FILL, (uri, image) -> null);
            fail("The app must not claim to have cropped media it cannot measure");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("Keep existing transforms"));
        }
        EditProject measured = ProjectCopies.shorts(source, ProjectCopies.Framing.FILL,
                (uri, image) -> new int[]{720, 1280});
        assertEquals(1, TransformMath.of(measured.clips.get(0), 0).scale, .00001);
        assertEquals("16:9", source.ratioName());
        assertEquals(0, source.clips.get(0).width);
        assertEquals(800, source.playheadMs);
    }
}
