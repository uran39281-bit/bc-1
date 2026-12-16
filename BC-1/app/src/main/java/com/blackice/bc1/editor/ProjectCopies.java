package com.blackice.bc1.editor;

import java.util.UUID;

/** All variants detach the model but share the same immutable source media as Duplicate. */
public final class ProjectCopies {
    private ProjectCopies() {}

    public enum Framing { FILL, FIT, KEEP }
    public interface SourceSize { int[] measure(String uri, boolean image); }

    public static EditProject fresh(EditProject source, String name) {
        if (name == null || name.isBlank() || name.trim().length() > 120)
            throw new IllegalArgumentException("Use a name from 1 to 120 characters.");
        EditProject copy = source.copy();
        copy.id = UUID.randomUUID().toString();
        copy.name = name.trim();
        copy.playheadMs = 0;
        copy.appliedCaptionJobId = "";
        copy.validate();
        return copy;
    }

    public static String suggestedName(EditProject source, String suffix) {
        String base = source.name == null || source.name.isBlank() ? "Project" : source.name.trim();
        int end = Math.min(base.length(), 120 - suffix.length());
        if (end > 0 && Character.isHighSurrogate(base.charAt(end - 1))) end--;
        return base.substring(0, end) + suffix;
    }

    /** Match the first visible frame of each independent main shot. Preserve relative animation. */
    public static EditProject shorts(EditProject source, Framing framing, SourceSize reader) {
        EditProject copy = fresh(source, suggestedName(source, " · Shorts"));
        copy.setCanvasRatio("9:16");
        if (framing == Framing.KEEP) return copy;
        for (EditProject.Clip c : copy.clips) {
            if (c.track != 0 || c.audioOnly || c.parentId != null) continue;
            if (c.width <= 0 || c.height <= 0) {
                int[] size = reader.measure(c.uri, c.image);
                if (size == null || size.length < 2 || size[0] <= 0 || size[1] <= 0)
                    throw new IllegalArgumentException("Could not read the dimensions of " + c.name
                            + ". Restore its media or choose Keep existing transforms.");
                c.width = size[0];
                c.height = size[1];
            }
            reframe(c, copy.canvasAspect(), framing == Framing.FILL);
        }
        copy.validate();
        return copy;
    }

    private static void reframe(EditProject.Clip c, double aspect, boolean fill) {
        double[] half = TransformMath.fittedHalf(aspect, (double)c.width / c.height);
        TransformMath.Transform old = TransformMath.of(c, c.inMs);
        TransformMath.Transform next = CanvasFraming.solve(old, aspect,
                -half[0], -half[1], half[0], half[1], fill, .05f);
        float factor = next.scale / old.scale;
        float dx = next.x - old.x, dy = next.y - old.y;
        c.x += dx;
        c.y += dy;
        c.scale *= factor;
        if (c.heightScale >= 0) c.heightScale *= factor;
        for (Motion.Key key : c.motion.curves.get(Motion.X)) key.value += dx;
        for (Motion.Key key : c.motion.curves.get(Motion.Y)) key.value += dy;
        for (Motion.Key key : c.motion.curves.get(Motion.SCALE)) key.value *= factor;
        for (Motion.Key key : c.motion.curves.get(Motion.HEIGHT)) key.value *= factor;
    }
}
