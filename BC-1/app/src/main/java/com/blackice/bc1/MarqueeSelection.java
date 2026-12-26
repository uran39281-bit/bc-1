package com.blackice.bc1;

import java.util.BitSet;

/** Content-space bars are captured once per drag. The pointer stays in viewport coordinates. */
final class MarqueeSelection {
    private final float[] bars;
    private final BitSet hits;
    private final int clipCount;
    private final float anchorX, anchorY;
    float left, top, right, bottom;

    MarqueeSelection(float x, float y, int clips, int overlays) {
        anchorX = x;
        anchorY = y;
        clipCount = clips;
        bars = new float[4 * (clips + overlays)];
        hits = new BitSet(clips + overlays);
    }

    void bar(boolean overlay, int index, float start, float end, float y, float height) {
        int i = 4 * (index + (overlay ? clipCount : 0));
        bars[i] = start;
        bars[i + 1] = end;
        bars[i + 2] = y;
        bars[i + 3] = y + height;
    }

    void update(float x, float y) {
        left = Math.min(anchorX, x);
        top = Math.min(anchorY, y);
        right = Math.max(anchorX, x);
        bottom = Math.max(anchorY, y);
        hits.clear();
        // A horizontal sweep through one lane also counts. Touching an adjacent
        // clip's start or end alone must not catch that clip.
        for (int i = 0; i < bars.length; i += 4) {
            if (bars[i + 3] > bars[i + 2] && bars[i] < right && bars[i + 1] > left
                    && bars[i + 2] < bottom && bars[i + 3] > top) hits.set(i / 4);
        }
    }

    boolean includesClip(int i) { return hits.get(i); }
    boolean includesOverlay(int i) { return hits.get(clipCount + i); }

    static boolean canStart(boolean mouse, boolean primary, long elapsed, int holdMs) {
        return mouse ? primary : elapsed >= holdMs;
    }

    /** Ramp continuously into the edge band. Never scroll both ways in a short viewport. */
    static int step(float coordinate, float min, float max, float band, float speed) {
        float width = Math.min(band, (max - min) * .5f);
        if (width <= 0) return 0;
        float distance = Math.min(coordinate - min, max - coordinate);
        if (distance >= width) return 0;
        int pixels = Math.max(1, Math.round(speed * Math.min(1, 1 - distance / width)));
        return coordinate - min < max - coordinate ? -pixels : pixels;
    }
}
