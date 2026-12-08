package com.blackice.bc1;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.BitmapFactory;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.view.View;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.InputStream;
import java.security.MessageDigest;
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

    @Test public void notesOpenOncePerVersionAndReopenFromHomeSettings() throws Exception {
        assertTrue(ReleaseNotes.needsAcknowledgement(context));
        try (ActivityScenario<HomeActivity> scenario = ActivityScenario.launch(HomeActivity.class)) {
            awaitNotes(scenario);
            inst.waitForIdleSync();
            new WorkspaceV2Test().capture("v1511-patch-notes");
            scenario.onActivity(a -> {
                AlertDialog dialog = ReleaseNotes.visibleDialog(a);
                for (String section : new String[]{"Consistent BLACK ICE controls", "Play back in the center",
                        "A quieter preview outline", "Your existing tools", "Import and workspace"})
                    assertNotNull("Current patch notes include " + section,
                            WorkspaceV2Test.text(dialog.getWindow().getDecorView(), section));
                assertNotNull(WorkspaceV2Test.described(dialog.getWindow().getDecorView(), "BLACK ICE BI logo"));
                dismissStartup(a);
            });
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
