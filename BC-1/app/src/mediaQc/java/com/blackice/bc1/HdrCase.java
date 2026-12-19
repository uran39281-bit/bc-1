package com.blackice.bc1;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.SystemClock;
import android.view.View;
import androidx.media3.common.MimeTypes;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.DefaultEncoderFactory;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.Transformer;
import androidx.media3.transformer.VideoEncoderSettings;
import androidx.test.core.app.ActivityScenario;
import androidx.test.platform.app.InstrumentationRegistry;
import com.blackice.bc1.core.ExportEngine;
import com.blackice.bc1.core.ExportPlanner;
import com.blackice.bc1.core.VideoCodec;
import com.blackice.bc1.editor.CompositionFactory;
import com.blackice.bc1.editor.EditProject;
import com.blackice.bc1.editor.GlStageProbe;
import com.blackice.bc1.editor.Motion;
import com.blackice.bc1.editor.ProjectStore;
import com.blackice.bc1.engine.bc.HdrCheck;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;
import org.json.JSONArray;
import org.json.JSONObject;
import static org.junit.Assert.*;

/** A single ten-bit PQ layer. Adding a second layer would hide single-input alpha loss. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class HdrCase {
    private static final long[] TIMES = {250, 1850, 3450};
    private static final String TEST = "com.blackice.bc1.HdrCase#run";
    private static final Instrumentation INST = InstrumentationRegistry.getInstrumentation();

    static void run(String id, File destination) throws Exception {
        assertEquals("scenario/opacity-hdr-compat", id);
        assertTrue("Fresh HDR case directory required", destination.isDirectory()
                && !new File(destination, "case.json").exists());
        Context context = INST.getTargetContext();
        // Probe before rendering. A failed HEVC export or Play must never trigger fallback.
        MediaCodecList codecs = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
        String hevc = main10(codecs, MediaFormat.MIMETYPE_VIDEO_HEVC,
                MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10,
                MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10,
                MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus);
        boolean useHevc = hevc != null;
        String mime = useHevc ? MediaFormat.MIMETYPE_VIDEO_HEVC : MediaFormat.MIMETYPE_VIDEO_AV1;
        String asset = useHevc ? "hdr-opacity.mp4" : "hdr-opacity-av1.mp4";
        String decoder = useHevc ? hevc : main10(codecs, mime,
                MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10,
                MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10,
                MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10Plus);
        String hevcStatus = useHevc ? "SELECTED" : "UNSUPPORTED_ON_TARGET";
        android.util.Log.i("MediaQC", "HDR HEVC Main10=" + hevcStatus + ", source=" + asset + ", decoder=" + decoder);
        assertNotNull("No Main10 HEVC or AV1 decoder. Run on an HDR-capable Android target.", decoder);
        // Preserve the evidence filename for this scenario and identify the exact source in case.json.
        File input = new File(destination, "hdr-opacity.mp4");
        try (InputStream in = INST.getContext().getAssets().open(asset)) {
            Files.copy(in, input.toPath());
        }
        MediaFormat src = videoFormat(input);
        assertEquals(mime, src.getString(MediaFormat.KEY_MIME));
        assertEquals(MediaFormat.COLOR_STANDARD_BT2020, src.getInteger(MediaFormat.KEY_COLOR_STANDARD));
        assertEquals(MediaFormat.COLOR_TRANSFER_ST2084, src.getInteger(MediaFormat.KEY_COLOR_TRANSFER));

        EditProject project = new EditProject();
        project.previewHeight = 360;
        project.frameRate = 30;
        project.name = "PQ opacity QA";
        EditProject.Clip clip = new EditProject.Clip();
        clip.name = input.getName();
        clip.uri = Uri.fromFile(input).toString();
        clip.width = 320;
        clip.height = 180;
        clip.sourceDurationMs = clip.outMs = 4500;
        clip.track = 1;
        clip.opacity = 0;
        clip.motion.put(Motion.OPACITY, new Motion.Key(0, 0));
        clip.motion.put(Motion.OPACITY, new Motion.Key(800, 0));
        clip.motion.put(Motion.OPACITY, new Motion.Key(3000, 1));
        project.clips.add(clip);
        boolean hdr = HdrCheck.anyHdr(context, project);
        assertTrue("Production HDR detection rejected real PQ", hdr);
        assertEquals(ExportEngine.MEDIA3, ExportEngine.route(ExportEngine.BC_CORE, 1, hdr).engine);

        ProjectStore store = new ProjectStore(context);
        store.save(project);
        // Diagnostic only: read the centre pixel entering and leaving the PQ shader and
        // after the clip shader, on the export and Play-proxy renders, near each sample.
        // Locates where the run 377 green deficit appears; never part of pass/fail.
        JSONArray stages = new JSONArray();
        String[] path = {"export"};
        GlStageProbe.sink = new GlStageProbe.Sink() {
            @Override public boolean wants(long timeUs) {
                long ms = timeUs / 1000;
                for (long t : TIMES) if (ms >= t - 20 && ms <= t + 520) return true;
                return false;
            }
            @Override public void record(String stage, long timeUs, float[] rgba, String readback) {
                try {
                    JSONObject row = new JSONObject().put("path", path[0]).put("stage", stage)
                            .put("time_ms", timeUs / 1000).put("readback", readback);
                    if (rgba != null) row.put("rgba", new JSONArray().put(rgba[0]).put(rgba[1])
                            .put(rgba[2]).put(rgba[3]));
                    synchronized (stages) { stages.put(row); }
                } catch (Exception ignored) {}
            }
        };
        try {
            // Capture both paths before judging the fade, preserving both outputs on discrepancies.
            File output = new File(destination, "hdr-media3-export.mp4");
            encode(context, ProjectStore.snapshot(project), output);
            path[0] = "play-proxy";
            JSONObject play = play(context, project, destination);
            MediaFormat dst = videoFormat(output);
            assertEquals(MediaFormat.MIMETYPE_VIDEO_AVC, dst.getString(MediaFormat.KEY_MIME));
            if (dst.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
                int transfer = dst.getInteger(MediaFormat.KEY_COLOR_TRANSFER);
                assertTrue("Export retained HDR instead of tone-mapping",
                        transfer != MediaFormat.COLOR_TRANSFER_ST2084 && transfer != MediaFormat.COLOR_TRANSFER_HLG);
            }
            JSONObject export = phase("decoded-export", input);
            export.getJSONArray("evidence").put(evidence(output));
            try (MediaMetadataRetriever reader = new MediaMetadataRetriever()) {
                reader.setDataSource(output.getAbsolutePath());
                long duration = Long.parseLong(reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                assertTrue("Wrong HDR export length " + duration, Math.abs(duration - 4500) <= 150);
                for (long time : TIMES) {
                    Bitmap frame = reader.getFrameAtTime(time * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
                    assertNotNull("Missing decoded HDR export frame at " + time, frame);
                    try {
                        export.getJSONArray("samples").put(sample("export", frame, frame.getWidth()/3, frame.getHeight()/3, time));
                    } finally { frame.recycle(); }
                }
            }
            // Diagnose the decoder independently after both actual render paths have been captured.
            HdrDecoderProbe.record(input, decoder, destination);
            GlStageProbe.sink = null;
            recordStages(stages, destination);
            double playedWhite = verify(play);
            double exportedWhite = verify(export);
            assertEquals("Tone-mapped white level differs between playback and export", playedWhite, exportedWhite, 22);
            JSONObject row = new JSONObject().put("id", id).put("status", "PASS")
                    .put("hevc_main10", hevcStatus).put("input_asset", asset).put("input_mime", mime)
                    .put("input_format", src.toString()).put("supported_decoder", decoder)
                    .put("output_format", dst.toString()).put("playback", play).put("export", export);
            Files.write(new File(destination, "case.json").toPath(), row.toString(2).getBytes(StandardCharsets.UTF_8));
        } finally {
            if (GlStageProbe.sink != null) {
                GlStageProbe.sink = null;
                recordStages(stages, destination);
            }
            store.delete(project.id);
        }
    }

    // Kept out of case.json and its evidence lists: a diagnostic never qualifies a case.
    private static void recordStages(JSONArray stages, File destination) {
        try {
            JSONArray copy;
            synchronized (stages) { copy = new JSONArray(stages.toString()); }
            Files.write(new File(destination, "diagnostic-gl-stages.json").toPath(),
                    new JSONObject().put("note", "centre pixel, 0..1; diagnostic only")
                            .put("readings", copy).toString(2).getBytes(StandardCharsets.UTF_8));
            // Log the first reading at or after each sample time, per path and stage.
            java.util.Set<String> logged = new java.util.HashSet<>();
            for (long t : TIMES) {
                for (int i = 0; i < copy.length(); i++) {
                    JSONObject row = copy.getJSONObject(i);
                    String key = row.getString("path") + "/" + row.getString("stage") + "/" + t;
                    if (row.getLong("time_ms") < t || logged.contains(key)) continue;
                    logged.add(key);
                    JSONArray c = row.optJSONArray("rgba");
                    android.util.Log.i("MediaQC", "HDR GL " + key + " at " + row.getLong("time_ms")
                            + "ms " + (c == null ? "unread" : String.format(Locale.ROOT, "RGB=%.4f,%.4f,%.4f",
                            c.getDouble(0), c.getDouble(1), c.getDouble(2))) + " " + row.getString("readback"));
                }
            }
            android.util.Log.i("MediaQC", "HDR GL stage readings " + copy.length());
        } catch (Exception e) {
            android.util.Log.w("MediaQC", "Could not record HDR GL stages", e);
        }
    }

    private static String main10(MediaCodecList codecs, String mime, int... profiles) {
        MediaFormat format = MediaFormat.createVideoFormat(mime, 320, 180);
        for (int profile : profiles) {
            format.setInteger(MediaFormat.KEY_PROFILE, profile);
            String decoder = codecs.findDecoderForFormat(format);
            if (decoder != null) return decoder;
        }
        return null;
    }

    private static MediaFormat videoFormat(File file) throws Exception {
        MediaExtractor reader = new MediaExtractor();
        try {
            reader.setDataSource(file.getAbsolutePath());
            for (int i = 0; i < reader.getTrackCount(); i++) {
                MediaFormat format = reader.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("video/")) return format;
            }
            throw new AssertionError("No video track in " + file);
        } finally { reader.release(); }
    }

    private static void encode(Context context, EditProject project, File out) throws Exception {
        assertFalse("Refusing to reuse stale HDR export", out.exists());
        // Mirror ExportService: prepare the production HDR intermediate off the UI thread
        // before building. Recorded only; pass criteria are unchanged.
        boolean applies = com.blackice.bc1.editor.HdrSdrIntermediate.applies(context, project);
        boolean converted = com.blackice.bc1.editor.HdrSdrIntermediate.prepare(context, project,
                new java.util.concurrent.atomic.AtomicBoolean());
        android.util.Log.i("MediaQC", "HDR intermediate applies=" + applies + " ready=" + converted);
        ExportPlanner.Plan plan = ExportPlanner.fixed(360, 30, VideoCodec.H264, project.ratioName());
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Exception> failure = new AtomicReference<>();
        AtomicReference<Transformer> encoder = new AtomicReference<>();
        INST.runOnMainSync(() -> {
            try {
                Transformer t = new Transformer.Builder(context)
                        .setAssetLoaderFactory(CompositionFactory.assetLoader(context))
                        .setVideoMimeType(plan.codec.mime).setAudioMimeType(MimeTypes.AUDIO_AAC)
                        .setPortraitEncodingEnabled(true)
                        .setVideoFrameProcessorFactory(CompositionFactory.frameProcessor())
                        .setEncoderFactory(new DefaultEncoderFactory.Builder(context).setEnableFallback(false)
                            .setRequestedVideoEncoderSettings(new VideoEncoderSettings.Builder()
                                    .setBitrate(plan.bitrate).build()).build())
                        .addListener(new Transformer.Listener() {
                            @Override public void onCompleted(Composition c, ExportResult result) { done.countDown(); }
                            @Override public void onError(Composition c, ExportResult result, ExportException error) {
                                failure.set(error);
                                done.countDown();
                            }
                        }).build();
                encoder.set(t);
                t.start(CompositionFactory.buildAtHeight(context, project, plan.shortEdge), out.getAbsolutePath());
            } catch (Exception e) { failure.set(e); done.countDown(); }
        });
        try {
            assertTrue("Timed out exporting HDR via Media3", done.await(120, TimeUnit.SECONDS));
            if (failure.get() != null) throw new AssertionError("Media3 HDR export failed", failure.get());
            assertTrue("Missing HDR export", out.length() > 1000);
        } finally {
            if (encoder.get() != null) INST.runOnMainSync(() -> encoder.get().cancel());
        }
    }

    private static JSONObject play(Context context, EditProject project, File folder) throws Exception {
        Intent intent = new Intent(context, EditorActivity.class).putExtra("project-id", project.id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        JSONObject result = phase("running-surface-or-audio-capture", new File(folder, "hdr-opacity.mp4"));
        AtomicReference<EditorActivity> activity = new AtomicReference<>();
        try (ActivityScenario<EditorActivity> scenario = ActivityScenario.launch(intent)) {
            scenario.onActivity(activity::set);
            EditorActivity a = activity.get();
            await(a, e -> !e.loading && e.active && e.project.id.equals(project.id) && e.hasWindowFocus(), 20_000);
            INST.runOnMainSync(a::togglePlay);
            for (long target : TIMES) {
                await(a, e -> playing(e) && e.player.getCurrentPosition() >= target,
                        target == TIMES[0] ? 120_000 : 12_000);
                long[] ts = new long[2];
                int[] point = new int[2];
                INST.runOnMainSync(() -> {
                    assertTrue("HDR surface must be playing", playing(a));
                    a.surface.getLocationOnScreen(point);
                    point[0] += a.surface.getWidth()/3;
                    point[1] += a.surface.getHeight()/3;
                    ts[0] = a.player.getCurrentPosition();
                });
                Bitmap screen = INST.getUiAutomation().takeScreenshot();
                assertNotNull("HDR screenshot missing", screen);
                try {
                    INST.runOnMainSync(() -> {
                        assertTrue("HDR surface stopped during capture", playing(a));
                        ts[1] = a.player.getCurrentPosition();
                    });
                    assertTrue("Missed running HDR window " + ts[0] + "-" + ts[1],
                            ts[0] >= target && ts[1] >= ts[0] && ts[1] <= target + 500);
                    File png = new File(folder, "play-" + target + ".png");
                    try (OutputStream out = new FileOutputStream(png)) {
                        assertTrue(screen.compress(Bitmap.CompressFormat.PNG, 100, out));
                    }
                    result.getJSONArray("samples").put(sample("Play", screen, point[0], point[1], (ts[0] + ts[1])/2)
                            .put("before_ms", ts[0]).put("after_ms", ts[1]).put("file", png.getName()));
                    result.getJSONArray("evidence").put(evidence(png));
                } finally { screen.recycle(); }
            }
            INST.runOnMainSync(a::pausePlayback);
        }
        return result;
    }

    private static boolean playing(EditorActivity a) {
        return a.player != null && a.player.isPlaying() && a.surface.isShown()
                && a.surface.getWidth() > 0 && a.surface.getHeight() > 0
                && a.liveView.getVisibility() != View.VISIBLE && a.hasWindowFocus();
    }

    private static void await(EditorActivity a, Predicate<EditorActivity> predicate, long timeout) throws Exception {
        long until = SystemClock.elapsedRealtime() + timeout;
        boolean[] ready = {false};
        do {
            INST.runOnMainSync(() -> ready[0] = predicate.test(a));
            if (ready[0]) return;
            Thread.sleep(25);
        } while (SystemClock.elapsedRealtime() < until);
        AtomicReference<String> state = new AtomicReference<>();
        INST.runOnMainSync(() -> state.set(a.previewDebug()));
        throw new AssertionError("HDR playback timeout. " + state.get());
    }

    private static JSONObject sample(String phase, Bitmap frame, int x, int y, long time) throws Exception {
        int rgb = frame.getPixel(x, y);
        int r = Color.red(rgb), g = Color.green(rgb), b = Color.blue(rgb);
        int spread = Math.max(r, Math.max(g,b)) - Math.min(r, Math.min(g,b));
        android.util.Log.i("MediaQC", "HDR " + phase + " " + time + "ms RGB="
                + r + "," + g + "," + b + " spread=" + spread + " patch=" + x + "," + y
                + " bitmap=" + frame.getWidth() + "x" + frame.getHeight()
                + " colorSpace=" + frame.getColorSpace());
        return new JSONObject().put("time_ms", time).put("x", x).put("y", y)
                .put("red", r).put("green", g).put("blue", b).put("spread", spread)
                .put("actual", (r+g+b)/3.0);
    }

    // Tone mapping may change white point. Require a bright neutral endpoint independently
    // on both paths, and compare the ramp to each path's measured full-strength white.
    private static double verify(JSONObject phase) throws Exception {
        JSONArray samples = phase.getJSONArray("samples");
        // Check neutrality on every captured sample, only after both Play and
        // decoded export evidence have been collected. The original limit is unchanged.
        for (int i=0; i<samples.length(); i++) {
            JSONObject s = samples.getJSONObject(i);
            assertTrue("Expected neutral HDR fixture: " + phase.getString("method")
                    + " " + s.getLong("time_ms") + "ms RGB=" + s.getInt("red") + ","
                    + s.getInt("green") + "," + s.getInt("blue"), s.getInt("spread") <= 15);
        }
        double white = samples.getJSONObject(2).getDouble("actual");
        double previous = -1;
        for (int i=0; i<3; i++) {
            JSONObject s = samples.getJSONObject(i);
            double t = s.getLong("time_ms"), actual = s.getDouble("actual");
            double expected = i == 2 ? 217.5 : white * Math.max(0, Math.min(1, (t-800)/2200));
            double tolerance = i == 0 ? 15 : i == 1 ? 25 : 37.5;
            s.put("expected", expected).put("tolerance", tolerance);
            assertEquals(phase.getString("method") + " PQ opacity at " + t, expected, actual, tolerance);
            assertTrue("No visible progression in HDR opacity", actual > previous);
            previous = actual;
        }
        return white;
    }

    private static JSONObject phase(String method, File source) throws Exception {
        return new JSONObject().put("method", method).put("test_id", TEST)
                .put("metric", "Mean RGB of neutral PQ patch after SDR tone mapping, 8-bit")
                .put("samples", new JSONArray()).put("evidence", new JSONArray().put(evidence(source)));
    }

    private static JSONObject evidence(File file) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file.toPath()));
        StringBuilder hash = new StringBuilder();
        for (byte b : digest) hash.append(String.format(Locale.ROOT, "%02x", b & 255));
        return new JSONObject().put("path", file.getName()).put("sha256", hash.toString());
    }
}
