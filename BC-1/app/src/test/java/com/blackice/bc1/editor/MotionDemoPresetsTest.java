package com.blackice.bc1.editor;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class MotionDemoPresetsTest {
    private static EditProject.Overlay layer() {
        EditProject.Overlay layer = new EditProject.Overlay();
        layer.startMs = 1200;
        layer.endMs = 7200;
        layer.y = .35f;
        layer.scale = 1.5f;
        layer.aspect = .4f;
        layer.opacity = .75f;
        return layer;
    }

    private static Motion.Key last(EditProject.Overlay layer, int property) {
        List<Motion.Key> keys = layer.motion.curves.get(property);
        return keys.get(keys.size() - 1);
    }

    @Test public void repeatedSlideKeepsItsDestinationAndOtherMotion() {
        EditProject.Overlay layer = layer();
        layer.motion.put(Motion.Y, new Motion.Key(0, -.2f));
        layer.motion.put(Motion.Y, new Motion.Key(2800, .45f));
        Motion.Key sideways = new Motion.Key(3600, .6f);
        layer.motion.put(Motion.X, sideways);
        for (int i = 0; i < 4; i++) {
            MotionDemoPresets.apply(layer, MotionDemoPresets.SLIDE_UP, 800);
            assertEquals(.33f, layer.motion.value(Motion.Y, 0, 0), .00001f);
            assertEquals(.45f, layer.motion.value(Motion.Y, 800, 0), .00001f);
            assertEquals(.75f, last(layer, Motion.OPACITY).value, 0);
            assertSame(sideways, layer.motion.curves.get(Motion.X).get(0));
            assertEquals(.35f, layer.y, 0);
        }
        layer.motion.validate();
    }

    @Test public void popKeepsWidthAndHeightLinkedAcrossTheWholeCurve() {
        EditProject.Overlay layer = layer();
        layer.motion.put(Motion.SCALE, new Motion.Key(2500, 2f));
        for (int pass = 0; pass < 3; pass++) {
            MotionDemoPresets.apply(layer, MotionDemoPresets.POP_IN, 900);
            assertEquals(2f, last(layer, Motion.SCALE).value, 0);
            assertEquals(.8f, last(layer, Motion.HEIGHT).value, .00001f);
            for (long time : new long[]{0, 100, 300, 600, 750, 900, 2000}) {
                float width = layer.motion.value(Motion.SCALE, time, 0);
                float height = layer.motion.value(Motion.HEIGHT, time, 0);
                assertEquals(.4f, height / width, .00001f);
            }
        }
        assertEquals(-1f, layer.heightScale, 0);
        assertEquals(1.5f, layer.scale, 0);
        layer.motion.validate();
    }

    @Test public void popUsesAnExplicitHeightTargetAndRespectsMinimumScale() {
        EditProject.Overlay layer = layer();
        layer.scale = .05f;
        layer.heightScale = .0025f;
        MotionDemoPresets.apply(layer, MotionDemoPresets.POP_IN, 600);
        assertEquals(.05f, last(layer, Motion.SCALE).value, 0);
        assertEquals(.0025f, last(layer, Motion.HEIGHT).value, 0);
        for (Motion.Key key : layer.motion.curves.get(Motion.SCALE))
            assertTrue(Motion.allowed(Motion.SCALE, key.value));
        for (Motion.Key key : layer.motion.curves.get(Motion.HEIGHT))
            assertTrue(Motion.allowed(Motion.HEIGHT, key.value));
        layer.motion.validate();
        for (float width : new float[]{.05f, .050000004f, .07f, 99.9f, 100f}) {
            for (float height : new float[]{.0025f, .0025000002f, .006f, 1999f, 2000f}) {
                EditProject.Overlay edge = layer();
                edge.scale = width;
                edge.heightScale = height;
                MotionDemoPresets.apply(edge, MotionDemoPresets.POP_IN, 600);
                edge.motion.validate();
                assertEquals(width, last(edge, Motion.SCALE).value, 0);
                assertEquals(height, last(edge, Motion.HEIGHT).value, 0);
            }
        }
    }

    @Test public void fadePreservesStylingTimingAndUnrelatedKeys() {
        EditProject.Overlay layer = layer();
        layer.text = "My story";
        layer.color = 0xFF80C8D1;
        layer.motion.put(Motion.OPACITY, new Motion.Key(4000, .55f));
        Motion.Key rotation = new Motion.Key(5000, 25f);
        layer.motion.put(Motion.ROTATION, rotation);
        MotionDemoPresets.apply(layer, MotionDemoPresets.FADE_IN, 1200);
        assertEquals(0f, layer.motion.value(Motion.OPACITY, 0, 1), 0);
        assertEquals(.55f, last(layer, Motion.OPACITY).value, 0);
        assertEquals(1200, last(layer, Motion.OPACITY).timeMs);
        assertSame(rotation, layer.motion.curves.get(Motion.ROTATION).get(0));
        assertEquals("My story", layer.text);
        assertEquals(0xFF80C8D1, layer.color);
        assertEquals(1200, layer.startMs);
        assertEquals(7200, layer.endMs);
        assertEquals(.75f, layer.opacity, 0);
    }

    @Test public void drawRouteOnlyChangesRevealAndKeepsEditablePoints() {
        EditProject.Overlay layer = layer();
        layer.shape = MotionPath.SHAPE;
        layer.routePoints = new float[]{-.8f, -.5f, -.1f, .4f, .7f, .1f};
        float[] points = layer.routePoints;
        layer.routeArrow = true;
        layer.routeWidth = .008f;
        Motion.Key move = new Motion.Key(900, .2f);
        layer.motion.put(Motion.X, move);
        MotionDemoPresets.apply(layer, MotionDemoPresets.DRAW_ROUTE, 3000);
        assertSame(points, layer.routePoints);
        assertArrayEquals(new float[]{-.8f, -.5f, -.1f, .4f, .7f, .1f}, points, 0);
        assertTrue(layer.routeArrow);
        assertEquals(.008f, layer.routeWidth, 0);
        assertSame(move, layer.motion.curves.get(Motion.X).get(0));
        assertEquals(0f, layer.motion.value(Motion.DRAW_PROGRESS, 0, 1), 0);
        assertEquals(1f, layer.motion.value(Motion.DRAW_PROGRESS, 3000, 0), 0);
        assertTrue(layer.motion.curves.get(Motion.OPACITY).isEmpty());
    }

    @Test public void durationsFitTheLayerIncludingVeryShortLayers() {
        for (int preset = MotionDemoPresets.FADE_IN; preset <= MotionDemoPresets.DRAW_ROUTE; preset++) {
            EditProject.Overlay layer = layer();
            layer.shape = MotionPath.SHAPE;
            layer.endMs = layer.startMs + 1;
            MotionDemoPresets.apply(layer, preset, 4000);
            for (List<Motion.Key> keys : layer.motion.curves) for (Motion.Key key : keys)
                assertTrue(key.timeMs >= 0 && key.timeMs <= 1);
            layer.motion.validate();
        }
    }

    @Test public void invalidPresetOrDurationLeavesTheOriginalMotionIntact() {
        EditProject.Overlay layer = layer();
        Motion.Key opacity = new Motion.Key(800, .7f);
        layer.motion.put(Motion.OPACITY, opacity);
        assertThrows(IllegalArgumentException.class, () -> MotionDemoPresets.apply(layer, 99, 800));
        assertThrows(IllegalArgumentException.class, () -> MotionDemoPresets.apply(layer, MotionDemoPresets.FADE_IN, 0));
        assertThrows(IllegalArgumentException.class, () -> MotionDemoPresets.apply(layer, MotionDemoPresets.DRAW_ROUTE, 800));
        assertSame(opacity, layer.motion.curves.get(Motion.OPACITY).get(0));
        assertEquals(1, layer.motion.curves.get(Motion.OPACITY).size());
        assertTrue(layer.motion.curves.get(Motion.DRAW_PROGRESS).isEmpty());
    }

    @Test public void invalidPopTargetDoesNotPartiallyReplaceOpacityOrScale() {
        EditProject.Overlay layer = layer();
        Motion.Key opacity = new Motion.Key(800, .7f);
        layer.motion.put(Motion.OPACITY, opacity);
        layer.heightScale = Float.NaN;
        assertThrows(IllegalArgumentException.class, () -> MotionDemoPresets.apply(layer, MotionDemoPresets.POP_IN, 800));
        assertSame(opacity, layer.motion.curves.get(Motion.OPACITY).get(0));
        assertTrue(layer.motion.curves.get(Motion.SCALE).isEmpty());
        assertTrue(layer.motion.curves.get(Motion.HEIGHT).isEmpty());
    }

    @Test public void entranceOnAnInvisibleLayerEndsVisible() {
        EditProject.Overlay layer = layer();
        layer.opacity = 0;
        layer.motion.put(Motion.OPACITY, new Motion.Key(5000, 0));
        MotionDemoPresets.apply(layer, MotionDemoPresets.FADE_IN, 600);
        assertEquals(1f, last(layer, Motion.OPACITY).value, 0);
    }
}
