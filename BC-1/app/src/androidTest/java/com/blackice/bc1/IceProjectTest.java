package com.blackice.bc1;

import android.app.Instrumentation;
import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.content.Intent;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.provider.DocumentsContract;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.EditText;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.blackice.bc1.editor.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.UUID;
import java.util.function.Predicate;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Encrypted sharing must survive deletion of the source installation's media. */
@RunWith(AndroidJUnit4.class)
public class IceProjectTest {
    private static File asset(Context context, byte[] input) throws Exception {
        File f = File.createTempFile("transfer", ".media", context.getCacheDir());
        Files.write(f.toPath(), input);
        return f;
    }

    @Test public void restoreUsesBundledForwardOriginalAndRejectsDamagedArchive() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        ProjectStore store = new ProjectStore(context);
        byte[] original = {1,2,3,4}, reverse = {4,3,2,1}, unused = {9,10};
        File a = asset(context, original), b = asset(context, reverse), c = asset(context, unused);
        EditProject project = new EditProject();
        EditProject.Clip clip = new EditProject.Clip();
        clip.uri = Uri.fromFile(a).toString();
        clip.name = "Forward";
        clip.outMs = clip.sourceDurationMs = 1000;
        project.clips.add(clip);
        EditProject.Clip other = clip.copy();
        other.name = "Extra";
        other.uri = Uri.fromFile(c).toString();
        project.library.add(other);
        byte[] childMedia = {12,13,14};
        File childFile = asset(context, childMedia);
        EditProject child = new EditProject();
        EditProject.Clip nested = clip.copy();
        nested.uri = Uri.fromFile(childFile).toString();
        child.clips.add(nested);
        clip.nestedSource = ProjectStore.encode(child);
        ReverseOps.reverse(clip, Uri.fromFile(b).toString(), 1000);
        EditProject.Overlay words = new EditProject.Overlay();
        words.text = "Still editable";
        words.endMs = 1000;
        project.overlays.add(words);
        EditProject.Overlay bars=ShapeCatalog.create(ShapeCatalog.CINEMA,0);
        bars.endMs=1000;project.overlays.add(bars);
        // A small green test LUT. The imported grade remains editable after
        // sending only the encrypted project and removing the original files.
        String cube="LUT_3D_SIZE 2\n0 1 0\n0 1 0\n0 1 0\n0 1 0\n0 1 0\n0 1 0\n0 1 0\n0 1 0\n";
        EffectInstance grade=words.effect(words.addEffect(11));
        grade.settings=GradeLut.settings(grade,"cube",GradeLut.importCube(
                new ByteArrayInputStream(cube.getBytes(java.nio.charset.StandardCharsets.UTF_8))));
        grade.motion.put(Motion.INTENSITY,new Motion.Key(333,.625f));
        grade.mix=.375f;words.updateEffect(grade);
        String cloneId=words.duplicateEffect(grade.id);
        EffectInstance clone=words.effect(cloneId);
        clone.enabled=false;words.updateEffect(clone);
        words.moveEffect(cloneId,0);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        char[] secret = "shared-test-project".toCharArray();
        try { ProjectBundle.writeIce(context, project, output, secret); }
        finally { a.delete(); b.delete(); c.delete(); childFile.delete(); }
        byte[] bytes = output.toByteArray();
        int before = store.browser().size();
        try {
            ProjectBundle.read(context, new ByteArrayInputStream(bytes));
            fail();
        } catch (ProjectBundle.NeedsPassphrase expected) {}
        try {
            ProjectBundle.read(context, new ByteArrayInputStream(Arrays.copyOf(bytes, bytes.length - 1)), secret);
            fail();
        } catch (IOException expected) {}
        try {
            ProjectBundle.read(context,new ByteArrayInputStream(bytes),"wrong-project-passphrase".toCharArray());
            fail("A different key must not import the project.");
        } catch (IOException expected) {}
        assertEquals(before, store.browser().size());
        EditProject restored = ProjectBundle.read(context, new ByteArrayInputStream(bytes), secret);
        try {
            assertNotEquals(project.id, restored.id);
            EditProject loaded = store.load(restored.id);
            assertEquals(words.text, loaded.overlays.get(0).text);
            assertEquals(ShapeCatalog.CINEMA,loaded.overlays.get(1).shape);
            assertEquals(0xff000000,loaded.overlays.get(1).color);
            java.util.List<EffectInstance> stack=loaded.overlays.get(0).effects();
            assertEquals(2,stack.size());assertEquals(cloneId,stack.get(0).id);
            assertFalse(stack.get(0).enabled);assertTrue(stack.get(1).enabled);
            assertEquals(grade.id,stack.get(1).id);
            for(EffectInstance layer:stack){
                assertEquals(.375f,layer.mix,0);assertEquals(.625f,layer.strength(333),0);
                assertEquals(2,GradeLut.size(layer));assertEquals(255,GradeLut.rgba(layer)[1]&255);
            }
            assertArrayEquals(unused, Files.readAllBytes(new File(Uri.parse(loaded.library.get(0).uri).getPath()).toPath()));
            EditProject.Clip reversed = loaded.clips.get(0);
            assertArrayEquals(reverse, Files.readAllBytes(new File(Uri.parse(reversed.uri).getPath()).toPath()));
            EditProject restoredChild = ProjectStore.decode(reversed.nestedSource);
            assertNotEquals(child.id, restoredChild.id);
            String childUri = restoredChild.clips.get(0).uri;
            assertArrayEquals(childMedia, Files.readAllBytes(new File(Uri.parse(childUri).getPath()).toPath()));
            ReverseOps.restore(reversed);
            assertArrayEquals(original, Files.readAllBytes(new File(Uri.parse(reversed.uri).getPath()).toPath()));
        } finally {
            store.delete(restored.id);
            File assets = new File(Uri.parse(restored.clips.get(0).uri).getPath()).getParentFile();
            File[] copies = assets.listFiles();
            if (copies != null) for (File file : copies) file.delete();
            new File(assets.getParentFile(),"project.json").delete();
            assets.delete();
            assets.getParentFile().delete();
            Arrays.fill(secret, (char) 0);
        }
    }

    @Test public void legacyReverseNeverFollowsOldPathAndCanRelink() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        ProjectStore store = new ProjectStore(context);
        EditProject project = new EditProject();
        EditProject.Clip clip = new EditProject.Clip();
        clip.uri = "file:///untrusted/path.mp4";
        clip.name = "Original";
        clip.inMs = 250;
        clip.outMs = 1250;
        clip.sourceDurationMs = 2000;
        clip.width = 1920;
        clip.height = 1080;
        ReverseOps.reverse(clip, "assets/0000.media", 1000);
        project.clips.add(clip);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(out)) {
            zip.putNextEntry(new java.util.zip.ZipEntry("project.json"));
            zip.write(ProjectStore.encode(project).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.putNextEntry(new java.util.zip.ZipEntry(clip.uri));
            zip.write(new byte[]{3, 2, 1});
        }
        EditProject restored = ProjectBundle.read(context, new ByteArrayInputStream(out.toByteArray()));
        try {
            EditProject.Clip linked = store.load(restored.id).clips.get(0);
            assertTrue(linked.reversed);
            assertEquals("", linked.forwardUri);
            try { ReverseOps.restore(linked); fail(); } catch (IllegalArgumentException expected) {}
            try { ProjectBundle.write(context, restored, new ByteArrayOutputStream()); fail(); }
            catch (IOException expected) { assertTrue(expected.getMessage().contains("Locate original")); }
            EditProject.Clip candidate = new EditProject.Clip();
            candidate.width = 1920;
            candidate.height = 1080;
            candidate.sourceDurationMs = 1900;
            assertFalse(ReverseOps.matchesOriginal(linked, candidate));
            candidate.sourceDurationMs = 2000;
            candidate.height = 720;
            assertFalse(ReverseOps.matchesOriginal(linked, candidate));
            candidate.height = 1080;
            assertTrue(ReverseOps.matchesOriginal(linked, candidate));
            linked.forwardUri = "file:///private/copy.mp4";
            ReverseOps.restore(linked);
            assertEquals(250L, linked.inMs);
            assertEquals(1250L, linked.outMs);
            assertEquals("file:///private/copy.mp4", linked.uri);
        } finally {
            store.delete(restored.id);
            File reversed = new File(Uri.parse(restored.clips.get(0).uri).getPath());
            File assets = reversed.getParentFile();
            reversed.delete();
            new File(assets.getParentFile(),"project.json").delete();
            assets.delete();
            assets.getParentFile().delete();
        }
    }

    @Test public void projectEstimateCountsEachSourceOnceAndLeavesEditorUntouched() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        File source = asset(context,new byte[128*1024]);
        EditProject p = new EditProject();
        try {
            EditProject.Clip clip = new EditProject.Clip();
            clip.uri = Uri.fromFile(source).toString();
            clip.name = source.getName();
            clip.outMs = clip.sourceDurationMs = 1000;
            p.clips.add(clip);
            EditProject.Clip bin = EditProject.asset(clip);
            bin.name = "Same source, different label";
            p.library.add(bin);
            String before = ProjectStore.encode(p);
            long bytes = ProjectBundle.estimateBytes(context,p);
            assertTrue(bytes>source.length());
            assertTrue("Repeated source must not inflate project size",bytes<2*source.length());
            // A size change must be counted exactly once across the timeline and bin.
            long manifestBytes = bytes - source.length();
            Files.write(source.toPath(), new byte[1024]);
            assertEquals(manifestBytes + source.length(),ProjectBundle.estimateBytes(context,p));
            assertEquals(before,ProjectStore.encode(p));
        } finally { source.delete(); }
        assertFalse(source.exists());
        assertEquals(-1,ProjectBundle.estimateBytes(context,p));
    }

    @Test public void revokedExportDestinationFallsBackWithoutReusingAnOldDocument() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        try (ProjectFixtureScope fixtures = new ProjectFixtureScope(context, ExportService.PREFS)) {
            android.content.SharedPreferences prefs = context.getSharedPreferences(ExportService.PREFS, 0);
            String previous = "content://test.invalid/document/prior.mp4";
            assertTrue(prefs.edit().putString("export.folder", "content://test.invalid/tree/expired")
                    .remove("export.folder.owned").putString("uri",previous).commit());
            assertNull(ExportDestination.saved(context));
            assertFalse(prefs.contains("export.folder"));
            assertEquals(previous, prefs.getString("uri", null));
        }
    }

    @Test public void exportTabsRetainDraftsOnFolderPickerCancelAndValidateBeforeWriting() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        try(ProjectFixtureScope fixtures=new ProjectFixtureScope(context,EditorActivity.PREFS,ExportService.PREFS)){
            EditProject p=fixtures.track(new EditProject());
            p.name="Two formats";
            p.overlays.add(ShapeCatalog.create(ShapeCatalog.CINEMA,0));
            new ProjectStore(context).save(p);
            Intent open=new Intent(context,EditorActivity.class).putExtra("project-id",p.id);
            try(ActivityScenario<EditorActivity> scene=ActivityScenario.launch(open)){
                new WorkspaceV2Test().waitLoaded(scene);
                scene.onActivity(a->{
                    assertEquals(p.id,a.project.id);
                    a.exportMenu();
                    View root=a.exportFormDialog.getWindow().getDecorView();
                    assertNotNull(WorkspaceV2Test.described(root,"Change destination"));
                    assertNotNull(WorkspaceV2Test.described(root,"Export video"));
                    assertNotNull(WorkspaceV2Test.text(root,"Estimated size"));
                    assertTrue(WorkspaceV2Test.text(root,"Video").isSelected());
                    assertNotNull(WorkspaceV2Test.described(root,"Resolution"));
                    assertNotNull(WorkspaceV2Test.described(root,"Frame rate"));
                    assertNotNull(WorkspaceV2Test.described(root,"Quality"));
                    assertFalse(WorkspaceV2Test.described(root,"Codec").isShown());
                    assertTrue(WorkspaceV2Test.described(root,"Expand advanced settings").performClick());
                    assertTrue(a.exportAdvanced);
                    WorkspaceV2Test.field(root,"Export filename").setText("Draft video.mp4");
                    assertTrue(WorkspaceV2Test.text(root,"Project (.ice)").performClick());
                    assertTrue(a.exportProjectTab);
                    assertTrue(WorkspaceV2Test.text(root,"Project (.ice)").isSelected());
                    assertFalse(WorkspaceV2Test.described(root,"Resolution").isShown());
                    EditText archive=WorkspaceV2Test.field(root,"Project filename");
                    assertEquals("Two formats.ice",archive.getText().toString());
                    archive.setText("bad/name");
                    assertTrue(WorkspaceV2Test.described(root,"Export project").performClick());
                    assertNotNull(archive.getError());
                    assertFalse(a.exportPickerPending);
                    assertFalse(a.exportCreating);
                    assertNull(a.icePassphrase);
                    archive.setText("Draft project.ice");
                    a.exportFormDialog.dismiss();
                    a.exportPickerPending=true;
                    a.onActivityResult(ExportDestination.PICK_FOLDER,android.app.Activity.RESULT_CANCELED,null);
                    assertFalse(a.exportPickerPending);
                    assertTrue(a.exportFormDialog.isShowing());
                    View restored=a.exportFormDialog.getWindow().getDecorView();
                    assertEquals("Draft project.ice",WorkspaceV2Test.field(restored,"Project filename").getText().toString());
                    assertTrue(WorkspaceV2Test.text(restored,"Video").performClick());
                    assertFalse(a.exportProjectTab);
                    assertEquals("Draft video.mp4",WorkspaceV2Test.field(restored,"Export filename").getText().toString());
                    assertTrue(a.exportAdvanced);
                    a.exportFormDialog.dismiss();
                });
            }
        }
    }

    @Test public void selectedAndroidFolderReceivesEncryptedProjectAndEditorReimportsIt() throws Exception {
        destinationRoundTrip(false);
    }

    @Test public void sharedProjectUsesThePublishedCodeWithoutTypingAtEitherEnd() throws Exception {
        destinationRoundTrip(true);
    }

    private void destinationRoundTrip(boolean shared) throws Exception {
        Instrumentation inst = InstrumentationRegistry.getInstrumentation();
        Context context = inst.getTargetContext();
        ContentResolver resolver = context.getContentResolver();
        ProjectStore store = new ProjectStore(context);
        String folderName = "BLACK-ICE-QC-" + UUID.randomUUID();
        String fixturePath = "/sdcard/" + folderName;
        Uri expectedFolder = DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents",
                "primary:" + folderName);
        String pickerDraft = "Retained across picker.ice";
        String archiveName = "Selected destination.ice";
        String content = "Editable roundtrip text";
        Uri folder = null;
        // Create only the fixture. DocumentsUI still selects it and grants access through Android.
        // Start with an empty child so the test can use the native picker's default storage root.
        shell(inst, "mkdir " + fixturePath);
        try (ProjectFixtureScope fixtures = new ProjectFixtureScope(context, EditorActivity.PREFS, ExportService.PREFS)) {
            assertEquals("Disposable shared-storage folder", fixturePath, shell(inst, "ls -d " + fixturePath).trim());
            // Unset the preference without revoking anyone else's pre-existing grant.
            assertTrue(context.getSharedPreferences(ExportService.PREFS, 0).edit()
                    .remove("export.folder").remove("export.folder.owned").commit());
            EditProject original = fixtures.track(new EditProject());
            original.name = "Destination roundtrip";
            EditProject.Overlay text = new EditProject.Overlay();
            text.text = content;
            text.endMs = 1000;
            original.overlays.add(text);
            store.save(original);
            Intent open = new Intent(context, EditorActivity.class).putExtra("project-id", original.id);
            try (ActivityScenario<EditorActivity> scene = ActivityScenario.launch(open)) {
                new WorkspaceV2Test().waitLoaded(scene);
                scene.onActivity(a -> {
                    ReleaseNotes.dismiss(a);
                    a.exportMenu();
                    View root = a.exportFormDialog.getWindow().getDecorView();
                    assertTrue(WorkspaceV2Test.text(root, "Project (.ice)").performClick());
                    WorkspaceV2Test.field(root, "Project filename").setText(pickerDraft);
                    assertTrue(WorkspaceV2Test.described(root, "Change destination").performClick());
                });
                // DocumentsUI handles accessibility clicks on document rows through its RecyclerView.
                clickDocumentsNode(inst, folderName);
                clickDocumentsNode(inst, "Use this folder");
                assertNotNull("DocumentsUI confirmation names the fixture folder",
                        awaitNode(inst, n -> fromDocumentsUi(n) && n.getText() != null
                                && n.getText().toString().contains(folderName) && !matches(n, folderName)));
                clickDocumentsNode(inst, "Allow");
                waitUntil(scene, a -> !a.exportPickerPending && a.exportFormDialog != null
                        && a.exportFormDialog.isShowing(), "The native folder picker did not return to Export");
                folder = ExportDestination.saved(context);
                assertEquals("Android granted the exact fixture folder", expectedFolder, folder);
                Uri selected = folder;
                assertEquals(folderName, ExportDestination.label(context, selected));
                Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(selected,
                        DocumentsContract.getTreeDocumentId(selected));
                try (android.database.Cursor rows = resolver.query(children,
                        new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID}, null, null, null)) {
                    assertNotNull("The selected provider lists its folder", rows);
                    assertEquals("Picking the empty fixture folder writes nothing", 0, rows.getCount());
                }
                scene.onActivity(a -> {
                    View root = a.exportFormDialog.getWindow().getDecorView();
                    assertTrue("Returning from Android keeps the Project tab", a.exportProjectTab);
                    assertEquals(pickerDraft, WorkspaceV2Test.field(root, "Project filename").getText().toString());
                    a.exportFormDialog.dismiss();
                    a.exportMenu();
                });
                assertNotNull("The freshly opened Export form shows the selected folder",
                        awaitNode(inst, n -> matches(n, folderName)));
                scene.onActivity(a -> exportProjectFromNewForm(a, archiveName));
                String fixturePassphrase = "Selected-folder QA fixture";
                assertNotNull("Sharing is explicit", awaitNode(inst, n -> matches(n, "Export shared")));
                assertNotNull("The same public code is visible to older clients",
                        awaitNode(inst, n -> !n.isEditable() && matches(n, "BLACK-ICE-SHARE")));
                assertNull("No passphrase is needed to share", findNode(
                        inst.getUiAutomation().getRootInActiveWindow(), AccessibilityNodeInfo::isEditable));
                if (shared) {
                    click(inst, "Export shared");
                } else {
                    click(inst, "Private export");
                    enterText(inst, n -> n.isEditable() && matches(n, "Project passphrase"), fixturePassphrase);
                    enterText(inst, n -> n.isEditable() && matches(n, "Confirm passphrase"), fixturePassphrase);
                    click(inst, "Export project");
                }
                Uri archive = awaitArchive(resolver, selected, children, archiveName);
                waitUntil(scene, a -> !a.exportCreating && !a.importing, "Encrypted export did not finish");
                try (InputStream encrypted = resolver.openInputStream(archive)) {
                    assertNotNull(encrypted);
                    assertArrayEquals(new byte[]{'B', 'I', 'C', 'E', 13, 10, 26, 1}, encrypted.readNBytes(8));
                }
                // The import picker result is controlled, using the same real document just written.
                scene.onActivity(a -> a.onActivityResult(EditorActivity.RESTORE, android.app.Activity.RESULT_OK,
                        new Intent().setData(archive)));
                assertNotNull(awaitNode(inst, n -> matches(n, "Unlock project")));
                if (shared) {
                    assertNull("No code entry on shared import", findNode(
                            inst.getUiAutomation().getRootInActiveWindow(), AccessibilityNodeInfo::isEditable));
                    click(inst, "Open shared project");
                } else {
                    click(inst, "Enter passphrase");
                    enterText(inst, n -> n.isEditable() && matches(n, "Project passphrase"), fixturePassphrase);
                    click(inst, "Import project");
                }
                waitUntil(scene, a -> !a.loading && !a.importing && a.project != null
                        && !original.id.equals(a.project.id), "Editor did not open the reimported project");
                scene.onActivity(a -> {
                    fixtures.track(a.project);
                    assertEquals(1, a.project.overlays.size());
                    assertEquals(content, a.project.overlays.get(0).text);
                });
            } finally {
                if (folder == null) folder = ExportDestination.saved(context);
                try {
                    if (expectedFolder.equals(folder)) {
                        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(folder,
                                DocumentsContract.getTreeDocumentId(folder));
                        Uri archive = findArchive(resolver, folder, children, archiveName);
                        if (archive != null) ExportDestination.discard(context, archive);
                    }
                } finally {
                    ExportDestination.askEachTime(context);
                }
            }
        } finally {
            // Handles failures that occurred before the grant. Remove only our own empty directory.
            shell(inst, "rmdir " + fixturePath);
        }
    }

    private static void exportProjectFromNewForm(EditorActivity editor, String archiveName) {
        View root = editor.exportFormDialog.getWindow().getDecorView();
        assertFalse("A fresh Export form starts on Video", editor.exportProjectTab);
        View projectTab = WorkspaceV2Test.text(root, "Project (.ice)");
        assertNotNull("New Export form shows the Project tab", projectTab);
        assertTrue(projectTab.performClick());
        assertTrue("Project tab is selected", editor.exportProjectTab);
        WorkspaceV2Test.field(root, "Project filename").setText(archiveName);
        View export = WorkspaceV2Test.described(root, "Export project");
        assertNotNull("Project export action is available", export);
        assertTrue(export.performClick());
    }

    private static String shell(Instrumentation inst, String command) throws IOException {
        try (InputStream output = new ParcelFileDescriptor.AutoCloseInputStream(
                inst.getUiAutomation().executeShellCommand(command))) {
            return new String(output.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static boolean fromDocumentsUi(AccessibilityNodeInfo node) {
        return node.getPackageName() != null && node.getPackageName().toString().endsWith(".documentsui");
    }

    private static void clickDocumentsNode(Instrumentation inst, String label) throws Exception {
        Predicate<AccessibilityNodeInfo> match = n -> fromDocumentsUi(n)
                && (label.equalsIgnoreCase(String.valueOf(n.getText()))
                        || label.equalsIgnoreCase(String.valueOf(n.getContentDescription())));
        long deadline = SystemClock.elapsedRealtime() + 10000;
        String state = "no active window";
        do {
            AccessibilityNodeInfo root = inst.getUiAutomation().getRootInActiveWindow();
            AccessibilityNodeInfo node = findNode(root, match);
            if (node != null && node.isEnabled()) {
                state = "enabled label";
                // A DocumentsUI row exposes ACTION_CLICK via its accessibility delegate even if
                // its label (or the row itself) has no View click listener.
                for (AccessibilityNodeInfo parent = node; parent != null && fromDocumentsUi(parent);
                     parent = parent.getParent()) {
                    if (parent.isEnabled() && parent.getActionList()
                            .contains(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
                            && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return;
                }
            } else if (node != null) {
                state = "disabled label";
            } else if (root != null) {
                state = "label absent in " + root.getPackageName();
            }
            Thread.sleep(50);
        } while (SystemClock.elapsedRealtime() < deadline);
        fail("DocumentsUI could not activate " + label + ": " + state);
    }

    private static void waitUntil(ActivityScenario<EditorActivity> scene, Predicate<EditorActivity> ready,
                                  String failure) throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 30000;
        boolean[] met = {false};
        do {
            scene.onActivity(a -> met[0] = ready.test(a));
            if (met[0]) return;
            Thread.sleep(50);
        } while (SystemClock.elapsedRealtime() < deadline);
        fail(failure);
    }

    private static Uri findArchive(ContentResolver resolver, Uri folder, Uri children, String name) {
        String id = DocumentsContract.Document.COLUMN_DOCUMENT_ID;
        String filename = DocumentsContract.Document.COLUMN_DISPLAY_NAME;
        try (android.database.Cursor rows = resolver.query(children, new String[]{id, filename}, null, null, null)) {
            assertNotNull("The selected provider lists its folder", rows);
            while (rows.moveToNext())
                if (name.equals(rows.getString(1)))
                    return DocumentsContract.buildDocumentUriUsingTree(folder, rows.getString(0));
        }
        return null;
    }

    private static Uri awaitArchive(ContentResolver resolver, Uri folder, Uri children, String name)
            throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 30000;
        do {
            Uri found = findArchive(resolver, folder, children, name);
            if (found != null) {
                try (InputStream input = resolver.openInputStream(found)) {
                    if (input != null && input.readNBytes(8).length == 8) return found;
                }
            }
            Thread.sleep(50);
        } while (SystemClock.elapsedRealtime() < deadline);
        throw new AssertionError("No encrypted .ice child was written in the chosen destination");
    }

    private static boolean matches(AccessibilityNodeInfo node, String label) {
        return label.contentEquals(node.getText() == null ? "" : node.getText())
                || label.contentEquals(node.getContentDescription() == null ? "" : node.getContentDescription())
                || label.contentEquals(node.getHintText() == null ? "" : node.getHintText());
    }

    private static AccessibilityNodeInfo findNode(AccessibilityNodeInfo node, Predicate<AccessibilityNodeInfo> match) {
        if (node == null || !node.isVisibleToUser()) return null;
        if (match.test(node)) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo found = findNode(node.getChild(i), match);
            if (found != null) return found;
        }
        return null;
    }

    private static AccessibilityNodeInfo awaitNode(Instrumentation inst, Predicate<AccessibilityNodeInfo> match)
            throws Exception {
        long deadline = SystemClock.elapsedRealtime() + 10000;
        do {
            AccessibilityNodeInfo found = findNode(inst.getUiAutomation().getRootInActiveWindow(), match);
            if (found != null) return found;
            Thread.sleep(50);
        } while (SystemClock.elapsedRealtime() < deadline);
        return null;
    }

    private static boolean clickNode(Instrumentation inst, Predicate<AccessibilityNodeInfo> match, long timeout)
            throws Exception {
        long deadline = SystemClock.elapsedRealtime() + timeout;
        do {
            AccessibilityNodeInfo node = findNode(inst.getUiAutomation().getRootInActiveWindow(), match);
            for (; node != null; node = node.getParent())
                if (node.isEnabled() && node.isClickable() && node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
                    return true;
            Thread.sleep(50);
        } while (SystemClock.elapsedRealtime() < deadline);
        return false;
    }

    private static void click(Instrumentation inst, String... labels) throws Exception {
        assertTrue("Click " + Arrays.toString(labels), clickNode(inst,
                n -> Arrays.stream(labels).anyMatch(label -> matches(n, label)), 10000));
    }

    private static void enterText(Instrumentation inst, Predicate<AccessibilityNodeInfo> match, String value)
            throws Exception {
        AccessibilityNodeInfo field = awaitNode(inst, match);
        assertNotNull("Editable field", field);
        Bundle text = new Bundle();
        text.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value);
        assertTrue("Edit field", field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, text));
    }
}
