package com.blackice.bc1.editor;

import java.util.HashSet;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;

public class MotionDemoProjectsTest {
    private static EditProject.Overlay named(EditProject project, String name) {
        for (EditProject.Overlay layer : project.overlays) if (name.equals(layer.name)) return layer;
        throw new AssertionError("Missing editable layer: " + name);
    }

    @Test public void exampleHasAnExportableTimelineAndSpaceForMoreLayers() {
        EditProject project = MotionDemoProjects.example();
        project.validate();
        assertEquals("16:9", project.ratioName());
        assertEquals(30, project.frameRate);
        assertEquals(12_000, project.durationMs());
        assertEquals(1500, project.playheadMs);
        assertEquals(18, project.regularOverlayCount());
        assertTrue(project.regularOverlayCount() < 20);
        assertTrue(project.clips.isEmpty());
        assertTrue(project.library.isEmpty());
        Set<String> names = new HashSet<>();
        for (EditProject.Overlay layer : project.overlays) {
            assertNotNull(layer.name);
            assertTrue(names.add(layer.name));
            assertFalse(layer.locked);
            assertFalse(layer.hidden);
            assertEquals(0, layer.startMs);
            assertEquals(12_000, layer.endMs);
            for (java.util.List<Motion.Key> curve : layer.motion.curves) {
                for (Motion.Key key : curve) {
                    assertTrue(key.timeMs >= 0);
                    assertTrue(key.timeMs <= layer.endMs - layer.startMs);
                }
            }
        }
        assertEquals(MotionPath.SHAPE, named(project, "Route").shape);
        assertTrue(named(project, "West district").routeFilled);
        assertTrue(named(project, "East district").routeClosed);
        assertTrue(named(project, "Route").routeArrow);
    }

    @Test public void reopeningTheSampleCannotReuseProjectOrLayerIdentities() {
        EditProject first = MotionDemoProjects.example(), second = MotionDemoProjects.example();
        assertNotEquals(first.id, second.id);
        Set<String> identities = new HashSet<>();
        for (EditProject project : new EditProject[]{first, second}) {
            for (EditProject.Overlay layer : project.overlays) {
                assertTrue(identities.add(layer.id));
                for (java.util.List<Motion.Key> curve : layer.motion.curves) {
                    for (Motion.Key key : curve) assertTrue(identities.add(key.id));
                }
            }
        }
        named(first, "Headline").text = "My own story";
        named(first, "Route").routePoints[0] = -.8f;
        assertEquals("A CITY, RECONNECTED", named(second, "Headline").text);
        assertEquals(-.6875f, named(second, "Route").routePoints[0], .00001f);
    }

    @Test public void editsToTextRoutesAndKeysSurviveOrdinaryProjectPersistence() throws Exception {
        EditProject project = MotionDemoProjects.example();
        named(project, "Headline").text = "EAST SIDE STORY";
        EditProject.Overlay route = named(project, "Route");
        route.routePoints[2] = -.42f;
        route.color = 0xFFFFCC66;
        route.motion.curves.get(Motion.DRAW_PROGRESS).get(1).timeMs = 5200;
        EditProject loaded = ProjectStore.decode(ProjectStore.encode(project));
        assertEquals(project.id, loaded.id);
        assertEquals("EAST SIDE STORY", named(loaded, "Headline").text);
        assertArrayEquals(route.routePoints, named(loaded, "Route").routePoints, 0f);
        assertEquals(0xFFFFCC66, named(loaded, "Route").color);
        assertEquals(5200, named(loaded, "Route").motion.curves.get(Motion.DRAW_PROGRESS).get(1).timeMs);
        assertEquals(ProjectStore.encode(project), ProjectStore.encode(loaded));
    }

    @Test public void markerFollowsTheRevealedRouteAtConstantPixelSpeed() {
        EditProject project = MotionDemoProjects.example();
        EditProject.Overlay route = named(project, "Route"), marker = named(project, "Moving marker");
        float[] points = route.routePoints;
        double total = 0;
        double[] lengths = new double[points.length / 2 - 1];
        for (int i = 0; i < lengths.length; i++) {
            lengths[i] = Math.hypot((points[i * 2 + 2] - points[i * 2]) * 800,
                    (points[i * 2 + 3] - points[i * 2 + 1]) * 450);
            total += lengths[i];
        }
        for (long time = 1200; time <= 6400; time += 400) {
            double progress = route.motion.value(Motion.DRAW_PROGRESS, time, route.routeProgress);
            double remaining = total * progress;
            int segment = 0;
            while (segment < lengths.length - 1 && remaining > lengths[segment]) remaining -= lengths[segment++];
            float u = (float) (remaining / lengths[segment]);
            float expectedX = points[segment * 2] + (points[segment * 2 + 2] - points[segment * 2]) * u;
            float expectedY = points[segment * 2 + 1] + (points[segment * 2 + 3] - points[segment * 2 + 1]) * u;
            assertEquals(expectedX, marker.motion.value(Motion.X, time, marker.x), .0002f);
            assertEquals(expectedY, marker.motion.value(Motion.Y, time, marker.y), .0002f);
        }
        assertEquals(0, route.motion.value(Motion.DRAW_PROGRESS, 0, 1), 0);
        assertEquals(1, route.motion.value(Motion.DRAW_PROGRESS, 11_999, 0), 0);
    }

    @Test public void chartGrowsFromItsLeftEdgeAndBlankIsActuallyBlank() {
        EditProject project = MotionDemoProjects.example();
        EditProject.Overlay chart = named(project, "Chart bar");
        for (long time : new long[]{6600, 7000, 7700, 8200, 8800}) {
            TransformMath.Transform transform = TransformMath.of(chart, time);
            float left = (transform.x + 1) * 800 - transform.scale * 360 / 2;
            assertEquals(1130, left, .001f);
            assertEquals(24, transform.scale * transform.aspect * 360, .001f);
        }
        EditProject blank = MotionDemoProjects.blank();
        blank.validate();
        assertEquals(6000, blank.durationMs());
        assertEquals(0, blank.playheadMs);
        assertEquals(1, blank.overlays.size());
        EditProject.Overlay background = blank.overlays.get(0);
        assertEquals("Background", background.name);
        assertFalse(background.motion.animated());
        assertFalse(background.locked);
        assertTrue(blank.clips.isEmpty());
        assertNotEquals(blank.id, MotionDemoProjects.blank().id);
    }
}
