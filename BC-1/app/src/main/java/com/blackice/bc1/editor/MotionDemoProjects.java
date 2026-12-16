package com.blackice.bc1.editor;

/** Native Motion Lab starting points. Every call makes a new, ordinary editable project. */
public final class MotionDemoProjects {
    public static final long DEMO_DURATION_MS = 12_000;
    public static final long BLANK_DURATION_MS = 6_000;
    private static final float WIDTH = 1600f, HEIGHT = 900f, SHAPE_SIZE = HEIGHT * .4f;
    private static final int INK = 0xFF0D191D, CREAM = 0xFFF0EDDF, GREEN = 0xFFB1F36A;

    private MotionDemoProjects() {}

    public static EditProject blank() {
        EditProject project = create("Motion Lab · Blank", BLANK_DURATION_MS);
        project.playheadMs = 0;
        project.validate();
        return project;
    }

    /** An illustrative map, route, title and callout. No geography or sample number is factual data. */
    public static EditProject example() {
        EditProject project = create("Motion Lab · A city, reconnected", DEMO_DURATION_MS);

        EditProject.Overlay west = polygon("West district", 0xFF284443, new float[]{
                140,385, 245,330, 332,350, 405,300, 505,360, 480,420,
                540,475, 475,545, 400,565, 350,640, 260,680, 210,615,
                125,565, 150,500, 110,440});
        fade(west, 100, 1100);
        project.overlays.add(west);
        EditProject.Overlay east = polygon("East district", 0xFF36595B, new float[]{
                580,300, 690,320, 760,280, 850,310, 920,280, 1000,345,
                970,415, 1010,470, 950,525, 895,520, 850,600, 765,625,
                715,585, 660,610, 620,550, 550,520, 575,445, 535,380});
        fade(east, 250, 1350);
        project.overlays.add(east);

        float[] routePixels = {250,620, 440,430, 610,540, 870,340};
        EditProject.Overlay route = MotionPath.create(points(routePixels), 0, DEMO_DURATION_MS);
        route.name = "Route";
        route.text = "Route";
        route.color = GREEN;
        route.routeWidth = 9f / HEIGHT;
        route.routeArrow = true;
        key(route, Motion.DRAW_PROGRESS, 1200, 0, 0);
        key(route, Motion.DRAW_PROGRESS, 6400, 1, 0);
        project.overlays.add(route);

        EditProject.Overlay start = circle("Start point", 250, 620, 50, CREAM);
        fade(start, 700, 1200);
        project.overlays.add(start);
        EditProject.Overlay arrival = circle("Arrival point", 870, 340, 50, CREAM);
        fade(arrival, 850, 1350);
        project.overlays.add(arrival);
        EditProject.Overlay marker = circle("Moving marker", 250, 620, 36, GREEN);
        fade(marker, 1100, 1250);
        follow(marker, routePixels, 1200, 6400);
        project.overlays.add(marker);

        EditProject.Overlay startLabel = text("Start label", "WEST", 202, 726, 23, CREAM);
        fade(startLabel, 900, 1400);
        project.overlays.add(startLabel);
        EditProject.Overlay arrivalLabel = text("Arrival label", "EAST", 882, 262, 23, CREAM);
        fade(arrivalLabel, 1050, 1550);
        project.overlays.add(arrivalLabel);

        EditProject.Overlay headline = text("Headline", "A CITY, RECONNECTED", 100, 188, 88, CREAM);
        fade(headline, 0, 800);
        key(headline, Motion.Y, 0, y(238), 2);
        key(headline, Motion.Y, 800, headline.y, 2);
        project.overlays.add(headline);
        EditProject.Overlay chapter = text("Chapter label", "01 / FOLLOW THE CONNECTION", 104, 82, 24, GREEN);
        fade(chapter, 0, 500);
        project.overlays.add(chapter);

        EditProject.Overlay card = rectangle("Callout card", 1290, 525, 390, 480, CREAM, DEMO_DURATION_MS);
        revealCard(card);
        project.overlays.add(card);
        EditProject.Overlay cardHeading = text("Callout heading", "ONE CONNECTION", 1130, 340, 26, INK);
        revealCard(cardHeading);
        project.overlays.add(cardHeading);
        EditProject.Overlay distance = text("Distance", "2.4 km", 1130, 430, 70, INK);
        revealCard(distance);
        project.overlays.add(distance);
        EditProject.Overlay copy = text("Callout copy", "A route across the map.\nMove every point.\nTell your own story.", 1130, 510, 23, INK);
        revealCard(copy);
        project.overlays.add(copy);

        EditProject.Overlay bar = rectangle("Chart bar", 1270, 650, 280, 24, 0xFF527B39, DEMO_DURATION_MS);
        fade(bar, 6400, 6650);
        // Keep the left edge at x=1130 while the editable rectangle grows from 40 to 280 pixels.
        key(bar, Motion.SCALE, 6600, 40f / SHAPE_SIZE, 3);
        key(bar, Motion.SCALE, 8800, bar.scale, 3);
        key(bar, Motion.X, 6600, x(1150), 3);
        key(bar, Motion.X, 8800, bar.x, 3);
        project.overlays.add(bar);
        EditProject.Overlay chartLabel = text("Chart label", "SAMPLE DISTANCE / 2.4 km", 1130, 713, 17, INK);
        fade(chartLabel, 6400, 6900);
        project.overlays.add(chartLabel);
        EditProject.Overlay source = text("Source note", "ILLUSTRATIVE MAP / SAMPLE VALUES     ·     BLACK ICE MOTION LAB", 102, 846, 19, 0xFF93AAA5);
        fade(source, 400, 1000);
        project.overlays.add(source);

        project.addLandmark(0).label = "Title entrance";
        project.addLandmark(1200).label = "Route starts";
        project.addLandmark(3600).label = "Callout enters";
        project.addLandmark(6600).label = "Chart grows";
        project.playheadMs = 1500;
        project.validate();
        return project;
    }

    private static EditProject create(String name, long duration) {
        EditProject project = new EditProject();
        project.name = name;
        project.setCanvasRatio("16:9");
        project.frameRate = 30;
        project.previewHeight = 540;
        project.overlays.add(rectangle("Background", WIDTH / 2, HEIGHT / 2, WIDTH, HEIGHT, INK, duration));
        return project;
    }

    private static EditProject.Overlay polygon(String name, int color, float[] pixels) {
        EditProject.Overlay layer = MotionPath.create(points(pixels), 0, DEMO_DURATION_MS);
        layer.name = name;
        layer.text = name;
        layer.color = color;
        layer.routeClosed = true;
        layer.routeFilled = true;
        layer.routeArrow = false;
        layer.borderWidth = .022f;
        layer.borderColor = 0xFF537A76;
        return layer;
    }

    private static EditProject.Overlay rectangle(String name, float cx, float cy, float width, float height, int color, long end) {
        EditProject.Overlay layer = layer(name, cx, cy, color, end);
        layer.shape = 1;
        layer.scale = width / SHAPE_SIZE;
        layer.heightScale = height / SHAPE_SIZE;
        layer.aspect = height / width;
        return layer;
    }

    private static EditProject.Overlay circle(String name, float cx, float cy, float size, int color) {
        EditProject.Overlay layer = layer(name, cx, cy, color, DEMO_DURATION_MS);
        layer.shape = 2;
        layer.scale = size / SHAPE_SIZE;
        return layer;
    }

    private static EditProject.Overlay text(String name, String text, float left, float baseline, float size, int color) {
        EditProject.Overlay layer = layer(name, left, baseline, color, DEMO_DURATION_MS);
        layer.text = text;
        layer.alignment = 0;
        layer.scale = size / (HEIGHT * .065f);
        // Keep the sample's small editorial labels crisp on solid backgrounds.
        layer.shadow = .001f;
        return layer;
    }

    private static EditProject.Overlay layer(String name, float cx, float cy, int color, long end) {
        EditProject.Overlay layer = new EditProject.Overlay();
        layer.name = name;
        layer.text = name;
        layer.x = x(cx);
        layer.y = y(cy);
        layer.color = color;
        layer.startMs = 0;
        layer.endMs = end;
        return layer;
    }

    private static void revealCard(EditProject.Overlay layer) {
        fade(layer, 3600, 4200);
        key(layer, Motion.Y, 3600, layer.y - .08f, 2);
        key(layer, Motion.Y, 4200, layer.y, 2);
    }

    private static void fade(EditProject.Overlay layer, long from, long to) {
        key(layer, Motion.OPACITY, from, 0, 2);
        key(layer, Motion.OPACITY, to, 1, 2);
    }

    private static void follow(EditProject.Overlay marker, float[] pixels, long start, long end) {
        double total = 0;
        double[] distances = new double[pixels.length / 2];
        for (int i = 1; i < distances.length; i++) {
            total += Math.hypot(pixels[i * 2] - pixels[i * 2 - 2], pixels[i * 2 + 1] - pixels[i * 2 - 1]);
            distances[i] = total;
        }
        for (int i = 0; i < distances.length; i++) {
            long at = start + Math.round((end - start) * distances[i] / total);
            key(marker, Motion.X, at, x(pixels[i * 2]), 0);
            key(marker, Motion.Y, at, y(pixels[i * 2 + 1]), 0);
        }
    }

    private static void key(EditProject.Overlay layer, int property, long time, float value, int easing) {
        Motion.Key key = new Motion.Key(time, value);
        Keyframes.ease(key, easing);
        layer.motion.put(property, key);
    }

    private static float[] points(float[] pixels) {
        float[] points = new float[pixels.length];
        for (int i = 0; i < pixels.length; i += 2) {
            points[i] = x(pixels[i]);
            points[i + 1] = y(pixels[i + 1]);
        }
        return points;
    }

    private static float x(float pixels) { return pixels * 2 / WIDTH - 1; }
    private static float y(float pixels) { return 1 - pixels * 2 / HEIGHT; }
}
