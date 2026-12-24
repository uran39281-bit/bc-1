package com.blackice.bc1;

/** Density-independent workspace bounds. Never reads or changes the edited project. */
final class WorkspaceGeometry {
    private WorkspaceGeometry() { }

    static final class Columns {
        final int left, right, center;
        Columns(int left, int right, int center) {
            this.left = left; this.right = right; this.center = center;
        }
    }

    static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(Math.max(minimum, maximum), value));
    }

    static int minimumLeft(float fontScale) {
        return Math.round(168 + 40 * Math.max(0, Math.min(2, fontScale - 1)));
    }

    static int minimumRight(float fontScale) {
        return Math.round(180 + 36 * Math.max(0, Math.min(2, fontScale - 1)));
    }

    /** Prefer retaining the opposite panel while dragging; shrink both safely when the window shrinks. */
    static Columns columns(int width, int fixed, int requestedLeft, int requestedRight,
                           boolean hideLeft, boolean hideRight, float fontScale, boolean resizingRight) {
        int available = Math.max(1, width - Math.max(0, fixed));
        int centerMinimum = Math.min(160, available);
        int budget = available - centerMinimum;
        int leftMinimum = hideLeft ? 0 : minimumLeft(fontScale);
        int rightMinimum = hideRight ? 0 : minimumRight(fontScale);
        // The editor normally switches to phone chrome before this is needed. Keep the policy
        // total even while Android delivers intermediate multi-window measurements.
        if (leftMinimum + rightMinimum > budget) {
            float scale = budget / (float)Math.max(1, leftMinimum + rightMinimum);
            leftMinimum = (int)Math.floor(leftMinimum * scale);
            rightMinimum = budget - leftMinimum;
            if (hideRight) { leftMinimum = budget; rightMinimum = 0; }
        }
        int left = hideLeft ? 0 : clamp(requestedLeft, leftMinimum, Math.min(640, budget - rightMinimum));
        int right = hideRight ? 0 : clamp(requestedRight, rightMinimum, Math.min(640, budget - leftMinimum));
        if (left + right > budget) {
            if (resizingRight) right = Math.max(rightMinimum, budget - left);
            else left = Math.max(leftMinimum, budget - right);
        }
        if (left + right > budget) {
            if (resizingRight) left = Math.max(leftMinimum, budget - right);
            else right = Math.max(rightMinimum, budget - left);
        }
        return new Columns(left, right, available - left - right);
    }

    static int timeline(int desired, int available, int minimumWorkspace) {
        int maximum = Math.max(1, available - Math.max(0, minimumWorkspace));
        return clamp(desired, Math.min(88, maximum), maximum);
    }

    /** Resize in pixels after reading the persisted dp request. Avoid a second rounding of
     * the measured pixel budget: it can shift the balanced frame by a pixel even when the
     * user selects its existing dp size, or leave less than 90dp for the preview. */
    static int portraitTimelinePixels(int requestedDp,int originalTimeline,int originalPreview,float density) {
        if(requestedDp<=0 || requestedDp==Math.round(originalTimeline/density))return originalTimeline;
        int max=Math.max(1,originalTimeline+originalPreview-Math.round(90*density));
        return clamp(Math.round(requestedDp*density),Math.min(Math.round(88*density),max),max);
    }

}
