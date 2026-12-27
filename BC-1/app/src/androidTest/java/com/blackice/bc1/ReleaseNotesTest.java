package com.blackice.bc1;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.TextView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class ReleaseNotesTest {
    private final android.app.Instrumentation inst = InstrumentationRegistry.getInstrumentation();
    private final Context context = inst.getTargetContext();
    private ProjectFixtureScope fixtures;
    @Before public void unreadNotes() throws Exception {
        fixtures = new ProjectFixtureScope(context, ReleaseNotes.PREFS);
        SharedPreferences prefs = context.getSharedPreferences(ReleaseNotes.PREFS, 0);
        prefs.edit().remove(ReleaseNotes.ACK).commit();
        inst.runOnMainSync(HomeActivity::deferRecovery);
    }
    @After public void restoreAcknowledgement() throws Exception { if (fixtures != null) fixtures.close(); }

    /** Existing Home tests explicitly read/dismiss the new real screen, without production test flags. */
    static void dismissStartup(Activity activity) {
        AlertDialog dialog = ReleaseNotes.visibleDialog(activity);
        if (dialog == null) return;
        View button = WorkspaceV2Test.text(dialog.getWindow().getDecorView(), "Continue");
        if (button != null) button.performClick();
    }

    private AlertDialog awaitNotes(ActivityScenario<HomeActivity> scenario) throws Exception {
        final AlertDialog[] result = {null};
        for (int i = 0; i < 40; i++) {
            scenario.onActivity(a -> result[0] = ReleaseNotes.visibleDialog(a));
            if (result[0] != null) return result[0];
            Thread.sleep(100);
        }
        throw new AssertionError("Patch notes did not open after launch");
    }

    private void capturePresentedNotes(ActivityScenario<HomeActivity> scenario, AlertDialog dialog) throws Exception {
        CountDownLatch presented = new CountDownLatch(1);
        View[] decor = new View[1];
        Runnable[] committed = new Runnable[1];
        String[] renderState = {"not sampled"};
        scenario.onActivity(a -> {
            assertSame("Capture keeps the open patch-notes dialog", dialog, ReleaseNotes.visibleDialog(a));
            decor[0] = dialog.getWindow().getDecorView();
            assertTrue("Patch-notes QC requires the native frame-commit API", Build.VERSION.SDK_INT >= 29);
            committed[0] = () -> decor[0].post(() -> decor[0].postOnAnimation(
                    () -> decor[0].postOnAnimation(presented::countDown)));
        });
        PlayFocusRecovery recovery = new PlayFocusRecovery();
        try {
            // A focus notification alone does not guarantee a damaged frame will be submitted.
            // Rearm after a missed commit and invalidate the actual heading, not only its root.
            // Every successful attempt still requires a native commit AND the screenshot below.
            for (int attempt = 0; attempt < 48 && presented.getCount() != 0; attempt++) {
                final int missedPolls = attempt;
                HomeActivity[] foreground = {null};
                scenario.onActivity(a -> {
                    assertSame("Capture keeps the open patch-notes dialog", dialog, ReleaseNotes.visibleDialog(a));
                    View root = decor[0];
                    View heading = WorkspaceV2Test.text(root, "Patch notes");
                    ViewTreeObserver observer = root.getViewTreeObserver();
                    renderState[0] = "attached=" + root.isAttachedToWindow()
                            + ", focus=" + root.hasWindowFocus()
                            + ", hardware=" + root.isHardwareAccelerated()
                            + ", shown=" + root.isShown()
                            + ", observer=" + observer.isAlive()
                            + ", heading=" + (heading != null && heading.isShown());
                    boolean renderable = root.isAttachedToWindow() && root.isShown()
                            && root.isHardwareAccelerated() && observer.isAlive()
                            && heading != null && heading.isShown();
                    boolean focused = root.hasWindowFocus();
                    if (presented.getCount() == 0) return;
                    if (recovery.promoteVisibleModal(missedPolls, focused, renderable)) foreground[0] = a;
                    if (!focused || !renderable) return;
                    observer.unregisterFrameCommitCallback(committed[0]);
                    observer.registerFrameCommitCallback(committed[0]);
                    heading.invalidate();
                    root.requestLayout();
                    root.postInvalidateOnAnimation();
                });
                if (foreground[0] != null) VisualMediaCase.promoteExistingTask(inst, foreground[0]);
                if (presented.await(250, TimeUnit.MILLISECONDS)) break;
            }
            assertTrue("Patch notes must present a native frame before capture; " + renderState[0]
                            + ", task promotions=" + recovery.promotions(),
                    presented.getCount() == 0);
        } finally {
            inst.runOnMainSync(() -> {
                ViewTreeObserver observer = decor[0].getViewTreeObserver();
                if (observer.isAlive()) observer.unregisterFrameCommitCallback(committed[0]);
            });
        }
        inst.waitForIdleSync();
        Rect headingPixels = new Rect();
        int[] headingColor = new int[1];
        scenario.onActivity(a -> {
            assertSame("Presented patch notes remain open", dialog, ReleaseNotes.visibleDialog(a));
            assertTrue("Patch-notes window has focus", decor[0].hasWindowFocus());
            assertTrue("Presented patch notes use hardware rendering", decor[0].isHardwareAccelerated());
            TextView heading = (TextView) WorkspaceV2Test.text(decor[0], "Patch notes");
            assertNotNull("Patch-notes heading exists", heading);
            assertTrue("Patch-notes heading is shown", heading.isShown());
            assertTrue("Patch-notes heading has visible pixels", heading.getGlobalVisibleRect(headingPixels));
            // Global visible bounds are relative to the dialog root; screenshots use screen coordinates.
            int[] origin = new int[2];
            decor[0].getLocationOnScreen(origin);
            headingPixels.offset(origin[0], origin[1]);
            headingColor[0] = heading.getCurrentTextColor();
        });
        new WorkspaceV2Test().capture("v1511-patch-notes");
        Bitmap saved = BitmapFactory.decodeFile(new File(context.getFilesDir(), "qa/v1511-patch-notes.png").getPath());
        assertNotNull("Saved patch-notes PNG can be decoded", saved);
        try {
            assertTrue("Visible heading belongs to the saved screenshot",
                    !headingPixels.isEmpty() && headingPixels.left >= 0 && headingPixels.top >= 0
                    && headingPixels.right <= saved.getWidth() && headingPixels.bottom <= saved.getHeight());
            int drawn = 0;
            for (int y = headingPixels.top; y < headingPixels.bottom; y++)
                for (int x = headingPixels.left; x < headingPixels.right; x++) {
                    int pixel = saved.getPixel(x, y);
                    if (Math.max(Color.red(pixel), Math.max(Color.green(pixel), Color.blue(pixel))) > 32
                            && Math.abs(Color.red(pixel) - Color.red(headingColor[0])) <= 24
                            && Math.abs(Color.green(pixel) - Color.green(headingColor[0])) <= 24
                            && Math.abs(Color.blue(pixel) - Color.blue(headingColor[0])) <= 24) drawn++;
                }
            assertTrue("Saved PNG must contain the presented patch-notes heading, not a black app surface; matching pixels=" + drawn,
                    drawn >= 16);
        } finally { saved.recycle(); }
    }

    @Test public void notesOpenOncePerVersionAndReopenFromHomeSettings() throws Exception {
        assertTrue(ReleaseNotes.needsAcknowledgement(context));
        try (ActivityScenario<HomeActivity> scenario = ActivityScenario.launch(HomeActivity.class)) {
            AlertDialog opened = awaitNotes(scenario);
            scenario.onActivity(a -> {
                AlertDialog dialog = ReleaseNotes.visibleDialog(a);
                for (String section : new String[]{"Part 2 · Effects and motion", "1.6.0 · Editor controls", "Tone Copy", "Chroma Key · Color Selector",
                        "Color Mixer and wheels", "RGB curves and LUTs", "Effect order and comparison",
                        "Opacity during Play", "Saved settings", "Timeline and workspace", "Effects on every visual layer",
                        "Adjustment layers",
                        "A more compact catalog",
                        "Drag to reorder",
                        "Text and Cinema",
                        "Keyframes and style",
                        "Frame accuracy",
                        "Speed ramps",
                        "A simpler workspace",
                        "Phone and DeX",
                        "Import Media",
                        "Voice-over and ducking",
                        "Beats, silence and dialogue",
                        "Captions",
                        "Shorts and templates",
                        "Nested timelines",
                        "Selected range export",
                        "Output checks",
                        "Share an editable .ice project",
                        "Restore and protect originals",
                        "Preview and storage",
                        "Moving from build 57"})
                    assertNotNull("Current patch notes include " + section,
                            WorkspaceV2Test.text(dialog.getWindow().getDecorView(), section));
                assertNotNull(WorkspaceV2Test.described(dialog.getWindow().getDecorView(), "BLACK ICE BI logo"));
            });
            capturePresentedNotes(scenario, opened);
            scenario.onActivity(ReleaseNotesTest::dismissStartup);
            inst.waitForIdleSync();
            assertFalse(ReleaseNotes.needsAcknowledgement(context));
            scenario.recreate();
            inst.waitForIdleSync();
            scenario.onActivity(a -> {
                assertNull("Acknowledged notes must not interrupt another launch", ReleaseNotes.visibleDialog(a));
                WorkspaceV2Test.described(a.getWindow().getDecorView(), "Settings").performClick();
                View notes = WorkspaceV2Test.text(a.getWindow().getDecorView(), "Patch notes");
                assertNotNull(notes); notes.performClick();
                assertNotNull(ReleaseNotes.visibleDialog(a));
                WorkspaceV2Test.text(ReleaseNotes.visibleDialog(a).getWindow().getDecorView(), "Close").performClick();
            });
        }
    }

    @Test public void promotingHomeTaskKeepsTheSameUnreadNotesWindow() throws Exception {
        try (ActivityScenario<HomeActivity> scenario = ActivityScenario.launch(HomeActivity.class)) {
            AlertDialog dialog = awaitNotes(scenario);
            HomeActivity[] original = {null};
            scenario.onActivity(a -> original[0] = a);
            VisualMediaCase.promoteExistingTask(inst, original[0]);
            scenario.onActivity(a -> {
                assertSame("Promotion keeps the home activity", original[0], a);
                assertSame("Promotion keeps its modal dialog", dialog, ReleaseNotes.visibleDialog(a));
                assertTrue("Promotion does not acknowledge notes", ReleaseNotes.needsAcknowledgement(context));
            });
        }
    }

    @Test public void unreadNotesSurviveRecreationAndResizeWithoutRunningRecoveryEarly() throws Exception {
        try (ActivityScenario<HomeActivity> scenario = ActivityScenario.launch(HomeActivity.class)) {
            awaitNotes(scenario);
            scenario.recreate();
            awaitNotes(scenario);
            assertTrue("Lifecycle teardown is not reading the notes", ReleaseNotes.needsAcknowledgement(context));
            AtomicInteger resumed = new AtomicInteger();
            scenario.onActivity(a -> {
                AlertDialog original = ReleaseNotes.visibleDialog(a);
                ReleaseNotes.whenClosed(a, resumed::incrementAndGet);
                ReleaseNotes.reflow(a);
                assertFalse(original.isShowing());
                assertNotNull(ReleaseNotes.visibleDialog(a));
                assertNotSame(original, ReleaseNotes.visibleDialog(a));
                assertEquals(0, resumed.get());
                dismissStartup(a);
            });
            inst.waitForIdleSync();
            assertEquals(1, resumed.get());
            assertFalse(ReleaseNotes.needsAcknowledgement(context));
        }
    }

    @Test public void officialBrandingIsPackagedUnchangedAndLauncherUsesAdaptiveIcon() throws Exception {
        assertEquals("BLACK ICE", context.getApplicationInfo().loadLabel(context.getPackageManager()).toString());
        assertFalse("Part 2 must not replace the accepted Part 1 app",
                "com.blackice.bc1.preview60".equals(context.getPackageName()));
        boolean candidate = "com.blackice.bc1.candidate".equals(context.getPackageName());
        if (candidate || "com.blackice.bc1.part2".equals(context.getPackageName())) {
            android.content.pm.PackageManager pm=context.getPackageManager();
            android.content.Intent launcher=pm.getLaunchIntentForPackage(context.getPackageName());
            assertNotNull(launcher);
            assertEquals(candidate ? "BLACK ICE Candidate" : "BLACK ICE Part 2",
                    pm.getActivityInfo(launcher.getComponent(),0).loadLabel(pm).toString());
        }
        assertTrue(context.getPackageManager().getApplicationIcon(context.getPackageName()) instanceof AdaptiveIconDrawable);
        BitmapFactory.Options options = new BitmapFactory.Options(); options.inJustDecodeBounds = true;
        BitmapFactory.decodeResource(context.getResources(), R.drawable.black_ice_bi, options);
        assertEquals(1536, options.outWidth); assertEquals(1536, options.outHeight);
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream input = context.getResources().openRawResource(R.drawable.black_ice_bi)) {
            byte[] bytes = new byte[8192]; int read;
            while ((read = input.read(bytes)) != -1) digest.update(bytes, 0, read);
        }
        StringBuilder actual = new StringBuilder();
        for (byte value : digest.digest()) actual.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
        assertEquals("Official logo must not be recolored or recompressed", "106a646642ff4bac0d5dff3633ca5cb2078abbf940b32e2068ed8aa0fe09e235", actual.toString());
    }
}
