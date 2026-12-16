package com.blackice.bc1.editor;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Editable native polylines. Coordinates are local canvas half-units: X right, Y up.
 * At identity transform (-1, 1) is the upper-left of the canvas and (1, -1) the lower-right.
 * Route geometry is independent of its position/scale/rotation and ordinary animation curves. */
public final class MotionPath {
    private MotionPath() {}
    public static final int SHAPE = 29;
    public static final int MAX_POINTS = 512;
    public static final float DEFAULT_WIDTH = .008f;
    public static final float MIN_WIDTH = .0005f, MAX_WIDTH = .15f;

    public static boolean isPath(EditProject.Overlay layer) {
        return layer != null && layer.shape == SHAPE;
    }

    /** Creates an independent path layer and detaches the caller's point array. */
    public static EditProject.Overlay create(float[] points, long start, long end) {
        if (start < 0 || end <= start || end - start < EditProject.MIN_CLIP_MS)
            throw new IllegalArgumentException("A path needs at least 0.10 seconds.");
        validatePoints(points, false);
        EditProject.Overlay layer = new EditProject.Overlay();
        layer.shape = SHAPE;
        layer.name = "Motion path";
        layer.text = "";
        layer.x = 0;
        layer.y = 0;
        layer.scale = 1;
        layer.aspect = 1;
        layer.heightScale = -1;
        layer.startMs = start;
        layer.endMs = end;
        layer.color = 0xffb5ef76;
        layer.routePoints = points.clone();
        return layer;
    }

    /** Discards path-specific data when the user explicitly changes this layer into a stock shape. */
    public static void clear(EditProject.Overlay layer) {
        layer.routePoints = null;
        layer.routeClosed = false;
        layer.routeFilled = false;
        layer.routeArrow = false;
        layer.routeWidth = DEFAULT_WIDTH;
        layer.routeProgress = 1;
        layer.motion.curves.get(Motion.DRAW_PROGRESS).clear();
    }

    public static void validate(EditProject.Overlay layer) {
        if (!isPath(layer)) {
            if (layer.routePoints != null)
                throw new IllegalArgumentException("Path points belong to a Motion path layer.");
            return;
        }
        if (layer.adjustment || layer.imageUri != null || layer.visualizerClipId != null)
            throw new IllegalArgumentException("A Motion path cannot also contain another media type.");
        validatePoints(layer.routePoints, layer.routeClosed);
        if (!Float.isFinite(layer.routeWidth) || layer.routeWidth < MIN_WIDTH || layer.routeWidth > MAX_WIDTH)
            throw new IllegalArgumentException("Path width is outside the supported range.");
        if (!Motion.allowed(Motion.DRAW_PROGRESS, layer.routeProgress))
            throw new IllegalArgumentException("Draw progress must be between 0 and 100 percent.");
        if (layer.routeFilled && !layer.routeClosed)
            throw new IllegalArgumentException("Close the path before filling it.");
    }

    /** Finite bounded points prevent oversized geometry and malformed project allocations.
     * Adjacent duplicates are legal while editing; the whole path must still have a length. */
    public static void validatePoints(float[] points, boolean closed) {
        if (points == null || points.length < (closed ? 6 : 4) || points.length > MAX_POINTS * 2 || (points.length & 1) != 0)
            throw new IllegalArgumentException(closed ? "A closed path needs 3 to 512 points." : "A path needs 2 to 512 points.");
        for (float value : points)
            if (!Float.isFinite(value) || value < -1 || value > 1)
                throw new IllegalArgumentException("Path points must stay inside the drawing area.");
        int distinct = 1;
        float secondX = points[0], secondY = points[1];
        for (int i = 2; i < points.length; i += 2) {
            if (points[i] == points[0] && points[i + 1] == points[1]) continue;
            if (distinct == 1) {
                distinct = 2;
                secondX = points[i];
                secondY = points[i + 1];
            } else if (points[i] != secondX || points[i + 1] != secondY) {
                distinct = 3;
                break;
            }
        }
        if (distinct < (closed ? 3 : 2))
            throw new IllegalArgumentException("Move the path points apart to create a visible route.");
    }

    public static float progress(EditProject.Overlay layer, long localTime) {
        return Math.max(0, Math.min(1, layer.motion.value(Motion.DRAW_PROGRESS, localTime, layer.routeProgress)));
    }

    /** Length in canvas pixels, including the closing edge when requested. */
    public static double length(EditProject.Overlay layer, int width, int height) {
        if (!isPath(layer) || width <= 0 || height <= 0) return 0;
        float[] points = layer.routePoints;
        if (points == null || points.length < 4) return 0;
        double length = 0;
        for (int i = 2; i < points.length; i += 2)
            length += Math.hypot((points[i] - points[i - 2]) * width * .5,
                    (points[i + 1] - points[i - 1]) * height * .5);
        if (layer.routeClosed)
            length += Math.hypot((points[0] - points[points.length - 2]) * width * .5,
                    (points[1] - points[points.length - 1]) * height * .5);
        return length;
    }

    static JSONObject json(EditProject.Overlay layer) throws JSONException {
        if (!isPath(layer)) return null;
        JSONArray points = new JSONArray();
        for (float value : layer.routePoints) points.put((double) value);
        return new JSONObject().put("points", points).put("closed", layer.routeClosed)
                .put("filled", layer.routeFilled).put("arrow", layer.routeArrow)
                .put("width", layer.routeWidth).put("progress", layer.routeProgress);
    }

    static void read(EditProject.Overlay layer, JSONObject route) throws JSONException {
        if (route == null) return;
        JSONArray points = route.getJSONArray("points");
        // Check before allocating an array. Validation below also covers shape/type and values.
        if (points.length() < 4 || points.length() > MAX_POINTS * 2 || (points.length() & 1) != 0)
            throw new JSONException("Invalid path point count; original project is preserved.");
        layer.routePoints = new float[points.length()];
        for (int i = 0; i < points.length(); i++) layer.routePoints[i] = (float) points.getDouble(i);
        layer.routeClosed = route.optBoolean("closed", false);
        layer.routeFilled = route.optBoolean("filled", false);
        layer.routeArrow = route.optBoolean("arrow", false);
        layer.routeWidth = (float) route.optDouble("width", DEFAULT_WIDTH);
        layer.routeProgress = (float) route.optDouble("progress", 1);
    }
}
