package com.blackice.bc1;

import android.content.Context;
import android.net.Uri;
import android.content.Intent;
import android.view.View;
import android.widget.EditText;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.blackice.bc1.editor.*;
import java.io.*;
import java.nio.file.Files;
import java.util.Arrays;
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
}
