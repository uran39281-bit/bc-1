package com.blackice.bc1;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.EditText;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.Motion;
import com.blackice.bc1.editor.OverlayPainter;
import com.blackice.bc1.editor.TitleDemoProject;
import com.blackice.bc1.editor.TitleDemoHighlight;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Qualifies the small native title screen, rather than the full editor behind the demo. */
@RunWith(AndroidJUnit4.class)
public final class TitleDemoSmokeTest {
    private final WorkspaceV2Test helper = new WorkspaceV2Test();
    private ProjectFixtureScope fixtures;

    @Before public void preserveExistingDemoData() throws Exception {
        Context context = helper.inst.getTargetContext();
        assertEquals("com.blackice.bc1.motiondemo.simple", context.getPackageName());
        fixtures = new ProjectFixtureScope(context, TitleDemoActivity.PREFS);
        assertTrue(context.getSharedPreferences(TitleDemoActivity.PREFS, 0).edit().clear().commit());
    }

    @After public void restoreExistingDemoData() throws Exception {
        if (fixtures != null) fixtures.close();
    }

    @Test public void launchesStraightIntoVisibleTitleControlsOnPhoneAndWide() throws Exception {
        Context context = helper.inst.getTargetContext();
        assertEquals("BLACK ICE Title Demo", context.getApplicationInfo().loadLabel(context.getPackageManager()).toString());
        Intent launcher = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
        assertNotNull(launcher);
        assertEquals("com.blackice.bc1.TitleDemoActivity", launcher.getComponent().getClassName());
        String originalSize = helper.override(helper.shell("wm size"));
        String originalDensity = helper.override(helper.shell("wm density"));
        try {
            for (boolean wide : new boolean[]{false, true}) {
                helper.shell("wm size " + (wide ? "1920x1080" : "320x640"));
                helper.shell("wm density 160");
                assertTrue(context.getSharedPreferences(TitleDemoActivity.PREFS, 0).edit().clear().commit());
                try (ActivityScenario<TitleDemoActivity> scene = ActivityScenario.launch(launcher)) {
                    settle();
                    scene.onActivity(activity -> {
                        View root = activity.getWindow().getDecorView();
                        assertFalse(containsWebView(root));
                        for (String action : new String[]{"Your title", "Fade", "Slide", "Highlight", "Play"})
                            assertFullyVisible(find(activity, action));
                        TextView highlight = (TextView)find(activity, "Highlight");
                        assertEquals("The Highlight label must fit on one line", 1, highlight.getLineCount());
                        assertEquals("The Highlight label must not be truncated", 0, highlight.getLayout().getEllipsisCount(0));
                        assertFullyVisible(find(activity, "Animation preview"));
                        assertNull("The first screen needs no project browser", WorkspaceV2Test.text(root, "Open motion demo"));
                        assertNull("The first screen needs no editing tabs", WorkspaceV2Test.text(root, "More"));
                        assertNull(WorkspaceV2Test.described(root, "Motion property value"));

                        field(activity).setText("MY FIRST TITLE");
                        assertEquals("Typing changes the preview model immediately", "MY FIRST TITLE", title(activity.project).text);
                        click(activity, "Slide");
                        assertEquals(2, title(activity.project).motion.curves.get(Motion.Y).size());
                        click(activity, "Fade");
                        assertTrue("Choosing Fade replaces the earlier slide", title(activity.project).motion.curves.get(Motion.Y).isEmpty());
                        assertEquals(2, title(activity.project).motion.curves.get(Motion.OPACITY).size());
                        click(activity, "Slide");
                    });
                    settle();
                    captureVisibleTitle(scene, wide ? "title-demo-wide" : "title-demo-phone");
                    scene.recreate();
                    settle();
                    scene.onActivity(activity -> {
                        assertEquals("MY FIRST TITLE", field(activity).getText().toString());
                        assertEquals("MY FIRST TITLE", title(activity.project).text);
                        assertEquals("The chosen motion survives recreation", 2, title(activity.project).motion.curves.get(Motion.Y).size());
                        assertFalse(activity.playing);
                    });
                }
                try (ActivityScenario<TitleDemoActivity> reopened = ActivityScenario.launch(launcher)) {
                    settle();
                    reopened.onActivity(activity -> {
                        assertEquals("MY FIRST TITLE", field(activity).getText().toString());
                        assertEquals(2, title(activity.project).motion.curves.get(Motion.Y).size());
                        field(activity).setText("GO GO GO");
                        click(activity, "Highlight");
                        assertEquals(TitleDemoProject.HIGHLIGHT, activity.animation);
                        assertEquals("Highlight starts with the last word", 2, resolvedWord(activity));
                        tapWord(activity, 0);
                        assertEquals("The first duplicate is a distinct occurrence", 0, activity.selectedWord);
                        tapWord(activity, 1);
                        assertEquals("Tapping the middle duplicate selects its own occurrence", 1, activity.selectedWord);
                        assertTrue(activity.preview.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT)));
                        activity.preview.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT));
                        assertEquals("Right arrow selects the next word in DeX", 2, activity.selectedWord);
                        assertTrue(activity.preview.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT)));
                        activity.preview.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT));
                        assertEquals("Left arrow returns to the previous occurrence", 1, activity.selectedWord);
                        RectF frame = activity.preview.frameBounds();
                        tapPreview(activity, frame.left + 3, frame.top + 3);
                        assertEquals("Tapping empty space keeps the selected word", 1, activity.selectedWord);
                    });
                    settle();
                    reopened.onActivity(activity -> {
                        for (String action : new String[]{"Your title", "Fade", "Slide", "Highlight", "Play"})
                            assertFullyVisible(find(activity, action));
                    });
                    captureVisibleTitle(reopened, wide ? "title-demo-highlight-wide" : "title-demo-highlight-phone", true);
                    reopened.recreate();
                    settle();
                    reopened.onActivity(activity -> {
                        assertEquals("GO GO GO", field(activity).getText().toString());
                        assertEquals(TitleDemoProject.HIGHLIGHT, activity.animation);
                        assertEquals("The chosen occurrence survives recreation", 1, activity.selectedWord);
                    });
                }
                try (ActivityScenario<TitleDemoActivity> persisted = ActivityScenario.launch(launcher)) {
                    settle();
                    persisted.onActivity(activity -> {
                        assertEquals(TitleDemoProject.HIGHLIGHT, activity.animation);
                        assertEquals("The selected duplicate survives a fresh launch", 1, activity.selectedWord);
                        field(activity).setText("A story about roads and rivers that connects people across the whole city");
                        List<TitleDemoHighlight.WordBox> boxes = activity.preview.wordBounds();
                        TitleDemoHighlight.WordBox wrapped = null;
                        for (TitleDemoHighlight.WordBox box : boxes) if (box.line > 0) { wrapped = box; break; }
                        assertNotNull("The long title must have wrapped words", wrapped);
                        tapBox(activity, wrapped);
                        assertEquals("Wrapped-line taps use the same word layout as drawing", wrapped.wordIndex, activity.selectedWord);
                        field(activity).setText("SUPERCALIFRAGILISTICEXPIALIDOCIOUSSUPERCALIFRAGILISTICEXPIALIDOCIOUS");
                        boxes = activity.preview.wordBounds();
                        assertTrue("A long single word has multiple visible fragments", boxes.size() > 1);
                        for (TitleDemoHighlight.WordBox box : boxes) assertEquals(0, box.wordIndex);
                        tapBox(activity, boxes.get(boxes.size() - 1));
                        assertEquals("A wrapped fragment selects the whole original word", 0, activity.selectedWord);
                        field(activity).setText("MY FIRST TITLE");
                        click(activity, "Fade");
                        assertEquals(TitleDemoProject.FADE, activity.animation);
                        assertTrue("Fade clears the marker animation", title(activity.project).motion.curves.get(Motion.DRAW_PROGRESS).isEmpty());
                        assertEquals(2, title(activity.project).motion.curves.get(Motion.OPACITY).size());
                    });
                    settle();
                    captureVisibleTitle(persisted, wide ? "title-demo-return-to-fade-wide" : "title-demo-return-to-fade-phone");
                }
            }
        } finally {
            helper.shell("wm size " + originalSize);
            helper.shell("wm density " + originalDensity);
        }
    }

    @Test public void playbackUsesAMediaClockAndEditingStopsIt() throws Exception {
        try (ActivityScenario<TitleDemoActivity> scene = ActivityScenario.launch(TitleDemoActivity.class)) {
            settle();
            scene.onActivity(activity -> {
                field(activity).setText("PLAY MY TITLE");
                click(activity, "Fade");
                click(activity, "Play");
                assertTrue(activity.playing);
                assertEquals(0, activity.previewMs);
            });
            SystemClock.sleep(300);
            scene.onActivity(activity -> {
                assertTrue("Requested playback must run even with system UI animations disabled", activity.playing);
                assertTrue(activity.previewMs > 0 && activity.previewMs < TitleDemoProject.DURATION_MS);
                View stop = WorkspaceV2Test.text(activity.getWindow().getDecorView(), "Stop");
                assertNotNull(stop);
                assertTrue(stop.performClick());
                assertFalse(activity.playing);
                click(activity, "Play");
                assertEquals("Replay starts at the beginning", 0, activity.previewMs);
            });
            AtomicBoolean playing = new AtomicBoolean(true);
            long deadline = SystemClock.elapsedRealtime() + 6000;
            while (playing.get() && SystemClock.elapsedRealtime() < deadline) {
                SystemClock.sleep(250);
                scene.onActivity(activity -> playing.set(activity.playing));
            }
            scene.onActivity(activity -> {
                assertFalse("The three-second preview stops at its end", activity.playing);
                assertEquals(TitleDemoProject.DURATION_MS, activity.previewMs);
                click(activity, "Play");
                field(activity).setText("A NEW TITLE");
                assertFalse("Typing stops playback and shows the new title", activity.playing);
                assertEquals("A NEW TITLE", title(activity.project).text);
                assertTrue(activity.previewMs >= TitleDemoProject.ENTRANCE_MS);
            });
        }
    }

    @Test public void sharedNativePainterRendersBothAnimationsWithoutGhostText() throws Exception {
        Context context = helper.inst.getTargetContext();
        EditProject fade = TitleDemoProject.create("MY FIRST TITLE", TitleDemoProject.FADE);
        EditProject slide = TitleDemoProject.create("MY FIRST TITLE", TitleDemoProject.SLIDE);
        Bitmap background = frame(context, fade, 0, false);
        Bitmap start = frame(context, fade, 0, true);
        Bitmap middle = frame(context, fade, 400, true);
        Bitmap done = frame(context, fade, 1200, true);
        Bitmap moving = frame(context, slide, 300, true);
        Bitmap arrived = frame(context, slide, 1200, true);
        try {
            assertTrue("A fully faded title must leave no shadow pixels", background.sameAs(start));
            assertTrue("The native fade changes visible pixels", changedSamples(start, middle) > 10);
            assertTrue(changedSamples(middle, done) > 10);
            assertTrue("The native slide visibly moves the title", changedSamples(moving, arrived) > 10);
            File qa = new File(context.getFilesDir(), "qa");
            assertTrue(qa.isDirectory() || qa.mkdirs());
            save(start, new File(qa, "title-demo-fade-start.png"));
            save(done, new File(qa, "title-demo-fade-done.png"));
            save(moving, new File(qa, "title-demo-slide-moving.png"));
            save(arrived, new File(qa, "title-demo-slide-done.png"));
        } finally {
            background.recycle(); start.recycle(); middle.recycle(); done.recycle(); moving.recycle(); arrived.recycle();
        }
    }

    @Test public void wordMarkerWipesLeftToRightAndHoldsAcrossWrappedFragments() throws Exception {
        Context context = helper.inst.getTargetContext();
        String words = "MAKE THIS MATTER";
        EditProject project = TitleDemoProject.create(words, TitleDemoProject.HIGHLIGHT);
        Bitmap start = highlightFrame(context, project, words, 1, 0);
        Bitmap early = highlightFrame(context, project, words, 1, 160);
        Bitmap middle = highlightFrame(context, project, words, 1, 400);
        Bitmap done = highlightFrame(context, project, words, 1, 800);
        Bitmap held = highlightFrame(context, project, words, 1, 2999);
        Bitmap wrapped = null;
        try {
            assertNull("The marker is absent before the wipe starts", markerBounds(start));
            Rect earlyMark = markerBounds(early), middleMark = markerBounds(middle), fullMark = markerBounds(done);
            assertNotNull(earlyMark); assertNotNull(middleMark); assertNotNull(fullMark);
            assertTrue("The marker starts at a fixed left edge", Math.abs(earlyMark.left - fullMark.left) <= 3);
            assertTrue(Math.abs(middleMark.left - fullMark.left) <= 3);
            assertTrue("The reveal front moves right", middleMark.right > earlyMark.right + 5);
            assertTrue("The reveal reaches the word's right side", fullMark.right > middleMark.right + 5);
            assertTrue("The completed highlight stays through the end", done.sameAs(held));
            TitleDemoHighlight.WordBox chosen = null;
            for (TitleDemoHighlight.WordBox box : TitleDemoHighlight.wordBounds(project, words, 640, 360))
                if (box.wordIndex == 1) { chosen = box; break; }
            assertNotNull(chosen);
            assertTrue("The visible marker belongs to the selected word", chosen.bounds.contains(fullMark.exactCenterX(), fullMark.exactCenterY()));

            String longWord = "SUPERCALIFRAGILISTICEXPIALIDOCIOUSSUPERCALIFRAGILISTICEXPIALIDOCIOUS";
            EditProject longProject = TitleDemoProject.create(longWord, TitleDemoProject.HIGHLIGHT);
            List<TitleDemoHighlight.WordBox> fragments = TitleDemoHighlight.wordBounds(longProject, longWord, 640, 360);
            assertTrue(fragments.size() > 1);
            wrapped = highlightFrame(context, longProject, longWord, 0, 800);
            for (TitleDemoHighlight.WordBox fragment : fragments) {
                assertEquals(0, fragment.wordIndex);
                Rect area = new Rect(); fragment.bounds.roundOut(area);
                assertTrue("Every wrapped fragment of the selected word receives marker pixels", markerPixels(wrapped, area) > 5);
            }
            File qa = new File(context.getFilesDir(), "qa");
            assertTrue(qa.isDirectory() || qa.mkdirs());
            save(start, new File(qa, "title-demo-highlight-start.png"));
            save(middle, new File(qa, "title-demo-highlight-middle.png"));
            save(done, new File(qa, "title-demo-highlight-done.png"));
            save(held, new File(qa, "title-demo-highlight-held.png"));
            save(wrapped, new File(qa, "title-demo-highlight-wrapped.png"));
        } finally {
            start.recycle(); early.recycle(); middle.recycle(); done.recycle(); held.recycle();
            if (wrapped != null) wrapped.recycle();
        }
    }

    private void settle() {
        helper.inst.waitForIdleSync();
        SystemClock.sleep(350);
    }

    /** Checks the actual composed window, including hardware layer limits and theme tinting. */
    private void captureVisibleTitle(ActivityScenario<TitleDemoActivity> scene, String name) throws Exception {
        captureVisibleTitle(scene, name, false);
    }

    private void captureVisibleTitle(ActivityScenario<TitleDemoActivity> scene, String name, boolean expectMarker) throws Exception {
        Rect[] bounds = new Rect[2];
        int[] foreground = new int[1];
        scene.onActivity(activity -> {
            View preview = find(activity, "Animation preview"), play = find(activity, "Play");
            assertFullyVisible(preview); assertFullyVisible(play);
            bounds[0] = screenBounds(preview); bounds[1] = screenBounds(play);
            foreground[0] = ((TextView)play).getCurrentTextColor();
        });
        Bitmap screenshot = null;
        int titlePixels = 0;
        int markerPixels = 0;
        boolean greenPlay = false;
        long deadline = SystemClock.elapsedRealtime() + 2000;
        try {
            do {
                if (screenshot != null) screenshot.recycle();
                helper.inst.waitForIdleSync();
                screenshot = helper.inst.getUiAutomation().takeScreenshot();
                if (screenshot != null) {
                    titlePixels = brightTitlePixels(screenshot, bounds[0]);
                    markerPixels = markerPixels(screenshot, bounds[0]);
                    greenPlay = visibleGreenPlay(screenshot, bounds[1]);
                    if (titlePixels >= 20 && greenPlay && (expectMarker ? markerPixels >= 20 : markerPixels == 0)) break;
                }
                SystemClock.sleep(100);
            } while (SystemClock.elapsedRealtime() < deadline);
            assertNotNull("The composed window screenshot must be available", screenshot);
            assertTrue("The title must appear in the real preview window; bright pixels=" + titlePixels, titlePixels >= 20);
            if (expectMarker) assertTrue("The selected word marker must appear in the actual window", markerPixels >= 20);
            else assertEquals("Fade and Slide must not retain a highlight marker", 0, markerPixels);
            assertTrue("Play must retain its visible green background rather than the theme's blue tint", greenPlay);
            int color = foreground[0];
            assertTrue("Play needs dark lettering against its light green fill", ((color>>16)&255)<80 && ((color>>8)&255)<80 && (color&255)<80);
            File qa = new File(helper.inst.getTargetContext().getFilesDir(), "qa");
            assertTrue(qa.isDirectory() || qa.mkdirs());
            save(screenshot, new File(qa, name + ".png"));
        } finally {
            if (screenshot != null) screenshot.recycle();
        }
    }

    private static Rect screenBounds(View view) {
        int[] point = new int[2]; view.getLocationOnScreen(point);
        return new Rect(point[0], point[1], point[0]+view.getWidth(), point[1]+view.getHeight());
    }

    private static int resolvedWord(TitleDemoActivity activity) {
        return TitleDemoProject.resolveWordIndex(field(activity).getText().toString(), activity.selectedWord);
    }

    private static void tapWord(TitleDemoActivity activity, int word) {
        for (TitleDemoHighlight.WordBox box : activity.preview.wordBounds()) {
            if (box.wordIndex == word) { tapBox(activity, box); return; }
        }
        throw new AssertionError("Missing preview word " + word);
    }

    private static void tapBox(TitleDemoActivity activity, TitleDemoHighlight.WordBox box) {
        RectF frame = activity.preview.frameBounds();
        assertTrue("A word tap must be handled by the preview", tapPreview(activity, frame.left + box.bounds.centerX(), frame.top + box.bounds.centerY()));
    }

    private static boolean tapPreview(TitleDemoActivity activity, float x, float y) {
        long time = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN, x, y, 0);
        MotionEvent up = MotionEvent.obtain(time, time + 25, MotionEvent.ACTION_UP, x, y, 0);
        try {
            boolean handledDown = activity.preview.dispatchTouchEvent(down);
            boolean handledUp = activity.preview.dispatchTouchEvent(up);
            return handledDown && handledUp;
        } finally { down.recycle(); up.recycle(); }
    }

    private static boolean markerPixel(int color) {
        int wanted = TitleDemoHighlight.MARKER_COLOR;
        return Math.abs(((color>>16)&255)-((wanted>>16)&255)) <= 4
                && Math.abs(((color>>8)&255)-((wanted>>8)&255)) <= 4
                && Math.abs((color&255)-(wanted&255)) <= 4;
    }

    private static int markerPixels(Bitmap bitmap, Rect area) {
        int count=0;
        int left=Math.max(0,area.left),top=Math.max(0,area.top),right=Math.min(bitmap.getWidth(),area.right),bottom=Math.min(bitmap.getHeight(),area.bottom);
        for (int y=top;y<bottom;y++) for (int x=left;x<right;x++) if (markerPixel(bitmap.getPixel(x,y))) count++;
        return count;
    }

    private static Rect markerBounds(Bitmap bitmap) {
        int left=bitmap.getWidth(),top=bitmap.getHeight(),right=-1,bottom=-1;
        for (int y=0;y<bitmap.getHeight();y++) for (int x=0;x<bitmap.getWidth();x++) if (markerPixel(bitmap.getPixel(x,y))) {
            left=Math.min(left,x);top=Math.min(top,y);right=Math.max(right,x);bottom=Math.max(bottom,y);
        }
        return right<0 ? null : new Rect(left,top,right+1,bottom+1);
    }

    private static Bitmap highlightFrame(Context context, EditProject project, String words, int selected, long time) throws Exception {
        Bitmap bitmap=Bitmap.createBitmap(640,360,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(bitmap);canvas.drawColor(TitleDemoProject.BACKGROUND_COLOR);
        OverlayPainter painter=new OverlayPainter(context);
        try { TitleDemoHighlight.draw(canvas,640,360,project,time,words,selected,painter); }
        finally { painter.release(); }
        return bitmap;
    }

    private static int brightTitlePixels(Bitmap bitmap, Rect bounds) {
        if (bounds.left<0 || bounds.top<0 || bounds.right>bitmap.getWidth() || bounds.bottom>bitmap.getHeight()) return 0;
        int count=0;
        for (int y=bounds.top+2;y<bounds.bottom-2;y+=2) for (int x=bounds.left+2;x<bounds.right-2;x+=2) {
            int color=bitmap.getPixel(x,y);
            if (((color>>16)&255)>=210 && ((color>>8)&255)>=210 && (color&255)>=190) count++;
        }
        return count;
    }

    private static boolean visibleGreenPlay(Bitmap bitmap, Rect bounds) {
        if (bounds.left<0 || bounds.top<0 || bounds.right>bitmap.getWidth() || bounds.bottom>bitmap.getHeight()) return false;
        for (int part : new int[]{1,5}) {
            int color=bitmap.getPixel(bounds.left+bounds.width()*part/6,bounds.centerY());
            int red=(color>>16)&255,green=(color>>8)&255,blue=color&255;
            if (!(green>=160 && green>red+60 && green>blue+20)) return false;
        }
        return true;
    }

    private static EditProject.Overlay title(EditProject project) {
        for (EditProject.Overlay layer : project.overlays)
            if (layer.shape == 0 && layer.imageUri == null) return layer;
        throw new AssertionError("Missing title layer");
    }

    private static View find(TitleDemoActivity activity, String description) {
        View view = WorkspaceV2Test.described(activity.getWindow().getDecorView(), description);
        assertNotNull("Missing control: " + description, view);
        return view;
    }

    private static EditText field(TitleDemoActivity activity) {
        View view = find(activity, "Your title");
        assertTrue(view instanceof EditText);
        return (EditText)view;
    }

    private static void click(TitleDemoActivity activity, String description) {
        View view = find(activity, description);
        assertTrue(view.isEnabled());
        assertTrue(view.performClick());
    }

    private static void assertFullyVisible(View view) {
        Rect bounds = new Rect();
        assertTrue("Control is not visible: " + view.getContentDescription(), view.isShown() && view.getGlobalVisibleRect(bounds));
        assertTrue("Control is clipped vertically: " + view.getContentDescription(), bounds.height() >= view.getHeight() - 2);
        assertTrue("Control is clipped horizontally: " + view.getContentDescription(), bounds.width() >= view.getWidth() - 2);
    }

    private static boolean containsWebView(View view) {
        if (view instanceof WebView) return true;
        if (view instanceof ViewGroup) for (int i=0;i<((ViewGroup)view).getChildCount();i++)
            if (containsWebView(((ViewGroup)view).getChildAt(i))) return true;
        return false;
    }

    private static Bitmap frame(Context context, EditProject project, long time, boolean includeTitle) throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        OverlayPainter painter = new OverlayPainter(context);
        try {
            for (EditProject.Overlay layer : project.overlays) {
                if (!includeTitle && layer.shape == 0 && layer.imageUri == null) continue;
                painter.draw(canvas, 640, 360, layer, time - layer.startMs);
            }
        } finally {
            painter.release();
        }
        return bitmap;
    }

    private static int changedSamples(Bitmap first, Bitmap second) {
        int changed = 0;
        for (int y=0;y<first.getHeight();y+=4) for (int x=0;x<first.getWidth();x+=4) {
            int a=first.getPixel(x,y), b=second.getPixel(x,y);
            int difference=Math.abs(((a>>16)&255)-((b>>16)&255))+Math.abs(((a>>8)&255)-((b>>8)&255))+Math.abs((a&255)-(b&255));
            if (difference>30) changed++;
        }
        return changed;
    }

    private static void save(Bitmap bitmap, File destination) throws Exception {
        try (OutputStream stream=new FileOutputStream(destination)) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,stream));
        }
    }
}
