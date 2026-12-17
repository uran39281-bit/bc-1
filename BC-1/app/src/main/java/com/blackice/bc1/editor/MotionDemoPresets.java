package com.blackice.bc1.editor;

import java.util.List;

/** Small native presets for the demo; every result remains an ordinary editable motion curve. */
public final class MotionDemoPresets {
    public static final int FADE_IN = 0, SLIDE_UP = 1, POP_IN = 2, DRAW_ROUTE = 3;

    private MotionDemoPresets() {}

    /**
     * Replace only the channels used by the chosen entrance.
     * The terminal pose is taken from the last saved key, never from the current playhead,
     * so applying the same preset repeatedly cannot move or shrink its destination.
     * Times are local to this layer. Validation completes before the layer is changed.
     */
    public static void apply(EditProject.Overlay layer, int preset, long durationMs) {
        if (layer == null) throw new IllegalArgumentException("Choose a layer first.");
        if (preset < FADE_IN || preset > DRAW_ROUTE) throw new IllegalArgumentException("Choose an animation.");
        if (durationMs <= 0 || layer.startMs < 0 || layer.endMs <= layer.startMs)
            throw new IllegalArgumentException("Choose a positive animation duration.");
        if (layer.adjustment) throw new IllegalArgumentException("Choose a text, image, shape, or route layer.");
        if (preset == DRAW_ROUTE && layer.shape != MotionPath.SHAPE)
            throw new IllegalArgumentException("Choose a route to draw.");

        long end = Math.min(durationMs, layer.endMs - layer.startMs);
        Motion next = layer.motion.copy();
        int[] changed;
        switch (preset) {
            case FADE_IN:
                changed = new int[]{Motion.OPACITY};
                two(next, Motion.OPACITY, end, 0, visibleOpacity(layer), 2);
                break;
            case SLIDE_UP: {
                float y = target(layer, Motion.Y, layer.y);
                changed = new int[]{Motion.Y, Motion.OPACITY};
                two(next, Motion.Y, end, Math.max(-100000f, y - .12f), y, 2);
                two(next, Motion.OPACITY, end, 0, visibleOpacity(layer), 2);
                break;
            }
            case POP_IN: {
                float width = target(layer, Motion.SCALE, layer.scale);
                float height = target(layer, Motion.HEIGHT,
                        layer.heightScale < 0 ? width * layer.aspect : layer.heightScale);
                // Use a single factor for both dimensions, including values near model limits.
                float small = Math.min(1f, Math.max(.2f, Math.max(.05f / width, .0025f / height)));
                float peak = Math.min(1.06f, Math.min(Motion.MAX_SCALE / width, Motion.MAX_HEIGHT / height));
                changed = new int[]{Motion.SCALE, Motion.HEIGHT, Motion.OPACITY};
                pop(next, Motion.SCALE, end, width, small, peak);
                pop(next, Motion.HEIGHT, end, height, small, peak);
                two(next, Motion.OPACITY, end, 0, visibleOpacity(layer), 2);
                break;
            }
            case DRAW_ROUTE:
                changed = new int[]{Motion.DRAW_PROGRESS};
                two(next, Motion.DRAW_PROGRESS, end, 0, 1, 3);
                break;
            default:
                throw new IllegalArgumentException("Choose an animation.");
        }
        next.validate();
        for (int property : changed) {
            layer.motion.curves.get(property).clear();
            layer.motion.curves.get(property).addAll(next.curves.get(property));
        }
    }

    private static float target(EditProject.Overlay layer, int property, float fallback) {
        List<Motion.Key> keys = layer.motion.curves.get(property);
        float value = keys.isEmpty() ? fallback : keys.get(keys.size() - 1).value;
        if (!Motion.allowed(property, value)) throw new IllegalArgumentException("The layer has an invalid target value.");
        return value;
    }

    private static float visibleOpacity(EditProject.Overlay layer) {
        float opacity = target(layer, Motion.OPACITY, layer.opacity);
        if (opacity > 0) return opacity;
        return Motion.allowed(Motion.OPACITY, layer.opacity) && layer.opacity > 0 ? layer.opacity : 1f;
    }

    private static void two(Motion motion, int property, long end, float from, float to, int easing) {
        motion.curves.get(property).clear();
        key(motion, property, 0, from, easing);
        key(motion, property, end, to, easing);
    }

    private static void pop(Motion motion, int property, long end, float target, float small, float peak) {
        motion.curves.get(property).clear();
        key(motion, property, 0, boundedScale(property, target * small), 2);
        if (end > 1) key(motion, property, Math.max(1, end * 2 / 3), boundedScale(property, target * peak), 3);
        key(motion, property, end, target, 3);
    }

    private static float boundedScale(int property, float value) {
        // Float multiplication at the limits can round a few ulps outside a valid scale.
        return property == Motion.SCALE ? Math.max(.05f, Math.min(Motion.MAX_SCALE, value))
                : Math.max(.0025f, Math.min(Motion.MAX_HEIGHT, value));
    }

    private static void key(Motion motion, int property, long time, float value, int easing) {
        Motion.Key key = new Motion.Key(time, value);
        Keyframes.ease(key, easing);
        motion.put(property, key);
    }
}
