package com.blackice.bc1;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.EditText;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.Motion;
import com.blackice.bc1.editor.MotionDemoProjects;
import com.blackice.bc1.editor.MotionPath;
import com.blackice.bc1.editor.ProjectStore;
import com.blackice.bc1.engine.bc.BcExporter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Tests the actual demo APK, native edit controls, persistence, and ICE Lite video output. */
@RunWith(AndroidJUnit4.class)
public final class MotionDemoSmokeTest {
    private final WorkspaceV2Test helper = new WorkspaceV2Test();
    private ProjectFixtureScope fixtures;

    @Before public void preserveDemoState() throws Exception {
        Context context = helper.inst.getTargetContext();
        assertEquals("The smoke suite must never install or change the regular app", "com.blackice.bc1.motiondemo.simple", context.getPackageName());
        fixtures = new ProjectFixtureScope(context, EditorActivity.PREFS, ReleaseNotes.PREFS);
        context.getSharedPreferences(ReleaseNotes.PREFS, 0).edit()
                .putLong(ReleaseNotes.ACK, ReleaseNotes.versionCode(context)).commit();
    }

    @After public void removeOnlyTestProjects() throws Exception {
        if (fixtures != null) fixtures.close();
    }

    @Test public void separateInstallOpensNativeBlackIceHome() throws Exception {
        Context context = helper.inst.getTargetContext();
        assertEquals("BLACK ICE Simple Demo", context.getApplicationInfo().loadLabel(context.getPackageManager()).toString());
        Intent launcher = context.getPackageManager().getLaunchIntentForPackage(context.getPackageName());
        assertNotNull(launcher);
        assertEquals("com.blackice.bc1.HomeActivity", launcher.getComponent().getClassName());
        try (ActivityScenario<HomeActivity> scene = ActivityScenario.launch(HomeActivity.class)) {
            helper.inst.waitForIdleSync();
            scene.onActivity(activity -> {
                View root = activity.getWindow().getDecorView();
                assertNotNull("The demo opens from the real BLACK ICE home screen", WorkspaceV2Test.described(root, "Open a new editable motion demo"));
                assertNotNull(WorkspaceV2Test.text(root, "Start blank motion project"));
                assertNotNull(WorkspaceV2Test.text(root, "Quick tutorial"));
                assertFalse("The native demo must not be a browser wrapper", containsWebView(root));
            });
            helper.inst.waitForIdleSync();
            android.os.SystemClock.sleep(300);
            helper.capture("motion-demo-home");
        }
    }

    @Test public void textAndMotionControlsEditRealLayersOnPhoneAndDex() throws Exception {
        String previousSize = helper.override(helper.shell("wm size"));
        String previousDensity = helper.override(helper.shell("wm density"));
        try {
            for (boolean wide : new boolean[]{false, true}) {
                helper.shell("wm size " + (wide ? "1920x1080" : "1080x1920"));
                helper.shell("wm density " + (wide ? "160" : "320"));
                Context context = helper.inst.getTargetContext();
                EditProject project = fixtures.track(MotionDemoProjects.example());
                new ProjectStore(context).save(project);
                context.getSharedPreferences(EditorActivity.PREFS, 0).edit()
                        .putString("last-project", project.id).putString("mode", "AUTO")
                        .putBoolean("ui-locked", false).putInt("workspace-focus", 0).commit();
                Intent intent = new Intent(context, EditorActivity.class)
                        .putExtra("project-id", project.id).putExtra("motion-demo", true);
                try (ActivityScenario<EditorActivity> scene = ActivityScenario.launch(intent)) {
                    helper.waitLoaded(scene);
                    scene.onActivity(activity -> {
                        assertEquals(project.id, activity.project.id);
                        assertEquals(!wide, activity.portraitPhone());
                        activity.selectOverlay(index(activity.project, "Headline"));
                        activity.motionDemo.open();
                        assertNotNull(WorkspaceV2Test.described(activity.inspector, "Edit"));
                        assertNotNull(WorkspaceV2Test.described(activity.inspector, "Animate"));
                        assertNotNull(WorkspaceV2Test.described(activity.inspector, "More"));
                        assertNull("Simple editing should not begin with numeric keyframe controls", WorkspaceV2Test.field(activity.inspector, "Motion property value"));
                        assertFalse(containsWebView(activity.getWindow().getDecorView()));
                        EditText words = field(activity, "Motion layer text");
                        assertTrue("Text is an editable native field", words.isShown());
                        words.setText("MY EDITABLE STORY");
                        click(activity, "Apply text");
                        assertEquals("MY EDITABLE STORY", activity.overlay().text);
                        assertEquals("Headline", activity.overlay().name);
                        activity.undo(false);
                        assertEquals("A CITY, RECONNECTED", activity.overlay().text);
                        activity.undo(true);
                        assertEquals("MY EDITABLE STORY", activity.overlay().text);
                        activity.motionDemo.open();

                        // Save key adds or replaces a key; two presses never toggle it off.
                        click(activity, "More");
                        click(activity, "Advanced keyframes");
                        seekThroughPanel(activity, "0");
                        field(activity, "Motion property value").setText("200");
                        click(activity, "Save key");
                        seekThroughPanel(activity, "4");
                        field(activity, "Motion property value").setText("1000");
                        click(activity, "Save key");
                        click(activity, "Save key");
                        assertEquals(2, activity.overlay().motion.curves.get(Motion.X).size());
                        assertEquals(-.75f, activity.overlay().motion.value(Motion.X, 0, 0), 1e-5f);
                        assertEquals(.25f, activity.overlay().motion.value(Motion.X, 4000, 0), 1e-5f);

                        activity.selectOverlay(index(activity.project, "Route"));
                        activity.motionDemo.open();
                        assertEquals(MotionPath.SHAPE, activity.overlay().shape);
                        click(activity, "Animate");
                        click(activity, "Draw route");
                        assertEquals(2, activity.overlay().motion.curves.get(Motion.DRAW_PROGRESS).size());
                        assertEquals(0f, activity.overlay().motion.value(Motion.DRAW_PROGRESS, 0, 1), 0f);
                        assertEquals(1f, activity.overlay().motion.value(Motion.DRAW_PROGRESS, activity.overlay().endMs - activity.overlay().startMs, 0), 0f);
                        click(activity, "Edit");
                        assertNotNull(WorkspaceV2Test.described(activity.inspector, "Edit route points"));
                        activity.seek(4500);
                        activity.selectOverlay(index(activity.project, "Headline"));
                        activity.motionDemo.open();
                        click(activity, "Edit");
                        activity.saveNow();
                    });
                    ProjectSession.WRITER.submit(() -> {}).get(15, TimeUnit.SECONDS);
                    helper.inst.waitForIdleSync();
                    EditProject saved = new ProjectStore(context).load(project.id);
                    EditProject.Overlay title = saved.overlays.get(index(saved, "Headline"));
                    assertEquals("MY EDITABLE STORY", title.text);
                    assertEquals(2, title.motion.curves.get(Motion.X).size());
                    assertEquals(18, saved.overlays.size());
                    assertEquals(2, saved.overlays.get(index(saved, "Route")).motion.curves.get(Motion.DRAW_PROGRESS).size());
                    helper.capture(wide ? "motion-demo-dex-editor" : "motion-demo-phone-editor");
                    scene.recreate();
                    helper.waitLoaded(scene);
                    scene.onActivity(activity -> {
                        EditProject.Overlay reopened = activity.project.overlays.get(index(activity.project, "Headline"));
                        assertEquals("MY EDITABLE STORY", reopened.text);
                        assertEquals(2, reopened.motion.curves.get(Motion.X).size());
                        activity.selectOverlay(index(activity.project, "Headline"));
                        activity.motionDemo.open();
                        click(activity, "Edit");
                        assertEquals("MY EDITABLE STORY", field(activity, "Motion layer text").getText().toString());
                    });
                }
            }
        } finally {
            helper.shell("wm size " + previousSize);
            helper.shell("wm density " + previousDensity);
        }
    }

    @Test public void simpleTabsAndOneTapAnimationsKeepLayersEditable() throws Exception {
        Context context = helper.inst.getTargetContext();
        EditProject project = fixtures.track(MotionDemoProjects.blank());
        EditProject.Overlay title = new EditProject.Overlay();
        title.name = "Headline";
        title.text = "MY SIMPLE STORY";
        title.y = .25f;
        title.scale = 1.1f;
        title.heightScale = .8f;
        title.startMs = 0;
        title.endMs = 6000;
        project.overlays.add(title);
        project.validate();
        new ProjectStore(context).save(project);
        context.getSharedPreferences(EditorActivity.PREFS, 0).edit()
                .putString("last-project", project.id).putString("mode", "AUTO")
                .putBoolean("ui-locked", false).putInt("workspace-focus", 0).commit();
        Intent intent = new Intent(context, EditorActivity.class)
                .putExtra("project-id", project.id).putExtra("motion-demo", true);
        try (ActivityScenario<EditorActivity> scene = ActivityScenario.launch(intent)) {
            helper.waitLoaded(scene);
            scene.onActivity(activity -> {
                activity.selectOverlay(index(activity.project, "Headline"));
                activity.motionDemo.open();
                assertEquals("MY SIMPLE STORY", field(activity, "Motion layer text").getText().toString());
                assertNull("Edit begins without numeric keyframe fields", WorkspaceV2Test.field(activity.inspector, "Motion playhead seconds"));
                assertNull(WorkspaceV2Test.field(activity.inspector, "Motion property value"));
                click(activity, "Animate");
                assertNull("Animate only shows quick controls", WorkspaceV2Test.field(activity.inspector, "Motion property value"));
                click(activity, "Fade in");
                assertEquals(2, activity.overlay().motion.curves.get(Motion.OPACITY).size());
                assertEquals(0f, activity.overlay().motion.value(Motion.OPACITY, 0, 1), 0f);
                assertEquals(1f, activity.overlay().motion.value(Motion.OPACITY, 800, 0), 1e-5f);
                click(activity, "Undo");
                assertTrue("A quick animation is a single undoable edit", activity.overlay().motion.curves.get(Motion.OPACITY).isEmpty());
                click(activity, "Redo");
                assertEquals(2, activity.overlay().motion.curves.get(Motion.OPACITY).size());

                click(activity, "Slide up");
                assertEquals(2, activity.overlay().motion.curves.get(Motion.Y).size());
                assertTrue(activity.overlay().motion.value(Motion.Y, 0, title.y) < title.y);
                assertEquals(title.y, activity.overlay().motion.value(Motion.Y, 800, 0), 1e-5f);
                click(activity, "Pop in");
                assertEquals(3, activity.overlay().motion.curves.get(Motion.SCALE).size());
                assertEquals(3, activity.overlay().motion.curves.get(Motion.HEIGHT).size());
                assertEquals(title.scale, activity.overlay().motion.value(Motion.SCALE, 800, 0), 1e-5f);
                assertEquals(title.heightScale, activity.overlay().motion.value(Motion.HEIGHT, 800, 0), 1e-5f);
                assertEquals("MY SIMPLE STORY", activity.overlay().text);
                assertNotNull(WorkspaceV2Test.described(activity.inspector, "Preview animation"));

                click(activity, "More");
                assertNull("More keeps numeric controls tucked away until requested", WorkspaceV2Test.field(activity.inspector, "Motion property value"));
                click(activity, "Advanced keyframes");
                assertNotNull("Detailed editing stays available", field(activity, "Motion property value"));
                click(activity, "Edit");
                assertNull("Returning to Edit hides advanced controls again", WorkspaceV2Test.field(activity.inspector, "Motion property value"));
                field(activity, "Motion layer text").setText("STILL FULLY EDITABLE");
                click(activity, "Animate");
                click(activity, "Edit");
                assertEquals("Draft text survives changing tabs before Apply", "STILL FULLY EDITABLE", field(activity, "Motion layer text").getText().toString());
                assertEquals("Draft text must not mutate the project before Apply", "MY SIMPLE STORY", activity.overlay().text);
                click(activity, "Apply text");
                assertEquals("STILL FULLY EDITABLE", activity.overlay().text);
                assertEquals(3, activity.overlay().motion.curves.get(Motion.SCALE).size());
                click(activity, "Animate");
                activity.seek(1800);
            });
            helper.inst.waitForIdleSync();
            android.os.SystemClock.sleep(300);
            helper.capture("motion-demo-simple-animate");
        }
    }

    @Test public void iceLiteExportsTheNativeAnimatedSceneToMp4() throws Exception {
        Context context = helper.inst.getTargetContext();
        EditProject project = MotionDemoProjects.example();
        File qa = new File(context.getFilesDir(), "qa");
        assertTrue(qa.isDirectory() || qa.mkdirs());
        File output = new File(qa, "motion-demo-native-export.mp4");
        if (output.exists()) assertTrue(output.delete());
        new BcExporter(context, project, 360, new AtomicBoolean(), percent -> {}).export(output);
        assertTrue("Native export must create a playable video", output.length() > 10000);
        MediaExtractor extractor = new MediaExtractor();
        int frames = 0;
        try {
            extractor.setDataSource(output.getPath());
            int video = -1;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                if ("video/avc".equals(format.getString(MediaFormat.KEY_MIME))) {
                    assertEquals(640, format.getInteger(MediaFormat.KEY_WIDTH));
                    assertEquals(360, format.getInteger(MediaFormat.KEY_HEIGHT));
                    video = i;
                    break;
                }
            }
            assertTrue("ICE Lite exports H.264", video >= 0);
            extractor.selectTrack(video);
            while (extractor.getSampleTrackIndex() == video) {
                frames++;
                if (!extractor.advance()) break;
            }
        } finally {
            extractor.release();
        }
        assertEquals("All twelve seconds at 30 fps must be encoded", 360, frames);
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        Bitmap before = null, after = null;
        try {
            retriever.setDataSource(output.getPath());
            before = retriever.getFrameAtTime(2000000, MediaMetadataRetriever.OPTION_CLOSEST);
            after = retriever.getFrameAtTime(8000000, MediaMetadataRetriever.OPTION_CLOSEST);
            assertNotNull(before);
            assertNotNull(after);
            assertTrue("The exported scene must contain animation, not a frozen picture", changedSamples(before, after) > 100);
            saveFrame(before, new File(qa, "motion-demo-export-2s.png"));
            saveFrame(after, new File(qa, "motion-demo-export-8s.png"));
        } finally {
            if (before != null) before.recycle();
            if (after != null) after.recycle();
            retriever.release();
        }
    }

    private static int index(EditProject project, String name) {
        for (int i = 0; i < project.overlays.size(); i++) if (name.equals(project.overlays.get(i).name)) return i;
        throw new AssertionError("Missing editable layer: " + name);
    }

    private static EditText field(EditorActivity activity, String description) {
        EditText field = WorkspaceV2Test.field(activity.inspector, description);
        assertNotNull("Missing native field: " + description, field);
        return field;
    }

    private static void click(EditorActivity activity, String description) {
        View view = WorkspaceV2Test.described(activity.inspector, description);
        assertNotNull("Missing native action: " + description, view);
        assertTrue(view.isEnabled());
        assertTrue(view.performClick());
    }

    private static void seekThroughPanel(EditorActivity activity, String seconds) {
        field(activity, "Motion playhead seconds").setText(seconds);
        click(activity, "Seek");
        assertEquals(Math.round(Double.parseDouble(seconds) * 1000), activity.project.playheadMs);
    }

    private static boolean containsWebView(View view) {
        if (view instanceof WebView) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) if (containsWebView(group.getChildAt(i))) return true;
        }
        return false;
    }

    private static int changedSamples(Bitmap before, Bitmap after) {
        assertEquals(before.getWidth(), after.getWidth());
        assertEquals(before.getHeight(), after.getHeight());
        int changed = 0;
        for (int y = 0; y < before.getHeight(); y += 8) for (int x = 0; x < before.getWidth(); x += 8) {
            int a = before.getPixel(x, y), b = after.getPixel(x, y);
            int distance = Math.abs(((a >> 16) & 255) - ((b >> 16) & 255))
                    + Math.abs(((a >> 8) & 255) - ((b >> 8) & 255)) + Math.abs((a & 255) - (b & 255));
            if (distance > 60) changed++;
        }
        return changed;
    }

    private static void saveFrame(Bitmap bitmap, File destination) throws Exception {
        try (OutputStream output = new FileOutputStream(destination)) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output));
        }
    }
}

