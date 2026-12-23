package com.blackice.bc1;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.util.Log;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** The CI planner assigns disjoint batches. Every row gets fresh media and a new evidence directory. */
@RunWith(AndroidJUnit4.class)
public final class FullMediaTest {
    private final Instrumentation inst = InstrumentationRegistry.getInstrumentation();

    private File fixture(String name) throws Exception {
        File file = new File(inst.getTargetContext().getFilesDir(), name);
        try (InputStream in = inst.getContext().getAssets().open(name);
             FileOutputStream out = new FileOutputStream(file)) {
            byte[] bytes = new byte[8192];
            int n;
            while ((n = in.read(bytes)) != -1) out.write(bytes, 0, n);
        }
        return file;
    }

    @Test public void actualPlaybackAndExport() throws Exception {
        Context context = inst.getTargetContext();
        Bundle args = InstrumentationRegistry.getArguments();
        JSONArray plan = new JSONArray(new String(Files.readAllBytes(
                fixture("qc-plan.json").toPath()), StandardCharsets.UTF_8));
        int shard = Integer.parseInt(args.getString("mediaShard", "-1"));
        int batch = Integer.parseInt(args.getString("mediaBatch", "-1"));
        assertTrue("Specify both mediaShard and mediaBatch, or neither", (shard < 0) == (batch < 0));
        File image = fixture("qc-chart.png"), video = fixture("qc-chart.mp4");
        Set<String> catalog = new HashSet<>(MediaFixtures.ids());
        int count = 0, failed = 0;
        String firstError = null;
        for (int s = 0; s < plan.length(); s++) {
            if (shard >= 0 && s != shard) continue;
            JSONArray parts = plan.getJSONArray(s);
            for (int b = 0; b < parts.length(); b++) {
                if (batch >= 0 && b != batch) continue;
                JSONArray ids = parts.getJSONArray(b);
                for (int n = 0; n < ids.length(); n++) {
                    String id = ids.getString(n);
                    File dir = new File(context.getFilesDir(), "qa/media/" + s + "-" + b + "-" + n);
                    assertTrue("Evidence directory must be fresh: " + dir, dir.mkdirs());
                    count++;
                    Log.i("MediaQC", "START " + id);
                    try {
                        if (id.equals("scenario/opacity-hdr-compat")) HdrCase.run(id, dir);
                        else if (id.startsWith("keyframe/Volume/") || id.equals("scenario/audio-volume"))
                            AudioCases.run(id, dir);
                        else {
                            assertTrue("Unrecognized test " + id, catalog.contains(id) || id.startsWith("keyframe/") || MotionFixtures.labCase(id));
                            new VisualMediaCase(inst).run(id, image, video, dir);
                        }
                        JSONObject result = new JSONObject(new String(
                                Files.readAllBytes(new File(dir, "case.json").toPath()), StandardCharsets.UTF_8));
                        assertEquals(id, result.getString("id"));
                        assertEquals("PASS", result.getString("status"));
                        Log.i("MediaQC", "PASS " + id);
                    } catch (Exception | AssertionError failure) {
                        // Continue through independent cases, but fail the batch and keep all diagnostics.
                        failed++;
                        if (firstError == null) firstError = id + ": " + failure;
                        Log.e("MediaQC", "FAIL " + id, failure);
                        Files.write(new File(dir, "failure.txt").toPath(),
                                (id + "\n" + Log.getStackTraceString(failure)).getBytes(StandardCharsets.UTF_8));
                    }
                }
            }
        }
        assertTrue("No cases selected", count > 0);
        assertEquals("First failure: " + firstError, 0, failed);
    }
}
