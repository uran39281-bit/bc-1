package com.blackice.bc1;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.HapticFeedbackConstants;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.widget.ScrollView;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.menu.MenuPalette;
import java.util.List;

/** Owns empty-space gestures only. No editor selection changes until a valid UP. */
final class TimelineMarquee implements Runnable {
    private final EditorActivity a;
    private final TimelineView view;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private MarqueeSelection selection;
    private float viewportX, viewportY;
    private boolean armed, mouse, primary, scrolled;
    private final Runnable held;

    TimelineMarquee(EditorActivity activity, TimelineView timeline) {
        a = activity;
        view = timeline;
        held = () -> {
            if (armed && view.currentDrag()) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        };
    }

    void arm(MotionEvent event) {
        mouse = event.isFromSource(InputDevice.SOURCE_MOUSE) || event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE;
        // DeX touch emulation may omit the button mask on a primary DOWN.
        primary = event.isButtonPressed(MotionEvent.BUTTON_PRIMARY) || event.getButtonState() == 0;
        armed = !event.isButtonPressed(MotionEvent.BUTTON_SECONDARY) && (!mouse || primary);
        if (armed && !mouse) view.postDelayed(held, ViewConfiguration.getLongPressTimeout());
    }

    boolean begin(float x, float y, long elapsed, List<TimelineView.Row> rows) {
        if (!armed) return false;
        armed = false;
        view.removeCallbacks(held);
        if (!MarqueeSelection.canStart(mouse, primary, elapsed, ViewConfiguration.getLongPressTimeout())) return false;
        if (!view.currentDrag()) return false;
        EditProject project = a.project;
        selection = new MarqueeSelection(x, y, project.clips.size(), project.overlays.size());
        int height = view.barHeight();
        float inset = (view.rowHeight() - height) / 2f;
        float[] tracks = new float[EditProject.TRACK_COUNT];
        for (TimelineView.Row row : rows) if (row.kind == 0) tracks[row.index] = row.top + inset;
        float[] tops = view.overlayTops(rows);
        for (int i = 0; i < tops.length; i++) if (tops[i] > 0) overlay(i, tops[i] + inset, height);
        for (EditProject.Placement p : project.placements()) {
            float top = tracks[p.clip.track];
            if (top > 0) selection.bar(false, p.index, view.x(p.startMs), view.x(p.endMs), top, height);
        }
        return true;
    }

    private void overlay(int i, float top, float height) {
        EditProject.Overlay o = a.project.overlays.get(i);
        selection.bar(true, i, view.x(o.startMs), view.x(o.endMs), top, height);
    }

    boolean armed() { return armed; }
    boolean active() { return selection != null; }
    boolean includesClip(int i) { return active() && selection.includesClip(i); }
    boolean includesOverlay(int i) { return active() && selection.includesOverlay(i); }

    void draw(Canvas canvas) {
        if (!active()) return;
        paint.setColor(MenuPalette.GREEN);
        paint.setAlpha(48);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRect(selection.left, selection.top, selection.right, selection.bottom, paint);
        paint.setAlpha(255);
        paint.setStrokeWidth(a.dp(1));
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawRect(selection.left, selection.top, selection.right, selection.bottom, paint);
    }

    private ScrollView vertical() { return (ScrollView) a.timelineScroll.getParent(); }

    void move(MotionEvent e) {
        if (!view.currentDrag()) { cancel(); return; }
        viewportX = e.getX() - a.timelineScroll.getScrollX();
        viewportY = e.getY() - vertical().getScrollY();
        update();
        view.removeCallbacks(this);
        view.postOnAnimation(this);
    }

    private void update() {
        selection.update(viewportX + a.timelineScroll.getScrollX(), viewportY + vertical().getScrollY());
        view.invalidate();
    }

    @Override public void run() {
        if (!active() || !view.currentDrag() || a.timeline != view) { cancel(); return; }
        ScrollView lanes = vertical();
        int band = a.dp(36), speed = a.dp(8);
        int dx = MarqueeSelection.step(viewportX, view.headerWidth(), view.viewport(), band, speed);
        int dy = MarqueeSelection.step(viewportY, 0, lanes.getHeight() - lanes.getPaddingBottom(), band, speed);
        int x = a.timelineScroll.getScrollX(), y = lanes.getScrollY();
        // Scroll pixels directly. Rebuilding a decoder snapshot every animation frame
        // would stall the rectangle on media-heavy timelines. Seek once on release.
        if (dx != 0) {
            int max = Math.round(view.x(a.timelineEnd()) - view.pad());
            a.timelineScroll.scrollTo(Math.max(0, Math.min(max, x + dx)), 0);
            if (a.timelineScroll.getScrollX() != x) scrolled = true;
        }
        if (dy != 0) lanes.scrollBy(0, dy);
        if (x != a.timelineScroll.getScrollX() || y != lanes.getScrollY()) {
            update();
            view.postOnAnimation(this);
        }
    }

    void finish(MotionEvent e) {
        if (active() && view.currentDrag()) {
            selection.update(e.getX(), e.getY());
            a.multiClips.clear();
            a.multiOverlays.clear();
            for (int i = 0; i < a.project.clips.size(); i++) if (includesClip(i)) a.multiClips.add(i);
            for (int i = 0; i < a.project.overlays.size(); i++) if (includesOverlay(i)) a.multiOverlays.add(i);
            if (scrolled) {
                scrolled = false;
                a.seek(view.time(a.timelineScroll.getScrollX() + view.pad()));
            }
            cancel();
            MarqueeActions.select(a);
        } else cancel();
    }

    void cancel() {
        armed = false;
        selection = null;
        if (scrolled && a.timeline == view) view.syncScroll();
        scrolled = false;
        view.removeCallbacks(held);
        view.removeCallbacks(this);
        view.invalidate();
    }
}
