package com.blackice.bc1;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Instrumentation;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.view.KeyEvent;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.ProjectStore;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.TimeoutException;
import java.util.function.Predicate;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Operates the real Android DocumentsUI activity; no fabricated Activity result is delivered. */
@RunWith(AndroidJUnit4.class)
public final class DeviceFilesImportTest {
    private final WorkspaceV2Test h = new WorkspaceV2Test();
    private final Context context = h.inst.getTargetContext();
    private final List<Uri> sources = new ArrayList<>();
    private final List<String> importedCopies = new ArrayList<>();
    private String pickerPackage;
    private static final int CAPTURE_RGB_TOLERANCE = 8;
    private static final double CAPTURE_MAX_MISMATCH = .02, CAPTURE_MIN_BLUE = .15, CAPTURE_MIN_WHITE = .02;

    @Test public void realDocumentsUiMultiSelectionStagesUntilDoneAndCancelKeepsDraft() throws Exception {
        assertTrue("MediaStore.Downloads fixtures require API 29 or later; qualification uses API 35", Build.VERSION.SDK_INT >= 29);
        String size = h.override(h.shell("wm size")), density = h.override(h.shell("wm density"));
        String font = h.shell("settings get system font_scale").trim();
        AccessibilityServiceInfo service = h.inst.getUiAutomation().getServiceInfo();
        int originalFlags = service.flags;
        ProjectFixtureScope fixtures = new ProjectFixtureScope(context, EditorActivity.PREFS,
                DynamicWorkspace.PREFS, ReleaseNotes.PREFS);
        AtomicReference<Intent> launched = new AtomicReference<>();
        AtomicInteger launches = new AtomicInteger();
        Instrumentation.ActivityMonitor observer = new Instrumentation.ActivityMonitor() {
            @Override public Instrumentation.ActivityResult onStartActivity(Intent intent) {
                if (Intent.ACTION_OPEN_DOCUMENT.equals(intent.getAction())) {
                    launched.set(new Intent(intent)); launches.incrementAndGet();
                }
                return null; // Observe the actual launch; never block it or inject a result.
            }
        };
        ActivityScenario<EditorActivity> scene = null;
        JSONObject evidence = null;
        Throwable primaryFailure = null;
        try {
            service.flags |= AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                    | AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                    | AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS;
            h.inst.getUiAutomation().setServiceInfo(service);
            h.inst.addMonitor(observer);
            h.shell("settings put system font_scale 1.0");
            h.shell("wm size 824x1784"); h.shell("wm density 320");
            String prefix = "BLACK-ICE-picker-" + UUID.randomUUID().toString().substring(0, 8);
            String firstName = prefix + "-A.png", secondName = prefix + "-B.png";
            byte[] firstBytes = png(0xff235a91), secondBytes = png(0xff31845b);
            Uri first = seedDownload(firstName, firstBytes), second = seedDownload(secondName, secondBytes);
            Set<String> expectedPixels = new HashSet<>(Arrays.asList(pixelHash(firstBytes), pixelHash(secondBytes)));

            EditProject project = fixtures.track(new EditProject()); project.name = "Real Device Files import";
            new ProjectStore(context).save(project);
            context.getSharedPreferences(DynamicWorkspace.PREFS, 0).edit().clear().commit();
            context.getSharedPreferences(ReleaseNotes.PREFS, 0).edit()
                    .putLong(ReleaseNotes.ACK, ReleaseNotes.versionCode(context)).commit();
            context.getSharedPreferences(EditorActivity.PREFS, 0).edit().putString("last-project", project.id)
                    .putString("mode", "PHONE").putBoolean("ui-locked", false)
                    .putInt("workspace-focus", 0).putInt("portrait-workspace-focus", 0).commit();
            scene = ActivityScenario.launch(EditorActivity.class); h.waitLoaded(scene);
            awaitActivity(scene, "phone display and fixture", a -> !a.loading && a.portraitPhone()
                    && a.getResources().getConfiguration().screenWidthDp == 412
                    && a.getResources().getDisplayMetrics().densityDpi == 320);
            AtomicReference<String> original = new AtomicReference<>();
            scene.onActivity(a -> {
                assertEquals(project.id, a.project.id); assertTrue(a.project.library.isEmpty());
                assertTrue(a.project.clips.isEmpty()); assertTrue(a.project.overlays.isEmpty());
                original.set(PortraitWorkspaceTest.document(a.project)); a.openMediaBrowser();
            });
            awaitActivity(scene, "Import Media window", a -> a.mediaImportWindow.showing());
            act(context.getPackageName(), n -> described(n, "Open Device Files"), AccessibilityNodeInfo.ACTION_CLICK);
            awaitPicker(); assertIntent(launched.get()); assertEquals(1, launches.get());

            // Navigate the real provider root, then select these two newly published files.
            act(pickerPackage, n -> described(n, "Show roots"), AccessibilityNodeInfo.ACTION_CLICK);
            act(pickerPackage, n -> labeled(n, "Downloads"), AccessibilityNodeInfo.ACTION_CLICK);
            awaitNode(pickerPackage, n -> labeled(n, firstName), "first PNG in Downloads");
            awaitNode(pickerPackage, n -> labeled(n, secondName), "second PNG in Downloads");
            selectFile(firstName, true);
            awaitNode(pickerPackage, n -> selectionCount(n, 1), "one system-picker selection");
            PickerFrame reference = presentedSelection(firstName, secondName, 1, null);
            JSONObject pickerCapture;
            try {
                selectFile(secondName, false);
                awaitNode(pickerPackage, n -> selectionCount(n, 2), "two system-picker selections");
                PickerFrame selected = presentedSelection(firstName, secondName, 2, reference);
                try { pickerCapture = retainPickerCapture(selected, reference); }
                finally { selected.image.recycle(); }
            } finally { reference.image.recycle(); }
            write("v1511-device-files-picker-tree.txt", treeSummary());
            act(pickerPackage, n -> resource(n, "action_menu_select") || labeled(n, "Open")
                    || labeled(n, "Select"), AccessibilityNodeInfo.ACTION_CLICK);
            awaitApp();
            awaitActivity(scene, "two real returned files staged", a -> a.mediaImportWindow.showing()
                    && a.mediaImportWindow.selection.size() == 2
                    && selectedNames(a).equals(new HashSet<>(Arrays.asList(firstName, secondName))));
            AtomicReference<List<String>> pending = new AtomicReference<>();
            scene.onActivity(a -> {
                assertEquals("Returning from DocumentsUI only stages files", original.get(), PortraitWorkspaceTest.document(a.project));
                assertEquals(0, a.undo.size()); assertFalse(a.importing);
                pending.set(a.mediaImportWindow.selection.uris());
            });

            // A second real picker launch is cancelled with Android Back. The existing draft survives.
            act(context.getPackageName(), n -> described(n, "Open Device Files"), AccessibilityNodeInfo.ACTION_CLICK);
            awaitPicker(); assertIntent(launched.get()); assertEquals(2, launches.get());
            back(); awaitApp();
            awaitActivity(scene, "cancelled picker restores Import Media", a -> a.mediaImportWindow.showing());
            scene.onActivity(a -> {
                assertEquals("System cancellation preserves the staged URI order", pending.get(), a.mediaImportWindow.selection.uris());
                assertEquals(original.get(), PortraitWorkspaceTest.document(a.project));
                assertEquals(0, a.undo.size()); assertFalse(a.importing);
            });

            act(context.getPackageName(), n -> described(n, "Done importing selected media"), AccessibilityNodeInfo.ACTION_CLICK);
            awaitActivity(scene, "confirmed pool-only batch", a -> !a.importing && a.project.library.size() == 2);
            scene.onActivity(a -> {
                assertTrue("Done must never insert footage on the timeline", a.project.clips.isEmpty());
                assertTrue(a.project.overlays.isEmpty()); assertEquals(0, a.project.durationMs());
                assertEquals(0, a.project.playheadMs); assertEquals("One confirmed batch is one edit", 1, a.undo.size());
                assertEquals(0, a.mediaImportWindow.selection.size());
                for (EditProject.Clip item : a.project.library) importedCopies.add(item.uri);
                a.saveNow();
            });
            Set<String> actualHashes = new HashSet<>();
            Set<String> actualPixels = new HashSet<>();
            for (String uri : importedCopies) {
                try (InputStream in = context.getContentResolver().openInputStream(Uri.parse(uri))) {
                    assertNotNull("Confirmed import has a readable project-owned copy", in);
                    byte[] copied = in.readAllBytes(); actualHashes.add(sha(copied)); actualPixels.add(pixelHash(copied));
                }
            }
            assertEquals("Both selected images retain their dimensions and every decoded pixel", expectedPixels, actualPixels);
            assertArrayEquals(firstBytes, read(first)); assertArrayEquals(secondBytes, read(second));
            scene.recreate(); h.waitLoaded(scene);
            scene.onActivity(a -> {
                assertEquals(2, a.project.library.size()); assertTrue(a.project.clips.isEmpty());
                assertTrue(a.project.overlays.isEmpty()); assertEquals(0, a.project.durationMs());
            });
            evidence = new JSONObject().put("result", "PASS").put("package", context.getPackageName())
                    .put("version_code", ReleaseNotes.versionCode(context)).put("physical_device_tested", false)
                    .put("api_level", Build.VERSION.SDK_INT)
                    .put("real_system_picker", true).put("system_picker_package", pickerPackage)
                    .put("synthetic_result_injected", false).put("action", launched.get().getAction())
                    .put("mime_types", new JSONArray(Arrays.asList(launched.get().getStringArrayExtra(Intent.EXTRA_MIME_TYPES))))
                    .put("allow_multiple", true).put("category_openable", true).put("selected_count", 2)
                    .put("pool_before_done", 0).put("pool_after_done", 2).put("timeline_before_done", 0)
                    .put("timeline_after_done", 0).put("cancel_keeps_selection", true)
                    .put("original_media_bytes_unchanged", true).put("imported_copy_hashes", new JSONArray(actualHashes))
                    .put("decoded_pixels_match", true).put("imported_dimensions", new JSONArray(Arrays.asList(32, 24)))
                    .put("picker_capture", pickerCapture)
                    .put("input", "UiAutomation accessibility actions and Android Back in the actual DocumentsUI Activity");
        } catch (Exception | AssertionError failure) {
            primaryFailure = failure;
            try { write("v1511-device-files-failure-tree.txt", treeSummary()); h.capture("v1511-device-files-failure"); }
            catch (Exception | AssertionError diagnostic) { failure.addSuppressed(diagnostic); }
            throw failure;
        } finally {
            List<Throwable> cleanupFailures = new ArrayList<>();
            cleanup(cleanupFailures, () -> h.inst.removeMonitor(observer));
            if (pickerPackage != null && pickerPackage.matches("[a-zA-Z0-9_.]+")) {
                cleanup(cleanupFailures, () -> h.shell("am force-stop " + pickerPackage));
            }
            ActivityScenario<EditorActivity> current = scene;
            if (current != null) cleanup(cleanupFailures, current::close);
            for (Uri source : sources) cleanup(cleanupFailures,
                    () -> assertEquals("Remove only this test's MediaStore fixture", 1, context.getContentResolver().delete(source, null, null)));
            cleanup(cleanupFailures, fixtures::close);
            for (String value : importedCopies) {
                cleanup(cleanupFailures, () -> {
                    Uri uri = Uri.parse(value); File media = new File(context.getFilesDir(), "media").getCanonicalFile();
                    if ("file".equals(uri.getScheme()) && uri.getPath() != null) {
                        File file = new File(uri.getPath()).getCanonicalFile();
                        if (media.equals(file.getParentFile())) Files.deleteIfExists(file.toPath());
                    }
                });
            }
            cleanup(cleanupFailures, () -> {
                AccessibilityServiceInfo restored = h.inst.getUiAutomation().getServiceInfo(); restored.flags = originalFlags;
                h.inst.getUiAutomation().setServiceInfo(restored);
            });
            cleanup(cleanupFailures, () -> h.shell("settings " + ("null".equals(font) ? "delete system font_scale" : "put system font_scale " + font)));
            cleanup(cleanupFailures, () -> h.shell("wm size " + size));
            cleanup(cleanupFailures, () -> h.shell("wm density " + density));
            if (!cleanupFailures.isEmpty()) {
                AssertionError failure = new AssertionError("Real system-picker fixture cleanup did not complete");
                for (Throwable error : cleanupFailures) failure.addSuppressed(error);
                if (primaryFailure != null) primaryFailure.addSuppressed(failure); else throw failure;
            }
        }
        assertNotNull(evidence);
        write("v1511-device-files-evidence.json", evidence.toString(2) + "\n");
    }

    private Uri seedDownload(String name, byte[] bytes) throws Exception {
        ContentResolver resolver = context.getContentResolver(); ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, name); values.put(MediaStore.Downloads.MIME_TYPE, "image/png");
        values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
        values.put(MediaStore.Downloads.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values); assertNotNull(uri); sources.add(uri);
        try (OutputStream out = resolver.openOutputStream(uri)) { assertNotNull(out); out.write(bytes); }
        values.clear(); values.put(MediaStore.Downloads.IS_PENDING, 0);
        assertEquals(1, resolver.update(uri, values, null, null)); return uri;
    }

    private interface Cleanup { void run() throws Exception; }
    private static void cleanup(List<Throwable> failures, Cleanup action) {
        try { action.run(); } catch (Exception | AssertionError error) { failures.add(error); }
    }

    private static byte[] png(int color) {
        Bitmap bitmap = Bitmap.createBitmap(32, 24, Bitmap.Config.ARGB_8888); bitmap.eraseColor(color);
        ByteArrayOutputStream out = new ByteArrayOutputStream(); assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out));
        bitmap.recycle(); return out.toByteArray();
    }

    private byte[] read(Uri uri) throws Exception {
        try (InputStream in = context.getContentResolver().openInputStream(uri)) { assertNotNull(in); return in.readAllBytes(); }
    }

    private static String sha(byte[] bytes) throws Exception {
        StringBuilder text = new StringBuilder();
        for (byte value : MessageDigest.getInstance("SHA-256").digest(bytes)) text.append(String.format(Locale.ROOT, "%02x", value & 255));
        return text.toString();
    }

    private static String pixelHash(byte[] bytes) throws Exception {
        Bitmap image = BitmapFactory.decodeByteArray(bytes, 0, bytes.length); assertNotNull("Imported PNG must decode", image);
        try {
            assertEquals(32, image.getWidth()); assertEquals(24, image.getHeight());
            int[] pixels = new int[image.getWidth() * image.getHeight()];
            image.getPixels(pixels, 0, image.getWidth(), 0, 0, image.getWidth(), image.getHeight());
            ByteBuffer data = ByteBuffer.allocate(8 + pixels.length * 4).putInt(image.getWidth()).putInt(image.getHeight());
            for (int pixel : pixels) data.putInt(pixel);
            return sha(data.array());
        } finally { image.recycle(); }
    }

    private static Set<String> selectedNames(EditorActivity a) {
        Set<String> names = new HashSet<>();
        for (ImportSelection.Item item : a.mediaImportWindow.selection.items()) names.add(item.name);
        return names;
    }

    private static void assertIntent(Intent intent) {
        assertNotNull("The real Open Device Files button must start an Activity", intent);
        assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.getAction()); assertEquals("*/*", intent.getType());
        assertTrue(intent.hasCategory(Intent.CATEGORY_OPENABLE)); assertTrue(intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false));
        assertTrue((intent.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
        assertNotNull(intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES));
        assertEquals(new HashSet<>(Arrays.asList("video/*", "image/*", "audio/*")),
                new HashSet<>(Arrays.asList(intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES))));
    }

    private void awaitActivity(ActivityScenario<EditorActivity> scene, String label, Predicate<EditorActivity> condition) throws Exception {
        AtomicBoolean ready = new AtomicBoolean(); long deadline = SystemClock.elapsedRealtime() + 15000;
        while (SystemClock.elapsedRealtime() < deadline) {
            scene.onActivity(a -> ready.set(condition.test(a)));
            if (ready.get()) return;
            Thread.sleep(50);
        }
        fail("Timed out waiting for " + label + "; active package=" + activePackage());
    }

    private void awaitPicker() throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 15000;
        while (SystemClock.elapsedRealtime() < deadline) {
            String actual = activePackage();
            if (actual != null && actual.toLowerCase(Locale.ROOT).endsWith(".documentsui")) {
                if (pickerPackage != null) assertEquals(pickerPackage, actual);
                pickerPackage = actual; return;
            }
            Thread.sleep(50);
        }
        fail("Actual Android DocumentsUI did not become the active window: " + treeSummary());
    }

    private void awaitApp() throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 15000;
        while (SystemClock.elapsedRealtime() < deadline) {
            if (context.getPackageName().equals(activePackage())) return;
            Thread.sleep(50);
        }
        fail("System picker did not return to BLACK ICE: " + treeSummary());
    }

    private String activePackage() {
        AccessibilityNodeInfo root = h.inst.getUiAutomation().getRootInActiveWindow();
        return root == null || root.getPackageName() == null ? null : root.getPackageName().toString();
    }

    private AccessibilityNodeInfo awaitNode(String pkg, Predicate<AccessibilityNodeInfo> condition, String label) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 15000;
        while (SystemClock.elapsedRealtime() < deadline) {
            AccessibilityNodeInfo found = find(pkg, condition); if (found != null) return found;
            Thread.sleep(50);
        }
        throw new AssertionError("Missing " + label + " in " + pkg + ": " + treeSummary());
    }

    /** Accessibility can change before DocumentsUI's next frame is presented. Verify the pixels
     * in freshly measured native controls, then retain that same Bitmap rather than recapturing. */
    private PickerFrame presentedSelection(String first, String second, int count, PickerFrame reference) throws Exception {
        try { h.inst.getUiAutomation().waitForIdle(200, 2000); }
        catch (TimeoutException busy) { /* Pixel/state predicates below remain authoritative. */ }
        long deadline = SystemClock.elapsedRealtime() + 10000, stableSince = 0;
        String previous = null, reason = "No matching native picker frame";
        PickerFrame latest = null;
        try {
            while (SystemClock.elapsedRealtime() < deadline) {
                PickerState before = pickerState(first, second, count);
                if (before != null) {
                    Bitmap image = h.inst.getUiAutomation().takeScreenshot();
                    if (image != null) {
                        if (latest != null) latest.image.recycle();
                        latest = new PickerFrame(before, image);
                        PickerState after = pickerState(first, second, count);
                        reason = latest.problem(reference);
                        if (after == null || !before.key().equals(after.key())) reason = "Picker state or bounds changed during capture";
                        if (reason == null) {
                            String key = before.key() + latest.titleHash + Arrays.toString(latest.iconHashes);
                            long now = SystemClock.elapsedRealtime();
                            if (key.equals(previous) && now - stableSince >= 50) {
                                latest.stableFrames = 2; latest.stableSpanMs = now - stableSince;
                                PickerFrame accepted = latest; latest = null; return accepted;
                            }
                            previous = key; stableSince = now;
                        } else previous = null;
                    } else { reason = "Native screenshot unavailable"; previous = null; }
                } else { reason = "Exact picker filenames, selection count or visible indicators not ready"; previous = null; }
                Thread.sleep(50); // Poll cadence only; readiness requires the state and pixel predicates.
            }
            if (latest != null) saveBitmap("v1511-device-files-picker-presentation-failure.png", latest.image);
            write("v1511-device-files-picker-presentation-failure.txt", "Expected selected count: " + count + "\n" + reason + "\n" + treeSummary());
            throw new AssertionError("DocumentsUI did not present the required selected state: " + reason);
        } finally { if (latest != null) latest.image.recycle(); }
    }

    private PickerState pickerState(String first, String second, int count) {
        AccessibilityNodeInfo root = h.inst.getUiAutomation().getRootInActiveWindow();
        if (root == null || !pickerPackage.contentEquals(root.getPackageName() == null ? "" : root.getPackageName()) || !root.refresh()) return null;
        AccessibilityNodeInfo title = find(root, pickerPackage, n -> selectionCount(n, count));
        if (title == null) return null;
        String[] names = { first, second }; Rect[] icons = new Rect[2];
        for (int i = 0; i < names.length; i++) {
            String name = names[i];
            AccessibilityNodeInfo row = find(root, pickerPackage, n -> labeled(n, name));
            while (row != null && !resource(row, "item_root")) row = row.getParent();
            if (row == null) return null;
            String icon = i < count ? "icon_check" : "icon_mime_sm";
            AccessibilityNodeInfo indicator = find(row, pickerPackage, n -> resource(n, icon));
            if (indicator == null) return null;
            icons[i] = bounds(indicator);
            Rect rowBounds = bounds(row);
            if (icons[i].isEmpty() || !rowBounds.contains(icons[i])) return null;
        }
        Rect titleBounds = bounds(title);
        return titleBounds.isEmpty() ? null : new PickerState(names, count, title.getText().toString(), titleBounds, icons);
    }

    private static Rect bounds(AccessibilityNodeInfo node) { Rect value = new Rect(); node.getBoundsInScreen(value); return value; }
    private static JSONArray rectangle(Rect value) { return new JSONArray(Arrays.asList(value.left, value.top, value.right, value.bottom)); }

    private static final class PickerState {
        final String[] names; final int count; final String title; final Rect titleBounds; final Rect[] icons;
        PickerState(String[] names, int count, String title, Rect titleBounds, Rect[] icons) {
            this.names = names; this.count = count; this.title = title; this.titleBounds = titleBounds; this.icons = icons;
        }
        String key() { return Arrays.toString(names) + count + title + titleBounds.toShortString() + Arrays.toString(icons); }
    }

    private static final class PickerFrame {
        final PickerState state; final Bitmap image; final int[][] icons = new int[2][];
        final String[] iconHashes = new String[2]; final String titleHash;
        final int[] blue = new int[2], white = new int[2], mismatches = new int[2];
        final boolean contained; final int titleInk; int stableFrames; long stableSpanMs;
        PickerFrame(PickerState state, Bitmap image) throws Exception {
            this.state = state; this.image = image;
            Rect screen = new Rect(0, 0, image.getWidth(), image.getHeight());
            contained = screen.contains(state.titleBounds) && screen.contains(state.icons[0]) && screen.contains(state.icons[1]);
            if (!contained) { titleHash = ""; titleInk = 0; return; }
            int[] title = pixels(image, state.titleBounds); int ink = 0;
            for (int pixel : title) if (Color.red(pixel) < 160 && Color.green(pixel) < 160 && Color.blue(pixel) < 160) ink++;
            titleInk = ink; titleHash = regionHash(state.titleBounds, title);
            for (int i = 0; i < 2; i++) {
                icons[i] = pixels(image, state.icons[i]); iconHashes[i] = regionHash(state.icons[i], icons[i]);
                for (int pixel : icons[i]) {
                    if (Color.blue(pixel) >= 150 && Color.blue(pixel) - Color.red(pixel) >= 40 && Color.green(pixel) - Color.red(pixel) >= 20) blue[i]++;
                    if (Color.red(pixel) >= 235 && Color.green(pixel) >= 235 && Color.blue(pixel) >= 235) white[i]++;
                }
            }
        }
        String problem(PickerFrame reference) {
            if (!contained) return "Native indicator/title bounds leave screenshot";
            if (titleInk < 20) return "Selection title has not rendered";
            for (int i = 0; i < state.count; i++) {
                int total = icons[i].length;
                if (blue[i] < total * CAPTURE_MIN_BLUE || white[i] < total * CAPTURE_MIN_WHITE) return "Selected check indicator has not rendered for " + state.names[i];
                if (reference != null) {
                    Rect expected = reference.state.icons[0], actual = state.icons[i];
                    if (actual.width() != expected.width() || actual.height() != expected.height()) return "Selected indicator/reference dimensions differ";
                    int mismatch = 0;
                    for (int p = 0; p < total; p++) {
                        int a = icons[i][p], b = reference.icons[0][p];
                        if (Math.abs(Color.red(a) - Color.red(b)) > CAPTURE_RGB_TOLERANCE
                                || Math.abs(Color.green(a) - Color.green(b)) > CAPTURE_RGB_TOLERANCE
                                || Math.abs(Color.blue(a) - Color.blue(b)) > CAPTURE_RGB_TOLERANCE) mismatch++;
                    }
                    mismatches[i] = mismatch;
                    if (mismatch > total * CAPTURE_MAX_MISMATCH) return "Selected indicator pixels differ from the real selected reference for " + state.names[i];
                }
            }
            if (reference != null) {
                if (!state.titleBounds.equals(reference.state.titleBounds)) return "Selection title/reference bounds differ";
                if (titleHash.equals(reference.titleHash)) return "Title still displays the one-selection raster";
            }
            return null;
        }
    }

    private static int[] pixels(Bitmap image, Rect bounds) {
        int[] pixels = new int[bounds.width() * bounds.height()];
        image.getPixels(pixels, 0, bounds.width(), bounds.left, bounds.top, bounds.width(), bounds.height()); return pixels;
    }
    private static String regionHash(Rect bounds, int[] pixels) throws Exception {
        ByteBuffer bytes = ByteBuffer.allocate(8 + pixels.length * 4).putInt(bounds.width()).putInt(bounds.height());
        for (int pixel : pixels) bytes.putInt(pixel); return sha(bytes.array());
    }
    private byte[] saveBitmap(String name, Bitmap image) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream(); assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, output));
        byte[] bytes = output.toByteArray(); File qa = new File(context.getFilesDir(), "qa"); assertTrue(qa.isDirectory() || qa.mkdirs());
        Files.write(new File(qa, name).toPath(), bytes); return bytes;
    }
    private JSONObject retainPickerCapture(PickerFrame selected, PickerFrame reference) throws Exception {
        assertNull(selected.problem(reference)); assertEquals(2, selected.state.count); assertEquals(2, selected.stableFrames);
        String filename = "v1511-device-files-picker.png";
        byte[] bytes = saveBitmap(filename, selected.image); JSONArray icons = new JSONArray();
        for (int i = 0; i < 2; i++) icons.put(new JSONObject().put("name", selected.state.names[i])
                .put("bounds", rectangle(selected.state.icons[i])).put("sampled_pixels", selected.icons[i].length)
                .put("blue_pixels", selected.blue[i]).put("white_pixels", selected.white[i])
                .put("reference_mismatch_pixels", selected.mismatches[i]).put("pixel_sha256", selected.iconHashes[i]));
        return new JSONObject().put("filename", filename).put("sha256", sha(bytes))
                .put("width", selected.image.getWidth()).put("height", selected.image.getHeight()).put("selected_count", 2)
                .put("same_bitmap_verified", true).put("stable_frames", selected.stableFrames).put("stable_span_ms", selected.stableSpanMs)
                .put("rgb_tolerance", CAPTURE_RGB_TOLERANCE).put("max_reference_mismatch_fraction", CAPTURE_MAX_MISMATCH)
                .put("min_blue_fraction", CAPTURE_MIN_BLUE).put("min_white_fraction", CAPTURE_MIN_WHITE)
                .put("reference_icon_sha256", reference.iconHashes[0]).put("reference_icon_bounds", rectangle(reference.state.icons[0]))
                .put("reference_icon_width", reference.state.icons[0].width()).put("reference_icon_height", reference.state.icons[0].height())
                .put("reference_icon_sampled_pixels", reference.icons[0].length)
                .put("selected_icons", icons).put("title", new JSONObject().put("text", selected.state.title)
                    .put("bounds", rectangle(selected.state.titleBounds)).put("pixel_sha256", selected.titleHash)
                    .put("one_selected_bounds", rectangle(reference.state.titleBounds))
                    .put("one_selected_pixel_sha256", reference.titleHash).put("changed_from_one_selected", true)
                    .put("ink_pixels", selected.titleInk));
    }

    private void act(String pkg, Predicate<AccessibilityNodeInfo> condition, int action) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 15000;
        while (SystemClock.elapsedRealtime() < deadline) {
            AccessibilityNodeInfo node = find(pkg, n -> condition.test(n) && actionable(n, action) != null);
            AccessibilityNodeInfo target = actionable(node, action);
            if (target != null && target.performAction(action)) return;
            Thread.sleep(50);
        }
        throw new AssertionError("Native accessibility action " + action + " was not available in " + pkg + ": " + treeSummary());
    }

    private void selectFile(String name, boolean longPress) throws Exception {
        AccessibilityNodeInfo label = settledFile(name);
        int action = longPress ? AccessibilityNodeInfo.ACTION_LONG_CLICK : AccessibilityNodeInfo.ACTION_CLICK;
        AccessibilityNodeInfo target = actionable(label, action);
        if (target != null && target.performAction(action)) return;
        // DocumentsUI versions can route selection through RecyclerView gestures instead
        // of a view's long-click action. Use the settled, freshly observed label bounds.
        Rect bounds = new Rect(); label.getBoundsInScreen(bounds);
        assertFalse("Visible file label must have touchable bounds", bounds.isEmpty());
        long down = SystemClock.uptimeMillis();
        touch(down, MotionEvent.ACTION_DOWN, bounds.exactCenterX(), bounds.exactCenterY());
        try {
            // Keep this single press down until DocumentsUI acknowledges selection. A
            // fixed timeout + 120 ms can release before a busy provider handles its
            // long-press callback. The existing selected-icon/pixel proofs still follow.
            if (longPress) awaitNode(pickerPackage, n -> selectionCount(n, 1), "held long-press selection");
        } finally {
            touch(down, MotionEvent.ACTION_UP, bounds.exactCenterX(), bounds.exactCenterY());
        }
    }

    private AccessibilityNodeInfo settledFile(String name) throws Exception {
        // A closing roots drawer can leave filename nodes available before the next
        // touch is safe. Wait for native events to settle, then require stable bounds
        // from the current active provider window, never a cached/background window.
        h.inst.getUiAutomation().waitForIdle(300, 5000);
        long deadline = SystemClock.elapsedRealtime() + 5000, stableSince = 0;
        String previous = null;
        while (SystemClock.elapsedRealtime() < deadline) {
            AccessibilityNodeInfo root = h.inst.getUiAutomation().getRootInActiveWindow();
            if (root != null && pickerPackage.contentEquals(root.getPackageName() == null ? "" : root.getPackageName()) && root.refresh()) {
                AccessibilityNodeInfo label = find(root, pickerPackage, n -> labeled(n, name) && n.isEnabled());
                AccessibilityNodeInfo row = label;
                while (row != null && !resource(row, "item_root")) row = row.getParent();
                if (label != null && row != null) {
                    Rect labelBounds = bounds(label), rowBounds = bounds(row);
                    if (!labelBounds.isEmpty() && rowBounds.contains(labelBounds) && bounds(root).contains(rowBounds)) {
                        String key = root.getWindowId() + ":" + rowBounds.toShortString() + ":" + labelBounds.toShortString();
                        long now = SystemClock.elapsedRealtime();
                        if (key.equals(previous) && now - stableSince >= 250) return label;
                        if (!key.equals(previous)) { previous = key; stableSince = now; }
                    } else previous = null;
                } else previous = null;
            } else previous = null;
            Thread.sleep(50); // Cadence only; the provider and stable bounds determine readiness.
        }
        throw new AssertionError("Native picker file did not settle before selection: " + name + ": " + treeSummary());
    }

    private void touch(long down, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        try { assertTrue(h.inst.getUiAutomation().injectInputEvent(event, true)); }
        finally { event.recycle(); }
    }

    private static AccessibilityNodeInfo actionable(AccessibilityNodeInfo node, int action) {
        for (int depth = 0; node != null && depth < 8; depth++, node = node.getParent()) {
            if (!node.isEnabled() || !node.isVisibleToUser()) continue;
            if (action == AccessibilityNodeInfo.ACTION_CLICK && node.isClickable()) return node;
            if (action == AccessibilityNodeInfo.ACTION_LONG_CLICK && node.isLongClickable()) return node;
            for (AccessibilityNodeInfo.AccessibilityAction available : node.getActionList()) if (available.getId() == action) return node;
        }
        return null;
    }

    private AccessibilityNodeInfo find(String pkg, Predicate<AccessibilityNodeInfo> condition) {
        AccessibilityNodeInfo found = find(h.inst.getUiAutomation().getRootInActiveWindow(), pkg, condition);
        if (found != null) return found;
        for (AccessibilityWindowInfo window : h.inst.getUiAutomation().getWindows()) {
            found = find(window.getRoot(), pkg, condition); if (found != null) return found;
        }
        return null;
    }

    private static AccessibilityNodeInfo find(AccessibilityNodeInfo node, String pkg, Predicate<AccessibilityNodeInfo> condition) {
        if (node == null) return null;
        if (node.isVisibleToUser() && pkg.contentEquals(node.getPackageName() == null ? "" : node.getPackageName()) && condition.test(node)) return node;
        for (int index = 0; index < node.getChildCount(); index++) {
            AccessibilityNodeInfo found = find(node.getChild(index), pkg, condition); if (found != null) return found;
        }
        return null;
    }

    private static boolean described(AccessibilityNodeInfo node, String text) {
        return text.contentEquals(node.getContentDescription() == null ? "" : node.getContentDescription());
    }

    private static boolean labeled(AccessibilityNodeInfo node, String text) {
        return node.getText() != null && text.equalsIgnoreCase(node.getText().toString()) || described(node, text);
    }

    private static boolean resource(AccessibilityNodeInfo node, String name) {
        return node.getViewIdResourceName() != null && node.getViewIdResourceName().endsWith(":id/" + name);
    }

    private static boolean selectionCount(AccessibilityNodeInfo node, int count) {
        String text = node.getText() == null ? "" : node.getText().toString().trim();
        return text.toLowerCase(Locale.ROOT).matches(count + "\\s+(?:(?:files?|items?)\\s+)?selected")
                || text.equals(Integer.toString(count)) && (resource(node, "action_bar_title") || resource(node, "action_mode_title"));
    }

    private void back() {
        long down = SystemClock.uptimeMillis();
        assertTrue(h.inst.getUiAutomation().injectInputEvent(new KeyEvent(down, down, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK, 0), true));
        assertTrue(h.inst.getUiAutomation().injectInputEvent(new KeyEvent(down, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, 0), true));
    }

    private String treeSummary() {
        StringBuilder text = new StringBuilder(); summarize(h.inst.getUiAutomation().getRootInActiveWindow(), text, 0);
        return text.toString();
    }

    private static void summarize(AccessibilityNodeInfo node, StringBuilder text, int depth) {
        if (node == null || depth > 30 || text.length() > 30000) return;
        text.append(node.getPackageName()).append(" ").append(node.getViewIdResourceName()).append(" text=")
                .append(node.getText()).append(" description=").append(node.getContentDescription())
                .append(" clickable=").append(node.isClickable()).append(" longClickable=").append(node.isLongClickable())
                .append(" visible=").append(node.isVisibleToUser()).append('\n');
        for (int index = 0; index < node.getChildCount(); index++) summarize(node.getChild(index), text, depth + 1);
    }

    private void write(String name, String value) throws Exception {
        File qa = new File(context.getFilesDir(), "qa"); assertTrue(qa.isDirectory() || qa.mkdirs());
        Files.write(new File(qa, name).toPath(), value.getBytes(StandardCharsets.UTF_8));
    }
}
