package com.blackice.bc1;

import android.content.Context;
import android.net.Uri;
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
        ReverseOps.reverse(clip, Uri.fromFile(b).toString(), 1000);
        EditProject.Overlay words = new EditProject.Overlay();
        words.text = "Still editable";
        words.endMs = 1000;
        project.overlays.add(words);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        char[] secret = "shared-test-project".toCharArray();
        try { ProjectBundle.writeIce(context, project, output, secret); }
        finally { a.delete(); b.delete(); c.delete(); }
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
        assertEquals(before, store.browser().size());
        EditProject restored = ProjectBundle.read(context, new ByteArrayInputStream(bytes), secret);
        try {
            assertNotEquals(project.id, restored.id);
            EditProject loaded = store.load(restored.id);
            assertEquals(words.text, loaded.overlays.get(0).text);
            assertArrayEquals(unused, Files.readAllBytes(new File(Uri.parse(loaded.library.get(0).uri).getPath()).toPath()));
            EditProject.Clip reversed = loaded.clips.get(0);
            assertArrayEquals(reverse, Files.readAllBytes(new File(Uri.parse(reversed.uri).getPath()).toPath()));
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
}
