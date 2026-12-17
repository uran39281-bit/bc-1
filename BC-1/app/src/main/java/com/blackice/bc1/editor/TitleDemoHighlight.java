package com.blackice.bc1.editor;

import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Word selection and marker rendering for the tiny demo only. */
public final class TitleDemoHighlight {
    public static final int MARKER_COLOR = 0xFFF1CC59;
    public static final int HIGHLIGHT_TEXT_COLOR = 0xFF152021;

    private TitleDemoHighlight() {}

    /** One visible word fragment, in preview-frame pixels. Long words may have several boxes. */
    public static final class WordBox {
        public final int wordIndex, line;
        public final RectF bounds;
        private WordBox(int wordIndex, int line, RectF bounds) {
            this.wordIndex = wordIndex; this.line = line; this.bounds = new RectF(bounds);
        }
    }

    /**
     * Match OverlayPainter's font, per-line width fitting, baselines, alignment and canvas transform.
     * rawTitle distinguishes newlines inserted inside long words from actual spaces between words.
     */
    public static List<WordBox> wordBounds(EditProject project, String rawTitle, int width, int height) {
        if (project == null || project.overlays.size() < 2 || width <= 0 || height <= 0)
            return Collections.emptyList();
        EditProject.Overlay title = project.overlays.get(1);
        String[] lines = title.text.split("\n", -1);
        List<TitleDemoProject.WordSpan> spans = TitleDemoProject.wordSpans(rawTitle);
        if (spans.isEmpty()) return Collections.emptyList();
        TransformMath.Transform transform = TransformMath.of(title, TitleDemoProject.ENTRANCE_MS);
        Matrix matrix = LayerGeometry.canvasMatrix(transform, width, height);
        float scale = Math.max(.05f, transform.scale), size = Math.min(width, height) * .065f * scale;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(Typeface.create(title.font, Typeface.BOLD));
        List<WordBox> result = new ArrayList<>();
        for (int lineIndex = 0; lineIndex < lines.length; lineIndex++) {
            String line = lines[lineIndex];
            paint.setTextSize(size);
            float measure = paint.measureText(line);
            float fitted = measure > width * .9f ? size * width * .9f / measure : size;
            paint.setTextSize(fitted / scale);
            float lineWidth = paint.measureText(line);
            float left = title.alignment == 0 ? 0 : title.alignment == 1 ? -lineWidth / 2 : -lineWidth;
            float baseline = (lineIndex - (lines.length - 1) / 2f) * size * 1.25f / scale;
            Paint.FontMetrics metrics = paint.getFontMetrics();
            float horizontalPadding = paint.getTextSize() * .08f;
            float verticalPadding = paint.getTextSize() * .025f;
            for (TitleDemoProject.WordSpan span : spans) {
                if (span.line != lineIndex || span.start < 0 || span.end > line.length() || span.start >= span.end) continue;
                float start = left + paint.measureText(line, 0, span.start);
                float end = left + paint.measureText(line, 0, span.end);
                RectF bounds = new RectF(start - horizontalPadding, baseline + metrics.ascent - verticalPadding,
                        end + horizontalPadding, baseline + metrics.descent + verticalPadding);
                matrix.mapRect(bounds);
                result.add(new WordBox(span.wordIndex, span.line, bounds));
            }
        }
        return Collections.unmodifiableList(result);
    }

    /** Exact hits win; nearby touches use a small font-relative margin and the closest box. */
    public static int hitTest(List<WordBox> boxes, float x, float y) {
        if (boxes == null || !Float.isFinite(x) || !Float.isFinite(y)) return -1;
        for (WordBox box : boxes) if (box.bounds.contains(x, y)) return box.wordIndex;
        int nearest = -1;
        float distance = Float.MAX_VALUE, centerDistance = Float.MAX_VALUE;
        for (WordBox box : boxes) {
            RectF bounds = box.bounds;
            float dx = Math.max(0, Math.max(bounds.left - x, x - bounds.right));
            float dy = Math.max(0, Math.max(bounds.top - y, y - bounds.bottom));
            float squared = dx * dx + dy * dy;
            float radius = Math.max(2f, bounds.height() * .4f);
            float cx = x - bounds.centerX(), cy = y - bounds.centerY();
            float centered = cx * cx + cy * cy;
            if (squared <= radius * radius && (squared < distance || squared == distance && centered < centerDistance)) {
                nearest = box.wordIndex; distance = squared; centerDistance = centered;
            }
        }
        return nearest;
    }

    /** Draw one title. Fade and Slide use the shared painter without a marker. */
    public static void draw(Canvas canvas, int width, int height, EditProject project, long timeMs,
            String rawTitle, int selectedWord, OverlayPainter painter) throws IOException {
        if (project == null || project.overlays.size() < 2 || width <= 0 || height <= 0) return;
        EditProject.Overlay title = project.overlays.get(1);
        long time = Math.max(0, Math.min(TitleDemoProject.DURATION_MS - 1, timeMs));
        if (title.motion.curves.get(Motion.DRAW_PROGRESS).isEmpty()) {
            painter.draw(canvas, width, height, title, time);
            return;
        }
        int chosen = TitleDemoProject.resolveWordIndex(rawTitle, selectedWord);
        float progress = Math.max(0, Math.min(1, title.motion.value(Motion.DRAW_PROGRESS, time, 0)));
        List<WordBox> fragments = new ArrayList<>();
        float totalWidth = 0;
        for (WordBox box : wordBounds(project, rawTitle, width, height)) {
            if (box.wordIndex == chosen) { fragments.add(box); totalWidth += box.bounds.width(); }
        }
        Path revealed = new Path();
        float remaining = totalWidth * progress;
        for (WordBox box : fragments) {
            if (remaining <= 0) break;
            RectF rect = new RectF(box.bounds);
            float amount = Math.min(rect.width(), remaining);
            rect.right = rect.left + amount;
            float radius = Math.min(rect.width(), rect.height()) * .12f;
            revealed.addRoundRect(rect, radius, radius, Path.Direction.CW);
            remaining -= amount;
        }
        if (!revealed.isEmpty()) {
            Paint marker = new Paint(Paint.ANTI_ALIAS_FLAG);
            marker.setColor(MARKER_COLOR);
            canvas.drawPath(revealed, marker);
        }
        painter.draw(canvas, width, height, title, time);
        if (!revealed.isEmpty()) {
            // A detached copy prevents drawing from changing the editable model or saved settings.
            EditProject.Overlay dark = title.copy();
            dark.color = HIGHLIGHT_TEXT_COLOR; dark.fill = null;
            canvas.save();
            canvas.clipPath(revealed);
            painter.draw(canvas, width, height, dark, time);
            canvas.restore();
        }
    }
}
