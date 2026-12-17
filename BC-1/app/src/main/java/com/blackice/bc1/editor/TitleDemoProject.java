package com.blackice.bc1.editor;

import java.util.ArrayList;
import java.util.List;

/** The one-screen demo's complete scene: one title, one background, and one entrance. */
public final class TitleDemoProject {
    public static final int FADE = 0, SLIDE = 1;
    public static final int MAX_TITLE_LENGTH = 80;
    public static final long DURATION_MS = 3000, ENTRANCE_MS = 800;
    public static final int BACKGROUND_COLOR = 0xFF0D191D, TITLE_COLOR = 0xFFF3F0E7;

    private TitleDemoProject() {}

    /** Fresh native layers ensure changing the animation never retains the previous movement. */
    public static EditProject create(String title, int animation) {
        if (animation != FADE && animation != SLIDE)
            throw new IllegalArgumentException("Choose Fade or Slide.");

        EditProject project = new EditProject();
        project.name = "Title demo";
        project.setCanvasRatio("16:9");
        project.frameRate = 30;
        project.previewHeight = 540;
        project.playheadMs = ENTRANCE_MS;

        EditProject.Overlay background = layer("Background");
        background.shape = 1;
        background.x = background.y = 0;
        background.scale = (16f / 9f) / .4f;
        background.heightScale = 1f / .4f;
        background.aspect = 9f / 16f;
        background.color = BACKGROUND_COLOR;
        project.overlays.add(background);

        EditProject.Overlay words = layer("Title");
        words.text = wrap(sanitizeTitle(title));
        words.x = 0;
        // OverlayPainter's origin is a text baseline, so a small downward offset centers the glyphs.
        words.y = -.08f;
        int lines = words.text.split("\n", -1).length;
        words.scale = lines <= 2 ? 1.8f : lines == 3 ? 1.6f : 1.4f;
        words.color = TITLE_COLOR;
        words.alignment = 1;
        words.font = "sans-serif-medium";
        words.shadow = .001f;
        key(words, Motion.OPACITY, 0, 0);
        key(words, Motion.OPACITY, ENTRANCE_MS, 1);
        if (animation == SLIDE) {
            key(words, Motion.Y, 0, words.y - .25f);
            key(words, Motion.Y, ENTRANCE_MS, words.y);
        }
        project.overlays.add(words);
        project.validate();
        return project;
    }

    /** Keep user wording and case, normalize spacing, and avoid splitting a Unicode code point. */
    public static String sanitizeTitle(String text) {
        if (text == null) return "";
        StringBuilder result = new StringBuilder();
        boolean space = false;
        int length = 0;
        for (int at = 0; at < text.length() && length < MAX_TITLE_LENGTH;) {
            int point = text.codePointAt(at);
            at += Character.charCount(point);
            if (Character.isWhitespace(point) || Character.isSpaceChar(point)) {
                space = result.length() > 0;
                continue;
            }
            if (Character.isISOControl(point) || point >= 0xD800 && point <= 0xDFFF) continue;
            if (space) {
                if (length + 1 >= MAX_TITLE_LENGTH) break;
                result.append(' ');
                length++;
                space = false;
            }
            result.appendCodePoint(point);
            length++;
        }
        return result.toString();
    }

    private static String wrap(String text) {
        if (text.isEmpty()) return text;
        // Wider lines accommodate long words without turning an 80-character title into many rows.
        for (int width = 22; width <= MAX_TITLE_LENGTH; width++) {
            List<String> lines = wrapAt(text, width);
            if (lines.size() <= 4) return String.join("\n", lines);
        }
        return text;
    }

    private static List<String> wrapAt(String text, int width) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        int count = 0;
        for (String word : text.split(" ")) {
            int size = word.codePointCount(0, word.length());
            if (size > width) {
                if (count > 0) { lines.add(line.toString()); line.setLength(0); count = 0; }
                while (size > width) {
                    int end = word.offsetByCodePoints(0, width);
                    lines.add(word.substring(0, end));
                    word = word.substring(end);
                    size -= width;
                }
            }
            if (count > 0 && count + 1 + size > width) {
                lines.add(line.toString()); line.setLength(0); count = 0;
            }
            if (count > 0) { line.append(' '); count++; }
            line.append(word);
            count += size;
        }
        if (count > 0) lines.add(line.toString());
        return lines;
    }

    private static EditProject.Overlay layer(String name) {
        EditProject.Overlay layer = new EditProject.Overlay();
        layer.name = name;
        layer.text = name;
        layer.startMs = 0;
        layer.endMs = DURATION_MS;
        return layer;
    }

    private static void key(EditProject.Overlay layer, int property, long time, float value) {
        Motion.Key key = new Motion.Key(time, value);
        Keyframes.ease(key, 2);
        layer.motion.put(property, key);
    }
}
